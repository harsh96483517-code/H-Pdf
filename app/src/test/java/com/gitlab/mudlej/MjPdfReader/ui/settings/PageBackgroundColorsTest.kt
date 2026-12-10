// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageBackgroundColorsTest {

    @Test
    fun parsesHexWithAndWithoutHash() {
        assertEquals(0xFF000000.toInt(), parseHexColor("#000000"))
        assertEquals(0xFF1A2B3C.toInt(), parseHexColor("1a2b3c"))
        assertEquals(0xFFFFFFFF.toInt(), parseHexColor("  #ffffff "))
    }

    @Test
    fun rejectsMalformedHex() {
        for (text in listOf("", "#", "#12345", "#1234567", "#GGGGGG", "##000000", "#00000000")) {
            assertNull(text, parseHexColor(text))
        }
    }

    @Test
    fun formatsAsUppercaseHexWithoutAlpha() {
        assertEquals("#000000", formatHexColor(0xFF000000.toInt()))
        assertEquals("#F4ECD8", formatHexColor(0xFFF4ECD8.toInt()))
        assertEquals("#1A2B3C", formatHexColor(0x801A2B3C.toInt()))
    }

    @Test
    fun convertsKnownHslValuesToColors() {
        assertEquals("#FF0000", formatHexColor(hslToColor(Hsl(0, 100, 50))))
        assertEquals("#008000", formatHexColor(hslToColor(Hsl(120, 100, 25))))
        assertEquals("#0000FF", formatHexColor(hslToColor(Hsl(240, 100, 50))))
        assertEquals("#FF0000", formatHexColor(hslToColor(Hsl(360, 100, 50))))
        assertEquals("#000000", formatHexColor(hslToColor(Hsl(200, 80, 0))))
        assertEquals("#FFFFFF", formatHexColor(hslToColor(Hsl(200, 80, 100))))
        assertEquals("#808080", formatHexColor(hslToColor(Hsl(0, 0, 50))))
    }

    @Test
    fun convertsKnownColorsToHsl() {
        assertEquals(Hsl(0, 100, 50), colorToHsl(0xFFFF0000.toInt()))
        assertEquals(Hsl(120, 100, 25), colorToHsl(0xFF008000.toInt()))
        assertEquals(Hsl(300, 100, 50), colorToHsl(0xFFFF00FF.toInt()))
        assertEquals(Hsl(0, 0, 0), colorToHsl(0xFF000000.toInt()))
        assertEquals(Hsl(0, 0, 100), colorToHsl(0xFFFFFFFF.toInt()))
    }

    @Test
    fun hslRoundTripStaysWithinOneStepPerChannel() {
        for (color in pageBackgroundSwatches) {
            val back = hslToColor(colorToHsl(color))
            for (shift in listOf(16, 8, 0)) {
                val delta = kotlin.math.abs((color shr shift and 0xFF) - (back shr shift and 0xFF))
                assertTrue("${formatHexColor(color)} came back as ${formatHexColor(back)}", delta <= 3)
            }
        }
    }

    @Test
    fun everySwatchRoundTrips() {
        for (color in pageBackgroundSwatches) {
            assertEquals(color, parseHexColor(formatHexColor(color)))
        }
    }
}
