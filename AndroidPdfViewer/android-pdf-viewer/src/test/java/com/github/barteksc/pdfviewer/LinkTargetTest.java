// Written by Mudlej. License is GPLv3.
package com.github.barteksc.pdfviewer;

import android.graphics.RectF;
import org.junit.Test;
import static com.github.barteksc.pdfviewer.support.Rects.assertRectF;
import static com.github.barteksc.pdfviewer.support.Rects.rectF;
import static org.junit.Assert.*;

public class LinkTargetTest {
    private static final float PAD_X = LinkTarget.HORIZONTAL_PAD_FACTOR * 10f;
    private static final float PAD_Y = LinkTarget.VERTICAL_PAD_FACTOR * 10f;

    @Test
    public void thePointLandsOnTheFirstLineAtOrBelowIt() {
        float[] runs = {
                72, 600, 400, 610,
                72, 180, 300, 190,
                72, 160, 300, 170,
        };
        RectF line = LinkTarget.lineRect(runs, 72, 194, true);
        assertRectF(rectF(72 - PAD_X, 190 + PAD_Y, 300 + PAD_X, 180 - PAD_Y), line, 0.001f);
    }

    @Test
    public void aLineThatHoldsThePointBeatsTheLineBelowIt() {
        float[] runs = {
                72, 180, 300, 190,
                72, 160, 300, 170,
        };
        RectF line = LinkTarget.lineRect(runs, 72, 185, false);
        assertEquals(190 + PAD_Y, line.top, 0.001f);
        assertEquals(180 - PAD_Y, line.bottom, 0.001f);
    }

    @Test
    public void theColumnNearestTheDestinationXWins() {
        float[] runs = {
                72, 500, 290, 510,
                320, 497, 540, 507,
        };
        RectF right = LinkTarget.lineRect(runs, 320, 511, true);
        assertEquals(320 - PAD_X, right.left, 0.001f);
        RectF left = LinkTarget.lineRect(runs, 72, 511, true);
        assertEquals(72 - PAD_X, left.left, 0.001f);
        assertEquals(290 + PAD_X, left.right, 0.001f);
    }

    @Test
    public void runsOfOneLineJoinAcrossWordGapsButNotAcrossColumns() {
        float[] runs = {
                72, 500, 150, 510,
                160, 500, 290, 510,
                320, 500, 540, 510,
        };
        RectF line = LinkTarget.lineRect(runs, 100, 510, true);
        assertEquals(72 - PAD_X, line.left, 0.001f);
        assertEquals(290 + PAD_X, line.right, 0.001f);
    }

    @Test
    public void noTextWithinAnInchBelowThePointGivesNoLine() {
        float[] runs = {
                72, 600, 400, 610,
                72, 200, 300, 210,
        };
        assertNull(LinkTarget.lineRect(runs, 72, 300, false));
        assertNull(LinkTarget.lineRect(new float[0], 72, 300, false));
        assertNull(LinkTarget.lineRect(null, 72, 300, false));
    }

    @Test
    public void theBandSpansThePageWidthOneLineTall() {
        RectF band = LinkTarget.bandRect(300, 612, 0);
        assertRectF(rectF(0, 300, 612, 300 - LinkTarget.BAND_HEIGHT), band, 0f);
    }

    @Test
    public void aLinkRectangleIsNormalizedAndPadded() {
        RectF rect = LinkTarget.paddedRect(300, 168, 72, 150, 2);
        assertRectF(rectF(70, 170, 302, 148), rect, 0f);
    }

    @Test
    public void theHighlightHoldsThenFadesOut() {
        assertEquals(1f, LinkTarget.alphaAt(0), 0f);
        assertEquals(1f, LinkTarget.alphaAt(LinkTarget.HOLD_MS), 0f);
        assertEquals(0.5f, LinkTarget.alphaAt(LinkTarget.HOLD_MS + LinkTarget.FADE_MS / 2), 0.001f);
        float early = LinkTarget.alphaAt(LinkTarget.HOLD_MS + LinkTarget.FADE_MS / 4);
        float late = LinkTarget.alphaAt(LinkTarget.HOLD_MS + LinkTarget.FADE_MS * 3 / 4);
        assertTrue(early > 0.5f && late < 0.5f && late > 0f);
        assertEquals(0f, LinkTarget.alphaAt(LinkTarget.HOLD_MS + LinkTarget.FADE_MS), 0f);
        assertEquals(0f, LinkTarget.alphaAt(60_000L), 0f);
        assertEquals(1f, LinkTarget.alphaAt(-5L), 0f);
    }

    @Test
    public void aLongerHoldDelaysTheFade() {
        assertEquals(1f, LinkTarget.alphaAt(10_000L, 20_000L), 0f);
        assertEquals(0.5f, LinkTarget.alphaAt(20_000L + LinkTarget.FADE_MS / 2, 20_000L), 0.001f);
        assertEquals(0f, LinkTarget.alphaAt(20_000L + LinkTarget.FADE_MS, 20_000L), 0f);
    }
}
