// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.lists

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.core.debug.PdfExtractorDebug
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class ListScanWorkTest : ListsTestCase() {

    @Test
    @TestId("LIST-59")
    fun theNotesListOpensOnlyThePagesThatHoldListedAnnotations() {
        openReader(ListsFixtures.HUGE) { _, _ ->
            val before = PdfExtractorDebug.annotationPageReads()

            openNotesAndScan()

            assertEquals(
                "the notes scan did not open exactly the pages that hold highlights",
                ListsFixtures.HUGE_ANNOTATED_PAGES,
                PdfExtractorDebug.annotationPageReads() - before,
            )
        }
    }

    @Test
    @TestId("LIST-60")
    fun reopeningAListOfAnUnchangedDocumentReadsNoPages() {
        openReader(ListsFixtures.HUGE) { _, _ ->
            val first = openHighlightsAndScan()
            first.awaitItemCount(ListsFixtures.HUGE_GROUPS)
            val afterFirstScan = PdfExtractorDebug.annotationPageReads()
            first.pressBack()
            first.awaitClosed()

            val notesList = openNotesAndScan()
            notesList.pressBack()
            notesList.awaitClosed()
            val reopened = openHighlightsAndScan()
            reopened.awaitItemCount(ListsFixtures.HUGE_GROUPS)

            assertEquals(
                "the lists scanned the pages again although the document did not change",
                afterFirstScan,
                PdfExtractorDebug.annotationPageReads(),
            )
        }
    }
}
