// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredTextAnalyzerTest {

    private val bodyLines = listOf(
        "The reader shows the text of every page in a column that fits",
        "the screen, and it keeps the order of the words as the author",
        "wrote them so that long documents stay easy to follow along.",
    )

    private fun analyze(
        metrics: PageCharMetrics,
        joinParagraphs: Boolean = true,
        detectHeadings: Boolean = true,
        detectCodeBlocks: Boolean = true,
    ): StructuredPage? {
        return StructuredTextAnalyzer.analyze(metrics, joinParagraphs, detectHeadings, detectCodeBlocks) { it }
    }

    private fun StructuredPageMetricsBuilder.body(firstBaseline: Float, x: Float = 72f): StructuredPageMetricsBuilder {
        bodyLines.forEachIndexed { index, text -> textLine(text, x, firstBaseline - index * LINE_GAP) }
        return this
    }

    private fun headingPage(size: Float, weight: Int = 400): StructuredPage {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Getting Started", 72f, 760f, size = size, weight = weight)
            .body(730f)
            .build()
        return assertNotNull(analyze(metrics))
    }

    private fun <T> assertNotNull(value: T?): T {
        org.junit.Assert.assertNotNull(value)
        return checkNotNull(value)
    }

    @Test
    fun headingLevelFollowsTheSizeRatio() {
        assertEquals(StructuredBlock.Heading("Getting Started", emptyList(), 1), headingPage(14f).blocks[0])
        assertEquals(StructuredBlock.Heading("Getting Started", emptyList(), 2), headingPage(12f).blocks[0])
        assertEquals(StructuredBlock.Heading("Getting Started", emptyList(), 3), headingPage(11f).blocks[0])
        assertTrue(headingPage(10.5f).blocks[0] is StructuredBlock.Paragraph)
    }

    @Test
    fun headingIsOffWhenDetectionIsOff() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Getting Started", 72f, 760f, size = 14f)
            .body(730f)
            .build()
        val page = assertNotNull(analyze(metrics, detectHeadings = false))
        assertTrue(page.blocks.none { it is StructuredBlock.Heading })
        assertEquals("Getting Started", page.blocks[0].text)
    }

    @Test
    fun boldLineAtBodySizeIsAThirdLevelHeading() {
        assertEquals(StructuredBlock.Heading("Getting Started", emptyList(), 3), headingPage(10f, weight = 700).blocks[0])
        assertEquals(StructuredBlock.Paragraph("Getting Started", emptyList()), headingPage(10f, weight = 400).blocks[0])
    }

    @Test
    fun headingEndingWithCommaOrPeriodIsRejected() {
        for (text in listOf("Getting started,", "Getting started.")) {
            val metrics = StructuredPageMetricsBuilder()
                .textLine(text, 72f, 760f, size = 14f)
                .body(730f)
                .build()
            assertTrue(text, assertNotNull(analyze(metrics)).blocks[0] is StructuredBlock.Paragraph)
        }
    }

    @Test
    fun fixedPitchLinesBecomeACodeBlockWithIndentation() {
        val cellWidth = 10f * StructuredPageMetricsBuilder.CHAR_WIDTH_FACTOR
        val metrics = StructuredPageMetricsBuilder()
            .body(760f)
            .textLine("fun main() {", 72f, 710f, flags = 1)
            .textLine("println(1)", 72f + 4 * cellWidth, 698f, flags = 1)
            .textLine("}", 72f, 686f, flags = 1)
            .build()
        val page = assertNotNull(analyze(metrics))
        assertEquals(2, page.blocks.size)
        assertEquals(StructuredBlock.Code("fun main() {\n    println(1)\n}"), page.blocks[1])
    }

    @Test
    fun fixedPitchLinesStayPlainWhenCodeDetectionIsOff() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("fun main() {", 72f, 710f, flags = 1)
            .textLine("}", 72f, 698f, flags = 1)
            .build()
        val page = assertNotNull(analyze(metrics, detectCodeBlocks = false))
        assertTrue(page.blocks.none { it is StructuredBlock.Code })
    }

    @Test
    fun listItemsStayOnTheirOwnLines() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("• Apples are red or green and grow on trees in the orchard", 72f, 760f)
            .textLine("• Bananas are yellow and grow in bunches in warm countries", 72f, 748f)
            .textLine("• Cherries are small and red and they grow on cherry trees", 72f, 736f)
            .build()
        val page = assertNotNull(analyze(metrics))
        assertEquals(3, page.blocks.size)
        assertTrue(page.blocks.all { it is StructuredBlock.Paragraph && it.text.startsWith("• ") })
    }

    @Test
    fun fullLinesJoinIntoOneParagraph() {
        val metrics = StructuredPageMetricsBuilder().body(760f).build()
        val page = assertNotNull(analyze(metrics))
        assertEquals(listOf(StructuredBlock.Paragraph(bodyLines.joinToString(" "), emptyList())), page.blocks)
        assertEquals("\n\n", page.blockSeparator)
    }

    @Test
    fun linesStaySeparateWhenJoiningIsOff() {
        val metrics = StructuredPageMetricsBuilder().body(760f).build()
        val page = assertNotNull(analyze(metrics, joinParagraphs = false))
        assertEquals(bodyLines.joinToString("\n"), page.plainText())
    }

    @Test
    fun hyphenatedLineEndJoinsTheWord() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("The reader shows the text of every page in a column exam-", 72f, 760f)
            .textLine("ple that fits the screen and keeps the order of the words.", 72f, 748f)
            .build()
        val page = assertNotNull(analyze(metrics))
        assertEquals(
            "The reader shows the text of every page in a column example that fits the screen and keeps the order of the words.",
            page.plainText(),
        )
    }

    @Test
    fun largeFirstLetterIsAbsorbedAsADropCap() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("T", 72f, 760f - 2 * LINE_GAP, size = 30f)
            .body(760f, x = 96f)
            .build()
        val page = assertNotNull(analyze(metrics))
        assertEquals(1, page.blocks.size)
        assertEquals("T" + bodyLines.joinToString(" "), page.blocks[0].text)
    }

    @Test
    fun smallRaisedDigitIsASuperscriptMark() {
        val metrics = StructuredPageMetricsBuilder()
            .line(72f, 760f) {
                text("The energy equals mc")
                text("2", size = 6f, rise = 4f)
                text(" for a body at rest in the frame")
            }
            .build()
        val block = assertNotNull(analyze(metrics)).blocks.single()
        val index = block.text.indexOf('2')
        assertEquals("The energy equals mc2 for a body at rest in the frame", block.text)
        assertEquals(listOf(StructuredMark(index, index + 1, StructuredMarkStyle.SUPERSCRIPT)), block.marks)
    }

    @Test
    fun smallLoweredDigitIsASubscriptMark() {
        val metrics = StructuredPageMetricsBuilder()
            .line(72f, 760f) {
                text("Water is H")
                text("2", size = 6f, rise = -3f)
                text("O and it covers most of the planet")
            }
            .build()
        val block = assertNotNull(analyze(metrics)).blocks.single()
        val index = block.text.indexOf('2')
        assertEquals(listOf(StructuredMark(index, index + 1, StructuredMarkStyle.SUBSCRIPT)), block.marks)
    }

    @Test
    fun rightToLeftLinesKeepLogicalOrderAndJoin() {
        val first = "שלום עולם זה טקסט בעברית שנכתב משמאל לימין"
        val second = "והוא ממשיך בשורה השנייה של אותה הפסקה כאן"
        val metrics = StructuredPageMetricsBuilder()
            .textLine(first, 500f, 760f, rightToLeft = true)
            .textLine(second, 500f, 748f, rightToLeft = true)
            .build()
        val page = assertNotNull(analyze(metrics))
        assertEquals(listOf(StructuredBlock.Paragraph("$first $second", emptyList())), page.blocks)
    }

    @Test
    fun rotatedPageReturnsNull() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Sideways text on a rotated page", 72f, 760f, angle = 1.5708f)
            .textLine("Another sideways line of text", 72f, 748f, angle = 1.5708f)
            .build()
        assertNull(analyze(metrics))
    }

    @Test
    fun emptyPageReturnsNull() {
        assertNull(analyze(StructuredPageMetricsBuilder().build()))
        assertNull(analyze(StructuredPageMetricsBuilder().lineBreak().build()))
    }

    @Test
    fun tableRowsWithAGutterStayUnmerged() {
        val rows = listOf("Apples and pears" to "12 boxes", "Bananas in bunches" to "40 boxes", "Cherries and plums" to "7 boxes")
        val builder = StructuredPageMetricsBuilder()
        rows.forEachIndexed { index, (name, amount) ->
            builder.line(72f, 760f - index * LINE_GAP) {
                text(name)
                text(" ")
                moveTo(300f)
                text(amount)
            }
        }
        val page = assertNotNull(analyze(builder.build()))
        assertEquals(rows.map { (name, amount) -> "$name $amount" }, page.blocks.map { it.text })
    }

    @Test
    fun rowsWithoutAGutterMerge() {
        val builder = StructuredPageMetricsBuilder()
        listOf("Apples and pears grow 12 boxes", "Bananas in bunches 40 boxes", "Cherries and plum 7 boxes").forEachIndexed { index, text ->
            builder.textLine(text, 72f, 760f - index * LINE_GAP)
        }
        assertEquals(1, assertNotNull(analyze(builder.build())).blocks.size)
    }

    @Test
    fun presentationFormsGoThroughTheMappingFunction() {
        val metrics = StructuredPageMetricsBuilder().textLine("ﻵ", 72f, 760f, rightToLeft = true).build()
        val mapped = ArrayList<String>()
        StructuredTextAnalyzer.analyze(metrics, true, true, true) { mapped.add(it); it }
        assertEquals(listOf("ﻵ"), mapped)
    }

    private companion object {
        const val LINE_GAP = 12f
    }
}
