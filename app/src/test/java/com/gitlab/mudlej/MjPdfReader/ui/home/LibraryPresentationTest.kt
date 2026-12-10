// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.AppDatabase_Impl
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.support.InMemorySharedPreferences
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.LibraryIndex
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.ScanPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPresentationTest {
    @Test fun storedRecentAndFavoriteFiltersBecomeAllWhileOtherFiltersPassThrough() {
        for (filter in ListFilter.entries) {
            val preferences = Preferences(InMemorySharedPreferences(mapOf(Preferences.listFilterKey to filter.name)))
            val expected = when (filter) {
                ListFilter.RECENT, ListFilter.FAVORITE -> ListFilter.ALL
                else -> filter
            }

            assertEquals(filter.name, expected, presentation(preferences).currentFilter())
        }
    }

    @Test fun endingViewportInteractionReleasesTheBlockedRender() {
        val presentation = presentation()

        assertFalse(presentation.onViewportInteractionChanged(true))
        assertTrue(presentation.onViewportInteractionChanged(false))
        assertFalse(presentation.onViewportInteractionChanged(false))
    }

    @Test fun selectionKeepsRenderingBlockedUntilTheLastBlockerClears() {
        val presentation = presentation()

        assertFalse(presentation.onSelectionChanged(true))
        assertFalse(presentation.onViewportInteractionChanged(true))
        assertFalse(presentation.onViewportInteractionChanged(false))
        assertTrue(presentation.onSelectionChanged(false))
        assertFalse(presentation.onSelectionChanged(false))
    }

    @Test fun clearingInactiveBlockersDoesNotReleaseARender() {
        val presentation = presentation()

        assertFalse(presentation.onViewportInteractionChanged(false))
        assertFalse(presentation.onSelectionChanged(false))
    }

    @Test fun commitReportsOnlyChangesFromTheLastCommittedPlan() {
        val presentation = presentation()
        fun commit(revision: Long): Boolean {
            val index = LibraryIndex(loaded = true, phase = ScanPhase.IDLE, generation = 3L, revision = revision)
            return presentation.commit(presentation.planned(emptyList(), index, emptyList()))
        }

        assertTrue(commit(5L))
        assertFalse(commit(5L))
        assertTrue(commit(6L))
        assertFalse(commit(6L))
        assertTrue(commit(5L))
    }

    private fun presentation(preferences: Preferences = Preferences(InMemorySharedPreferences())) = LibraryPresentation(
        preferences,
        HomeLibraryController(PdfRepository(AppDatabase_Impl()), preferences, HistoryPolicy(preferences)),
        hasFullAccess = { true },
    )

    private val emptyAll = HomeSection.EmptyState(
        R.string.home_empty_all_title, R.string.home_empty_all_message,
    )
    private val emptyStatus = HomeSection.EmptyState(
        R.string.home_empty_status_title, R.string.home_empty_status_message,
    )

    @Test fun progressPreservesCountsAndPhaseMapping() {
        val expected = mapOf(
            ScanPhase.IDLE to null,
            ScanPhase.FINDING to ScanProgress.Finding(17),
            ScanPhase.READING_DETAILS to ScanProgress.ReadingDetails(23, 19),
            ScanPhase.PAUSED to null,
            ScanPhase.INCOMPLETE to ScanProgress.Incomplete(17),
        )

        assertEquals(ScanPhase.entries.toSet(), expected.keys)
        expected.forEach { (phase, progress) ->
            assertEquals(progress, LibraryPresentation.progressFor(phase, found = 17, completed = 23, total = 19))
        }
    }

    @Test fun indexVisibilityHidesAllRoutineProgress() {
        for (phase in ScanPhase.entries) {
            val index = LibraryIndex(
                phase = phase, foundCount = 17, detailsCompleted = 23, detailsTotal = 19,
            )
            assertEquals(null, LibraryPresentation.progressFor(index))
            assertEquals(
                LibraryPresentation.progressFor(phase, 17, 23, 19),
                LibraryPresentation.progressFor(index.copy(showProgress = true)),
            )
        }
    }

    @Test fun onlyAllFilesShowsProgressAndSuppressesTheEmptyState() {
        val progressStates = listOf(
            null,
            ScanProgress.Finding(0),
            ScanProgress.ReadingDetails(3, 7),
            ScanProgress.Incomplete(0),
        )
        for (filter in ListFilter.entries) {
            for (progress in progressStates) {
                val sections = LibraryPresentation.buildSections(
                    filter, progress, itemsEmpty = true,
                    hasFullAccess = { true },
                )
                val expected = when {
                    filter != ListFilter.ALL -> listOf(emptyStatus)
                    progress != null -> listOf(HomeSection.ScanProgressRow(progress))
                    else -> listOf(emptyAll)
                }
                assertEquals("filter=$filter progress=$progress", expected, sections)
            }
        }
    }

    @Test fun notesProgressReplacesTheEmptyStateUnderHasNotes() {
        val progress = ScanProgress.FindingNotes(4, 9)
        for (filter in listOf(ListFilter.ALL, ListFilter.READING)) {
            val sections = LibraryPresentation.buildSections(
                filter, progress, itemsEmpty = true,
                hasFullAccess = { true }, libraryFilter = LibraryFilter.HAS_NOTES,
            )

            assertEquals(
                listOf(
                    HomeSection.ActiveFilter(LibraryFilter.HAS_NOTES),
                    HomeSection.ScanProgressRow(progress),
                ),
                sections,
            )
        }
    }

    @Test fun anEmptyLibraryFilterShowsItsOwnEmptyStateUnderEveryChip() {
        for (filter in listOf(ListFilter.ALL, ListFilter.READING)) {
            for (libraryFilter in LibraryFilter.entries.filter { it != LibraryFilter.NONE }) {
                val sections = LibraryPresentation.buildSections(
                    filter, progress = null, itemsEmpty = true,
                    hasFullAccess = { true }, libraryFilter = libraryFilter,
                )

                assertEquals(
                    "$filter $libraryFilter",
                    listOf(HomeSection.ActiveFilter(libraryFilter), emptyFor(libraryFilter)),
                    sections,
                )
            }
        }
    }

    private fun emptyFor(filter: LibraryFilter): HomeSection.EmptyState = when (filter) {
        LibraryFilter.NOT_STARTED -> HomeSection.EmptyState(
            R.string.home_empty_status_title, R.string.home_empty_not_started_message,
        )
        LibraryFilter.BOOKMARKED -> HomeSection.EmptyState(
            R.string.home_empty_status_title, R.string.home_empty_bookmarked_message,
        )
        LibraryFilter.HAS_NOTES -> HomeSection.EmptyState(
            R.string.home_empty_status_title, R.string.home_empty_notes_message,
        )
        LibraryFilter.NONE -> emptyStatus
    }

    @Test fun permissionCardPrecedesProgress() {
        val progress = ScanProgress.Finding(5)
        for (fullAccess in listOf(false, true)) {
            val reads = mutableListOf<String>()
            val sections = LibraryPresentation.buildSections(
                ListFilter.ALL, progress, itemsEmpty = true,
                hasFullAccess = { reads += "access"; fullAccess },
            )

            assertEquals(
                if (fullAccess) listOf(HomeSection.ScanProgressRow(progress))
                else listOf(HomeSection.PermissionCard(), HomeSection.ScanProgressRow(progress)),
                sections,
            )
            assertEquals(listOf("access"), reads)
        }
    }

    @Test fun anEmptyLibraryWithAccessAndNoProgressShowsTheEmptyState() {
        val sections = LibraryPresentation.buildSections(
            ListFilter.ALL, progress = null, itemsEmpty = true,
            hasFullAccess = { true },
        )

        assertEquals(listOf(emptyAll), sections)
    }

    @Test fun permissionDoesNotPreventTheEmptyState() {
        val reads = mutableListOf<String>()
        val sections = LibraryPresentation.buildSections(
            ListFilter.READING, ScanProgress.ReadingDetails(1, 2), itemsEmpty = true,
            hasFullAccess = { reads += "access"; false },
        )

        assertEquals(listOf(HomeSection.PermissionCard()) + emptyStatus, sections)
        assertEquals(listOf("access"), reads)
    }

    @Test fun nonemptyRowsShowOnlyThePermissionCardWhenAccessIsMissing() {
        for (fullAccess in listOf(false, true)) {
            for (filter in listOf(ListFilter.ALL, ListFilter.READING)) {
                val sections = LibraryPresentation.buildSections(
                    filter, progress = null, itemsEmpty = false,
                    hasFullAccess = { fullAccess },
                )

                assertEquals(
                    if (fullAccess) emptyList<HomeSection>()
                    else listOf(HomeSection.PermissionCard()),
                    sections,
                )
            }
        }
    }
}
