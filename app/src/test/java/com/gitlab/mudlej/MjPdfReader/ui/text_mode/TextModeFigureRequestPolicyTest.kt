// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextModeFigureRequestPolicyTest {

    private val megabyte = 1024L * 1024L

    private fun slot(top: Int, height: Int = 600, bytes: Long = 7 * megabyte) = TextModeFigureSlot(top, top + height, bytes)

    private fun choose(slots: List<TextModeFigureSlot>, budget: Long = 32 * megabyte) =
        TextModeFigureGeometry.chooseFigures(slots, 0, 2000, 2000, budget)

    @Test
    fun visibleFiguresComeFirstThenTheNearestOffscreenOnes() {
        val slots = listOf(slot(-2500), slot(2600), slot(100), slot(-700), slot(1500))
        assertEquals(listOf(2, 4, 3, 1, 0), choose(slots, 100 * megabyte))
    }

    @Test
    fun figuresBeyondOneViewportAreNotRequested() {
        val slots = listOf(slot(100), slot(4100), slot(-2700))
        assertEquals(listOf(0), choose(slots))
    }

    @Test
    fun aLongPageWithMoreFigureBytesThanTheCacheStaysWithinTheBudget() {
        val slots = (0 until 10).map { slot(-1800 + it * 650) }
        val chosen = choose(slots)
        val bytes = chosen.sumOf { slots[it].bytes }
        assertTrue("chosen $bytes bytes", bytes <= 32 * megabyte)
        assertEquals(4, chosen.size)
        assertTrue("the visible figures win", chosen.all { slots[it].bottom > 0 && slots[it].top < 2000 })
    }

    @Test
    fun theSameScrollPositionAlwaysWantsTheSameFigures() {
        val slots = (0 until 10).map { slot(-1800 + it * 650) }
        assertEquals(choose(slots), choose(slots))
    }

    @Test
    fun aFigureThatDoesNotFitStopsTheList() {
        val slots = listOf(slot(0, bytes = 20 * megabyte), slot(700, bytes = 20 * megabyte), slot(1400, bytes = megabyte))
        assertEquals(listOf(0), choose(slots))
    }

    @Test
    fun noSlotsGiveNoRequests() {
        assertEquals(emptyList<Int>(), choose(emptyList()))
        assertEquals(emptyList<Int>(), choose(listOf(slot(100)), 0))
    }
}
