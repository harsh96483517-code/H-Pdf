// Written by Mudlej. License is GPLv3.
package com.github.barteksc.pdfviewer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.RectF;

import org.junit.Test;

import java.util.Arrays;
import java.util.Random;

public class RectUnionTest {

    @Test
    public void oneRectIsOnePiece() {
        RectUnion union = new RectUnion();
        union.add(10f, 20f, 50f, 40f);
        assertPieces(union, 10f, 20f, 50f, 40f);
    }

    @Test
    public void separateRectsStayAsTheyAre() {
        RectUnion union = new RectUnion();
        union.add(0f, 0f, 40f, 20f);
        union.add(0f, 30f, 60f, 50f);
        assertPieces(union,
                0f, 0f, 40f, 20f,
                0f, 30f, 60f, 50f);
    }

    @Test
    public void overlappingLinesAreCoveredOnce() {
        RectUnion union = new RectUnion();
        union.add(20f, 0f, 100f, 22f);
        union.add(0f, 18f, 60f, 40f);
        assertPieces(union,
                20f, 0f, 100f, 18f,
                0f, 18f, 100f, 22f,
                0f, 22f, 60f, 40f);
        assertEquals(areaOf(union), 100f * 22f - 20f * 18f + 60f * 18f, 0f);
    }

    @Test
    public void touchingRunsOnOneLineMerge() {
        RectUnion union = new RectUnion();
        union.add(50f, 0f, 90f, 20f);
        union.add(0f, 0f, 50f, 20f);
        union.add(120f, 0f, 150f, 20f);
        assertPieces(union,
                0f, 0f, 90f, 20f,
                120f, 0f, 150f, 20f);
    }

    @Test
    public void aRectInsideAnotherAddsNothing() {
        RectUnion union = new RectUnion();
        union.add(0f, 0f, 100f, 100f);
        union.add(20f, 20f, 40f, 40f);
        assertEquals(100f * 100f, areaOf(union), 0f);
    }

    @Test
    public void emptyAndInvertedRectsAreIgnored() {
        RectUnion union = new RectUnion();
        union.add(10f, 10f, 10f, 30f);
        union.add(30f, 40f, 20f, 50f);
        union.add(0f, Float.NaN, 20f, 50f);
        assertEquals(0, union.pieceCount());
    }

    @Test
    public void clearStartsOver() {
        RectUnion union = new RectUnion();
        union.add(0f, 0f, 10f, 10f);
        union.pieces();
        union.clear();
        assertEquals(0, union.pieceCount());
        union.add(5f, 5f, 8f, 8f);
        assertPieces(union, 5f, 5f, 8f, 8f);
    }

    @Test
    public void manyRectsGrowTheStorage() {
        RectUnion union = new RectUnion();
        for (int line = 0; line < 200; line++) {
            union.add(0f, line * 30f, 100f + line, line * 30f + 20f);
        }
        assertEquals(200, union.pieceCount());
        float[] pieces = union.pieces();
        assertEquals(299f, pieces[199 * 4 + 2], 0f);
    }

    @Test
    public void rectsLandOnWholePixelsOfTheScreen() {
        RectUnion union = new RectUnion();
        union.addOnPixels(rect(10.4f, 100.6f, 50.5f, 120.2f), -3.3f, -90.1f);
        assertPieces(union, 7f, 11f, 47f, 30f);
    }

    @Test
    public void aSliverKeepsOnePixel() {
        RectUnion union = new RectUnion();
        union.addOnPixels(rect(10.1f, 20.1f, 10.3f, 20.2f), 0f, 0f);
        assertPieces(union, 10f, 20f, 11f, 21f);
    }

    @Test
    public void rectsLeftOfAndAboveTheOriginMergeInOrder() {
        RectUnion union = new RectUnion();
        union.add(-10f, -30f, 20f, -10f);
        union.add(-40f, -30f, -10f, -10f);
        union.add(-5f, 5f, 5f, 15f);
        assertPieces(union,
                -40f, -30f, 20f, -10f,
                -5f, 5f, 5f, 15f);
    }

    @Test
    public void randomRectsCoverEachPointOnceAndNothingElse() {
        Random random = new Random(7);
        for (int round = 0; round < 50; round++) {
            RectUnion union = new RectUnion();
            int[][] expected = new int[40][40];
            int rects = 1 + random.nextInt(12);
            for (int i = 0; i < rects; i++) {
                int left = random.nextInt(36) - 4;
                int top = random.nextInt(36) - 4;
                int right = left + 1 + random.nextInt(12);
                int bottom = top + 1 + random.nextInt(12);
                union.add(left, top, right, bottom);
                mark(expected, left, top, right, bottom);
            }
            int[][] drawn = new int[40][40];
            float[] pieces = union.pieces();
            for (int i = 0; i < union.pieceCount() * 4; i += 4) {
                mark(drawn, (int) pieces[i], (int) pieces[i + 1], (int) pieces[i + 2], (int) pieces[i + 3]);
            }
            for (int y = 0; y < 40; y++) {
                for (int x = 0; x < 40; x++) {
                    assertEquals("round " + round + " at " + x + "," + y, Math.min(expected[y][x], 1), drawn[y][x]);
                }
            }
        }
    }

    @Test
    public void thousandsOfMatchesOnALineStayOnePiecePerRun() {
        RectUnion union = new RectUnion();
        for (int match = 0; match < 20_000; match++) {
            union.add(match * 10f, 0f, match * 10f + 6f, 20f);
        }
        assertEquals(20_000, union.pieceCount());
    }

    @Test
    public void aPageOfThousandsOfLinesKeepsOnePiecePerLine() {
        RectUnion union = new RectUnion();
        for (int line = 0; line < 20_000; line++) {
            union.add(0f, line * 30f, 400f, line * 30f + 22f);
            union.add(380f, line * 30f, 800f, line * 30f + 22f);
        }
        assertEquals(20_000, union.pieceCount());
    }

    @Test
    public void rectsThatWouldSplitIntoFarMorePiecesAreKeptAsTheyAre() {
        RectUnion union = new RectUnion();
        int rects = 4_000;
        for (int i = 0; i < rects; i++) {
            union.add(i * 10f, i, i * 10f + 6f, 2 * rects - i);
        }
        assertEquals(rects, union.pieceCount());
        float[] pieces = union.pieces();
        assertArrayEquals(new float[] {0f, 0f, 6f, 2 * rects}, Arrays.copyOf(pieces, 4), 0f);
        assertTrue(pieces.length <= rects * 4 * 64);
    }

    private static void mark(int[][] grid, int left, int top, int right, int bottom) {
        for (int y = Math.max(top, 0); y < Math.min(bottom, grid.length); y++) {
            for (int x = Math.max(left, 0); x < Math.min(right, grid.length); x++) {
                grid[y][x]++;
            }
        }
    }

    private static void assertPieces(RectUnion union, float... expected) {
        assertEquals(expected.length / 4, union.pieceCount());
        assertArrayEquals(expected, Arrays.copyOf(union.pieces(), expected.length), 0f);
    }

    private static float areaOf(RectUnion union) {
        float[] pieces = union.pieces();
        float area = 0f;
        for (int i = 0; i < union.pieceCount() * 4; i += 4) {
            area += (pieces[i + 2] - pieces[i]) * (pieces[i + 3] - pieces[i + 1]);
        }
        return area;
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
