// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredTextAnalyzerHeadingTagTest {

    private val bodyLines = listOf(
        "The reader shows the text of every page in a column that fits",
        "the screen, and it keeps the order of the words as the author",
        "wrote them so that long documents stay easy to follow along.",
    )

    private fun analyze(
        metrics: PageCharMetrics,
        profile: DocumentTextProfile? = null,
        detectHeadings: Boolean = true,
    ): StructuredPage {
        val page = StructuredTextAnalyzer.analyze(metrics, true, detectHeadings, true, profile, 0) { it }
        assertNotNull(page)
        return checkNotNull(page)
    }

    private fun headings(page: StructuredPage) = page.blocks.filterIsInstance<StructuredBlock.Heading>()

    private fun StructuredPageMetricsBuilder.body(firstBaseline: Float, size: Float = 10f): StructuredPageMetricsBuilder {
        bodyLines.forEachIndexed { index, text -> textLine(text, 72f, firstBaseline - index * LINE_GAP, size = size) }
        return this
    }

    private fun tagLines(metrics: PageCharMetrics, levelByLine: Map<Int, Int>): PageCharMetrics {
        val levels = IntArray(metrics.count)
        var line = 0
        for (index in 0 until metrics.count) {
            val codePoint = metrics.codePoint[index]
            if (codePoint == 0x0A) {
                line++
                continue
            }
            if (codePoint == 0x0D) continue
            levels[index] = levelByLine[line] ?: 0
        }
        return withLevels(metrics, levels)
    }

    private fun withLevels(metrics: PageCharMetrics, levels: IntArray) = PageCharMetrics(
        metrics.count, metrics.left, metrics.bottom, metrics.right, metrics.top, metrics.fontSize, metrics.fontWeight,
        metrics.codePoint, metrics.angleRadians, metrics.fontFlags, metrics.effectiveFontSize, metrics.fontNameIndex,
        metrics.fontNames, levels,
    )

    private fun headingPage(heading: String, size: Float = 10f) = StructuredPageMetricsBuilder()
        .textLine(heading, 72f, 760f, size = size)
        .body(730f)
        .build()

    @Test
    fun taggedLineAtBodySizeBecomesAHeadingAtItsLevel() {
        val untagged = analyze(headingPage("Results"))
        assertEquals(0, headings(untagged).size)
        val tagged = analyze(tagLines(headingPage("Results"), mapOf(0 to 2)))
        assertEquals(StructuredBlock.Heading("Results", emptyList(), 2), tagged.blocks[0])
    }

    @Test
    fun levelsAboveThreeAreClampedToThree() {
        for (level in 3..6) {
            val page = analyze(tagLines(headingPage("Method details"), mapOf(0 to level)))
            assertEquals("level=$level", 3, headings(page).single().level)
        }
        val plain = analyze(tagLines(headingPage("Method details"), mapOf(0 to 1)))
        assertEquals(1, headings(plain).single().level)
    }

    @Test
    fun tagLevelBeatsTheSizeRule() {
        val large = headingPage("Introduction", size = 20f)
        assertEquals(1, headings(analyze(large)).single().level)
        assertEquals(2, headings(analyze(tagLines(large, mapOf(0 to 2)))).single().level)
    }

    @Test
    fun tagLevelBeatsTheOutlineMatch() {
        val metrics = headingPage("Related Work")
        val profile = DocumentTextProfile(
            10f, false, false, 1000, mapOf(0 to listOf(DocumentOutlineEntry("Related Work", 0, 0))), emptyList(),
        )
        assertEquals(1, headings(analyze(metrics, profile)).single().level)
        assertEquals(3, headings(analyze(tagLines(metrics, mapOf(0 to 3)), profile)).single().level)
    }

    @Test
    fun aLineNeedsSixTenthsOfItsCharactersTagged() {
        val metrics = headingPage("Summary0123")
        val visible = (0 until metrics.count).filter { metrics.codePoint[it] > 0x20 }
        val headingChars = visible.take(11)
        fun tagFirst(count: Int): PageCharMetrics {
            val levels = IntArray(metrics.count)
            headingChars.take(count).forEach { levels[it] = 2 }
            return withLevels(metrics, levels)
        }
        assertEquals(0, headings(analyze(tagFirst(6))).size)
        assertEquals(2, headings(analyze(tagFirst(7))).single().level)
        assertEquals(2, headings(analyze(tagFirst(11))).single().level)
    }

    @Test
    fun mixedLevelsOnOneLineTakeTheMostCommonLevel() {
        val metrics = headingPage("Chapter Overview")
        val levels = IntArray(metrics.count)
        val visible = (0 until metrics.count).filter { metrics.codePoint[it] > 0x20 }.take(15)
        visible.forEachIndexed { position, index -> levels[index] = if (position < 7) 1 else 2 }
        assertEquals(2, headings(analyze(withLevels(metrics, levels))).single().level)
    }

    @Test
    fun untaggedLinesInATaggedDocumentStillUseTheSizeRule() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Background", 72f, 760f, size = 10f)
            .body(730f)
            .textLine("Large Untagged Title", 72f, 680f, size = 16f)
            .body(650f)
            .build()
        val page = analyze(tagLines(metrics, mapOf(0 to 2)))
        assertEquals(listOf("Background" to 2, "Large Untagged Title" to 1), headings(page).map { it.text to it.level })
    }

    @Test
    fun tagsAreIgnoredWhenMostCharactersOfALongPageAreTagged() {
        val builder = StructuredPageMetricsBuilder().textLine("Large Title", 72f, 760f, size = 16f)
        var baseline = 730f
        repeat(2) {
            builder.body(baseline)
            baseline -= 4 * LINE_GAP
        }
        val metrics = builder.build()
        val everyLine = (0..6).associateWith { 2 }
        val page = analyze(tagLines(metrics, everyLine))
        assertEquals(listOf("Large Title" to 1), headings(page).map { it.text to it.level })
        assertTrue(page.blocks.filterIsInstance<StructuredBlock.Paragraph>().isNotEmpty())
    }

    @Test
    fun aShortPageMostlyTaggedKeepsItsTags() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Annual Report", 72f, 760f)
            .textLine("Financial Statements", 72f, 700f)
            .textLine("2021", 72f, 600f)
            .build()
        val page = analyze(tagLines(metrics, mapOf(0 to 1, 1 to 2)))
        assertEquals(listOf("Annual Report" to 1, "Financial Statements" to 2), headings(page).map { it.text to it.level })
    }

    @Test
    fun taggedHeadingSkipsTheEndingAndListChecks() {
        val period = analyze(tagLines(headingPage("Better health through testing."), mapOf(0 to 1)))
        assertEquals("Better health through testing.", headings(period).single().text)
        val roman = analyze(tagLines(headingPage("V. Public Comment"), mapOf(0 to 2)))
        assertEquals("V. Public Comment", headings(roman).single().text)
    }

    @Test
    fun taggedBlockLongerThanTwoLinesIsBodyText() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Purpose of this circular", 72f, 760f)
            .body(748f)
            .body(690f)
            .body(640f)
            .build()
        val page = analyze(tagLines(metrics, mapOf(0 to 3, 1 to 3, 2 to 3, 3 to 3)))
        assertEquals(0, headings(page).size)
    }

    @Test
    fun detectHeadingsOffIgnoresTags() {
        val page = analyze(tagLines(headingPage("Results"), mapOf(0 to 2)), detectHeadings = false)
        assertEquals(0, headings(page).size)
    }

    private companion object {
        const val LINE_GAP = 12f
    }
}
