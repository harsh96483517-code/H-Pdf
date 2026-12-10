// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import com.gitlab.mudlej.MjPdfReader.data.AppDatabase_Impl
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.entity.NotesProbeEntry
import com.gitlab.mudlej.MjPdfReader.data.entity.ReadingStatus
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfEntry
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfMetadataFailure
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfMetadataState
import com.gitlab.mudlej.MjPdfReader.support.InMemorySharedPreferences
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.LibraryIndex
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.ScanPhase
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryFiltersTest {
    @get:Rule val files = TemporaryFolder()
    private val pref = Preferences(InMemorySharedPreferences())
    private val controller = HomeLibraryController(PdfRepository(AppDatabase_Impl()), pref, HistoryPolicy(pref))

    private fun scanned(name: String): ScannedPdfEntry {
        val file = files.newFile("$name.pdf").apply { writeBytes(ByteArray(10)) }
        return ScannedPdfEntry(file.path, file.length(), 1_000, "hash-$name", 3, ScannedPdfMetadataState.COMPLETE)
    }

    private fun opened(entry: ScannedPdfEntry, page: Int = 1) =
        homeRecordItem(java.io.File(entry.path)).copy(
            hash = entry.hash!!, pageNumber = page, lastOpened = LocalDateTime.of(2026, 1, 1, 0, 0),
        )

    private fun index(vararg entries: ScannedPdfEntry) =
        LibraryIndex(entries = entries.toList(), loaded = true, phase = ScanPhase.IDLE, scopeRoots = null)

    private fun presentation(finder: LibraryNotesFinder? = null) =
        LibraryPresentation(pref, controller, hasFullAccess = { true }, notesFinder = finder)

    private fun titles(plan: LibraryPresentation.Plan) = plan.items.map { it.title }.sorted()

    @Test fun aPlanKeepsTheInputsItWasGivenWhenPreferencesChangeMeanwhile() {
        val small = scanned("small")
        val big = scanned("big").copy(size = 900)
        val presentation = presentation()
        pref.setHomeSort(HomeSortOrder.SIZE)
        val inputs = presentation.inputs()

        pref.setHomeSort(HomeSortOrder.NAME)
        pref.setLibraryFilter(LibraryFilter.NOT_STARTED)
        val planned = presentation.plan(inputs, null, listOf(opened(small)), index(small, big), emptyList(), emptySet())

        assertEquals(LibraryFilter.NONE, planned.plan.libraryFilter)
        assertEquals(listOf("big", "small"), planned.plan.items.map { it.title })
        assertTrue(planned.changed)
        assertTrue(presentation.inputs() != inputs)
    }

    @Test fun aPlanReportsWhetherItChangedAndWhetherItKeepsThePresentedOrder() {
        val a = scanned("a")
        val b = scanned("b")
        val presentation = presentation()
        val inputs = presentation.inputs()
        val first = presentation.plan(inputs, null, emptyList(), index(a, b), emptyList(), emptySet(), withKeys = true)
        presentation.commit(first)

        val same = presentation.plan(inputs, presentation.committed(), emptyList(), index(a, b), first.plan.items, emptySet())
        val reversed = presentation.plan(
            inputs.copy(sort = HomeSort(HomeSortOrder.NAME, reversed = true)),
            presentation.committed(), emptyList(), index(a, b), first.plan.items, emptySet(),
        )

        assertEquals(first.plan.items.map { it.stableKey }, first.keys)
        assertTrue(first.changed)
        assertTrue(!same.changed && same.change.keepsOrder(first.plan.items) && same.keys == null)
        assertTrue(reversed.changed && !reversed.change.keepsOrder(first.plan.items))
    }

    @Test fun notStartedListsScannedFilesNeverOpened() {
        val read = scanned("read")
        val fresh = scanned("fresh")
        pref.setLibraryFilter(LibraryFilter.NOT_STARTED)

        val plan = presentation().plan(listOf(opened(read)), index(read, fresh), emptyList())

        assertEquals(listOf("fresh"), titles(plan))
    }

    @Test fun notStartedSkipsRecordsWithASavedPageButNoOpenDate() {
        val restored = scanned("restored")
        val record = homeRecordItem(java.io.File(restored.path)).copy(hash = restored.hash!!, pageNumber = 7)
        pref.setLibraryFilter(LibraryFilter.NOT_STARTED)

        val plan = presentation().plan(listOf(record), index(restored), emptyList())

        assertEquals(emptyList<String>(), titles(plan))
    }

    @Test fun aSortPickedDuringAScanReordersTheRowsAtOnce() {
        val small = scanned("a-small")
        val big = scanned("b-big").copy(size = 900)
        val scanning = index(small, big).copy(phase = ScanPhase.FINDING)
        val presentation = presentation()
        val first = presentation.planned(emptyList(), scanning, emptyList())
        presentation.commit(first)

        pref.setHomeSort(HomeSortOrder.SIZE)
        val resorted = presentation.planned(emptyList(), scanning, first.plan.items)
        presentation.commit(resorted)
        val appended = presentation.planned(emptyList(), scanning, resorted.plan.items)

        assertEquals(listOf("a-small", "b-big"), first.plan.items.map { it.title })
        assertEquals(listOf("b-big", "a-small"), resorted.plan.items.map { it.title })
        assertTrue(first.plan.order != resorted.plan.order)
        assertTrue(appended.change.keepsOrder(resorted.plan.items))
    }

    @Test fun aFilterOnAllFilesListsOnlyFilesAllFilesShows() {
        val inScan = scanned("in-scan")
        val plain = scanned("plain")
        val outside = homeRecordItem(files.newFile("outside.pdf")).copy(
            lastOpened = LocalDateTime.of(2026, 1, 1, 0, 0),
        )
        pref.setLibraryFilter(LibraryFilter.BOOKMARKED)

        val plan = presentation().plan(
            listOf(opened(inScan), outside), index(inScan, plain), emptyList(),
            bookmarked = setOf(inScan.hash!!, outside.hash),
        )

        assertEquals(listOf("in-scan"), titles(plan))
    }

    @Test fun theLibraryFilterNarrowsTheSelectedChip() {
        val readingMarked = scanned("reading-marked")
        val readingPlain = scanned("reading-plain")
        val doneMarked = scanned("done-marked")
        pref.setListFilter(ListFilter.READING)
        pref.setLibraryFilter(LibraryFilter.BOOKMARKED)
        val records = listOf(
            opened(readingMarked).copy(readingStatus = ReadingStatus.READING),
            opened(readingPlain).copy(readingStatus = ReadingStatus.READING),
            opened(doneMarked).copy(readingStatus = ReadingStatus.COMPLETED),
        )

        val plan = presentation().plan(
            records, index(readingMarked, readingPlain, doneMarked), emptyList(),
            bookmarked = setOf(readingMarked.hash!!, doneMarked.hash!!),
        )

        assertEquals(listOf("reading-marked"), titles(plan))
    }

    @Test fun hiddenRecordsStayOutOfTheNewFilters() {
        val hidden = scanned("hidden")
        pref.setLibraryFilter(LibraryFilter.BOOKMARKED)

        val plan = presentation().plan(
            listOf(opened(hidden).copy(hidden = true)), index(hidden), emptyList(), bookmarked = setOf(hidden.hash!!),
        )

        assertEquals(emptyList<String>(), titles(plan))
    }

}
