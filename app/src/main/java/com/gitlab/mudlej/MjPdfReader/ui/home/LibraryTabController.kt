// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.Context
import android.os.SystemClock
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.core.debug.HomeDebugState
import com.gitlab.mudlej.MjPdfReader.core.debug.HomeTiming
import com.gitlab.mudlej.MjPdfReader.core.debug.ScanDebugSignals
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.LibraryIndex
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class LibraryTabController(
    context: Context,
    private val pref: Preferences,
    coverCache: CoverCache,
    scope: CoroutineScope,
    functions: HomeItemFunctions,
    private val selection: () -> Set<String>,
    private val libraryController: HomeLibraryController,
    hasFullAccess: () -> Boolean,
    onGrantAccessClicked: () -> Unit,
    private val onFilterChanged: () -> Unit,
    onActiveFilterClicked: () -> Unit = {},
    private val compute: CoroutineDispatcher = Dispatchers.Default,
    private val onPresentationInvalidated: () -> Unit,
) {
    val libraryAdapter = LibraryAdapter(
        coverCache = coverCache,
        scope = scope,
        functions = functions,
        pref = pref,
        selection = selection,
    )
    private val sectionsAdapter = HomeSectionsAdapter(
        coverCache = coverCache,
        scope = scope,
        functions = functions,
        onGrantAccessClicked = onGrantAccessClicked,
        onActiveFilterClicked = onActiveFilterClicked,
        onActiveFilterCleared = {
            pref.setLibraryFilter(LibraryFilter.NONE)
            onFilterChanged()
        },
    )

    private val notesProbe by lazy { NotesProbe(context) }
    private val notesFinder = LibraryNotesFinder(
        scope = scope,
        probe = { notesProbe.probe(it) },
        passwordFor = libraryController::passwordFor,
        onProgress = { if (!hostStopped) onPresentationInvalidated() },
        store = libraryController.notesResults,
        mayForget = hasFullAccess,
        stampOf = { notesProbe.stampOf(it) },
        workers = Runtime.getRuntime().availableProcessors().coerceIn(1, NOTES_WORKERS),
        guard = NotesProbeMarkers(File(context.noBackupFilesDir, "notes-probe")),
    )
    private val presentation = LibraryPresentation(
        pref, libraryController, hasFullAccess, notesFinder,
    )
    private val renderMutex = Mutex()
    private var presentedOrder: LibraryPresentation.Order? = null
    private var hostStopped = false
    private val chipRow = LibraryChipRow(presentation.currentFilter()) { filter ->
        pref.setListFilter(filter)
        onFilterChanged()
    }
    private val viewport = LibraryViewport(
        context, pref, libraryAdapter, sectionsAdapter, chipRow,
        onInteractionChanged = ::onViewportInteractionChanged,
        onPresentationInvalidated = { if (!hostStopped) onPresentationInvalidated() },
    )

    fun attach(recyclerView: RecyclerView) {
        viewport.attach(recyclerView)
        chipRow.show(currentFilter())
    }

    fun onHostStopped() {
        hostStopped = true
        notesFinder.pause()
        presentation.onSelectionChanged(selection().isNotEmpty())
        viewport.onHostStopped()
    }

    fun onHostStarted() {
        hostStopped = false
        notesFinder.resume()
        presentation.onSelectionChanged(selection().isNotEmpty())
        viewport.onHostStarted()
        onPresentationInvalidated()
    }

    private fun currentFilter(): ListFilter = presentation.currentFilter()

    suspend fun render(allItems: List<HomeItem>, index: LibraryIndex) {
        renderMutex.withLock {
            withContext(NonCancellable) {
                presentation.onSelectionChanged(selection().isNotEmpty())
                val startedAt = SystemClock.elapsedRealtime()
                val withKeys = BuildConfig.DEBUG
                var inputs: LibraryPresentation.Inputs
                var planned: LibraryPresentation.Planned
                do {
                    val current = presentation.inputs()
                    val bookmarked = if (current.libraryFilter == LibraryFilter.BOOKMARKED) {
                        libraryController.bookmarkedHashes()
                    } else emptySet()
                    if (current.libraryFilter == LibraryFilter.HAS_NOTES) notesFinder.restore()
                    val previous = presentation.committed()
                    val shown = libraryAdapter.currentList
                    planned = withContext(compute) {
                        presentation.plan(current, previous, allItems, index, shown, bookmarked, withKeys)
                    }
                    inputs = current
                } while (presentation.inputs() != inputs)
                val plan = planned.plan
                if (BuildConfig.DEBUG) {
                    HomeDebugState.noteTimed(
                        HomeTiming.LIBRARY_PLAN,
                        "plan filter=${plan.filter} libraryFilter=${plan.libraryFilter} items=${plan.items.size}",
                        SystemClock.elapsedRealtime() - startedAt,
                    )
                }
                val order = plan.order
                val fromTop = presentedOrder != null && presentedOrder != order
                if (!viewport.submit(plan, planned.change, fromTop)) return@withContext
                presentedOrder = order
                chipRow.show(plan.filter)
                val changed = presentation.commit(planned)
                if (BuildConfig.DEBUG) {
                    HomeDebugState.noteRendered(HomeTab.LIBRARY, plan.items.size)
                    val token = HomeDebugState.notePresentationCommitted()
                    val keys = planned.keys
                    if (keys != null && plan.filter == ListFilter.ALL && plan.libraryFilter == LibraryFilter.NONE) {
                        if (!plan.canonical) {
                            ScanDebugSignals.noteAppend(keys)
                        } else if (changed) {
                            ScanDebugSignals.noteSettlement(plan.generation, token, keys)
                        }
                    }
                }
            }
        }
    }

    fun applyViewMode() {
        libraryAdapter.viewMode = pref.getHomeViewMode()
        libraryAdapter.notifyDataSetChanged()
    }

    fun applyProgressStyle() {
        val style = pref.getHomeProgressStyle()
        if (libraryAdapter.progressStyle != style) {
            libraryAdapter.progressStyle = style
            libraryAdapter.notifyDataSetChanged()
        }
    }

    fun applyTitleStyle() = libraryAdapter.applyTitleStyle()

    fun applyGridSize() = viewport.applyGridSize()

    fun currentGridItems(): List<HomeItem> = libraryAdapter.currentList

    private fun onViewportInteractionChanged(active: Boolean) {
        val released = presentation.onViewportInteractionChanged(active)
        val invalidated = active && viewport.onInteractionBlocked()
        if ((released || invalidated) && !hostStopped) onPresentationInvalidated()
    }

    fun notifySelectionChanged() {
        libraryAdapter.notifySelectionChanged()
        val active = selection().isNotEmpty()
        val released = presentation.onSelectionChanged(active)
        val invalidated = active && viewport.onInteractionBlocked()
        if ((released || invalidated) && !hostStopped) onPresentationInvalidated()
    }

    fun onCoversChanged() {
        sectionsAdapter.rebindCovers()
        libraryAdapter.notifyDataSetChanged()
    }

    private companion object {
        const val NOTES_WORKERS = 4
    }
}
