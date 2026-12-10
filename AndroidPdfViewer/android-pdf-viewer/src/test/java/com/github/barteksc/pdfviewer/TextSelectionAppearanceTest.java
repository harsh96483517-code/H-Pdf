package com.github.barteksc.pdfviewer;

import static org.junit.Assert.assertEquals;

import android.graphics.RectF;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class TextSelectionAppearanceTest {

    @Test
    public void lightColorGetsDarkerOutline() {
        assertEquals(0xFF666666, TextSelectionManager.outlineShade(0xFFFFFFFF));
    }

    @Test
    public void darkColorGetsLighterOutline() {
        assertEquals(0xFF999999, TextSelectionManager.outlineShade(0xFF000000));
    }

    @Test
    public void colorThatStandsOutKeepsItsOwnFill() {
        assertEquals(0x663F51B5, TextSelectionManager.selectionFill(0xFF3F51B5, false));
        assertEquals(0x66FFFFFF, TextSelectionManager.selectionFill(0xFFFFFFFF, true));
        assertEquals(0x66000000, TextSelectionManager.selectionFill(0xFF000000, false));
    }

    @Test
    public void colorCloseToThePageFillsWithItsOutlineShade() {
        assertEquals(0x55666666, TextSelectionManager.selectionFill(0xFFFFFFFF, false));
        assertEquals(0x55999999, TextSelectionManager.selectionFill(0xFF000000, true));
    }

    @Test
    public void closeLinesMeetHalfwayAcrossTheirGap() {
        RectF upper = rect(10f, 0f, 200f, 20f);
        RectF lower = rect(15f, 24f, 120f, 44f);
        TextSelectionManager.joinLineGaps(Arrays.asList(upper, lower));
        assertEquals(22f, upper.bottom, 0f);
        assertEquals(22f, lower.top, 0f);
    }

    @Test
    public void distantOrSideBySideRunsStayApart() {
        RectF upper = rect(10f, 0f, 200f, 20f);
        RectF farBelow = rect(10f, 40f, 200f, 60f);
        RectF beside = rect(300f, 62f, 400f, 82f);
        List<RectF> runs = Arrays.asList(upper, farBelow, beside);
        TextSelectionManager.joinLineGaps(runs);
        assertEquals(20f, upper.bottom, 0f);
        assertEquals(40f, farBelow.top, 0f);
        assertEquals(60f, farBelow.bottom, 0f);
        assertEquals(62f, beside.top, 0f);
    }

    @Test
    public void everyRunOfASplitLineJoinsTheRunBelowIt() {
        RectF upperLeft = rect(0f, 0f, 40f, 20f);
        RectF upperRight = rect(80f, 0f, 120f, 20f);
        RectF lowerLeft = rect(0f, 24f, 40f, 44f);
        RectF lowerRight = rect(80f, 24f, 120f, 44f);
        TextSelectionManager.joinLineGaps(Arrays.asList(upperLeft, upperRight, lowerLeft, lowerRight));
        assertEquals(22f, upperLeft.bottom, 0f);
        assertEquals(22f, lowerLeft.top, 0f);
        assertEquals(22f, upperRight.bottom, 0f);
        assertEquals(22f, lowerRight.top, 0f);
    }

    @Test
    public void aRunWithNothingBelowItKeepsItsEdge() {
        RectF upperLeft = rect(0f, 0f, 40f, 20f);
        RectF upperRight = rect(80f, 0f, 120f, 20f);
        RectF lowerLeft = rect(0f, 24f, 40f, 44f);
        RectF third = rect(0f, 48f, 40f, 68f);
        TextSelectionManager.joinLineGaps(Arrays.asList(upperLeft, upperRight, lowerLeft, third));
        assertEquals(22f, upperLeft.bottom, 0f);
        assertEquals(20f, upperRight.bottom, 0f);
        assertEquals(22f, lowerLeft.top, 0f);
        assertEquals(46f, lowerLeft.bottom, 0f);
        assertEquals(46f, third.top, 0f);
    }

    @Test
    public void overlappingLinesStillJoinTheLineBelowThem() {
        RectF first = rect(0f, 0f, 100f, 20f);
        RectF second = rect(0f, 18f, 100f, 38f);
        RectF third = rect(0f, 42f, 100f, 62f);
        TextSelectionManager.joinLineGaps(Arrays.asList(first, second, third));
        assertEquals(20f, first.bottom, 0f);
        assertEquals(18f, second.top, 0f);
        assertEquals(40f, second.bottom, 0f);
        assertEquals(40f, third.top, 0f);
    }

    private static RectF rect(float left, float top, float right, float bottom) {
        RectF rect = new RectF();
        rect.left = left;
        rect.top = top;
        rect.right = right;
        rect.bottom = bottom;
        return rect;
    }
}
