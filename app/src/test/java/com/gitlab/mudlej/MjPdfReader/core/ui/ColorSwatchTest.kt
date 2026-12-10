// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorSwatchTest {

    @Test
    fun paletteColorsOnALightSurfaceAreDrawnWithoutAnEdge() {
        val surface = 0xFFFBF8FF.toInt()
        for (color in listOf(0xFFFFF176, 0xFFFFB74D, 0xFF81C784, 0xFF64B5F6, 0xFFF06292, 0xFFB39DDB)) {
            assertFalse("%08X".format(color), swatchNeedsEdge(color.toInt(), surface))
        }
    }

    @Test
    fun aColorCloseToTheSurfaceGetsAnEdge() {
        assertTrue(swatchNeedsEdge(0xFFFFFFFF.toInt(), 0xFFFBF8FF.toInt()))
        assertTrue(swatchNeedsEdge(0xFFF4ECD8.toInt(), 0xFFFFFFFF.toInt()))
        assertTrue(swatchNeedsEdge(0xFF000000.toInt(), 0xFF131318.toInt()))
    }

    @Test
    fun aDarkColorOnALightSurfaceAndALightColorOnADarkSurfaceNeedNoEdge() {
        assertFalse(swatchNeedsEdge(0xFF000000.toInt(), 0xFFFBF8FF.toInt()))
        assertFalse(swatchNeedsEdge(0xFFFFF176.toInt(), 0xFF131318.toInt()))
    }
}
