// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredTextListTest {

    private val bodyLines = listOf(
        "The reader shows the text of every page in a column that fits",
        "the screen, and it keeps the order of the words as the author",
        "wrote them so that long documents stay easy to follow along.",
    )

    private fun analyze(metrics: PageCharMetrics, joinParagraphs: Boolean = true): StructuredPage {
        val page = StructuredTextAnalyzer.analyze(metrics, joinParagraphs, true, true) { it }
        org.junit.Assert.assertNotNull(page)
        return checkNotNull(page)
    }

    private fun lines(items: List<String>, firstBaseline: Float = 760f): StructuredPageMetricsBuilder {
        val builder = StructuredPageMetricsBuilder()
        items.forEachIndexed { index, text -> builder.textLine(text, 72f, firstBaseline - index * LINE_GAP) }
        return builder
    }

    private fun StructuredPageMetricsBuilder.body(firstBaseline: Float): StructuredPageMetricsBuilder {
        bodyLines.forEachIndexed { index, text -> textLine(text, 72f, firstBaseline - index * LINE_GAP) }
        return this
    }

    private fun assertListOnSingleLines(items: List<String>) {
        val page = analyze(lines(items).build())
        assertEquals(items.size, page.blocks.size)
        assertTrue(page.blocks.all { it is StructuredBlock.Paragraph && it.isListItem })
        assertEquals(items.joinToString("\n"), page.plainText())
        for (index in 1 until items.size) {
            assertTrue(page.continuesList(index))
            assertEquals("\n", page.separatorBefore(index))
        }
    }

    @Test
    fun bulletItemsAreSeparatedByOneLineBreak() {
        assertListOnSingleLines(
            listOf(
                "• Apples are red or green and grow on trees in the orchard",
                "• Bananas are yellow and grow in bunches in warm countries",
                "◦ Cherries are small and red and they grow on cherry trees",
            )
        )
    }

    @Test
    fun numberedItemsAreSeparatedByOneLineBreak() {
        assertListOnSingleLines(
            listOf(
                "1. Sign the ledger at the end of every watch on the station",
                "2. Report a cracked lens to the board on the very same day",
                "3) Trim the wick before the light is lit and never after it",
            )
        )
    }

    @Test
    fun letteredAndRomanItemsAreSeparatedByOneLineBreak() {
        assertListOnSingleLines(
            listOf(
                "a. Enter the weather at midnight and again at four o'clock",
                "b) Never leave the lamp room while the lamp is still burning",
                "(c) Keep the spare lens wrapped in the cloth in the cupboard",
                "iv. Write the name of every ship that passes the point today",
            )
        )
    }

    @Test
    fun aListFollowedByAParagraphKeepsTheParagraphGap() {
        val items = listOf(
            "• Apples are red or green and grow on trees in the orchard",
            "• Bananas are yellow and grow in bunches in warm countries",
        )
        val page = analyze(lines(items).body(760f - 4 * LINE_GAP).build())
        assertEquals(3, page.blocks.size)
        assertFalse(page.blocks[2].isListItem)
        assertEquals("\n\n", page.separatorBefore(2))
        assertEquals(items.joinToString("\n") + "\n\n" + bodyLines.joinToString(" "), page.plainText())
    }

    @Test
    fun aParagraphFollowedByAListKeepsTheParagraphGap() {
        val items = listOf(
            "1. Sign the ledger at the end of every watch on the station",
            "2. Report a cracked lens to the board on the very same day",
        )
        val builder = StructuredPageMetricsBuilder().body(760f)
        items.forEachIndexed { index, text -> builder.textLine(text, 72f, 760f - (bodyLines.size + 1 + index) * LINE_GAP) }
        val page = analyze(builder.build())
        assertEquals(bodyLines.joinToString(" ") + "\n\n" + items.joinToString("\n"), page.plainText())
        assertFalse(page.continuesList(1))
        assertTrue(page.continuesList(2))
    }

    @Test
    fun aWrappedItemStaysOneItemBeforeTheNextItem() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("• Apples are red or green and they grow on the trees of the", 72f, 760f)
            .textLine("orchard behind the old house at the end of the long lane.", 84f, 760f - LINE_GAP)
            .textLine("• Bananas are yellow and grow in bunches in warm countries", 72f, 760f - 2 * LINE_GAP)
            .build()
        val page = analyze(metrics)
        assertEquals(2, page.blocks.size)
        assertEquals(
            "• Apples are red or green and they grow on the trees of the orchard behind the old house at the end of " +
                "the long lane.\n• Bananas are yellow and grow in bunches in warm countries",
            page.plainText(),
        )
    }

    @Test
    fun itemsStayOnSingleLinesWithJoiningOff() {
        val items = listOf(
            "• Apples are red or green and grow on trees in the orchard",
            "• Bananas are yellow and grow in bunches in warm countries",
        )
        val page = analyze(lines(items).body(760f - 3 * LINE_GAP).build(), joinParagraphs = false)
        assertEquals((items + bodyLines).joinToString("\n"), page.plainText())
    }

    @Test
    fun headingsAndCodeAreNeverListItems() {
        val page = StructuredPage(
            listOf(
                StructuredBlock.Heading("1. Introduction", emptyList(), 1),
                StructuredBlock.Paragraph("• First", emptyList(), isListItem = true),
                StructuredBlock.Code("- not a list"),
                StructuredBlock.Paragraph("• Second", emptyList(), isListItem = true),
                StructuredBlock.Paragraph("• Third", emptyList(), isListItem = true),
            ),
            "\n\n",
        )
        assertEquals("1. Introduction\n\n• First\n\n- not a list\n\n• Second\n• Third", page.plainText())
        assertFalse(page.continuesList(0))
        assertFalse(page.continuesList(1))
        assertFalse(page.continuesList(3))
        assertTrue(page.continuesList(4))
    }

    @Test
    fun shortDashedLinesInARunAreListItems() {
        assertListOnSingleLines(
            listOf(
                "- Apples are red or green and grow on trees in the orchard",
                "\u2013 Bananas are yellow and grow in bunches in warm countries",
                "\u2014 Cherries are small and red and they grow on cherry trees",
            )
        )
    }

    @Test
    fun aSingleDashedLineIsNotAListItem() {
        val page = analyze(lines(listOf("- Apples are red or green and grow on trees in the orchard")).body(760f - 2 * LINE_GAP).build())
        assertTrue(page.blocks.none { it.isListItem })
    }

    @Test
    fun dialogueParagraphsAreNotListItems() {
        val dialogue = listOf(
            listOf(
                "\u2014 I never once saw the light go out, said the keeper, not in",
                "all the winters I kept it, and I kept it for nine of them now.",
            ),
            listOf(
                "\u2014 Then who wrote the entry for the night the Mary Rose went",
                "down off the point, asked the inspector, turning the page over.",
            ),
            listOf(
                "\u2014 Nobody did, he said, and the inspector closed the ledger and",
                "went down the stair without another word to the keeper at all.",
            ),
        )
        val builder = StructuredPageMetricsBuilder()
        var baseline = 760f
        for (paragraph in dialogue) {
            for (line in paragraph) {
                builder.textLine(line, 72f, baseline)
                baseline -= LINE_GAP
            }
        }
        val page = analyze(builder.build())
        assertEquals(dialogue.size, page.blocks.size)
        assertTrue(page.blocks.none { it.isListItem })
        assertEquals(dialogue.joinToString("\n\n") { it.joinToString(" ") }, page.plainText())
    }

    @Test
    fun aLongDialogueParagraphBreaksARunOfShortDashedLines() {
        val builder = lines(listOf("- Apples are red or green and grow on trees in the orchard"))
        builder.textLine("\u2014 I never once saw the light go out, said the keeper, not in", 72f, 760f - LINE_GAP)
        builder.textLine("all the winters I kept it, and I kept it for nine of them now.", 72f, 760f - 2 * LINE_GAP)
        builder.textLine("- Bananas are yellow and grow in bunches in warm countries", 72f, 760f - 3 * LINE_GAP)
        val page = analyze(builder.build())
        assertEquals(3, page.blocks.size)
        assertTrue(page.blocks.none { it.isListItem })
    }

    @Test
    fun bulletsAndNumbersNeedNoRun() {
        val page = analyze(lines(listOf("• Apples are red or green and grow on trees in the orchard")).body(760f - 2 * LINE_GAP).build())
        assertTrue(page.blocks.first().isListItem)
    }

    @Test
    fun theMarkerIsTheListStartWithItsSpace() {
        assertEquals("• ", TextModeTextFormatter.listMarker("• Apples"))
        assertEquals("12. ", TextModeTextFormatter.listMarker("12. Sign the ledger"))
        assertEquals("(c) ", TextModeTextFormatter.listMarker("(c) Keep the lens"))
        assertEquals("\u2014 ", TextModeTextFormatter.listMarker("\u2014 Then who wrote it"))
        assertEquals(null, TextModeTextFormatter.listMarker("The keeper wrote"))
    }

    private companion object {
        const val LINE_GAP = 12f
    }
}
