// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.performance

import android.os.SystemClock
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.AppDatabase
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfEntry
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfMetadataState
import com.gitlab.mudlej.MjPdfReader.core.debug.HomeDebugState
import com.gitlab.mudlej.MjPdfReader.core.debug.HomeTiming
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.Fixtures
import com.gitlab.mudlej.MjPdfReader.suite.home.BookSeed
import com.gitlab.mudlej.MjPdfReader.suite.home.HomeCleanupRule
import com.gitlab.mudlej.MjPdfReader.suite.home.HomeDialogs
import com.gitlab.mudlej.MjPdfReader.suite.home.HomeLibrary
import com.gitlab.mudlej.MjPdfReader.suite.home.SeededBook
import com.gitlab.mudlej.MjPdfReader.suite.home.daysAgo
import com.gitlab.mudlej.MjPdfReader.suite.home.openTestFolder
import com.gitlab.mudlej.MjPdfReader.suite.intake.IntakeFixtures
import com.gitlab.mudlej.MjPdfReader.suite.robot.HomePage
import com.gitlab.mudlej.MjPdfReader.suite.robot.HomeRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.RequiresDeviceProfile
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.home.HomeSort
import com.gitlab.mudlej.MjPdfReader.ui.home.HomeSortOrder
import com.gitlab.mudlej.MjPdfReader.ui.home.NameOrder
import com.gitlab.mudlej.MjPdfReader.ui.home.HomeTab
import com.gitlab.mudlej.MjPdfReader.ui.home.ScanMode
import com.gitlab.mudlej.MjPdfReader.ui.home.ScanProgress
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.ScanPhase
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.LONG)
@RequiresDeviceProfile("api36-1080x2400-440dpi-3button-en-US-swiftshader")
class SortFilterMeasurementTest {

    @get:Rule
    val rules = SuiteRules.standard()

    @get:Rule
    val homeCleanup = HomeCleanupRule()

    private val home = HomeRobot()

    private data class Part(val fixture: String, val copies: Int, val notes: Boolean, val pages: Int)

    @Test
    @TestId("PERF-51")
    fun smallMixedLibrary() = measure(
        "PERF-51",
        listOf(
            Part("alpha.pdf", 4, false, 1), Part("beta.pdf", 4, false, 1), Part("gamma.pdf", 4, false, 1),
            Part("highlights-plain.pdf", 4, false, 3), Part("highlights-none.pdf", 4, false, 3),
            Part("highlights.pdf", 1, true, 6), Part("highlights_mj_authored.pdf", 1, true, 3),
            Part("highlights-scanned.pdf", 1, true, 1),
            Part("perf-500p.pdf", 1, false, 500), Part("TLCL-25.12A.pdf", 1, false, 597),
        ),
    )

    @Test
    @TestId("PERF-52")
    fun twoThousandSmallFiles() = measure(
        "PERF-52",
        listOf(
            Part("alpha.pdf", 400, false, 1), Part("beta.pdf", 400, false, 1), Part("gamma.pdf", 400, false, 1),
            Part("highlights-plain.pdf", 380, false, 3), Part("highlights-none.pdf", 380, false, 3),
            Part("highlights.pdf", 20, true, 6), Part("highlights_mj_authored.pdf", 20, true, 3),
        ),
    )

    @Test
    @TestId("PERF-53")
    fun fortyLargeBooks() = measure(
        "PERF-53",
        listOf(
            Part("perf-500p.pdf", 20, false, 500), Part("TLCL-25.12A.pdf", 20, false, 597),
            Part("highlights.pdf", 1, true, 6), Part("many-highlights.pdf", 1, true, 200),
        ),
    )

    @Test
    @TestId("PERF-54")
    fun fiftyThousandFiles() = measure(
        "PERF-54",
        listOf(
            Part("alpha.pdf", 16_164, false, 1), Part("beta.pdf", 16_163, false, 1), Part("gamma.pdf", 16_163, false, 1),
            Part("highlights-none.pdf", 1_000, false, 3),
            Part("highlights-scanned.pdf", 250, true, 1), Part("highlights_mj_authored.pdf", 250, true, 3),
            Part("perf-500p.pdf", 5, false, 500), Part("TLCL-25.12A.pdf", 5, false, 597),
        ),
        sortCompute = true,
    )

    private fun measure(id: String, parts: List<Part>, sortCompute: Boolean = false) {
        val directory = rules.testDirectory.directory()
        val books = seed(id, directory, parts)
        val total = books.size
        val withNotes = parts.filter { it.notes }.sumOf { it.copies }
        val notStarted = books.count { !it.seed.record }
        val bookmarked = books.count { it.seed.bookmarks.isNotEmpty() }
        PerfReport.record(id, "library files", total, RECORD_ONLY)
        PerfReport.record(id, "library pages", parts.sumOf { it.pages * it.copies }, RECORD_ONLY)

        val grid = home.library()
        timed(id, "launch to full library") {
            home.launchFromLauncher(LONG_WAIT_MS)
            grid.awaitItemCount(total, LONG_WAIT_MS)
        }
        timed(id, "scan settled") {
            home.awaitState("the scan is idle", LONG_WAIT_MS) {
                it.scanPhase == ScanPhase.IDLE.name && it.scanning == false && it.showProgress == false
            }
        }

        measureEverydayActions(id, grid, parts, total)
        if (sortCompute) measureSortCompute(id, grid)

        home.openOverflowMenu()
        for (order in SORT_ORDERS) {
            timed(id, "sort ${order.name}") {
                val shown = presentations()
                home.pickMenuOption(R.id.sortDropdown, order.labelRes)
                awaitSorted(grid, HomeSort(order, reversed = false), shown)
            }
            assertSorted(grid, HomeSort(order, reversed = false))
            timed(id, "sort ${order.name} reversed") {
                val shown = presentations()
                home.tapMenuRow(R.id.sortDirectionButton)
                awaitSorted(grid, HomeSort(order, reversed = true), shown)
            }
            assertSorted(grid, HomeSort(order, reversed = true))
        }
        val shown = presentations()
        home.tapMenuRow(R.id.sortDirectionButton)
        home.dismissOverflowMenu()
        awaitSorted(grid, HomeSort(HomeSortOrder.NAME), shown)
        assertSorted(grid, HomeSort(HomeSortOrder.NAME))

        timed(id, "filter NOT_STARTED") {
            pickFilter(R.string.home_filter_not_started)
            grid.awaitItemCount(notStarted, LONG_WAIT_MS)
        }
        timed(id, "filter BOOKMARKED") {
            pickFilter(R.string.home_filter_bookmarked)
            grid.awaitItemCount(bookmarked, LONG_WAIT_MS)
        }
        timed(id, "filter HAS_NOTES cold") {
            pickFilter(R.string.home_filter_has_notes)
            awaitNotesDone(grid, withNotes)
        }
        timed(id, "filter ALL after notes") {
            pickFilter(R.string.home_filter_none)
            grid.awaitItemCount(total, LONG_WAIT_MS)
        }
        timed(id, "filter HAS_NOTES warm") {
            pickFilter(R.string.home_filter_has_notes)
            awaitNotesDone(grid, withNotes)
        }
        val relaunched = SystemClock.elapsedRealtime()
        timed(id, "launch with HAS_NOTES stored") {
            Screens.finishAppTask()
            home.launchFromLauncher(LONG_WAIT_MS)
            awaitNotesDone(grid, withNotes)
        }
        timed(id, "stored answers checked against the files") {
            Await.until("the notes finder has checked every stored answer", LONG_WAIT_MS) {
                HomeDebugState.timedSince(relaunched, HomeTiming.NOTES_CHECKED).isNotEmpty()
            }
        }
        notesTimings(relaunched)
            .forEach { PerfReport.record(id, "launch with HAS_NOTES stored, whole launch notes finder", it, RECORD_ONLY) }
        pickFilter(R.string.home_filter_none)
        grid.awaitItemCount(total, LONG_WAIT_MS)
    }

    private fun pickFilter(optionRes: Int) {
        home.openOverflowMenu()
        home.pickMenuOption(R.id.libraryFilterDropdown, optionRes)
        home.dismissOverflowMenu()
    }

    private fun measureSortCompute(id: String, grid: HomePage) {
        val items = grid.items()
        val unkeyed = items.map { it.copy() }
        val first = SystemClock.elapsedRealtime()
        NameOrder().sort(unkeyed, HomeSort(HomeSortOrder.NAME), remember = true)
        PerfReport.record(id, "compute first name order ms", SystemClock.elapsedRealtime() - first, RECORD_ONLY)
        val names = NameOrder()
        names.sort(items, HomeSort(HomeSortOrder.NAME), remember = true)
        for (order in HomeSortOrder.entries) {
            for (reversed in listOf(false, true)) {
                val sort = HomeSort(order, reversed)
                val start = SystemClock.elapsedRealtime()
                names.sort(items, sort, remember = true)
                PerfReport.record(id, "compute sort ${order.name}${if (reversed) " reversed" else ""} ms", SystemClock.elapsedRealtime() - start, RECORD_ONLY)
            }
        }
        val start = SystemClock.elapsedRealtime()
        val notStarted = items.count { !it.hasBeenOpened && it.pageNumber == 0 }
        PerfReport.record(id, "compute NOT_STARTED ms", SystemClock.elapsedRealtime() - start, RECORD_ONLY)
        PerfReport.record(id, "NOT_STARTED count", notStarted, RECORD_ONLY)
    }

    private fun measureEverydayActions(id: String, grid: HomePage, parts: List<Part>, total: Int) {
        timed(id, "idle") { SystemClock.sleep(IDLE_WATCH_MS) }
        timed(id, "jump scroll") {
            for (divisor in listOf(4, 2, 1)) {
                grid.scrollToIndex((total - 1) / divisor)
                TestEnvironment.waitForIdleSync()
                SystemClock.sleep(SCROLL_SETTLE_MS)
            }
            grid.scrollToIndex(0)
            TestEnvironment.waitForIdleSync()
        }
        timed(id, "stats dialog") {
            home.openOverflowMenu()
            home.tapMenuRow(R.id.statsRow)
            HomeDialogs.awaitStatsDialog()
        }
        Espresso.pressBack()
        if (home.isVisible(R.id.homeMenuScroll)) home.dismissOverflowMenu()

        val query = parts.first().fixture.removeSuffix(BookSeed.PDF_SUFFIX) + "-1"
        timed(id, "search typing") {
            home.openSearch()
            for (length in listOf(1, 2, 3, query.length)) home.typeSearchQuery(query.take(length))
            Await.untilValue<List<String>>("the search lists only titles with $query", LONG_WAIT_MS, read = { home.searchTitles() }) {
                it.isNotEmpty() && it.all { title -> query in title }
            }
        }
        home.closeSearch()

        lateinit var folders: HomePage
        timed(id, "open Folders tab") {
            folders = home.selectTab(HomeTab.FOLDERS)
            Await.until("the Folders tab lists a folder", LONG_WAIT_MS) { folders.folders().isNotEmpty() }
        }
        timed(id, "open the library folder") {
            folders.openTestFolder(rules.testDirectory)
            folders.awaitItemCount(total, LONG_WAIT_MS)
        }
        home.selectTab(HomeTab.LIBRARY)
        grid.awaitItemCount(total, LONG_WAIT_MS)
    }

    private fun seed(id: String, directory: File, parts: List<Part>): List<SeededBook> {
        val seedingStarted = SystemClock.elapsedRealtime()
        Fixtures.ensureAllFilesAccess()
        val books = mutableListOf<SeededBook>()
        var index = 0
        for (part in parts) {
            val source = IntakeFixtures.seeded(part.fixture).readBytes()
            repeat(part.copies) { copy ->
                val stem = part.fixture.removeSuffix(BookSeed.PDF_SUFFIX)
                val file = File(directory, "$stem-${copy + 1}.pdf")
                file.outputStream().use {
                    it.write(source)
                    it.write("\n%unique ${index}\n".toByteArray())
                }
                val opened = index % 3 == 0
                val seed = BookSeed(
                    fixture = part.fixture,
                    name = file.name,
                    record = opened,
                    pages = part.pages,
                    lastOpened = if (opened) daysAgo((index % 90).toLong() + 1) else BookSeed(part.fixture).lastOpened,
                    pageNumber = if (opened && part.pages > 1) index % part.pages else 0,
                    bookmarks = if (opened && index % 20 == 0) listOf(0) else emptyList(),
                )
                books += SeededBook(seed, file, HomeLibrary.identityOf(file))
                index++
            }
        }
        val database = AppDatabase.getInstance(TestEnvironment.targetContext)
        database.runInTransaction {
            books.filter { it.seed.record }.forEach { HomeLibrary.insertRecord(it) }
            books.forEach { book -> book.seed.bookmarks.forEach { HomeLibrary.insertBookmark(book.hash, it) } }
        }
        database.scannedPdfEntryDao().upsertAll(
            books.map {
                ScannedPdfEntry(
                    path = it.path,
                    size = it.file.length(),
                    lastModified = it.file.lastModified() / 1_000L * 1_000L,
                    hash = it.hash,
                    pageCount = it.seed.pages,
                    metadataState = ScannedPdfMetadataState.COMPLETE,
                )
            }
        )
        PerfReport.record(id, "seeding ms", SystemClock.elapsedRealtime() - seedingStarted, RECORD_ONLY)
        SettingsSeeder.seedAll(
            mapOf(
                Preferences.scanModeKey to ScanMode.SELECTED_LOCATIONS.name,
                Preferences.scanLocationsKey to setOf(directory.absolutePath),
            )
        )
        return books
    }

    private fun presentations(): Long = home.readStateOrNull()?.uiRevision ?: 0L

    private fun awaitSorted(grid: HomePage, sort: HomeSort, shown: Long) {
        home.awaitState("the library shows a new presentation", LONG_WAIT_MS) { (it.uiRevision ?: 0L) > shown }
        val comparator = sort.comparator
        Await.untilValue("the library is sorted by $sort", LONG_WAIT_MS, read = { grid.items() }) { items ->
            val checked = if (items.size > SORTED_SAMPLE * 2) {
                items.take(SORTED_SAMPLE) + items.takeLast(SORTED_SAMPLE)
            } else items
            items.isNotEmpty() && checked.zipWithNext().all { (a, b) -> comparator.compare(a, b) <= 0 }
        }
    }

    private fun assertSorted(grid: HomePage, sort: HomeSort) {
        val comparator = sort.comparator
        val items = grid.items()
        assertTrue("The library is not sorted by $sort", items.zipWithNext().all { (a, b) -> comparator.compare(a, b) <= 0 })
    }

    private fun awaitNotesDone(grid: HomePage, expected: Int) {
        Await.untilValue("the notes search finds $expected PDFs", NOTES_WAIT_MS, read = {
            grid.items().size to (grid.scanProgress()?.progress is ScanProgress.FindingNotes)
        }) { (count, searching) -> !searching && count == expected }
    }

    private fun timed(id: String, metric: String, block: () -> Unit) {
        val start = SystemClock.elapsedRealtime()
        val (_, stalls) = MainThreadStalls.during(block)
        PerfReport.record(id, "$metric ms", SystemClock.elapsedRealtime() - start, RECORD_ONLY)
        PerfReport.record(id, "$metric main longest stall ms", stalls.longestMs, RECORD_ONLY)
        PerfReport.record(id, "$metric main stalled ms", stalls.stalledMs, RECORD_ONLY)
        PerfReport.record(id, "$metric main stalls", stalls.stalls, RECORD_ONLY)
        stalls.messages.take(SLOW_LINES).forEach {
            PerfReport.record(
                id, "$metric main slow message",
                "${it.name} count ${it.count} total ${it.totalMs} longest ${it.longestMs}", RECORD_ONLY,
            )
        }
        stalls.samples.take(SLOW_LINES).forEach { (frames, count) ->
            PerfReport.record(id, "$metric main stall sample", "$frames samples $count", RECORD_ONLY)
        }
        val plans = HomeDebugState.timedSince(start, HomeTiming.LIBRARY_PLAN).map { it.ms }
        if (plans.isNotEmpty()) {
            PerfReport.record(id, "$metric plan max ms", plans.max(), RECORD_ONLY)
            PerfReport.record(id, "$metric plans", plans.size, RECORD_ONLY)
        }
        notesTimings(start).forEach { PerfReport.record(id, "$metric notes finder", it, RECORD_ONLY) }
    }

    private fun notesTimings(since: Long): List<String> =
        (HomeDebugState.timedSince(since, HomeTiming.NOTES_RESTORED) +
            HomeDebugState.timedSince(since, HomeTiming.NOTES_CHECKED))
            .sortedBy { it.at }
            .map { "${it.detail} ms=${it.ms}" }

    private companion object {
        const val RECORD_ONLY = "record only"
        const val LONG_WAIT_MS = 900_000L
        const val NOTES_WAIT_MS = 1_800_000L
        const val IDLE_WATCH_MS = 3_000L
        const val SCROLL_SETTLE_MS = 500L
        const val SORTED_SAMPLE = 2_500
        const val SLOW_LINES = 12
        val SORT_ORDERS = listOf(
            HomeSortOrder.LAST_OPENED, HomeSortOrder.DATE_MODIFIED, HomeSortOrder.SIZE,
            HomeSortOrder.PAGE_COUNT, HomeSortOrder.PROGRESS, HomeSortOrder.NAME,
        )
    }
}
