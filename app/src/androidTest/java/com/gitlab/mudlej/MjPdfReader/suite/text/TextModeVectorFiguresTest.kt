// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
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
class TextModeVectorFiguresTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val text = TextModeRobot()
    private val figures = TextFigures(text)

    @Test
    @TestId("TXT-88")
    fun aVectorBarChartIsOneFigureAndItsAxisLabelsLeaveTheText() {
        TextFixtures.launchReader(FigureFixtures.VECTORS).use {
            text.enterFromReader()
            val snapshot = figures.awaitFigures(FigureFixtures.VECTOR_CHART_PAGE, 1)
            val page = snapshot.pageText.toString()

            assertEquals("the bar chart must be one figure mark", 1, figures.figureMarks(page))
            TextModeFiguresTest.assertInOrder(
                page,
                FigureFixtures.VECTOR_CHART_BEFORE,
                TextModeFiguresTest.OBJECT_MARK,
                FigureFixtures.VECTOR_CHART_CAPTION,
                FigureFixtures.VECTOR_CHART_AFTER,
            )
            TextModeFiguresTest.assertOwnLine(page)
            assertLabelsAbsent(page)
            TextModeFiguresTest.assertAspect(
                snapshot.figures.single(),
                FigureFixtures.VECTOR_CHART_WIDTH_POINTS,
                FigureFixtures.VECTOR_CHART_HEIGHT_POINTS,
                "the chart figure must keep the aspect of the framed chart",
            )

            text.finish()
        }
    }

    @Test
    @TestId("TXT-89")
    fun aRuledTableWithTextCellsIsNoFigureAndKeepsItsText() {
        TextFixtures.launchReader(FigureFixtures.VECTORS).use {
            text.enterFromReader()
            figures.scrollToPage(FigureFixtures.VECTOR_TABLE_PAGE)
            val snapshot = text.awaitPageText(FigureFixtures.VECTOR_TABLE_PAGE)
            val page = snapshot.pageText.toString()

            assertTrue("a ruled table must not be a figure", snapshot.figures.isEmpty())
            assertEquals("a ruled table must leave no figure mark", 0, figures.figureMarks(page))
            for (cell in FigureFixtures.VECTOR_TABLE_CELLS) {
                assertTrue("the table cell \"$cell\" must stay in the text: ${CapturedReflow.literal(page)}", page.contains(cell))
            }
            TextModeFiguresTest.assertInOrder(
                page,
                FigureFixtures.VECTOR_TABLE_BEFORE,
                FigureFixtures.VECTOR_TABLE_CELLS.first(),
                FigureFixtures.VECTOR_TABLE_AFTER,
            )

            text.finish()
        }
    }

    @Test
    @TestId("TXT-90")
    fun aBoxedParagraphOfProseStaysTextAndIsNoFigure() {
        TextFixtures.launchReader(FigureFixtures.VECTORS).use {
            text.enterFromReader()
            figures.scrollToPage(FigureFixtures.VECTOR_BOXED_PAGE)
            val snapshot = text.awaitPageText(FigureFixtures.VECTOR_BOXED_PAGE)
            val page = snapshot.pageText.toString()

            assertTrue("a boxed paragraph must not be a figure", snapshot.figures.isEmpty())
            assertEquals("a boxed paragraph must leave no figure mark", 0, figures.figureMarks(page))
            TextModeFiguresTest.assertInOrder(
                page,
                FigureFixtures.VECTOR_BOXED_BEFORE,
                FigureFixtures.VECTOR_BOXED_TEXT,
                FigureFixtures.VECTOR_BOXED_AFTER,
            )

            text.finish()
        }
    }

    @Test
    @TestId("TXT-91")
    fun showImagesOffPutsTheChartLabelsBackInTheText() {
        TextFixtures.launchReader(FigureFixtures.VECTORS).use {
            text.enterFromReader()
            val shown = figures.awaitFigures(FigureFixtures.VECTOR_CHART_PAGE, 1).pageText.toString()
            assertLabelsAbsent(shown)

            figures.showControls(FigureFixtures.VECTOR_CHART_PAGE)
            text.openTypographySheet()
            text.setSheetSwitch(R.id.showImagesSwitch, false)
            text.closeTypographySheet()

            val hidden = Await.untilValue(
                condition = "the chart page reloads without its figure",
                timeoutMs = Await.LONG_TIMEOUT_MS,
                read = { text.snapshot(FigureFixtures.VECTOR_CHART_PAGE) },
            ) { snapshot ->
                snapshot != null && snapshot.pageTextVisible && !snapshot.pageText.isNullOrBlank() &&
                    snapshot.figures.isEmpty() && figures.figureMarks(snapshot.pageText!!) == 0
            }!!.pageText.toString()

            for (label in FigureFixtures.VECTOR_CHART_LABELS) {
                assertTrue(
                    "with Show Images off the axis label \"$label\" must be back in the text: ${CapturedReflow.literal(hidden)}",
                    hidden.contains(label),
                )
            }
            TextModeFiguresTest.assertInOrder(
                hidden,
                FigureFixtures.VECTOR_CHART_BEFORE,
                FigureFixtures.VECTOR_CHART_CAPTION,
                FigureFixtures.VECTOR_CHART_AFTER,
            )

            text.finish()
        }
    }

    private fun assertLabelsAbsent(page: String) {
        for (label in FigureFixtures.VECTOR_CHART_LABELS) {
            assertFalse(
                "the axis label \"$label\" must leave the text with the chart: ${CapturedReflow.literal(page)}",
                page.contains(label),
            )
        }
        val lines = page.split('\n').map { it.trim() }
        for (tick in FigureFixtures.VECTOR_CHART_TICKS) {
            assertFalse("the tick label \"$tick\" must not stand as a line of its own", lines.contains(tick))
        }
    }
}
