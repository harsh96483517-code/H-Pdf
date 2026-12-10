// Written by Mudlej. License is GPLv3.
package com.shockwave.pdfium;

public final class UnderlineInk {
    private static final float DEEPEN = 1.4f;
    private static final float SHADE = 0.9f;

    private UnderlineInk() {}

    public static int of(int color) {
        int red = channel((color >> 16) & 0xFF);
        int green = channel((color >> 8) & 0xFF);
        int blue = channel(color & 0xFF);
        return 0xFF000000 | (red << 16) | (green << 8) | blue;
    }

    static int channel(int value) {
        int deep = 255 - Math.min(255, (int) ((255 - value) * DEEPEN));
        return (int) (deep * SHADE);
    }
}
