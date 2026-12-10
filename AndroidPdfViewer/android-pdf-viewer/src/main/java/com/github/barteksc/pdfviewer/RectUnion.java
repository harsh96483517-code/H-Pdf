// Written by Mudlej. License is GPLv3.
package com.github.barteksc.pdfviewer;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.Arrays;

final class RectUnion {

    private static final int VALUES_PER_RECT = 4;
    private static final int SWEEP_STEPS_PER_RECT = 32;

    private float[] rects = new float[8 * VALUES_PER_RECT];
    private int rectCount;
    private float[] pieces = new float[16 * VALUES_PER_RECT];
    private int pieceCount;
    private float[] rows = new float[16];
    private long[] byTop = new long[8];
    private int[] active = new int[8];
    private long[] spans = new long[8];
    private boolean piecesCurrent;

    void clear() {
        rectCount = 0;
        pieceCount = 0;
        piecesCurrent = false;
    }

    void addOnPixels(RectF rect, float offsetX, float offsetY) {
        float left = Math.round(rect.left + offsetX);
        float top = Math.round(rect.top + offsetY);
        float right = Math.round(rect.right + offsetX);
        float bottom = Math.round(rect.bottom + offsetY);
        if (right <= left && rect.right > rect.left) {
            right = left + 1f;
        }
        if (bottom <= top && rect.bottom > rect.top) {
            bottom = top + 1f;
        }
        add(left, top, right, bottom);
    }

    void add(float left, float top, float right, float bottom) {
        if (!(right > left) || !(bottom > top)) {
            return;
        }
        int start = rectCount * VALUES_PER_RECT;
        if (start + VALUES_PER_RECT > rects.length) {
            rects = Arrays.copyOf(rects, rects.length * 2);
        }
        rects[start] = left;
        rects[start + 1] = top;
        rects[start + 2] = right;
        rects[start + 3] = bottom;
        rectCount++;
        piecesCurrent = false;
    }

    void drawOnPixels(Canvas canvas, Paint paint, float offsetX, float offsetY) {
        if (rectCount == 0) {
            return;
        }
        int saved = canvas.save();
        canvas.translate(-offsetX, -offsetY);
        float[] values = pieces();
        for (int i = 0; i < pieceCount * VALUES_PER_RECT; i += VALUES_PER_RECT) {
            canvas.drawRect(values[i], values[i + 1], values[i + 2], values[i + 3], paint);
        }
        canvas.restoreToCount(saved);
    }

    int pieceCount() {
        pieces();
        return pieceCount;
    }

    float[] pieces() {
        if (piecesCurrent) {
            return pieces;
        }
        piecesCurrent = true;
        pieceCount = 0;
        if (rectCount == 1 || !sweep()) {
            copyRectsAsPieces();
        }
        return pieces;
    }

    private void copyRectsAsPieces() {
        int values = rectCount * VALUES_PER_RECT;
        if (pieces.length < values) {
            pieces = new float[values];
        }
        System.arraycopy(rects, 0, pieces, 0, values);
        pieceCount = rectCount;
    }

    private boolean sweep() {
        int rowCount = sortedRows();
        sortRectsByTop();
        long budget = (long) rectCount * SWEEP_STEPS_PER_RECT;
        int next = 0;
        int activeCount = 0;
        for (int row = 0; row + 1 < rowCount; row++) {
            float top = rows[row];
            while (next < rectCount && rects[(int) byTop[next] + 1] <= top) {
                active[activeCount++] = (int) byTop[next++];
            }
            int kept = 0;
            for (int i = 0; i < activeCount; i++) {
                int rect = active[i];
                if (rects[rect + 3] > top) {
                    active[kept] = rect;
                    spans[kept] = ((long) sortable(rects[rect]) << 32) | (sortable(rects[rect + 2]) & 0xFFFFFFFFL);
                    kept++;
                }
            }
            activeCount = kept;
            budget -= kept + 1;
            if (budget < 0) {
                return false;
            }
            appendRowPieces(top, rows[row + 1], kept);
        }
        return true;
    }

    private int sortedRows() {
        if (rows.length < rectCount * 2) {
            rows = new float[rectCount * 4];
        }
        for (int i = 0; i < rectCount; i++) {
            rows[i * 2] = rects[i * VALUES_PER_RECT + 1];
            rows[i * 2 + 1] = rects[i * VALUES_PER_RECT + 3];
        }
        Arrays.sort(rows, 0, rectCount * 2);
        int unique = 1;
        for (int i = 1; i < rectCount * 2; i++) {
            if (rows[i] != rows[unique - 1]) {
                rows[unique++] = rows[i];
            }
        }
        return unique;
    }

    private void sortRectsByTop() {
        if (byTop.length < rectCount) {
            byTop = new long[rectCount * 2];
            active = new int[rectCount * 2];
            spans = new long[rectCount * 2];
        }
        for (int i = 0; i < rectCount; i++) {
            int rect = i * VALUES_PER_RECT;
            byTop[i] = ((long) sortable(rects[rect + 1]) << 32) | rect;
        }
        Arrays.sort(byTop, 0, rectCount);
    }

    private void appendRowPieces(float top, float bottom, int spanCount) {
        if (spanCount == 0) {
            return;
        }
        Arrays.sort(spans, 0, spanCount);
        float left = fromSortable((int) (spans[0] >> 32));
        float right = fromSortable((int) spans[0]);
        for (int i = 1; i < spanCount; i++) {
            float spanLeft = fromSortable((int) (spans[i] >> 32));
            float spanRight = fromSortable((int) spans[i]);
            if (spanLeft <= right) {
                right = Math.max(right, spanRight);
            } else {
                appendPiece(left, top, right, bottom);
                left = spanLeft;
                right = spanRight;
            }
        }
        appendPiece(left, top, right, bottom);
    }

    private static int sortable(float value) {
        int bits = Float.floatToIntBits(value + 0f);
        return bits >= 0 ? bits : bits ^ 0x7FFFFFFF;
    }

    private static float fromSortable(int sortable) {
        return Float.intBitsToFloat(sortable >= 0 ? sortable : sortable ^ 0x7FFFFFFF);
    }

    private void appendPiece(float left, float top, float right, float bottom) {
        int start = pieceCount * VALUES_PER_RECT;
        if (start + VALUES_PER_RECT > pieces.length) {
            pieces = Arrays.copyOf(pieces, pieces.length * 2);
        }
        pieces[start] = left;
        pieces[start + 1] = top;
        pieces[start + 2] = right;
        pieces[start + 3] = bottom;
        pieceCount++;
    }
}
