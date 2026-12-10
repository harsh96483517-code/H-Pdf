// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.AppDatabase
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfEntry
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.LibraryIndex
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.ScanPhase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume

@RunWith(AndroidJUnit4::class)
class LibraryListReplaceTest {
    private lateinit var context: Context
    private lateinit var pref: Preferences
    private lateinit var adapter: LibraryAdapter
    private lateinit var view: RecyclerView
    private lateinit var manager: LinearLayoutManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val functions = object : HomeItemFunctions {
        override fun onItemClicked(item: HomeItem) = Unit
        override fun onItemLongClicked(item: HomeItem) = true
        override fun onItemOptionsClicked(item: HomeItem) = Unit
    }
    private val compute = Gate()
    private val changes = mutableListOf<String>()
    private val observer = object : RecyclerView.AdapterDataObserver() {
        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
            changes += "inserted $positionStart $itemCount"
        }

        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
            changes += "removed $positionStart $itemCount"
        }

        override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) {
            changes += "moved"
        }

        override fun onItemRangeChanged(positionStart: Int, itemCount: Int) {
            changes += "changed $positionStart $itemCount"
        }
    }

    @Before fun setUp() = runBlocking(Dispatchers.Main) {
        context = ContextThemeWrapper(
            InstrumentationRegistry.getInstrumentation().targetContext, R.style.Theme_App_Home,
        )
        val storage = context.getSharedPreferences("library-list-replace-test", Context.MODE_PRIVATE)
        storage.edit().clear().commit()
        pref = Preferences(storage).apply {
            setHomeSort(HomeSortOrder.NAME)
            setHomeViewMode(HomeViewMode.LIST)
            setListFilter(ListFilter.ALL)
        }
        adapter = LibraryAdapter(CoverCache.getInstance(context), scope, functions, pref, compute = compute).apply {
            viewMode = HomeViewMode.LIST
        }
        manager = LinearLayoutManager(context)
        view = RecyclerView(context)
        view.layoutManager = manager
        view.adapter = ConcatAdapter(Header(), adapter)
        submit(rows(0 until ROWS))
        layout(view)
        adapter.registerAdapterDataObserver(observer)
    }

    @After fun tearDown() {
        scope.cancel()
    }

    @Test fun aReplacedListIsShownAtOnceWithItsFirstShownRowInPlace() = runBlocking(Dispatchers.Main) {
        manager.scrollToPositionWithOffset(1 + 700, -11)
        layout(view)
        val shown = adapter.currentList[700]
        val top = manager.findViewByPosition(1 + 700)!!.top
        val reversed = adapter.currentList.reversed()

        submit(reversed)

        assertEquals(reversed, adapter.currentList)
        assertEquals(listOf("removed 0 $ROWS", "inserted 0 $ROWS"), changes)
        layout(view)
        assertEquals(top, manager.findViewByPosition(1 + reversed.indexOf(shown))!!.top)
    }

    @Test fun aReplacedListKeepsAScrollMadeWhileItWasPrepared() = runBlocking(Dispatchers.Main) {
        manager.scrollToPositionWithOffset(1 + 700, -11)
        layout(view)
        val shown = adapter.currentList[700]
        val top = manager.findViewByPosition(1 + 700)!!.top
        val reversed = adapter.currentList.reversed()
        compute.hold()

        val submitted = scope.launch { submit(reversed) }
        compute.held.await()
        view.scrollBy(0, SCROLLED_MEANWHILE)
        assertEquals(top - SCROLLED_MEANWHILE, manager.findViewByPosition(1 + 700)!!.top)
        compute.release()
        submitted.join()

        assertEquals(reversed, adapter.currentList)
        layout(view)
        assertEquals(top - SCROLLED_MEANWHILE, manager.findViewByPosition(1 + reversed.indexOf(shown))!!.top)
    }

    @Test fun aReplacementNoLongerWantedLeavesTheRowsAlone() = runBlocking(Dispatchers.Main) {
        manager.scrollToPositionWithOffset(1 + 700, -11)
        layout(view)
        val before = adapter.currentList
        val reversed = before.reversed()
        var reported = false

        adapter.submitChangeInPlace(
            reversed, ListChange.between(before, reversed), committed = { reported = true }, isCurrent = { false },
        )

        assertSame(before, adapter.currentList)
        assertEquals(emptyList<String>(), changes)
        assertTrue(reported)
    }

    @Test fun aReplacedListFollowsTheNextShownRowWhenTheFirstIsGone() = runBlocking(Dispatchers.Main) {
        manager.scrollToPositionWithOffset(1 + 700, -11)
        layout(view)
        val next = adapter.currentList[701]
        val top = manager.findViewByPosition(1 + 701)!!.top
        val without = adapter.currentList.filterIndexed { index, _ -> index != 700 }.reversed()

        submit(without)

        layout(view)
        assertEquals(top, manager.findViewByPosition(1 + without.indexOf(next))!!.top)
    }

    @Test fun aReplacedListWithNoneOfTheShownRowsStartsAtItsTop() = runBlocking(Dispatchers.Main) {
        manager.scrollToPositionWithOffset(1 + 700, -11)
        layout(view)

        submit(rows(ROWS until ROWS * 2))

        layout(view)
        assertTrue(manager.findFirstVisibleItemPosition() <= 1)
    }

    @Test fun aReplacedListKeepsAShownHeaderWhereItIs() = runBlocking(Dispatchers.Main) {
        val headerTop = manager.findViewByPosition(0)!!.top

        submit(adapter.currentList.reversed())

        layout(view)
        assertEquals(headerTop, manager.findViewByPosition(0)!!.top)
        assertEquals(0, manager.findFirstVisibleItemPosition())
    }

    @Test fun aLargeAppendLeavesTheShownRowsUntouched() = runBlocking(Dispatchers.Main) {
        manager.scrollToPositionWithOffset(1 + 700, -11)
        layout(view)
        val shown = manager.findViewByPosition(1 + 700)!!
        val top = shown.top
        val longer = adapter.currentList + rows(ROWS until ROWS + 1_100)

        submit(longer)

        assertEquals(longer, adapter.currentList)
        assertEquals(listOf("inserted $ROWS 1100"), changes)
        layout(view)
        assertSame(shown, manager.findViewByPosition(1 + 700))
        assertEquals(top, shown.top)
    }

    @Test fun aChangedRowOutsideTheReplacedRowsIsBoundAgain() = runBlocking(Dispatchers.Main) {
        val rows = adapter.currentList
        val kept = rows.take(10).mapIndexed { index, row -> if (index == 3) row.copy(pageNumber = 3) else row }
        val items = kept + rows.drop(10).reversed()

        submit(items)

        assertEquals(items, adapter.currentList)
        assertEquals(listOf("removed 10 ${ROWS - 10}", "inserted 10 ${ROWS - 10}", "changed 0 10"), changes)
    }

    @Test fun aSmallChangeIsStillDiffedAndReportsItsCommit() = runBlocking(Dispatchers.Main) {
        val rows = adapter.currentList
        val moved = listOf(rows.last()) + rows.dropLast(1)

        withTimeout(5_000) {
            suspendCancellableCoroutine { continuation ->
                adapter.submitChange(moved, ListChange.between(rows, moved)) { continuation.resume(Unit) }
                assertEquals(rows, adapter.currentList)
            }
        }

        assertEquals(moved, adapter.currentList)
        assertEquals(listOf("moved"), changes)
    }

    @Test fun aLargeReorderInTheLibraryReplacesTheRowsAndKeepsTheShownRowInPlace() = runBlocking(Dispatchers.Main) {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val tab = LibraryTabController(
                context, pref, CoverCache.getInstance(context), scope, functions,
                selection = { emptySet() },
                libraryController = HomeLibraryController(PdfRepository(database), pref, HistoryPolicy(pref)),
                hasFullAccess = { true }, onGrantAccessClicked = {},
                onFilterChanged = {}, onPresentationInvalidated = {},
            )
            val grid = object : RecyclerView(context) {
                override fun isAttachedToWindow() = true
            }
            tab.attach(grid)
            val entries = (0 until ROWS).map { entry(it) }
            val late = entries.take(ROWS / 2)
            val early = entries.drop(ROWS / 2)
            tab.render(emptyList(), index(early, ScanPhase.FINDING, 1L))
            tab.render(emptyList(), index(early + late, ScanPhase.FINDING, 2L))
            assertEquals((early + late).map { titleOf(it) }, tab.currentGridItems().map { it.title })
            val sections = (grid.adapter as ConcatAdapter).adapters.first() as HomeSectionsAdapter
            val gridManager = grid.layoutManager as GridLayoutManager
            gridManager.scrollToPositionWithOffset(sections.itemCount + ROWS / 2 + 300, -11)
            layout(grid)
            val shown = tab.currentGridItems()[ROWS / 2 + 300]
            val top = gridManager.findViewByPosition(sections.itemCount + ROWS / 2 + 300)!!.top
            tab.libraryAdapter.registerAdapterDataObserver(observer)

            tab.render(emptyList(), index(early + late, ScanPhase.IDLE, 3L))

            assertEquals(entries.map { titleOf(it) }, tab.currentGridItems().map { it.title })
            assertEquals(listOf("removed 0 $ROWS", "inserted 0 $ROWS"), changes)
            layout(grid)
            val index = tab.currentGridItems().indexOf(shown)
            assertEquals(300, index)
            assertEquals(top, gridManager.findViewByPosition(sections.itemCount + index)!!.top)
        } finally {
            database.close()
        }
    }

    private suspend fun submit(items: List<HomeItem>) {
        val change = ListChange.between(adapter.currentList, items)
        assertTrue(change.replaces(adapter.currentList))
        adapter.submitChangeInPlace(items, change)
    }

    private fun entry(number: Int) =
        ScannedPdfEntry("/books/book-${number.toString().padStart(5, '0')}.pdf", 100, 1_000, null)

    private fun titleOf(entry: ScannedPdfEntry) = entry.path.substringAfterLast('/').removeSuffix(".pdf")

    private fun rows(range: IntRange) = range.map { HomeItem.fromScan(entry(it)) }

    private fun index(entries: List<ScannedPdfEntry>, phase: ScanPhase, revision: Long) = LibraryIndex(
        entries = entries, loaded = true, phase = phase, scopeRoots = listOf("/books"), revision = revision,
    )

    private fun layout(view: RecyclerView) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(480, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 480, 640)
    }

    private class Gate : CoroutineDispatcher() {
        private val waiting = ArrayList<Runnable>()
        private var holding = false
        var held = CompletableDeferred<Unit>()
            private set

        fun hold() = synchronized(waiting) {
            holding = true
            held = CompletableDeferred()
        }

        fun release() {
            val blocks = synchronized(waiting) {
                holding = false
                waiting.toList().also { waiting.clear() }
            }
            blocks.forEach { Dispatchers.Default.dispatch(EmptyCoroutineContext, it) }
        }

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            val queued = synchronized(waiting) { if (holding) waiting.add(block) else false }
            if (queued) held.complete(Unit) else Dispatchers.Default.dispatch(context, block)
        }
    }

    private class Header : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val text = TextView(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 40)
            }
            return object : RecyclerView.ViewHolder(text) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
    }

    private companion object {
        const val ROWS = 1_400
        const val SCROLLED_MEANWHILE = 40
    }
}
