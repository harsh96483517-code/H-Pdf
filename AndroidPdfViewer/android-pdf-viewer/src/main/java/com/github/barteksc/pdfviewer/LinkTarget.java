// Written by Mudlej. License is GPLv3.
package com.github.barteksc.pdfviewer;

import android.graphics.RectF;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

final class LinkTarget {
    static final long HOLD_MS = 300L;
    static final long FADE_MS = 1200L;
    static final float BAND_HEIGHT = 14f;
    static final float MAX_DROP = 72f;
    static final float POINT_SLACK = 1f;
    static final float HORIZONTAL_WEIGHT = 0.25f;
    static final float LINE_OVERLAP_THRESHOLD = 0.6f;
    static final float LINE_GAP_FACTOR = 1.5f;
    static final float HORIZONTAL_PAD_FACTOR = 0.2f;
    static final float VERTICAL_PAD_FACTOR = 0.15f;

    static final String KIND_LINE = "line";
    static final String KIND_BAND = "band";
    static final String KIND_RECT = "rect";

    final int pageIndex;
    final RectF pdfRect;
    final String kind;
    final long shownAt;

    LinkTarget(int pageIndex, RectF pdfRect, String kind, long shownAt) {
        this.pageIndex = pageIndex;
        this.pdfRect = pdfRect;
        this.kind = kind;
        this.shownAt = shownAt;
    }

    LinkTarget startingAt(long time) {
        return new LinkTarget(pageIndex, pdfRect, kind, time);
    }

    static float alphaAt(long elapsedMs) {
        return alphaAt(elapsedMs, HOLD_MS);
    }

    static float alphaAt(long elapsedMs, long holdMs) {
        if (elapsedMs <= holdMs) {
            return 1f;
        }
        float fade = (elapsedMs - holdMs) / (float) FADE_MS;
        if (fade >= 1f) {
            return 0f;
        }
        float remaining = 1f - fade;
        return remaining * remaining * (3f - 2f * remaining);
    }

    static RectF lineRect(float[] runValues, float x, float y, boolean hasX) {
        List<RectF> runs = parseRuns(runValues);
        RectF best = null;
        float bestScore = Float.MAX_VALUE;
        for (RectF run : runs) {
            if (run.bottom > y + POINT_SLACK || run.top < y - MAX_DROP) {
                continue;
            }
            float vertical = Math.max(0f, y - run.top);
            float horizontal = hasX ? Math.max(0f, Math.max(run.left - x, x - run.right)) : 0f;
            float score = vertical + HORIZONTAL_WEIGHT * horizontal;
            if (score < bestScore) {
                bestScore = score;
                best = run;
            }
        }
        if (best == null) {
            return null;
        }
        return padded(lineAround(runs, best));
    }

    static RectF paddedRect(float left, float bottom, float right, float top, float pad) {
        return pdfRect(Math.min(left, right) - pad, Math.min(bottom, top) - pad,
                Math.max(left, right) + pad, Math.max(bottom, top) + pad);
    }

    static RectF bandRect(float y, float pageLeft, float pageRight) {
        return pdfRect(Math.min(pageLeft, pageRight), y - BAND_HEIGHT, Math.max(pageLeft, pageRight), y);
    }

    private static RectF lineAround(List<RectF> runs, RectF seed) {
        List<RectF> sameLine = new ArrayList<>();
        for (RectF run : runs) {
            if (run == seed || isSameLine(seed, run)) {
                sameLine.add(run);
            }
        }
        Collections.sort(sameLine, new Comparator<RectF>() {
            @Override
            public int compare(RectF a, RectF b) {
                return Float.compare(a.left, b.left);
            }
        });
        int seedIndex = 0;
        while (sameLine.get(seedIndex) != seed) {
            seedIndex++;
        }
        float maxGap = LINE_GAP_FACTOR * (seed.top - seed.bottom);
        RectF line = pdfRect(seed.left, seed.bottom, seed.right, seed.top);
        for (int i = seedIndex - 1; i >= 0; i--) {
            RectF run = sameLine.get(i);
            if (line.left - run.right > maxGap) {
                break;
            }
            union(line, run);
        }
        for (int i = seedIndex + 1; i < sameLine.size(); i++) {
            RectF run = sameLine.get(i);
            if (run.left - line.right > maxGap) {
                break;
            }
            union(line, run);
        }
        return line;
    }

    private static boolean isSameLine(RectF a, RectF b) {
        float overlap = Math.min(a.top, b.top) - Math.max(a.bottom, b.bottom);
        float smaller = Math.min(a.top - a.bottom, b.top - b.bottom);
        return smaller > 0f && overlap / smaller >= LINE_OVERLAP_THRESHOLD;
    }

    private static void union(RectF line, RectF run) {
        line.left = Math.min(line.left, run.left);
        line.right = Math.max(line.right, run.right);
        line.bottom = Math.min(line.bottom, run.bottom);
        line.top = Math.max(line.top, run.top);
    }

    private static RectF padded(RectF line) {
        float height = line.top - line.bottom;
        float horizontal = HORIZONTAL_PAD_FACTOR * height;
        float vertical = VERTICAL_PAD_FACTOR * height;
        return pdfRect(line.left - horizontal, line.bottom - vertical, line.right + horizontal, line.top + vertical);
    }

    private static List<RectF> parseRuns(float[] values) {
        List<RectF> runs = new ArrayList<>();
        if (values == null) {
            return runs;
        }
        for (int i = 0; i + 3 < values.length; i += 4) {
            float left = Math.min(values[i], values[i + 2]);
            float right = Math.max(values[i], values[i + 2]);
            float bottom = Math.min(values[i + 1], values[i + 3]);
            float top = Math.max(values[i + 1], values[i + 3]);
            if (right > left && top > bottom) {
                runs.add(pdfRect(left, bottom, right, top));
            }
        }
        return runs;
    }

    private static RectF pdfRect(float left, float bottom, float right, float top) {
        RectF rect = new RectF();
        rect.left = left;
        rect.top = top;
        rect.right = right;
        rect.bottom = bottom;
        return rect;
    }
}
