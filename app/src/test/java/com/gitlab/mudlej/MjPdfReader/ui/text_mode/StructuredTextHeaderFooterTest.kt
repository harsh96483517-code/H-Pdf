// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredTextHeaderFooterTest {

    private fun tag(pageIndex: Int): String = "${'a' + pageIndex / 26}${'a' + pageIndex % 26}"

    private fun bodyLines(pageIndex: Int) = listOf(
        "The reader shows the text of every page in a column that fits",
        "the screen, and it keeps the order ${tag(pageIndex)} of the words as the author",
        "wrote them so that long documents stay easy to follow along.",
    )

    private fun page(pageIndex: Int, header: String = HEADER, footer: String = "Page ${pageIndex + 1}"): PageCharMetrics {
        val builder = StructuredPageMetricsBuilder()
            .textLine(header, 72f, 780f, size = 9f)
            .textLine("Chapter Notes ${tag(pageIndex).uppercase()}", 72f, 740f, size = 16f)
        bodyLines(pageIndex).forEachIndexed { row, text -> builder.textLine(text, 72f, 716f - row * 14f) }
        bodyLines(pageIndex).forEachIndexed { row, text -> builder.textLine(text, 72f, 400f - row * 14f) }
        return builder.textLine(footer, 300f, 40f, size = 9f).build()
    }

    private fun profile(pageCount: Int, sampled: Int = 6): DocumentTextProfile =
        DocumentTextProfileBuilder.build((0 until sampled).map { it to page(it) }, emptyList(), pageCount) { it }

    private fun text(
        metrics: PageCharMetrics,
        profile: DocumentTextProfile,
        pageIndex: Int,
        hide: Boolean,
        joinParagraphs: Boolean = true,
        detectHeadings: Boolean = true,
        detectCodeBlocks: Boolean = true,
    ): StructuredPage {
        val page = StructuredTextAnalyzer.analyze(metrics, joinParagraphs, detectHeadings, detectCodeBlocks, hide, profile, pageIndex) { it }
        return checkNotNull(page)
    }

    @Test
    fun theSwitchHidesTheRunningHeaderAndThePageNumber() {
        val profile = profile(pageCount = 30)
        val hidden = text(page(20), profile, 20, hide = true)
        val shown = text(page(20), profile, 20, hide = false)

        assertFalse(hidden.plainText().contains(HEADER))
        assertFalse(hidden.plainText().contains("Page 21"))
        assertTrue(shown.plainText().contains(HEADER))
        assertTrue(shown.plainText().contains("Page 21"))
        assertEquals(shown.blocks.size - 2, hidden.blocks.size)
        assertEquals(StructuredBlock.Heading("Chapter Notes AU", emptyList(), 1), hidden.blocks.first())
    }

    @Test
    fun bodyTextIsKeptWhenHeadersAreHidden() {
        val hidden = text(page(20), profile(pageCount = 30), 20, hide = true)
        val paragraphs = hidden.blocks.filterIsInstance<StructuredBlock.Paragraph>()

        assertEquals(2, paragraphs.size)
        assertTrue(paragraphs.all { it.text.startsWith("The reader shows") && it.text.endsWith("follow along.") })
    }

    @Test
    fun hidingAlsoWorksWithEveryOtherReflowSwitchOff() {
        val hidden = text(page(20), profile(pageCount = 30), 20, hide = true, false, false, false)

        assertFalse(hidden.plainText().contains(HEADER))
        assertTrue(hidden.plainText().contains("Chapter Notes"))
    }

    @Test
    fun aShortDocumentKeepsItsHeaders() {
        val profile = profile(pageCount = 3, sampled = 3)

        assertTrue(profile.repeatingLines.isEmpty)
        assertTrue(text(page(1), profile, 1, hide = true).plainText().contains(HEADER))
    }

    @Test
    fun aPageWithAnotherHeaderKeepsIt() {
        val hidden = text(page(20, header = "A Different Header Line"), profile(pageCount = 30), 20, hide = true)

        assertTrue(hidden.plainText().contains("A Different Header Line"))
        assertFalse(hidden.plainText().contains("Page 21"))
    }

    @Test
    fun withoutAProfileNothingIsHidden() {
        val page = StructuredTextAnalyzer.analyze(page(20), true, true, true, true, null, 20) { it }

        assertTrue(checkNotNull(page).plainText().contains(HEADER))
    }

    @Test
    fun aTitleOnASparsePageStaysAHeadingWhenItsFooterIsHidden() {
        val footer = "Beate Fischer, Schreibpaedagogin und Lektorin in Bochum"
        fun sparse(pageIndex: Int) = StructuredPageMetricsBuilder()
            .textLine("Wie eine Geschichte enden kann ${tag(pageIndex)}", 72f, 700f, size = 20f)
            .textLine(footer, 72f, 18f, size = 12f)
            .build()
        val profile = DocumentTextProfileBuilder.build((0 until 6).map { it to sparse(it) }, emptyList(), 30) { it }
        val page = text(sparse(20), profile, 20, hide = true)

        assertEquals(listOf(StructuredBlock.Heading("Wie eine Geschichte enden kann au", emptyList(), 1)), page.blocks)
    }

    @Test
    fun lineSummariesSplitCellsAtWideGapsOnly() {
        val metrics = StructuredPageMetricsBuilder()
            .line(36f, 760f) {
                text("Name Rank")
                moveTo(216f)
                text("Company")
                moveTo(324f)
                text("Total")
            }
            .build()
        val cells = StructuredTextAnalyzer.lineSummaries(metrics) { it }.single().cells

        assertEquals(listOf(36f, 216f, 324f), cells.map { it.start })
        assertEquals(36f + 9 * 5f, cells.first().end, 0.01f)
    }

    private companion object {
        const val HEADER = "Annual Report of the Example Society"
    }
}
