// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.lists

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.debug.PdfExtractorDebug
import com.gitlab.mudlej.MjPdfReader.suite.annotations.AnnotationCard
import com.gitlab.mudlej.MjPdfReader.suite.annotations.AnnotationJournalFile
import com.gitlab.mudlej.MjPdfReader.suite.annotations.AnnotationReaderUi
import com.gitlab.mudlej.MjPdfReader.suite.annotationsave.SavePicker
import com.gitlab.mudlej.MjPdfReader.suite.annotationsave.SaveSheet
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.Snackbars
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.Fixtures
import com.gitlab.mudlej.MjPdfReader.ui.userhighlights.UserHighlightsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class ListIndexAfterSaveTest : ListsTestCase() {

    @Test
    @TestId("LIST-61")
    fun afterASavedEditOnlyTheEditedPagesAreReadAgain() {
        Fixtures.ensureAllFilesAccess()
        val file = fixtureNamed(ListsFixtures.RICH, "list-61-rich.pdf")
        openReaderOn(file) { _, _ ->
            val beforeFirstScan = PdfExtractorDebug.annotationPageReads()
            val list = openHighlightsAndScan()
            list.awaitItemCount(ListsFixtures.richGroups.size)
            assertEquals(
                "the first scan did not open exactly the pages that hold highlights",
                ListsFixtures.RICH_ANNOTATED_PAGES,
                PdfExtractorDebug.annotationPageReads() - beforeFirstScan,
            )
            val doomedGroup = deleteAHighlightOnPageNine(list)

            AnnotationReaderUi.awaitSaveFabVisible()
            AnnotationReaderUi.tapSaveFab()
            DestinationChooser.awaitShown()
            DestinationChooser.chooseUpdateExisting()
            awaitSaved()

            val beforeReopen = PdfExtractorDebug.annotationPageReads()
            val reopened = openHighlightsAndScan()
            reopened.awaitItemCount(ListsFixtures.richGroups.size - 1)
            val readAgain = PdfExtractorDebug.annotationPageReads() - beforeReopen

            assertFalse("the deleted highlight is still listed", reopened.groupKeys().contains(doomedGroup))
            assertTrue(
                "reopening the list read $readAgain pages although only $EDITED_PAGES page was edited",
                readAgain <= EDITED_PAGES,
            )
        }
    }

    @Test
    @TestId("LIST-62")
    fun aSaveAsACopyDoesNotLeaveAStaleList() {
        Fixtures.ensureAllFilesAccess()
        val file = fixtureNamed(ListsFixtures.RICH, "list-62-rich.pdf")
        val copyName = exports.claim("list-62-rich-annotated.pdf")
        var doomedGroup = ""
        openReaderOn(file) { _, _ ->
            doomedGroup = deleteAHighlightOnPageNine(openHighlightsAndScan())

            AnnotationReaderUi.awaitSaveFabVisible()
            AnnotationReaderUi.tapSaveFab()
            DestinationChooser.awaitShown()
            SaveSheet.chooseSaveAsNewCopy()
            SavePicker.createInDownloads(copyName)
            awaitSaved()

            val beforeReopen = PdfExtractorDebug.annotationPageReads()
            val copyList = openHighlightsAndScan()
            copyList.awaitItemCount(ListsFixtures.richGroups.size - 1)

            assertFalse("the copy's list still shows the deleted highlight", copyList.groupKeys().contains(doomedGroup))
            assertEquals(
                "the copy's list did not open every page that still holds highlights",
                ListsFixtures.RICH_ANNOTATED_PAGES - PAGES_EMPTIED_BY_THE_DELETE,
                PdfExtractorDebug.annotationPageReads() - beforeReopen,
            )
        }
        assertTrue("the copy was not written", File(ListExport.downloads, copyName).isFile)

        openReaderOn(file) { _, _ ->
            val original = openHighlightsAndScan()
            original.awaitItemCount(ListsFixtures.richGroups.size)
            assertTrue("the untouched original lost a highlight", original.groupKeys().contains(doomedGroup))
        }
    }

    private fun deleteAHighlightOnPageNine(list: HighlightsListRobot): String {
        val position = list.positionOfPagePill(PAGE_NINE)
        list.scrollTo(position)
        val target = list.items()[position]

        list.tapRow(position)
        Screens.awaitGone(UserHighlightsActivity::class.java, Await.LONG_TIMEOUT_MS)
        awaitReaderSettledOn(target.pageIndex)

        tapFocusedHighlight(target)
        AnnotationCard.awaitButtonShown(R.id.textSelectionDeleteHighlightButton)
        AnnotationCard.tapButton(R.id.textSelectionDeleteHighlightButton)
        AnnotationJournalFile.awaitLineCount(journalOfOpenDocument(), 1)
        return target.groupKey
    }

    private fun awaitSaved() {
        Snackbars.awaitText(
            TestEnvironment.targetContext.getString(R.string.highlights_saved),
            Await.VERY_LONG_TIMEOUT_MS,
        )
    }

    private companion object {
        const val PAGE_NINE = "Page 9"
        const val EDITED_PAGES = 1
        const val PAGES_EMPTIED_BY_THE_DELETE = 1
    }
}
