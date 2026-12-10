// Written by Mudlej. License is GPLv3.
package com.github.barteksc.pdfviewer;

import com.github.barteksc.pdfviewer.support.PdfiumTestSupport;
import org.junit.Test;
import static org.junit.Assert.*;

public class ViewportLinkTargetTest extends PdfiumTestSupport.InitializedTest {
    @Test
    public void verticalScrollPutsTheDestinationNearTheTop() {
        PdfFile file = PdfFileTestSupport.uniform(4, 100, 200)
                .view(100, 200).vertical(true).rtl(false).pagesPerRow(1).spacing(0).build();
        float[] offsets = ViewportMath.linkTargetOffsets(file, 100, 200, 1, true, 2,
                50, 550, false, false, -400, 0, 0);
        assertArrayEquals(new float[]{0, 200 * ViewportMath.LINK_TARGET_TOP_FRACTION - 550}, offsets, 0.001f);
    }

    @Test
    public void aCenteredSnapPageKeepsItsPageJump() {
        PdfFile file = PdfFileTestSupport.uniform(4, 100, 200)
                .view(100, 200).vertical(true).rtl(false).pagesPerRow(1).spacing(0).build();
        float[] offsets = ViewportMath.linkTargetOffsets(file, 100, 200, 1, true, 2,
                50, 550, false, true, -400, 0, 0);
        assertArrayEquals(new float[]{0, -400}, offsets, 0f);
    }

    @Test
    public void theDocumentEndStillClampsTheJump() {
        PdfFile file = PdfFileTestSupport.uniform(4, 100, 200)
                .view(100, 200).vertical(true).rtl(false).pagesPerRow(1).spacing(0).build();
        float[] offsets = ViewportMath.linkTargetOffsets(file, 100, 200, 1, true, 3,
                50, 790, false, false, -600, 0, 0);
        assertArrayEquals(new float[]{0, -600}, offsets, 0f);
    }

    @Test
    public void aZoomedPageScrollsSidewaysOnlyWhenTheDestinationXIsHidden() {
        PdfFile file = PdfFileTestSupport.uniform(4, 100, 200)
                .view(100, 200).vertical(true).rtl(false).pagesPerRow(1).spacing(0).build();
        float[] visible = ViewportMath.linkTargetOffsets(file, 100, 200, 2, true, 1,
                50, 600, true, false, -400, -10, 0);
        assertEquals(-10f, visible[0], 0f);
        float[] hidden = ViewportMath.linkTargetOffsets(file, 100, 200, 2, true, 1,
                95, 600, true, false, -400, 0, 0);
        assertEquals(100 * ViewportMath.LINK_TARGET_LEFT_FRACTION - 95, hidden[0], 0.001f);
        float[] pastEdge = ViewportMath.linkTargetOffsets(file, 100, 200, 2, true, 1,
                190, 600, true, false, -400, 0, 0);
        assertEquals(-100f, pastEdge[0], 0f);
        float[] noX = ViewportMath.linkTargetOffsets(file, 100, 200, 2, true, 1,
                150, 600, false, false, -400, 0, 0);
        assertEquals(0f, noX[0], 0f);
    }

    @Test
    public void horizontalScrollKeepsThePageAndMovesDownToTheDestination() {
        PdfFile file = PdfFileTestSupport.uniform(3, 100, 200)
                .view(100, 200).vertical(false).rtl(false).pagesPerRow(1).spacing(0).build();
        float[] offsets = ViewportMath.linkTargetOffsets(file, 100, 200, 2, false, 1,
                0, 100, false, false, -200, 0, 0);
        assertArrayEquals(new float[]{-200, 200 * ViewportMath.LINK_TARGET_TOP_FRACTION - 100}, offsets, 0.001f);
        float[] bottom = ViewportMath.linkTargetOffsets(file, 100, 200, 2, false, 1,
                0, 390, false, false, -200, 0, 0);
        assertEquals(-200f, bottom[1], 0f);
    }

    @Test
    public void horizontalScrollStaysInsideTheTargetPageWhenItHasAnX() {
        PdfFile file = PdfFileTestSupport.uniform(3, 100, 200)
                .view(100, 200).vertical(false).rtl(false).pagesPerRow(1).spacing(0).build();
        float[] inside = ViewportMath.linkTargetOffsets(file, 100, 200, 2, false, 1,
                250, 100, true, false, -200, 0, 0);
        assertEquals(100 * ViewportMath.LINK_TARGET_LEFT_FRACTION - 250, inside[0], 0.001f);
        float[] pastEnd = ViewportMath.linkTargetOffsets(file, 100, 200, 2, false, 1,
                395, 100, true, false, -200, 0, 0);
        assertEquals(-300f, pastEnd[0], 0f);
        float[] pastStart = ViewportMath.linkTargetOffsets(file, 100, 200, 2, false, 1,
                201, 100, true, false, -200, 0, 0);
        assertEquals(-200f, pastStart[0], 0f);
    }

    @Test
    public void singlePageFitKeepsTheCenteredPage() {
        PdfFile file = PdfFileTestSupport.uniform(3, 100, 200)
                .view(100, 200).vertical(false).rtl(false).pagesPerRow(1).spacing(0).build();
        float[] offsets = ViewportMath.linkTargetOffsets(file, 100, 200, 1, false, 1,
                50, 150, true, true, -100, 0, 0);
        assertArrayEquals(new float[]{-100, 0}, offsets, 0f);
    }
}
