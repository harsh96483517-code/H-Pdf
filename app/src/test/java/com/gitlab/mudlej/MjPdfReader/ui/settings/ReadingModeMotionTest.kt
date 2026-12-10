// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import com.gitlab.mudlej.MjPdfReader.data.ReadingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingModeMotionTest {

    private val cycle = ReadingModeMotion.CYCLE_PAGES.toFloat()

    @Test fun everyLoopTakesTwoToThreeSeconds() {
        ReadingMode.entries.forEach { mode ->
            val millis = ReadingModeMotion.loopMillis(mode)
            assertTrue("$mode loops in $millis ms", millis in 2_000L..3_000L)
        }
    }

    @Test fun continuousDualPageAndHorizontalMoveAtAConstantSpeed() {
        listOf(ReadingMode.CONTINUOUS, ReadingMode.DUAL_PAGE, ReadingMode.HORIZONTAL).forEach { mode ->
            for (step in 0..40) {
                val value = step * cycle / 40
                assertEquals("$mode at $value", value, ReadingModeMotion.position(mode, value), EPSILON)
            }
        }
    }

    @Test fun singlePageRestsThenSnapsToTheNextPageWithAShortEase() {
        val mode = ReadingMode.SINGLE_PAGE
        assertEquals(0f, ReadingModeMotion.position(mode, 0f), EPSILON)
        assertEquals(0f, ReadingModeMotion.position(mode, 0.7f), EPSILON)
        assertEquals(1f, ReadingModeMotion.position(mode, 1f), EPSILON)
        val moving = (0..100).map { it / 100f }.filter {
            val position = ReadingModeMotion.position(mode, it)
            position > EPSILON && position < 1f - EPSILON
        }
        assertTrue("the snap takes under a third of the loop, it takes ${moving.size} of 100", moving.size < 33)
        assertTrue(
            "the snap decelerates, so it covers over half the way in its first third",
            ReadingModeMotion.position(mode, 0.78f + 0.22f / 3) > 0.5f,
        )
    }

    @Test fun positionsNeverMoveBackwardWithinACycle() {
        ReadingMode.entries.forEach { mode ->
            var previous = ReadingModeMotion.position(mode, 0f)
            for (step in 1..400) {
                val position = ReadingModeMotion.position(mode, step * cycle / 400)
                assertTrue("$mode moved back at step $step", position >= previous - EPSILON)
                previous = position
            }
        }
    }

    @Test fun everyModeLoopsWithoutAJump() {
        ReadingMode.entries.forEach { mode ->
            for (page in 1..ReadingModeMotion.CYCLE_PAGES) {
                val before = ReadingModeMotion.position(mode, page - 1e-4f)
                val after = ReadingModeMotion.position(mode, page.toFloat())
                assertEquals("$mode around page $page", after, before, 1e-2f)
            }
            assertEquals(
                "$mode ends the cycle on a page that looks like the first",
                0,
                ReadingModeMotion.variant(ReadingModeMotion.position(mode, cycle).toInt()),
            )
        }
    }

    @Test fun stillFramesShowTheIdeaOfEachMode() {
        assertEquals(0f, ReadingModeMotion.stillPosition(ReadingMode.SINGLE_PAGE), EPSILON)
        listOf(ReadingMode.CONTINUOUS, ReadingMode.DUAL_PAGE, ReadingMode.HORIZONTAL).forEach { mode ->
            val still = ReadingModeMotion.stillPosition(mode)
            assertTrue("$mode stops between two pages so both show", still > 0.2f && still < 0.8f)
        }
    }

    @Test fun pageVariantsRepeatForNegativeAndPositivePages() {
        assertEquals(3, ReadingModeMotion.variant(-1))
        assertEquals(0, ReadingModeMotion.variant(ReadingModeMotion.PAGE_VARIANTS))
        assertEquals(1, ReadingModeMotion.variant(5))
    }

    private companion object {
        const val EPSILON = 1e-4f
    }
}
