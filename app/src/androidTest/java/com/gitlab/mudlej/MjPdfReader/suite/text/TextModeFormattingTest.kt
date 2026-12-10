// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import android.graphics.Typeface
import android.text.style.TypefaceSpan
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class TextModeFormattingTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val text = TextModeRobot()

    @Test
    @TestId("TXT-54")
    @TestDuration(DurationCategory.SHORT)
    fun aHeadingScaledByTheTextMatrixRendersAsAHeading() {
        TextFixtures.launchReader(TextFixtures.MATRIX_HEADING).use {
            text.enterFromReader()

            val page = text.pageSpanned(0)
            TextSpans.assertHeading(page, TextFixtures.MATRIX_HEADING_LEVEL_ONE, TextSpans.LEVEL_ONE_SIZE)
            TextSpans.assertHeading(page, TextFixtures.MATRIX_HEADING_LEVEL_TWO, TextSpans.LEVEL_TWO_SIZE)
            TextSpans.assertNotHeading(page, BODY_OPENING)

            text.finish()
        }
    }

    @Test
    @TestId("TXT-55")
    fun aLineMatchingAnOutlineEntryRendersAsAHeadingOfTheOutlineLevel() {
        TextFixtures.launchReader(TextFixtures.OUTLINE_HEADING).use {
            text.enterFromReader()

            val pageOne = text.pageSpanned(TextFixtures.OUTLINE_HEADING_LEVEL_ONE_PAGE)
            TextSpans.assertHeading(pageOne, TextFixtures.OUTLINE_HEADING_LEVEL_ONE, TextSpans.LEVEL_ONE_SIZE)
            assertTrue(
                "page one must open with the level 1 outline heading, it reads: " +
                    CapturedReflow.literal(pageOne.toString().take(PREVIEW)),
                pageOne.toString().startsWith(TextFixtures.OUTLINE_HEADING_LEVEL_ONE + TextSpans.BLOCK_SEPARATOR),
            )
            TextSpans.assertNotHeading(pageOne, BODY_OPENING)

            text.goToPage(TextFixtures.OUTLINE_HEADING_LEVEL_TWO_PAGE + 1)
            val pageTwo = text.pageSpanned(TextFixtures.OUTLINE_HEADING_LEVEL_TWO_PAGE)
            TextSpans.assertHeading(pageTwo, TextFixtures.OUTLINE_HEADING_LEVEL_TWO, TextSpans.LEVEL_TWO_SIZE)
            assertFalse(
                "the level 2 outline heading sits between two paragraphs, so page two must not open with it, " +
                    "it reads: " + CapturedReflow.literal(pageTwo.toString().take(PREVIEW)),
                pageTwo.toString().startsWith(TextFixtures.OUTLINE_HEADING_LEVEL_TWO),
            )

            text.finish()
        }
    }

    @Test
    @TestId("TXT-56")
    @TestDuration(DurationCategory.SHORT)
    fun aMonoFontWithoutTheFixedPitchFlagRendersAsACodeBlock() {
        TextFixtures.launchReader(TextFixtures.MONO_UNFLAGGED).use {
            text.enterFromReader()

            val page = text.pageSpanned(0)
            val plain = page.toString()
            val first = TextFixtures.MONO_UNFLAGGED_CODE_LINES.first()
            val last = TextFixtures.MONO_UNFLAGGED_CODE_LINES.last()
            val start = plain.indexOf(first)
            val end = plain.indexOf(last)
            assertTrue(
                "the page must carry the code block, it reads: " + CapturedReflow.literal(plain),
                start >= 0 && end > start,
            )
            val blockEnd = end + last.length
            val block = plain.substring(start, blockEnd)

            val spanned = TextSpans.spanned(page)
            val monospace = TextSpans.covering(spanned, start until blockEnd, TypefaceSpan::class.java)
                .mapNotNull { it.family }
            assertTrue(
                "the code block must carry a monospace TypefaceSpan, it carries " +
                    TextSpans.describe(spanned, start until blockEnd),
                monospace.contains(TextSpans.MONOSPACE_FAMILY),
            )
            assertEquals(
                "the four code lines must not be joined, the block reads: " + CapturedReflow.literal(block),
                TextFixtures.MONO_UNFLAGGED_CODE_LINES.size - 1,
                block.count { it == '\n' },
            )
            val deepest = block.split("\n").firstOrNull { it.trim() == TextFixtures.MONO_UNFLAGGED_DEEPEST_CODE_LINE }
                ?: throw AssertionError(
                    "the block carries no line reading \"${TextFixtures.MONO_UNFLAGGED_DEEPEST_CODE_LINE}\", it " +
                        "reads: " + CapturedReflow.literal(block)
                )
            val indent = " ".repeat(TextFixtures.MONO_UNFLAGGED_CODE_INDENT_SPACES)
            assertTrue(
                "the deepest code line must begin with ${TextFixtures.MONO_UNFLAGGED_CODE_INDENT_SPACES} spaces, " +
                    "it reads: " + CapturedReflow.literal(deepest),
                deepest.startsWith(indent) && !deepest.startsWith("$indent "),
            )
            assertEquals(
                "only the code block may be monospace, the page carries monospace spans at " +
                    TextSpans.monospaceRanges(page),
                1,
                TextSpans.monospaceRanges(page).size,
            )

            text.finish()
        }
    }

    @Test
    @TestId("TXT-57")
    fun aDocumentSetEntirelyInAMonoFontJoinsParagraphsAndShowsNoCode() {
        TextFixtures.launchReader(TextFixtures.MONO_DOCUMENT).use {
            text.enterFromReader()

            for (position in 0 until TextFixtures.MONO_DOCUMENT_PAGES) {
                if (position > 0) text.goToPage(position + 1)
                val page = text.pageSpanned(position)
                val plain = page.toString().trim()

                assertTrue(
                    "page ${position + 1} of a mono dominant document must carry no monospace code span, it " +
                        "carries ${TextSpans.monospaceRanges(page)} and reads: " + CapturedReflow.literal(plain),
                    TextSpans.monospaceRanges(page).isEmpty(),
                )
                val paragraphs = plain.split(TextSpans.BLOCK_SEPARATOR)
                assertEquals(
                    "page ${position + 1} must reflow into exactly " +
                        "${TextFixtures.MONO_DOCUMENT_PARAGRAPHS_PER_PAGE} paragraphs, it reads: " +
                        CapturedReflow.literal(plain),
                    TextFixtures.MONO_DOCUMENT_PARAGRAPHS_PER_PAGE,
                    paragraphs.size,
                )
                paragraphs.forEachIndexed { index, paragraph ->
                    assertFalse(
                        "paragraph ${index + 1} of page ${position + 1} must carry no interior newline, it " +
                            "reads: " + CapturedReflow.literal(paragraph),
                        paragraph.contains("\n"),
                    )
                }
                if (position == 0) {
                    assertEquals(
                        "the first paragraph of page one must read as the joined source lines",
                        TextFixtures.MONO_DOCUMENT_PAGE_1_FIRST_PARAGRAPH,
                        paragraphs.first(),
                    )
                }
            }

            text.finish()
        }
    }

    @Test
    @TestId("TXT-58")
    @TestDuration(DurationCategory.SHORT)
    fun boldAndItalicWordsInsideAParagraphKeepTheirSpans() {
        TextFixtures.launchReader(TextFixtures.INLINE_STYLES).use {
            text.enterFromReader()

            val page = text.pageSpanned(0)
            val paragraph = TextSpans.rangeOf(page, TextFixtures.INLINE_STYLES_PARAGRAPH)
            TextSpans.assertOwnBlock(page, TextFixtures.INLINE_STYLES_PARAGRAPH)

            val expected = TextFixtures.INLINE_STYLES_BOLD.map { word ->
                styledRange(Typeface.BOLD, paragraph.first, word)
            } + TextFixtures.INLINE_STYLES_ITALIC.map { word ->
                styledRange(Typeface.ITALIC, paragraph.first, word)
            }
            assertEquals(
                "the page must carry exactly one bold span over each bold run and one italic span over each " +
                    "italic run, and no other style span, it carries " +
                    TextSpans.describe(TextSpans.spanned(page), 0 until page.length),
                expected.toSet(),
                TextSpans.styledRanges(page),
            )

            text.finish()
        }
    }

    @Test
    @TestId("TXT-62")
    @TestDuration(DurationCategory.SHORT)
    fun taggedHeadingsAtBodySizeRenderAsHeadings() {
        TextFixtures.launchReader(TextFixtures.TAGGED_HEADINGS).use {
            text.enterFromReader()

            val page = text.pageSpanned(0)
            TextSpans.assertHeading(page, TextFixtures.TAGGED_HEADING_LEVEL_ONE, TextSpans.LEVEL_ONE_SIZE)
            TextSpans.assertHeading(page, TextFixtures.TAGGED_HEADING_LEVEL_TWO, TextSpans.LEVEL_TWO_SIZE)
            assertTrue(
                "the page must open with the H1 heading, it reads: " +
                    CapturedReflow.literal(page.toString().take(PREVIEW)),
                page.toString().startsWith(TextFixtures.TAGGED_HEADING_LEVEL_ONE + TextSpans.BLOCK_SEPARATOR),
            )
            TextSpans.assertNotHeading(page, TAGGED_BODY_OPENING)

            text.finish()
        }
    }

    private fun styledRange(style: Int, paragraphStart: Int, word: String): TextSpans.StyledRange {
        val offset = TextFixtures.INLINE_STYLES_PARAGRAPH.indexOf(word)
        assertTrue("the fixture paragraph must contain ${CapturedReflow.literal(word)}", offset >= 0)
        return TextSpans.StyledRange(style, paragraphStart + offset, paragraphStart + offset + word.length)
    }

    private companion object {
        const val BODY_OPENING = "The keeper climbed the tower stair"
        const val TAGGED_BODY_OPENING = "A coaster from the north passed the point"
        const val PREVIEW = 160
    }
}
