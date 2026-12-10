// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.home

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.entity.ReadingStatus
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.robot.HomeRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.ui.home.HomeSortOrder
import com.gitlab.mudlej.MjPdfReader.ui.home.HomeTab
import com.gitlab.mudlej.MjPdfReader.ui.home.LibraryFilter
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class SortAndFilterChoicesTest {

    @get:Rule
    val rules = SuiteRules.standard()

    @get:Rule
    val homeCleanup = HomeCleanupRule()

    private val home = HomeRobot()

    @Test
    @TestId("HOME-88")
    fun hasNotesListsOnlyPdfsCarryingNotes() {
        HomeBaselines.scopedLibrary(
            rules.testDirectory.directory(),
            BookSeed(WITH_NOTES, pages = 6),
            BookSeed(WITHOUT_NOTES, pages = 3),
            BookSeed(HomeFixtures.ALPHA, record = false),
        )

        home.launchFromLauncher()
        val grid = home.library()
        grid.awaitTitles(listOf("alpha", "highlights", "highlights-plain"))

        pickFilter(R.string.home_filter_has_notes)

        Await.until("the notes search is done and has left no progress row") { grid.scanProgress() == null }
        grid.awaitTitles(listOf("highlights"))
        HomePrefs.awaitString(Preferences.libraryFilterKey, "HAS_NOTES")
    }

    @Test
    @TestId("HOME-89")
    fun bookmarkedListsOnlyBooksWithABookmark() {
        HomeBaselines.scopedLibrary(
            rules.testDirectory.directory(),
            BookSeed(HomeFixtures.ALPHA, pages = 1, lastOpened = daysAgo(2), bookmarks = listOf(0)),
            BookSeed(HomeFixtures.BETA, pages = 1, lastOpened = daysAgo(1)),
            BookSeed(HomeFixtures.GAMMA, record = false),
        )

        home.launchFromLauncher()
        val grid = home.library()
        grid.awaitTitles(listOf("alpha", "beta", "gamma"))

        pickFilter(R.string.home_filter_bookmarked)

        grid.awaitTitles(listOf("alpha"))
        HomePrefs.awaitString(Preferences.libraryFilterKey, "BOOKMARKED")
    }

    @Test
    @TestId("HOME-90")
    fun notStartedListsOnlyPdfsNeverOpened() {
        HomeBaselines.scopedLibrary(
            rules.testDirectory.directory(),
            BookSeed(HomeFixtures.ALPHA, pages = 1, lastOpened = daysAgo(2)),
            BookSeed(HomeFixtures.BETA, pages = 1),
            BookSeed(HomeFixtures.GAMMA, record = false),
        )

        home.launchFromLauncher()
        val grid = home.library()
        grid.awaitTitles(listOf("alpha", "beta", "gamma"))

        pickFilter(R.string.home_filter_not_started)

        grid.awaitTitles(listOf("beta", "gamma"))
        HomePrefs.awaitString(Preferences.libraryFilterKey, "NOT_STARTED")
    }

    @Test
    @TestId("HOME-91")
    fun sizeSortPutsTheLargestFirstAndReverses() {
        HomeBaselines.scopedLibrary(
            rules.testDirectory.directory(),
            BookSeed(SMALL, record = false),
            BookSeed(LARGE, record = false),
            BookSeed(MEDIUM, record = false),
        )

        home.launchFromLauncher()
        val grid = home.library()
        grid.awaitTitles(listOf("alpha", "highlights", "highlights-huge"))

        home.openOverflowMenu()
        home.pickMenuOption(R.id.sortDropdown, R.string.home_sort_size)
        HomePrefs.awaitString(Preferences.homeSortKey, HomeSortOrder.SIZE.name)
        grid.awaitTitles(listOf("highlights-huge", "highlights", "alpha"))

        home.tapMenuRow(R.id.sortDirectionButton)
        home.dismissOverflowMenu()

        HomePrefs.awaitBoolean(Preferences.homeSortReversedKey, true)
        grid.awaitTitles(listOf("alpha", "highlights", "highlights-huge"))
    }

    @Test
    @TestId("HOME-92")
    fun foldersKeepTheirOwnSort() {
        val directory = rules.testDirectory.directory()
        HomeBaselines.scopedLibrary(
            directory,
            BookSeed(HomeFixtures.APPLE, record = false),
            BookSeed(HomeFixtures.BANANA, record = false),
            BookSeed(HomeFixtures.CHERRY, record = false),
        )
        SettingsSeeder.seed(Preferences.homeFolderFlatKey, true)

        home.launchFromLauncher()
        home.library().awaitTitles(listOf("Apple", "banana", "Cherry"))
        val folders = home.selectTab(HomeTab.FOLDERS)
        folders.tapFolder(directory.name)
        folders.awaitTitles(listOf("Apple", "banana", "Cherry"))

        home.openOverflowMenu()
        home.tapMenuRow(R.id.sortDirectionButton)
        home.dismissOverflowMenu()

        HomePrefs.awaitBoolean(Preferences.homeFolderSortReversedKey, true)
        home.openOverflowMenu()
        assertFalse("the Folders menu has no filter", home.isMenuRowDisplayed(R.id.libraryFilterDropdown))
        home.dismissOverflowMenu()
        folders.awaitTitles(listOf("Cherry", "banana", "Apple"))
        assertFalse("the library sort is left alone", SettingsSeeder.preferences.getBoolean(Preferences.homeSortReversedKey, false))
        home.selectTab(HomeTab.LIBRARY).awaitTitles(listOf("Apple", "banana", "Cherry"))
    }

    @Test
    @TestId("HOME-93")
    fun nameSortReadsNumbersByValue() {
        HomeBaselines.scopedLibrary(
            rules.testDirectory.directory(),
            BookSeed(HomeFixtures.ALPHA, name = "Volume 10.pdf", record = false),
            BookSeed(HomeFixtures.BETA, name = "Volume 2.pdf", record = false),
            BookSeed(HomeFixtures.GAMMA, name = "Volume 1.pdf", record = false),
        )

        home.launchFromLauncher()

        home.library().awaitTitles(listOf("Volume 1", "Volume 2", "Volume 10"))
    }

    @Test
    @TestId("HOME-94")
    fun theRecentTabMenuHasNoSort() {
        HomeBaselines.scopedLibrary(
            rules.testDirectory.directory(),
            BookSeed(HomeFixtures.ALPHA, pages = 1, lastOpened = daysAgo(1)),
        )

        home.launchFromLauncher()
        home.selectTab(HomeTab.RECENT)
        home.openOverflowMenu()

        assertFalse("Recent shows no sort choices", home.isMenuRowDisplayed(R.id.sortDropdown))
        assertFalse("Recent shows no filter", home.isMenuRowDisplayed(R.id.libraryFilterDropdown))
        assertTrue("the menu itself is open", home.isMenuRowDisplayed(R.id.settingsRow))
        home.dismissOverflowMenu()
    }

    @Test
    @TestId("HOME-95")
    fun changingTheSortReturnsToTheTopOfTheLibrary() {
        val seeds = (1..40).map { BookSeed(HomeFixtures.ALPHA, name = "Book $it.pdf", record = false) } +
            BookSeed(LARGE, record = false)
        HomeBaselines.scopedLibrary(rules.testDirectory.directory(), *seeds.toTypedArray())

        home.launchFromLauncher()
        val grid = home.library()
        grid.awaitItemCount(seeds.size)
        assertEquals("Book 1", grid.titles().first())
        val top = grid.items().first().stableKey
        grid.scrollToStableKey(grid.item("Book 15").stableKey)
        Await.until("the grid is scrolled away from its first book") {
            grid.firstVisibleAnchor()?.stableKey.let { it != null && it != top }
        }

        home.openOverflowMenu()
        home.pickMenuOption(R.id.sortDropdown, R.string.home_sort_size)
        home.dismissOverflowMenu()
        Await.until("the largest file leads the grid") { grid.titles().firstOrNull() == "highlights-huge" }

        assertTrue("the chip row is still on screen", home.isMenuRowDisplayed(R.id.chipAllFiles))
        assertEquals(grid.items().first().stableKey, grid.firstVisibleAnchor()?.stableKey)
    }

    @Test
    @TestId("HOME-104")
    fun changingTheSortReturnsToTheTopOfAFolder() {
        val directory = rules.testDirectory.directory()
        val seeds = (1..40).map { BookSeed(HomeFixtures.ALPHA, name = "Book $it.pdf", record = false) } +
            BookSeed(LARGE, record = false)
        HomeBaselines.scopedLibrary(directory, *seeds.toTypedArray())
        SettingsSeeder.seed(Preferences.homeFolderFlatKey, true)

        home.launchFromLauncher()
        home.library().awaitItemCount(seeds.size)
        val folders = home.selectTab(HomeTab.FOLDERS)
        folders.tapFolder(directory.name)
        folders.awaitItemCount(seeds.size)
        assertEquals("Book 1", folders.titles().first())
        val top = folders.items().first().stableKey
        folders.scrollToStableKey(folders.item("Book 15").stableKey)
        Await.until("the folder is scrolled away from its first book") {
            folders.firstVisibleAnchor()?.stableKey.let { it != null && it != top }
        }

        home.openOverflowMenu()
        home.pickMenuOption(R.id.sortDropdown, R.string.home_sort_size)
        home.dismissOverflowMenu()
        Await.until("the largest file leads the folder") { folders.titles().firstOrNull() == "highlights-huge" }

        Await.until("the folder shows its first book again") {
            folders.firstVisibleAnchor()?.stableKey == folders.items().first().stableKey
        }
    }

    @Test
    @TestId("HOME-96")
    fun theFilterNarrowsTheSelectedChip() {
        HomeBaselines.scopedLibrary(
            rules.testDirectory.directory(),
            BookSeed(HomeFixtures.ALPHA, pages = 1, lastOpened = daysAgo(3), reading = ReadingStatus.READING, bookmarks = listOf(0)),
            BookSeed(HomeFixtures.BETA, pages = 1, lastOpened = daysAgo(2), reading = ReadingStatus.READING),
            BookSeed(HomeFixtures.GAMMA, pages = 1, lastOpened = daysAgo(1), reading = ReadingStatus.COMPLETED, bookmarks = listOf(0)),
        )

        home.launchFromLauncher()
        val grid = home.library()
        grid.awaitTitles(listOf("alpha", "beta", "gamma"))
        home.tapChip(R.id.chipReading)
        grid.awaitTitles(listOf("alpha", "beta"))

        pickFilter(R.string.home_filter_bookmarked)

        grid.awaitTitles(listOf("alpha"))
        HomePrefs.awaitString(Preferences.listFilterKey, "READING")

        home.tapChip(R.id.chipAllFiles)
        grid.awaitTitles(listOf("alpha", "gamma"))

        pickFilter(R.string.home_filter_none)
        grid.awaitTitles(listOf("alpha", "beta", "gamma"))
    }

    @Test
    @TestId("HOME-97")
    fun theActiveFilterBarNamesTheFilterAndClearsIt() {
        HomeBaselines.scopedLibrary(
            rules.testDirectory.directory(),
            BookSeed(HomeFixtures.ALPHA, pages = 1, lastOpened = daysAgo(2), bookmarks = listOf(0)),
            BookSeed(HomeFixtures.BETA, pages = 1, lastOpened = daysAgo(1)),
        )

        home.launchFromLauncher()
        val grid = home.library()
        grid.awaitTitles(listOf("alpha", "beta"))
        assertEquals("no bar without a filter", null, grid.activeFilter())

        pickFilter(R.string.home_filter_bookmarked)
        grid.awaitTitles(listOf("alpha"))
        assertEquals(LibraryFilter.BOOKMARKED, grid.activeFilter())
        val expected = TestEnvironment.appString(
            R.string.home_filter_active, TestEnvironment.appString(R.string.home_filter_bookmarked),
        )
        Await.until("the bar reads $expected") { grid.activeFilterLabel() == expected }

        home.tapVisible(R.id.activeFilterRow)
        assertTrue("tapping the bar opens the menu", home.isMenuRowDisplayed(R.id.libraryFilterDropdown))
        home.dismissOverflowMenu()

        home.tapVisible(R.id.activeFilterClear)
        grid.awaitTitles(listOf("alpha", "beta"))
        HomePrefs.awaitString(Preferences.libraryFilterKey, LibraryFilter.NONE.name)
        Await.until("the bar is gone") { grid.activeFilter() == null }
    }

    @Test
    @TestId("HOME-98")
    fun hasNotesKeepsItsResultsForTheNextSearch() {
        val library = HomeBaselines.scopedLibrary(
            rules.testDirectory.directory(),
            BookSeed(WITH_NOTES, record = false, pages = 6),
            BookSeed(WITHOUT_NOTES, record = false, pages = 3),
            BookSeed(HomeFixtures.ALPHA, record = false),
        )

        home.launchFromLauncher()
        val grid = home.library()
        grid.awaitTitles(listOf("alpha", "highlights", "highlights-plain"))
        pickFilter(R.string.home_filter_has_notes)
        grid.awaitTitles(listOf("highlights"))

        val expected = setOf(
            HomeLibrary.notesResultFor(library[WITH_NOTES], hasNotes = true),
            HomeLibrary.notesResultFor(library[WITHOUT_NOTES], hasNotes = false),
            HomeLibrary.notesResultFor(library[HomeFixtures.ALPHA], hasNotes = false),
        )
        Await.until("the notes results are stored for all three files") {
            HomeLibrary.notesResults().toSet() == expected
        }
    }

    @Test
    @TestId("HOME-99")
    fun hasNotesUsesAStoredResultWithoutReadingTheFileAgain() {
        val library = HomeBaselines.scopedLibrary(
            rules.testDirectory.directory(),
            BookSeed(WITH_NOTES, record = false, pages = 6),
            BookSeed(WITHOUT_NOTES, record = false, pages = 3),
            BookSeed(HomeFixtures.ALPHA, record = false),
        )
        HomeLibrary.insertNotesResult(HomeLibrary.notesResultFor(library[WITH_NOTES], hasNotes = false))
        HomeLibrary.insertNotesResult(HomeLibrary.notesResultFor(library[WITHOUT_NOTES], hasNotes = true))

        home.launchFromLauncher()
        val grid = home.library()
        grid.awaitTitles(listOf("alpha", "highlights", "highlights-plain"))
        pickFilter(R.string.home_filter_has_notes)

        grid.awaitTitles(listOf("highlights-plain"))
        Await.until("the search is done and has left no progress row") { grid.scanProgress() == null }
        assertEquals(listOf("highlights-plain"), grid.titles())
        Await.until("the one file with no stored result is probed and stored") {
            HomeLibrary.notesResults().toSet() == setOf(
                HomeLibrary.notesResultFor(library[WITH_NOTES], hasNotes = false),
                HomeLibrary.notesResultFor(library[WITHOUT_NOTES], hasNotes = true),
                HomeLibrary.notesResultFor(library[HomeFixtures.ALPHA], hasNotes = false),
            )
        }
    }

    @Test
    @TestId("HOME-100")
    fun hasNotesReadsAFileAgainWhenItChangedSinceItsStoredResult() {
        val library = HomeBaselines.scopedLibrary(
            rules.testDirectory.directory(),
            BookSeed(WITH_NOTES, record = false, pages = 6),
            BookSeed(WITHOUT_NOTES, record = false, pages = 3),
        )
        val current = HomeLibrary.notesResultFor(library[WITH_NOTES], hasNotes = true)
        HomeLibrary.insertNotesResult(current.copy(size = current.size - 1, hasNotes = false))
        HomeLibrary.insertNotesResult(HomeLibrary.notesResultFor(library[WITHOUT_NOTES], hasNotes = false))

        home.launchFromLauncher()
        val grid = home.library()
        grid.awaitTitles(listOf("highlights", "highlights-plain"))
        pickFilter(R.string.home_filter_has_notes)

        grid.awaitTitles(listOf("highlights"))
        Await.until("the changed file's result is replaced") {
            HomeLibrary.notesResults().toSet() ==
                setOf(current, HomeLibrary.notesResultFor(library[WITHOUT_NOTES], hasNotes = false))
        }
    }

    @Test
    @TestId("HOME-101")
    fun hasNotesNoticesAFileAnotherAppChangedWhenHomeReturns() {
        val library = HomeBaselines.scopedLibrary(
            rules.testDirectory.directory(),
            BookSeed(WITH_NOTES, record = false, pages = 6),
            BookSeed(WITHOUT_NOTES, record = false, pages = 3),
        )
        home.launchFromLauncher()
        val grid = home.library()
        grid.awaitTitles(listOf("highlights", "highlights-plain"))
        pickFilter(R.string.home_filter_has_notes)
        grid.awaitTitles(listOf("highlights"))
        Await.until("the first search is stored") { HomeLibrary.notesResults().size == 2 }

        home.openOverflowMenu()
        home.tapMenuRow(R.id.settingsRow)
        Screens.awaitResumed(SettingsActivity::class.java, Await.LONG_TIMEOUT_MS)
        val changed = library[WITHOUT_NOTES]
        changed.file.writeBytes(library[WITH_NOTES].file.readBytes())
        home.pressBack()

        grid.awaitTitles(listOf("highlights", "highlights-plain"), Await.LONG_TIMEOUT_MS)
        Await.until("the changed file's result carries its new size and says it has notes") {
            HomeLibrary.notesResults().toSet() == setOf(
                HomeLibrary.notesResultFor(library[WITH_NOTES], hasNotes = true),
                HomeLibrary.notesResultFor(changed, hasNotes = true),
            )
        }
    }

    @Test
    @TestId("HOME-102")
    fun nameSortPutsAccentedAndHamzaNamesBesideTheirBaseLetter() {
        val directory = rules.testDirectory.directory()
        HomeBaselines.scopedLibrary(
            directory,
            BookSeed(HomeFixtures.ALPHA, name = "Zola.pdf", record = false),
            BookSeed(HomeFixtures.BETA, name = "Étude.pdf", record = false),
            BookSeed(HomeFixtures.GAMMA, name = "Eagle.pdf", record = false),
            BookSeed(HomeFixtures.APPLE, name = "ابراهيم.pdf", record = false),
            BookSeed(HomeFixtures.BANANA, name = "أحمد.pdf", record = false),
            BookSeed(HomeFixtures.CHERRY, name = "إسلام.pdf", record = false),
        )
        SettingsSeeder.seed(Preferences.homeFolderFlatKey, true)

        home.launchFromLauncher()
        val grid = home.library()
        grid.awaitTitles(listOf("Eagle", "Étude", "Zola", "ابراهيم", "أحمد", "إسلام"))

        home.openOverflowMenu()
        home.tapMenuRow(R.id.sortDirectionButton)
        home.dismissOverflowMenu()

        grid.awaitTitles(listOf("إسلام", "أحمد", "ابراهيم", "Zola", "Étude", "Eagle"))
        val folders = home.selectTab(HomeTab.FOLDERS)
        folders.tapFolder(directory.name)
        folders.awaitTitles(listOf("Eagle", "Étude", "Zola", "ابراهيم", "أحمد", "إسلام"))
    }

    @Test
    @TestId("HOME-103")
    fun folderRowsFollowTheNameDirection() {
        val directory = rules.testDirectory.directory()
        HomeBaselines.scopedLibrary(
            directory,
            BookSeed(HomeFixtures.ALPHA, name = "Fiction/alpha.pdf", record = false),
            BookSeed(HomeFixtures.BETA, name = "Science/beta.pdf", record = false),
        )

        home.launchFromLauncher()
        home.awaitRendered()
        val folders = home.selectTab(HomeTab.FOLDERS)
        folders.openTestFolder(rules.testDirectory)
        folders.awaitFolders(listOf("Fiction", "Science"))

        home.openOverflowMenu()
        home.tapMenuRow(R.id.sortDirectionButton)
        home.dismissOverflowMenu()

        HomePrefs.awaitBoolean(Preferences.homeFolderSortReversedKey, true)
        folders.awaitFolders(listOf("Science", "Fiction"))

        home.openOverflowMenu()
        home.pickMenuOption(R.id.sortDropdown, R.string.home_sort_size)
        home.dismissOverflowMenu()

        HomePrefs.awaitString(Preferences.homeFolderSortKey, "SIZE")
        folders.awaitFolders(listOf("Fiction", "Science"))
    }

    private fun pickFilter(optionRes: Int) {
        home.openOverflowMenu()
        home.pickMenuOption(R.id.libraryFilterDropdown, optionRes)
        home.dismissOverflowMenu()
    }

    private companion object {
        const val WITH_NOTES = "highlights.pdf"
        const val WITHOUT_NOTES = "highlights-plain.pdf"
        const val SMALL = HomeFixtures.ALPHA
        const val MEDIUM = "highlights.pdf"
        const val LARGE = "highlights-huge.pdf"
    }
}
