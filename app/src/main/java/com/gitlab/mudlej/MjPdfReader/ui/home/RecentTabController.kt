// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.debug.HomeDebugState
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class RecentTabController(
    coverCache: CoverCache,
    scope: CoroutineScope,
    functions: HomeItemFunctions,
    pref: Preferences,
    private val libraryController: HomeLibraryController,
    onGrantAccessClicked: () -> Unit,
    selection: () -> Set<String> = { emptySet() },
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) {

    private val sectionsAdapter = HomeSectionsAdapter(
        coverCache = coverCache,
        scope = scope,
        functions = functions,
        onGrantAccessClicked = onGrantAccessClicked,
        selection = selection,
    )
    private val rowsAdapter = LibraryAdapter(
        coverCache = coverCache,
        scope = scope,
        functions = functions,
        pref = pref,
        selection = selection,
    ).apply {
        viewMode = HomeViewMode.LIST
        metaStyle = ListMetaStyle.RECENT
    }

    private val layout = RecentLayout()

    private data class Rendered<T>(val value: T, val transaction: RenderTransaction)

    private class RecentRender(
        val rows: List<HomeItem>,
        val sections: List<HomeSection>,
        val change: ListChange,
        val openedCount: Int,
    )

    fun attach(recyclerView: RecyclerView) {
        layout.attach(recyclerView)
        recyclerView.layoutManager = LinearLayoutManager(recyclerView.context)
        recyclerView.adapter = ConcatAdapter(sectionsAdapter, rowsAdapter)
    }

    inner class RenderTransaction internal constructor() {
        var renderedRows: Int = 0
            private set

        suspend fun submit(allItems: List<HomeItem>) {
            val shown = rowsAdapter.currentList
            val render = withContext(compute) {
                val visibleItems = allItems.filter { !it.hidden }
                val heroItems = libraryController.continueReading(
                    visibleItems.filter { it.availability == Availability.AVAILABLE }
                )
                val opened = visibleItems
                    .filter { it.hasBeenOpened }
                    .sortedByDescending { it.lastOpened }
                val shownHeroHash = heroItems.firstOrNull()?.hash
                val rows = opened.filter { it.hash != shownHeroHash }
                RecentRender(rows, buildSections(opened, heroItems), ListChange.between(shown, rows), opened.size)
            }

            awaitSubmissions(render.rows, render.sections, render.change)
            renderedRows = render.openedCount
        }
    }

    private fun buildSections(
        opened: List<HomeItem>,
        heroItems: List<HomeItem>,
    ): List<HomeSection> = buildList {
        if (opened.any { it.availability == Availability.ACCESS_UNKNOWN }) {
            add(HomeSection.PermissionCard(R.string.home_recent_permission_message))
        }
        if (heroItems.isNotEmpty()) {
            add(HomeSection.Hero(heroItems))
        }
        if (opened.isEmpty()) {
            add(
                HomeSection.EmptyState(
                    R.string.home_empty_recent_title, R.string.home_empty_recent_message
                )
            )
        }
    }

    suspend fun <T> renderTransaction(
        validate: (T) -> Boolean,
        block: suspend RenderTransaction.() -> T,
    ): T? = layout.render(
        validate = { validate(it.value) },
        block = {
            val transaction = RenderTransaction()
            Rendered(transaction.block(), transaction)
        },
        onCommitted = { rendered ->
            if (BuildConfig.DEBUG) {
                HomeDebugState.noteRendered(HomeTab.RECENT, rendered.transaction.renderedRows)
            }
        },
    )?.value

    fun invalidateAccessRender() = layout.invalidateAccess()

    internal val isRenderingForTest: Boolean
        get() = layout.isRendering

    internal suspend fun holdRenderUntilAccessInvalidatedForTest() = layout.holdUntilAccessInvalidatedForTest()

    private suspend fun awaitSubmissions(rows: List<HomeItem>, sections: List<HomeSection>, change: ListChange) {
        val remaining = AtomicInteger(2)
        val done = CompletableDeferred<Unit>()
        val committed = Runnable {
            if (remaining.decrementAndGet() == 0) done.complete(Unit)
        }
        rowsAdapter.submitChangeInPlace(rows, change, committed)
        sectionsAdapter.submitList(sections, committed)
        done.await()
    }

    fun currentItems(): List<HomeItem> = sectionsAdapter.heroItems() + rowsAdapter.currentList

    fun applyTitleStyle() = rowsAdapter.applyTitleStyle()

    fun notifySelectionChanged() {
        sectionsAdapter.notifySelectionChanged()
        rowsAdapter.notifySelectionChanged()
    }

    fun onCoversChanged() {
        sectionsAdapter.rebindCovers()
        rowsAdapter.notifyDataSetChanged()
    }
}
