// Written by Mudlej. License is GPLv3.
package com.shockwave.pdfium;

import org.junit.Test;
import static org.junit.Assert.*;

public class UnderlineInkTest {
    @Test
    public void inkIsADeeperOpaqueShadeOfTheSameHue() {
        assertEquals(0xFFE5D439, UnderlineInk.of(0xFFFFF176));
        assertEquals(0xFFE58B05, UnderlineInk.of(0xFFFFB74D));
        assertEquals(0xFF479F4A, UnderlineInk.of(0xFF81C784));
        assertEquals(0xFF2288DA, UnderlineInk.of(0xFF64B5F6));
        assertEquals(0xFFD2205C, UnderlineInk.of(0xFFF06292));
        assertEquals(0xFF866AB8, UnderlineInk.of(0xFFB39DDB));
    }

    @Test
    public void transparencyIsDroppedAndBlackStaysBlack() {
        assertEquals(0xFF000000, UnderlineInk.of(0x00000000));
        assertEquals(0xFFE5E5E5, UnderlineInk.of(0x00FFFFFF));
    }

    @Test
    public void aChannelNeverGetsLighterAsItsPaletteValueRises() {
        for (int value = 1; value <= 255; value++) {
            assertTrue("channel " + value, UnderlineInk.channel(value) >= UnderlineInk.channel(value - 1));
        }
        assertEquals(229, UnderlineInk.channel(255));
        assertEquals(0, UnderlineInk.channel(72));
    }
}
