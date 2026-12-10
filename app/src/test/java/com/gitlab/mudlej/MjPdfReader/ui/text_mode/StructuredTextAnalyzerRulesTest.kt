// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredTextAnalyzerRulesTest {

    private val bodyLines = listOf(
        "The reader shows the text of every page in a column that fits",
        "the screen, and it keeps the order of the words as the author",
        "wrote them so that long documents stay easy to follow along.",
    )

    private fun analyze(
        metrics: PageCharMetrics,
        profile: DocumentTextProfile? = null,
        pageIndex: Int = 0,
        joinParagraphs: Boolean = true,
        detectHeadings: Boolean = true,
        detectCodeBlocks: Boolean = true,
    ): StructuredPage {
        val page = StructuredTextAnalyzer.analyze(metrics, joinParagraphs, detectHeadings, detectCodeBlocks, profile, pageIndex) { it }
        org.junit.Assert.assertNotNull(page)
        return checkNotNull(page)
    }

    private fun profile(
        bodySize: Float = 10f,
        bodyBold: Boolean = false,
        monoDominant: Boolean = false,
        outline: List<DocumentOutlineEntry> = emptyList(),
    ) = DocumentTextProfile(bodySize, bodyBold, monoDominant, 1000, outline.groupBy { it.pageIndex }, emptyList())

    private fun StructuredPageMetricsBuilder.body(firstBaseline: Float, x: Float = 72f, size: Float = 10f): StructuredPageMetricsBuilder {
        bodyLines.forEachIndexed { index, text -> textLine(text, x, firstBaseline - index * LINE_GAP, size = size) }
        return this
    }

    private fun headings(page: StructuredPage) = page.blocks.filterIsInstance<StructuredBlock.Heading>()

    @Test
    fun effectiveSizeFindsHeadingsWhoseRawSizeIsOne() {
        val builder = StructuredPageMetricsBuilder()
            .line(72f, 760f, size = 10f, effectiveSize = 14f) { text("Getting Started", rawFontSize = 1f) }
        bodyLines.forEachIndexed { index, text ->
            builder.line(72f, 730f - index * LINE_GAP, size = 10f, effectiveSize = 10f) { text(text, rawFontSize = 1f) }
        }
        assertEquals(StructuredBlock.Heading("Getting Started", emptyList(), 1), analyze(builder.build()).blocks[0])
    }

    @Test
    fun documentBodySizeKeepsNormalLinesOffASmallPrintPage() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Notes and Sources", 72f, 760f, size = 10f)
            .body(740f, size = 8f)
            .build()
        assertEquals(1, headings(analyze(metrics)).size)
        assertEquals(0, headings(analyze(metrics, profile(bodySize = 10f))).size)
    }

    @Test
    fun pageBodySizeStillCountsWhenItIsLargerThanTheDocumentBody() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Welcome to the annual meeting", 72f, 760f, size = 12f)
            .textLine("of the society of readers", 72f, 740f, size = 12f)
            .build()
        assertEquals(0, headings(analyze(metrics, profile(bodySize = 10f))).size)
    }

    @Test
    fun outlineTitleMatchMakesAHeadingAtTheOutlineDepth() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("2.1 Related Work", 72f, 760f)
            .body(740f)
            .build()
        val outline = listOf(DocumentOutlineEntry("2.1. Related work", 1, 0))
        assertEquals(StructuredBlock.Heading("2.1 Related Work", emptyList(), 2), analyze(metrics, profile(outline = outline)).blocks[0])
        assertEquals(0, headings(analyze(metrics, profile(outline = outline), pageIndex = 1)).size)
        assertEquals(0, headings(analyze(metrics, profile(outline = outline), detectHeadings = false)).size)
    }

    @Test
    fun outlineMatchesAPrefixEitherWay() {
        val longTitle = listOf(DocumentOutlineEntry("Results and a long discussion of them", 0, 0))
        val wrappedLine = StructuredPageMetricsBuilder().textLine("Results and a long", 72f, 760f).body(740f).build()
        assertEquals(1, headings(analyze(wrappedLine, profile(outline = longTitle)))[0].level)

        val shortTitle = listOf(DocumentOutlineEntry("Results", 0, 0))
        val numberedLine = StructuredPageMetricsBuilder().textLine("Results 12", 72f, 760f).body(740f).build()
        assertEquals("Results 12", headings(analyze(numberedLine, profile(outline = shortTitle))).single().text)
    }

    @Test
    fun outlineTitleDoesNotClaimALongBodyLineThatStartsWithIt() {
        val outline = listOf(DocumentOutlineEntry("The reader", 0, 0))
        val metrics = StructuredPageMetricsBuilder().body(760f).build()
        assertEquals(0, headings(analyze(metrics, profile(outline = outline))).size)
    }

    @Test
    fun veryShortOutlineTitlesNeverMatch() {
        val outline = listOf(DocumentOutlineEntry("A", 0, 0), DocumentOutlineEntry("IV", 0, 0), DocumentOutlineEntry("Fig", 0, 0))
        val metrics = StructuredPageMetricsBuilder()
            .textLine("A", 72f, 780f)
            .textLine("IV", 72f, 760f)
            .body(740f)
            .build()
        assertEquals(0, headings(analyze(metrics, profile(outline = outline))).size)
    }

    @Test
    fun outlineHeadingWrappedOverTwoLinesCoversBoth() {
        val outline = listOf(DocumentOutlineEntry("A Study of Reading on Small Screens", 0, 0))
        val metrics = StructuredPageMetricsBuilder()
            .textLine("A Study of Reading", 72f, 760f)
            .textLine("on Small Screens", 72f, 748f)
            .body(720f)
            .build()
        val heading = headings(analyze(metrics, profile(outline = outline))).single()
        assertEquals(StructuredBlock.Heading("A Study of Reading on Small Screens", emptyList(), 1), heading)
    }

    @Test
    fun outlineBeatsSizeAndDepthIsClampedToThreeLevels() {
        val outline = listOf(DocumentOutlineEntry("Deeply nested part", 5, 0))
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Deeply nested part", 72f, 760f, size = 16f)
            .body(730f)
            .build()
        assertEquals(3, headings(analyze(metrics, profile(outline = outline))).single().level)
        assertEquals(1, headings(analyze(metrics, profile())).single().level)
    }

    @Test
    fun outlineMatchPrefersTheLargestOfSeveralMatchingLines() {
        val outline = listOf(DocumentOutlineEntry("Chapter Two", 0, 0))
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Chapter Two", 72f, 790f, size = 8f)
            .textLine("Chapter Two", 72f, 760f, size = 18f)
            .body(730f)
            .build()
        val page = analyze(metrics, profile(outline = outline))
        assertTrue(page.blocks[0] is StructuredBlock.Paragraph)
        assertEquals(StructuredBlock.Heading("Chapter Two", emptyList(), 1), page.blocks[1])
    }

    @Test
    fun tableRowAndContentsLinesAreNotHeadings() {
        val row = StructuredPageMetricsBuilder()
            .line(72f, 760f, size = 14f) {
                text("Name")
                moveTo(300f)
                text("Amount")
            }
            .body(730f)
            .build()
        assertEquals(0, headings(analyze(row)).size)
        val contents = StructuredPageMetricsBuilder()
            .textLine("Introduction.......... 3", 72f, 760f, size = 14f)
            .body(730f)
            .build()
        assertEquals(0, headings(analyze(contents)).size)
    }

    @Test
    fun linesWithoutTwoLettersAreNotHeadings() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("12", 72f, 760f, size = 20f)
            .textLine("$5.1", 72f, 740f, size = 20f)
            .body(710f)
            .build()
        assertEquals(0, headings(analyze(metrics)).size)
    }

    @Test
    fun boldRuleIsOffWhenTheDocumentBodyIsBold() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Editors Picks", 72f, 760f, weight = 700)
            .body(730f)
            .build()
        assertEquals(3, headings(analyze(metrics, profile())).single().level)
        assertEquals(0, headings(analyze(metrics, profile(bodyBold = true))).size)
    }

    @Test
    fun aRunOfBoldLinesIsAParagraphNotHeadings() {
        val builder = StructuredPageMetricsBuilder()
        listOf("Monday opening hours", "Tuesday opening hours", "Wednesday opening hours").forEachIndexed { index, text ->
            builder.textLine(text, 72f, 760f - index * LINE_GAP, weight = 700)
        }
        val page = analyze(builder.body(700f).build(), profile())
        assertEquals(0, headings(page).size)
        assertEquals("Monday opening hours", page.blocks[0].text)
    }

    @Test
    fun boldParagraphWhoseLastLineEndsASentenceIsNotAHeading() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Warranty is not given, express or implied, and no", 72f, 760f, weight = 700)
            .textLine("liability is assumed for the use of this text.", 72f, 748f, weight = 700)
            .body(720f)
            .build()
        val page = analyze(metrics, profile())
        assertEquals(0, headings(page).size)
    }

    @Test
    fun twoLineLargeHeadingWithWideLeadingIsOneHeading() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Overview of", 72f, 760f, size = 24f)
            .textLine("the Year", 72f, 732f, size = 24f)
            .body(700f)
            .build()
        assertEquals(listOf(StructuredBlock.Heading("Overview of the Year", emptyList(), 1)), headings(analyze(metrics, profile())))
    }

    @Test
    fun monoFontNameWithoutTheFlagIsCode() {
        val metrics = StructuredPageMetricsBuilder()
            .body(760f)
            .textLine("val total = 0", 72f, 710f, fontName = "ABCDEF+DejaVuSansMono")
            .textLine("total += 1", 72f, 698f, fontName = "ABCDEF+DejaVuSansMono")
            .build()
        assertEquals(StructuredBlock.Code("val total = 0\ntotal += 1"), analyze(metrics).blocks[1])
    }

    @Test
    fun flaggedFontWithUnevenAdvancesIsNotCode() {
        val widths = { codePoint: Int -> if (codePoint == 'i'.code || codePoint == 'l'.code) 2f else 6f }
        val metrics = StructuredPageMetricsBuilder()
            .body(760f)
            .line(72f, 710f, flags = StructuredFontTraits.FIXED_PITCH_FLAG) { text("little lines in a wrongly flagged font", charWidths = widths) }
            .build()
        assertTrue(analyze(metrics).blocks.none { it is StructuredBlock.Code })
    }

    @Test
    fun monoDominantDocumentHasNoCodeAndJoinsParagraphs() {
        val builder = StructuredPageMetricsBuilder()
        bodyLines.forEachIndexed { index, text -> builder.textLine(text, 72f, 760f - index * LINE_GAP, fontName = "Courier") }
        val metrics = builder.build()
        assertEquals(3, analyze(metrics, profile()).blocks.filterIsInstance<StructuredBlock.Code>().single().text.lines().size)
        assertEquals(listOf(StructuredBlock.Paragraph(bodyLines.joinToString(" "), emptyList())), analyze(metrics, profile(monoDominant = true)).blocks)
    }

    @Test
    fun aSingleMonoCharacterIsNotACodeBlock() {
        val metrics = StructuredPageMetricsBuilder()
            .body(760f)
            .textLine("4", 72f, 700f, fontName = "Consolas")
            .build()
        assertTrue(analyze(metrics).blocks.none { it is StructuredBlock.Code })
    }

    @Test
    fun boldAndItalicWordsBecomeMarks() {
        val metrics = StructuredPageMetricsBuilder()
            .line(72f, 760f) {
                text("Read the ")
                text("whole", weight = 700)
                text(" page with ")
                text("care", fontName = "Times-Italic")
                text(" every day")
            }
            .build()
        val block = analyze(metrics).blocks.single()
        assertEquals("Read the whole page with care every day", block.text)
        assertEquals(
            listOf(StructuredMark(9, 14, StructuredMarkStyle.BOLD), StructuredMark(25, 29, StructuredMarkStyle.ITALIC)),
            block.marks,
        )
    }

    @Test
    fun descriptorFlagsMarkItalicAndForcedBold() {
        val metrics = StructuredPageMetricsBuilder()
            .line(72f, 760f) {
                text("one ")
                text("two", flags = StructuredFontTraits.FORCE_BOLD_FLAG)
                text(" three ")
                text("four", flags = StructuredFontTraits.ITALIC_FLAG)
                text(" five six seven")
            }
            .build()
        assertEquals(
            listOf(StructuredMark(4, 7, StructuredMarkStyle.BOLD), StructuredMark(14, 18, StructuredMarkStyle.ITALIC)),
            analyze(metrics).blocks.single().marks,
        )
    }

    @Test
    fun boldRunAcrossALineJoinIsOneMarkWithJoinedOffsets() {
        val metrics = StructuredPageMetricsBuilder()
            .line(72f, 760f) {
                text("The reader shows the text of every page in a column that ")
                text("fits the", weight = 700)
            }
            .line(72f, 748f) {
                text("screen", weight = 700)
                text(", and it keeps the order of the words as the author wrote.")
            }
            .build()
        val block = analyze(metrics).blocks.single()
        val start = block.text.indexOf("fits the screen")
        assertEquals(listOf(StructuredMark(start, start + "fits the screen".length, StructuredMarkStyle.BOLD)), block.marks)
    }

    @Test
    fun boldRunAfterAHyphenJoinKeepsItsOffsets() {
        val metrics = StructuredPageMetricsBuilder()
            .line(72f, 760f) {
                text("The reader shows the text of every page in a column exam-")
            }
            .line(72f, 748f) {
                text("ple that fits the ")
                text("screen", weight = 700)
                text(" and keeps the order of the words.")
            }
            .build()
        val block = analyze(metrics).blocks.single()
        val start = block.text.indexOf("screen")
        assertTrue(block.text.contains("example that"))
        assertEquals(listOf(StructuredMark(start, start + 6, StructuredMarkStyle.BOLD)), block.marks)
    }

    @Test
    fun boldWordAtTheEndOfAHyphenatedLineStopsAtTheJoin() {
        val metrics = StructuredPageMetricsBuilder()
            .line(72f, 760f) {
                text("The reader shows the text of every page in a column ")
                text("exam-", weight = 700)
            }
            .line(72f, 748f) {
                text("ple that fits the screen and keeps the order of the words.")
            }
            .build()
        val block = analyze(metrics).blocks.single()
        assertTrue(block.text.contains("example that"))
        assertTrue(block.marks.isEmpty())
    }

    @Test
    fun wholeBoldParagraphHeadingsAndCodeCarryNoStyleMarks() {
        val bold = StructuredPageMetricsBuilder().line(72f, 760f, weight = 700) { text("All of this paragraph is set in bold type") }.build()
        assertTrue(analyze(bold, detectHeadings = false).blocks.single().marks.isEmpty())

        val heading = StructuredPageMetricsBuilder()
            .line(72f, 760f, size = 16f) {
                text("Getting ")
                text("Started", fontName = "Times-Italic")
            }
            .body(730f)
            .build()
        val first = analyze(heading).blocks[0]
        assertTrue(first is StructuredBlock.Heading && first.marks.isEmpty())

        val code = StructuredPageMetricsBuilder()
            .body(760f)
            .line(72f, 710f, fontName = "Courier") {
                text("call(")
                text("argument", weight = 700)
                text(")")
            }
            .build()
        assertEquals(StructuredBlock.Code("call(argument)"), analyze(code).blocks[1])
    }

    @Test
    fun runsInsideAWordOrWithoutLettersAreDropped() {
        val metrics = StructuredPageMetricsBuilder()
            .line(72f, 760f) {
                text("Ob")
                text("c", weight = 700)
                text("ine and the council met ")
                text("•", weight = 700)
                text(" again on the second day of the month")
            }
            .build()
        assertTrue(analyze(metrics).blocks.single().marks.isEmpty())
    }

    @Test
    fun marksSurviveWithJoiningOff() {
        val metrics = StructuredPageMetricsBuilder()
            .line(72f, 760f) {
                text("The reader shows the ")
                text("text", weight = 700)
                text(" of every page in a column")
            }
            .textLine("that fits the screen and keeps the order of the words.", 72f, 748f)
            .build()
        val page = analyze(metrics, joinParagraphs = false)
        assertEquals(2, page.blocks.size)
        assertEquals(listOf(StructuredMark(21, 25, StructuredMarkStyle.BOLD)), page.blocks[0].marks)
    }

    private fun StructuredPageMetricsBuilder.headerCell(): StructuredPageMetricsBuilder {
        textLine("Sanitation Standard Operating Procedure", 206f, 740f, size = 12f, weight = 700)
        textLine("Guidance Document", 206f, 725.4f, size = 12f, weight = 700)
        textLine("Effective Date:", 433f, 741.2f, size = 11f, weight = 700)
        textLine("November 6, 2020", 433f, 727.8f, size = 11f, weight = 700)
        textLine("Revision Date: <...>", 433f, 710.7f, size = 11f, weight = 700)
        return body(640f, size = 11f)
    }

    @Test
    fun boldCellLinesKeepTheirLabelAndValueTogetherAfterLosingTheHeadingLevel() {
        val page = analyze(StructuredPageMetricsBuilder().headerCell().build(), profile(bodySize = 11f))
        val texts = page.blocks.map { it.text }
        assertTrue(texts.contains("Effective Date: November 6, 2020"))
        assertTrue(texts.contains("Revision Date: <...>"))
        assertTrue(page.blocks.none { it.text.startsWith("Effective Date") && it is StructuredBlock.Heading })
    }

    @Test
    fun boldCellLinesStaySeparateWithJoiningOff() {
        val page = analyze(StructuredPageMetricsBuilder().headerCell().build(), profile(bodySize = 11f), joinParagraphs = false)
        val texts = page.blocks.map { it.text }
        assertTrue(texts.contains("Effective Date:"))
        assertTrue(texts.contains("November 6, 2020"))
    }

    @Test
    fun boldShortLinesWithoutAContinuationStaySeparateAfterLosingTheHeadingLevel() {
        val builder = StructuredPageMetricsBuilder()
        listOf("County Administration Building", "301 West Jefferson, 10th Floor", "Phoenix, Arizona 85003").forEachIndexed { index, text ->
            builder.textLine(text, 72f, 760f - index * LINE_GAP, weight = 700)
        }
        val page = analyze(builder.body(700f).build(), profile())
        assertEquals(
            listOf("County Administration Building", "301 West Jefferson, 10th Floor", "Phoenix, Arizona 85003"),
            page.blocks.take(3).map { it.text },
        )
    }

    private fun StructuredPageMetricsBuilder.newsletterSection(): StructuredPageMetricsBuilder {
        textLine("May 2021 Newsletter", 210f, 491f, size = 18f, weight = 700)
        line(104f, 277.6f, size = 16.5f, weight = 700) {
            text("Presidents' Message ")
            moveTo(392f)
            text("May, 2021")
        }
        textLine("Dear TARWF Members:", 104f, 260.9f, size = 14.25f)
        bodyLines.forEachIndexed { index, text -> textLine(text, 104f, 246.5f - index * 14.25f, size = 12f) }
        return this
    }

    @Test
    fun largeTitleWithADateSetApartAtTheRightIsAHeading() {
        val page = analyze(StructuredPageMetricsBuilder().newsletterSection().build(), profile(bodySize = 12f))
        assertTrue(headings(page).contains(StructuredBlock.Heading("Presidents' Message May, 2021", emptyList(), 1)))
    }

    @Test
    fun repeatedLargeLinesWithAGapAreMenuEntriesNotHeadings() {
        val builder = StructuredPageMetricsBuilder()
        listOf("Original Daiquiri", "Strawberry Daiquiri").forEachIndexed { index, name ->
            val baseline = 700f - index * 60f
            builder.line(72f, baseline, size = 16f) {
                text("$name ")
                moveTo(400f)
                text("7.95")
            }
            builder.textLine("rum, lime and sugar shaken over ice", 72f, baseline - 16f, size = 10f)
        }
        val page = analyze(builder.body(560f).build(), profile())
        assertEquals(0, headings(page).size)
    }

    private companion object {
        const val LINE_GAP = 12f
    }
}
