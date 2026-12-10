// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.LONG)
class TextModeTurnedTextTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val text = TextModeRobot()
    private val figures = TextFigures(text)

    @Test
    @TestId("TXT-92")
    fun aPageTurnedByRotate90ReadsUprightWithItsHeadingFigureAndHiddenHeader() {
        assertTurnedDocument(FigureFixtures.TURNED_90)
    }

    @Test
    @TestId("TXT-93")
    fun aPageTurnedByRotate270ReadsUprightWithItsHeadingFigureAndHiddenHeader() {
        assertTurnedDocument(FigureFixtures.TURNED_270)
    }

    private fun assertTurnedDocument(fixture: String) {
        TextFixtures.launchReader(fixture).use {
            text.enterFromReader()
            for (pageIndex in 0 until FigureFixtures.TURNED_PAGES) {
                figures.scrollToPage(pageIndex)
                val hasFigure = pageIndex == 0
                val snapshot = if (hasFigure) figures.awaitFigures(pageIndex, 1) else text.awaitPageText(pageIndex)
                val page = snapshot.pageText!!
                val heading = FigureFixtures.TURNED_HEADINGS[pageIndex]
                val (first, second) = FigureFixtures.turnedParagraphs(pageIndex)
                val middle = if (hasFigure) TextModeFiguresTest.OBJECT_MARK + TextSpans.BLOCK_SEPARATOR else ""
                val expected = heading + TextSpans.BLOCK_SEPARATOR + first + TextSpans.BLOCK_SEPARATOR + middle + second

                assertEquals(
                    "$fixture page ${pageIndex + 1} must read upright, left to right, in order, with the header hidden",
                    expected,
                    page.toString().trim(),
                )
                assertFalse(
                    "the running header must be hidden on page ${pageIndex + 1}",
                    page.contains(FigureFixtures.TURNED_HEADER),
                )
                TextSpans.assertHeading(page, heading, TextSpans.LEVEL_ONE_SIZE)
                TextSpans.assertNotHeading(page, first)
                if (hasFigure) {
                    val figure = snapshot.figures.single()
                    TextModeFiguresTest.assertAspect(
                        figure,
                        FigureFixtures.TURNED_FIGURE_WIDTH_POINTS,
                        FigureFixtures.TURNED_FIGURE_HEIGHT_POINTS,
                        "the image shown upright 240 by 150 pt on the turned page",
                    )
                    assertEquals(
                        "the figure must show the image upright, as the reader shows it " +
                            "(top left, top right, bottom left, bottom right)",
                        FigureFixtures.UPRIGHT_QUADRANTS,
                        figures.quadrantColours(figures.drawnFigure(pageIndex, 0)),
                    )
                } else {
                    assertEquals("page ${pageIndex + 1} has no image", 0, snapshot.figures.size)
                }
            }
            text.finish()
        }
    }
}
