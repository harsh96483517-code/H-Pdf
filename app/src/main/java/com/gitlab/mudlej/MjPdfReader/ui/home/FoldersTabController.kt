// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.Context
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.debug.HomeDebugState
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfEntry
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.LibraryIndex
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.ScanPhase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FoldersTabController(
    private val context: Context,
    private val pref: Preferences,
    coverCache: CoverCache,
    private val scope: CoroutineScope,
    functions: HomeItemFunctions,
    onGrantAccessClicked: () -> Unit,
    private val hasFullAccess: () -> Boolean,
    private val libraryController: HomeLibraryController,
    private val onNavigationChanged: () -> Unit,
    selection: () -> Set<String> = { emptySet() },
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) {

    private val topSections = HomeSectionsAdapter(
        coverCache,
        scope,
        functions,
        onGrantAccessClicked = onGrantAccessClicked,
    )
    private val breadcrumbAdapter = BreadcrumbAdapter { path -> navigateTo(path) }
    private val folderAdapter = FolderAdapter { node -> navigateTo(node.path) }
    private val filesAdapter = LibraryAdapter(coverCache, scope, functions, pref, selection).apply {
        viewMode = HomeViewMode.LIST
        metaStyle = ListMetaStyle.FOLDERS
    }
    private val bottomSections = HomeSectionsAdapter(coverCache, scope, functions)

    private var index: FolderIndex? = null
    private var indexedEntries: List<ScannedPdfEntry> = emptyList()
    private var currentDir: String? = null
    private var lastItems: List<HomeItem> = emptyList()
    private var lastIndex = LibraryIndex()
    private var renderRequest = 0L
    private var presentedSort: HomeSort? = null
    private var returnToTop = false
    private var list: RecyclerView? = null

    private data class Contents(
        val folders: List<FolderNode> = emptyList(),
        val files: List<ScannedPdfEntry> = emptyList(),
        val crumbs: List<Crumb> = emptyList(),
    )

    private class Rendered(val contents: Contents, val fileItems: List<HomeItem>, val change: ListChange)

    fun attach(recyclerView: RecyclerView) {
        list = recyclerView
        recyclerView.layoutManager = LinearLayoutManager(recyclerView.context)
        recyclerView.adapter = ConcatAdapter(
            topSections, breadcrumbAdapter, folderAdapter, filesAdapter, bottomSections
        )
    }

    suspend fun render(allItems: List<HomeItem>, scanIndex: LibraryIndex) {
        val storageLabel = context.getString(R.string.home_folder_storage)
        val entries = scanIndex.entries
        val built = index
        val builtFrom = indexedEntries
        index = withContext(compute) {
            if (built != null && entries == builtFrom) built else FolderIndex(entries, storageLabel)
        }
        indexedEntries = entries
        lastItems = allItems
        lastIndex = scanIndex
        renderCurrent()
    }

    fun onModeChanged() = navigateTo(null)

    fun canGoBack(): Boolean = currentDir != null

    fun currentItems(): List<HomeItem> = filesAdapter.currentList

    fun applyTitleStyle() = filesAdapter.applyTitleStyle()

    fun notifySelectionChanged() = filesAdapter.notifySelectionChanged()

    fun goBack(): Boolean {
        val dir = currentDir ?: return false
        navigateTo(
            if (pref.getHomeFolderFlat()) {
                null
            } else {
                index?.parentOf(dir)
            }
        )
        return true
    }

    fun onCoversChanged() {
        filesAdapter.notifyDataSetChanged()
        topSections.rebindCovers()
    }

    private fun navigateTo(path: String?) {
        currentDir = path
        onNavigationChanged()
        scope.launch { renderCurrent() }
    }

    private suspend fun renderCurrent() {
        val folderIndex = index ?: return
        val request = ++renderRequest
        val dir = currentDir
        val flat = pref.getHomeFolderFlat()
        val sort = libraryController.folderSort()
        val items = lastItems
        val scanIndex = lastIndex
        val shown = filesAdapter.currentList
        val rendered = withContext(compute) {
            val contents = contentsFor(folderIndex, dir, flat).let {
                if (sort.order == HomeSortOrder.NAME && sort.reversed) it.copy(folders = it.folders.asReversed()) else it
            }
            val fileItems = libraryController.sorted(
                if (scanIndex.phase == ScanPhase.IDLE || scanIndex.phase == ScanPhase.INCOMPLETE) {
                    libraryController.reconcileWithScan(items, contents.files)
                } else {
                    libraryController.mergeDuringDiscovery(items, contents.files)
                },
                sort,
            )
            Rendered(contents, fileItems, ListChange.between(shown, fileItems))
        }
        if (request != renderRequest) return
        val contents = rendered.contents

        breadcrumbAdapter.submit(contents.crumbs)
        folderAdapter.submitList(contents.folders)
        if (presentedSort.let { it != null && it != sort }) returnToTop = true
        presentedSort = sort
        filesAdapter.submitChangeInPlace(rendered.fileItems, rendered.change, committed = {
            if (returnToTop && request == renderRequest) {
                returnToTop = false
                (list?.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(0, 0)
            }
        })
        if (request != renderRequest) return
        if (BuildConfig.DEBUG) {
            HomeDebugState.noteRendered(HomeTab.FOLDERS, contents.folders.size + rendered.fileItems.size)
        }
        topSections.submitList(buildTopSections())
        bottomSections.submitList(buildBottomSections(contents))
        onNavigationChanged()
    }

    private fun contentsFor(folderIndex: FolderIndex, dir: String?, flat: Boolean): Contents {
        return when {
            dir != null -> Contents(
                folders = if (flat) emptyList() else folderIndex.foldersIn(dir),
                files = folderIndex.filesIn(dir),
                crumbs = folderIndex.crumbsFor(dir),
            )
            flat -> Contents(folders = folderIndex.flatFolders())
            folderIndex.roots.size > 1 -> Contents(folders = folderIndex.rootFolders())
            else -> {
                val root = folderIndex.roots.firstOrNull()
                Contents(
                    folders = root?.let { folderIndex.foldersIn(it) }.orEmpty(),
                    files = root?.let { folderIndex.filesIn(it) }.orEmpty(),
                )
            }
        }
    }

    private fun buildTopSections(): List<HomeSection> = buildList {
        if (!hasFullAccess()) {
            add(HomeSection.PermissionCard())
        }
        LibraryPresentation.progressFor(this@FoldersTabController.lastIndex)?.let { add(HomeSection.ScanProgressRow(it)) }
    }

    private fun buildBottomSections(contents: Contents): List<HomeSection> {
        if (contents.folders.isNotEmpty() || contents.files.isNotEmpty() ||
            LibraryPresentation.progressFor(lastIndex) != null
        ) return emptyList()
        return listOf(HomeSection.EmptyState(R.string.home_empty_all_title, R.string.home_empty_all_message))
    }

}
