// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.lists

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.core.debug.PdfExtractorDebug
import com.gitlab.mudlej.MjPdfReader.pdf.PdfExtractor
import com.gitlab.mudlej.MjPdfReader.pdf.PdfExtractorFactory
import com.gitlab.mudlej.MjPdfReader.pdf.SweptHighlight
import com.gitlab.mudlej.MjPdfReader.pdf.sweepPageAnnotations
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.Fixtures
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class FastScanTest : ListsTestCase() {

    @After
    fun restoreFastReads() {
        PdfExtractorDebug.forceFullAnnotationPageReads(false)
    }

    @Test
    @TestId("LIST-63")
    fun skippingPagesWithoutListedAnnotationsReturnsTheSameRowsAsReadingEveryPage() {
        Fixtures.ensureAllFilesAccess()
        var fastReads = 0
        var fullReads = 0
        var rows = 0
        val mismatches = mutableListOf<String>()
        FIXTURES.forEach { (name, password) ->
            val file = Fixtures.requireSeededFixture(name)
            val extractor = PdfExtractorFactory.create(TestEnvironment.targetContext, file, password)
            try {
                for (pageIndex in 0 until extractor.getPageCount()) {
                    val beforeFast = PdfExtractorDebug.annotationPageReads()
                    val fast = sweep(extractor, pageIndex, full = false)
                    val beforeFull = PdfExtractorDebug.annotationPageReads()
                    val full = sweep(extractor, pageIndex, full = true)
                    fastReads += beforeFull - beforeFast
                    fullReads += PdfExtractorDebug.annotationPageReads() - beforeFull
                    rows += full.size
                    if (fast != full) {
                        mismatches.add("$name page $pageIndex: fast $fast, full $full")
                    }
                }
            } finally {
                extractor.close()
            }
        }

        assertEquals("the fast scan disagrees with reading every page", listOf<String>(), mismatches)
        assertTrue("the fixtures yielded no rows, so nothing was compared", rows > 0)
        assertTrue(
            "the fast scan opened $fastReads pages of $fullReads, so it skipped none",
            fastReads < fullReads,
        )
    }

    private fun sweep(
        extractor: PdfExtractor,
        pageIndex: Int,
        full: Boolean,
    ): List<SweptHighlight> {
        PdfExtractorDebug.forceFullAnnotationPageReads(full)
        try {
            return requireNotNull(sweepPageAnnotations(extractor, pageIndex)) {
                "page $pageIndex could not be read with full reads $full"
            }
        } finally {
            PdfExtractorDebug.forceFullAnnotationPageReads(false)
        }
    }

    private companion object {
        val FIXTURES: List<Pair<String, String?>> = listOf(
            "highlights.pdf" to null,
            "highlights-arabic.pdf" to null,
            "highlights-huge.pdf" to null,
            ListsFixtures.LOCKED to ListsFixtures.LOCKED_PASSWORD,
            "highlights-long-quote.pdf" to null,
            "highlights-mixed-quote.pdf" to null,
            "highlights-none.pdf" to null,
            "highlights-plain.pdf" to null,
            "highlights-rich.pdf" to null,
            "highlights-rich-mixed-dates.pdf" to null,
            "highlights-scanned.pdf" to null,
            "highlights-thirdparty.pdf" to null,
            "highlights_foreign.pdf" to null,
            "highlights_mj_authored.pdf" to null,
            "highlights_mj_without_palette_key.pdf" to null,
            "many-highlights.pdf" to null,
            "perf-500-highlights.pdf" to null,
            "perf-500-highlights-one-page.pdf" to null,
            "perf-book-highlights.pdf" to null,
            "report-annotated.pdf" to null,
            "notes-blank.pdf" to null,
            "notes-escaped-key.pdf" to null,
            "notes-foreign.pdf" to null,
            "notes-locked-small.pdf" to ListsFixtures.LOCKED_PASSWORD,
            "notes-object-stream.pdf" to null,
            "notes-second-line.pdf" to null,
        )
    }
}
