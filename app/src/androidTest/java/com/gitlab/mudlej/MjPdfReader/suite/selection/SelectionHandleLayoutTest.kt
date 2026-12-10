// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.selection

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.LayoutPasses
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class SelectionHandleLayoutTest : SelectionTestCase() {

    @Test
    @TestId("SEL-77")
    fun draggingAHandleAcrossLinesDoesNotLayOutTheReaderScreen() {
        openLatin { _, page ->
            driver.longPressWord(page, "quick")
            SelectionCard.awaitShown()
            val projection = driver.projection(page.pageIndex)
            val flipLine = flipLineOf(state().viewHeight!!)
            val firstTop = lineRect(page, projection, 0).top
            val targets = listOf(1, 5, 7, 4)
            targets.forEach { line ->
                val centre = (firstTop + lineRect(page, projection, line).bottom) / 2f
                assertTrue(
                    "a selection down to line $line centres at $centre, which must stay above the card flip " +
                        "line $flipLine for this test to hold the card still",
                    centre < flipLine - FLIP_MARGIN_PX,
                )
            }
            val caretAfter = { line: Int -> SelectionTargets.caretJustAfter(page, page.lineRange(line), projection) }

            val drag = driver.beginCaretDrag(SelectionHandle.END)
            drag.moveCaretTo(caretAfter(targets[0]))
            TestEnvironment.waitForIdleSync()
            val biasBefore = SelectionCard.verticalBias()

            val layouts = LayoutPasses.start()
            drag.moveCaretTo(caretAfter(targets[1]))
            drag.moveCaretTo(caretAfter(targets[2]))
            val deepest = drag.state().selectionEnd!!
            drag.moveCaretTo(caretAfter(targets[3]))
            val counted = layouts.stop()
            val biasAfter = SelectionCard.verticalBias()
            drag.release()

            assertTrue(
                "the drag must reach line ${targets[2]}, which starts at ${page.lineRange(targets[2]).first}, " +
                    "but the end reads $deepest",
                deepest > page.lineRange(targets[2]).first,
            )
            assertEquals("the card must not move between top and bottom", biasBefore, biasAfter)
            assertEquals(
                "dragging a handle across lines laid the reader screen out again: ${counted.describe()}",
                0,
                counted.passes,
            )
        }
    }

    @Test
    @TestId("SEL-78")
    fun draggingAHandleAcrossTheCardFlipLaysTheReaderScreenOutOncePerFlip() {
        openLatin { _, page ->
            val last = page.lastTextLineIndex()
            val resting = state()
            val viewHeight = resting.viewHeight!!
            val flipLine = flipLineOf(viewHeight)
            val restingProjection = driver.projection(page.pageIndex)
            val restingCentre = lineRect(page, restingProjection, last).centerY()
            val zoom = resting.zoom!! * (viewHeight * LAST_LINE_VIEW_FRACTION) / restingCentre
            SelectionScroll.apply(reader, zoom, 0f, 0f)

            val projection = driver.projection(page.pageIndex)
            val lastRect = lineRect(page, projection, last)
            assertTrue(
                "at zoom $zoom the last line must sit below the flip line $flipLine and on screen, it reads $lastRect",
                lastRect.top > flipLine + FLIP_MARGIN_PX && lastRect.bottom < viewHeight,
            )
            val centreTo = { line: Int -> (lineRect(page, projection, line).top + lastRect.bottom) / 2f }
            val near = (last - 1 downTo 0).firstOrNull { centreTo(it) > flipLine + FLIP_MARGIN_PX }
                ?: throw AssertionError("no line above the last keeps the selection below the flip line $flipLine")
            val far = (near - 1 downTo 0).firstOrNull { centreTo(it) < flipLine - FLIP_MARGIN_PX }
                ?: throw AssertionError("no line above $near brings the selection above the flip line $flipLine")
            val caretBefore = { line: Int ->
                SelectionTargets.caretJustBefore(page, page.rangeOfWordOnLine(line, 0), projection)
            }

            driver.longPressRange(page, page.rangeOfWordOnLine(last, 0))
            SelectionCard.awaitShown()
            val drag = driver.beginCaretDrag(SelectionHandle.START)
            drag.moveCaretTo(caretBefore(near))
            TestEnvironment.waitForIdleSync()
            val biasNear = SelectionCard.verticalBias()

            val layouts = LayoutPasses.start()
            drag.moveCaretTo(caretBefore(far))
            TestEnvironment.waitForIdleSync()
            val biasFar = SelectionCard.verticalBias()
            val startFar = drag.state().selectionStart!!
            drag.moveCaretTo(caretBefore(near))
            val counted = layouts.stop()
            val biasBack = SelectionCard.verticalBias()
            drag.release()

            assertTrue(
                "the start must reach line $far, which starts at ${page.lineRange(far).first}, but reads $startFar",
                startFar <= page.rangeOfWordOnLine(far, 0).first,
            )
            assertNotEquals("crossing the flip line must move the card to the other edge", biasNear, biasFar)
            assertEquals("crossing back must return the card to where it was", biasNear, biasBack)
            assertTrue(
                "two flips may cost one layout each, but the drag cost ${counted.describe()}",
                counted.passes <= FLIPS,
            )
        }
    }

    private fun lineRect(page: SelectionPageText, projection: SelectionProjection, line: Int) =
        projection.toViewRect(page.boundsOf(page.lineRange(line)))

    private fun flipLineOf(viewHeight: Int): Float = viewHeight * CARD_FLIP_FRACTION

    private companion object {
        const val CARD_FLIP_FRACTION = 0.65f
        const val FLIP_MARGIN_PX = 24f
        const val LAST_LINE_VIEW_FRACTION = 0.8f
        const val FLIPS = 2
    }
}
