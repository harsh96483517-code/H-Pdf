// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import android.graphics.Color
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeFigureSnapshot
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModePageSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class TextModeFiguresTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val text = TextModeRobot()
    private val figures = TextFigures(text)

    @Test
    @TestId("TXT-70")
    fun aFigureShowsBetweenItsParagraphsAndItsBitmapLoads() {
        TextFixtures.launchReader(FigureFixtures.BETWEEN_PARAGRAPHS).use {
            text.enterFromReader()
            val snapshot = figures.awaitFigures(0, 1)
            val page = snapshot.pageText.toString()

            assertEquals("page 1 must carry exactly one figure mark, it reads: ${literal(page)}", 1, figures.figureMarks(page))
            assertInOrder(page, FigureFixtures.BETWEEN_BEFORE, OBJECT_MARK, FigureFixtures.BETWEEN_AFTER)
            assertOwnLine(page)
            assertAspect(snapshot.figures.single(), FigureFixtures.BETWEEN_WIDTH_POINTS, FigureFixtures.BETWEEN_HEIGHT_POINTS)
            assertEquals("the figure belongs to page index 0", 0, snapshot.figures.single().pageIndex)

            figures.scrollToPage(1)
            val second = text.awaitFirstVisiblePage(2)
            assertTrue("page 2 has no image and must show no figure", second.figures.isEmpty())
            assertEquals(
                "page 2 must carry no figure mark",
                0,
                figures.figureMarks(second.pageText.toString()),
            )

            text.finish()
        }
    }

    @Test
    @TestId("TXT-71")
    fun aFigureInTheRightColumnStaysInItsColumn() {
        TextFixtures.launchReader(FigureFixtures.TWO_COLUMNS).use {
            text.enterFromReader()
            val snapshot = figures.awaitFigures(0, 1)
            val page = snapshot.pageText.toString()

            assertInOrder(
                page,
                FigureFixtures.COLUMN_LEFT_FIRST,
                FigureFixtures.COLUMN_LEFT_SECOND,
                FigureFixtures.COLUMN_RIGHT_BEFORE,
                OBJECT_MARK,
                FigureFixtures.COLUMN_RIGHT_AFTER,
            )
            assertOwnLine(page)

            text.finish()
        }
    }

    @Test
    @TestId("TXT-72")
    fun aSlicedImageIsOneFigure() {
        TextFixtures.launchReader(FigureFixtures.SLICED).use {
            text.enterFromReader()
            val snapshot = figures.awaitFigures(0, 1)
            val page = snapshot.pageText.toString()

            assertEquals("ten touching slices must show as one figure mark", 1, figures.figureMarks(page))
            assertInOrder(page, FigureFixtures.SLICED_BEFORE, OBJECT_MARK, FigureFixtures.SLICED_AFTER)
            assertAspect(snapshot.figures.single(), FigureFixtures.SLICED_WIDTH_POINTS, FigureFixtures.SLICED_HEIGHT_POINTS)

            text.finish()
        }
    }

    @Test
    @TestId("TXT-73")
    fun tinyDecorationsAreNoFigures() {
        TextFixtures.launchReader(FigureFixtures.TINY_DECORATION).use {
            text.enterFromReader()
            val snapshot = text.awaitPageText(0)
            val page = snapshot.pageText.toString()

            assertTrue("both paragraphs must show, the page reads: ${literal(page)}", page.contains(FigureFixtures.TINY_FIRST))
            assertTrue("both paragraphs must show, the page reads: ${literal(page)}", page.contains(FigureFixtures.TINY_SECOND))
            assertEquals("images under 5% of the page must leave no figure mark", 0, figures.figureMarks(page))
            assertTrue("images under 5% of the page must show no figure", snapshot.figures.isEmpty())

            text.finish()
        }
    }

    @Test
    @TestId("TXT-74")
    @TestDuration(DurationCategory.LONG)
    fun aRepeatingLogoIsHiddenWithHeadersHiddenAndShownWithTheSwitchOff() {
        TextFixtures.launchReader(FigureFixtures.REPEATING_LOGO).use {
            text.enterFromReader()

            for (pageIndex in 0 until FigureFixtures.REPEATING_LOGO_PAGES) {
                val expected = if (pageIndex == FigureFixtures.REPEATING_PHOTO_PAGE) 1 else 0
                val snapshot = figuresOnPage(pageIndex, expected)
                assertEquals(
                    "with Hide Page Headers and Footers on, page ${pageIndex + 1} must show only its own photograph",
                    expected,
                    figures.figureMarks(snapshot.pageText.toString()),
                )
            }

            figures.scrollToPage(0)
            figures.showControls(0)
            text.openTypographySheet()
            text.setSheetSwitch(R.id.hidePageHeadersAndFootersSwitch, false)
            text.closeTypographySheet()

            for (pageIndex in 0 until FigureFixtures.REPEATING_LOGO_PAGES) {
                val expected = if (pageIndex == FigureFixtures.REPEATING_PHOTO_PAGE) 2 else 1
                val snapshot = figuresOnPage(pageIndex, expected)
                assertEquals(
                    "with Hide Page Headers and Footers off, page ${pageIndex + 1} must show the logo too",
                    expected,
                    figures.figureMarks(snapshot.pageText.toString()),
                )
                assertTrue(
                    "the logo must come first on page ${pageIndex + 1}, it sits above the text",
                    snapshot.pageText.toString().trimStart().startsWith(OBJECT_MARK),
                )
            }

            text.finish()
        }
    }

    @Test
    @TestId("TXT-75")
    fun aFigureOnARotatedPageKeepsItsAspectAndTurnsWithThePage() {
        TextFixtures.launchReader(FigureFixtures.ROTATED).use {
            text.enterFromReader()

            val expectations = listOf(FigureFixtures.ROTATE_90_QUADRANTS, FigureFixtures.ROTATE_270_QUADRANTS)
            for (pageIndex in 0 until FigureFixtures.ROTATED_PAGES) {
                val snapshot = figuresOnPage(pageIndex, 1)
                assertAspect(
                    snapshot.figures.single(),
                    FigureFixtures.ROTATED_HEIGHT_POINTS,
                    FigureFixtures.ROTATED_WIDTH_POINTS,
                    "a quarter turned page shows its 300 by 150 pt image 150 wide and 300 tall",
                )
                val crop = figures.drawnFigure(pageIndex, 0)
                assertEquals(
                    "the quadrants of the figure on page ${pageIndex + 1} must turn with the page " +
                        "(top left, top right, bottom left, bottom right)",
                    expectations[pageIndex],
                    figures.quadrantColours(crop),
                )
            }

            text.finish()
        }
    }

    @Test
    @TestId("TXT-76")
    fun aFigureOnACropBoxOffsetPageShowsTheRightContent() {
        TextFixtures.launchReader(FigureFixtures.CROP_OFFSET).use {
            text.enterFromReader()
            val snapshot = figures.awaitFigures(0, 1)
            val page = snapshot.pageText.toString()

            assertEquals("the image outside the crop box must not be a figure", 1, figures.figureMarks(page))
            assertInOrder(page, FigureFixtures.CROP_BEFORE, OBJECT_MARK, FigureFixtures.CROP_AFTER)
            assertAspect(snapshot.figures.single(), FigureFixtures.CROP_WIDTH_POINTS, FigureFixtures.CROP_HEIGHT_POINTS)
            assertEquals(
                "the crop must show the four quadrants upright (top left, top right, bottom left, bottom right)",
                FigureFixtures.UPRIGHT_QUADRANTS,
                figures.quadrantColours(figures.drawnFigure(0, 0)),
            )

            text.finish()
        }
    }

    @Test
    @TestId("TXT-99")
    fun everyPageOfAScannedDocumentShowsItsScanWithPageHeadersHidden() {
        TextFixtures.launchReader(TextFixtures.SCANNED).use {
            text.enterFromReader()
            text.dismissImagesOnlyNotice()
            for (position in 0 until SCANNED_PAGES_CHECKED) {
                val snapshot = figures.awaitFigures(position, 1)
                assertEquals(
                    "page ${position + 1} of the scanned document must show its scan as one figure",
                    1,
                    figures.figureMarks(snapshot.pageText.toString()),
                )
                assertNotEquals(
                    "page ${position + 1} must not show the empty page message",
                    View.VISIBLE,
                    text.onItem(position) { it.findViewById<View>(R.id.pageMessage).visibility },
                )
            }

            text.finish()
        }
    }

    @Test
    @TestId("TXT-77")
    fun aScannedPageShowsOneFigureAndNoEmptyPageMessage() {
        TextFixtures.launchReader(FigureFixtures.SCAN).use {
            text.enterFromReader()
            text.dismissImagesOnlyNotice()
            val snapshot = figures.awaitFigures(0, 1)

            assertTrue("the page text holding the figure must be visible", snapshot.pageTextVisible)
            assertNotEquals(
                "the empty page message must not show for a scan with Show Images on",
                View.VISIBLE,
                text.onItem(0) { it.findViewById<View>(R.id.pageMessage).visibility },
            )
            assertEquals("the scan must be one figure", 1, figures.figureMarks(snapshot.pageText.toString()))
            assertAspect(snapshot.figures.single(), FigureFixtures.SCAN_WIDTH_POINTS, FigureFixtures.SCAN_HEIGHT_POINTS)

            val crop = figures.drawnFigure(0, 0)
            var dark = 0
            var light = 0
            val step = 4
            for (y in 0 until crop.height step step) {
                for (x in 0 until crop.width step step) {
                    val luminance = Color.red(crop.getPixel(x, y))
                    if (luminance < DARK_LEVEL) dark++
                    if (luminance > LIGHT_LEVEL) light++
                }
            }
            val total = (crop.width / step + 1) * (crop.height / step + 1)
            assertTrue("the rendered scan must show its dark text bars, $dark of $total samples are dark", dark > total / 20)
            assertTrue("the rendered scan must show its light paper, $light of $total samples are light", light > total / 3)

            text.finish()
        }
    }

    @Test
    @TestId("TXT-78")
    fun aBackgroundImageUnderTextIsNoFigure() {
        TextFixtures.launchReader(FigureFixtures.BACKGROUND).use {
            text.enterFromReader()
            val snapshot = figures.awaitFigures(0, 1)
            val page = snapshot.pageText.toString()

            assertEquals("only the photograph may be a figure, not the page background", 1, figures.figureMarks(page))
            assertInOrder(page, FigureFixtures.BACKGROUND_BEFORE, OBJECT_MARK, FigureFixtures.BACKGROUND_AFTER)
            assertAspect(
                snapshot.figures.single(),
                FigureFixtures.BACKGROUND_WIDTH_POINTS,
                FigureFixtures.BACKGROUND_HEIGHT_POINTS,
            )

            text.finish()
        }
    }

    private fun figuresOnPage(pageIndex: Int, count: Int): TextModePageSnapshot {
        figures.scrollToPage(pageIndex)
        return figures.awaitFigures(pageIndex, count)
    }

    companion object {
        const val OBJECT_MARK = FigureFixtures.OBJECT_REPLACEMENT.toString()
        private const val ASPECT_TOLERANCE = 0.02f
        private const val DARK_LEVEL = 120
        private const val LIGHT_LEVEL = 200
        private const val SCANNED_PAGES_CHECKED = 2

        fun literal(value: String): String = CapturedReflow.literal(value)

        fun assertInOrder(page: String, vararg parts: String) {
            var from = 0
            for (part in parts) {
                val at = page.indexOf(part, from)
                assertTrue(
                    "${CapturedReflow.literal(part)} must follow the parts before it, the page reads: " +
                        CapturedReflow.literal(page),
                    at >= 0,
                )
                from = at + part.length
            }
        }

        fun assertOwnLine(page: String) {
            val at = page.indexOf(OBJECT_MARK)
            assertTrue("the page must carry a figure mark", at >= 0)
            assertTrue(
                "the figure must start its own line, the page reads: ${CapturedReflow.literal(page)}",
                at == 0 || page[at - 1] == '\n',
            )
            assertTrue(
                "the figure must end its own line, the page reads: ${CapturedReflow.literal(page)}",
                at == page.length - 1 || page[at + 1] == '\n',
            )
        }

        fun assertAspect(
            figure: TextModeFigureSnapshot,
            widthPoints: Float,
            heightPoints: Float,
            message: String = "the figure must keep the aspect of its region",
        ) {
            val expected = heightPoints / widthPoints
            val actual = figure.heightPx.toFloat() / figure.widthPx
            assertTrue(
                "$message: expected height to width $expected, got ${figure.heightPx} by ${figure.widthPx} px " +
                    "($actual)",
                abs(actual - expected) <= expected * ASPECT_TOLERANCE,
            )
        }
    }
}
