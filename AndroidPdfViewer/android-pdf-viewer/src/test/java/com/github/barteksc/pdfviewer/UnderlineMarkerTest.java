// Written by Mudlej. License is GPLv3.
package com.github.barteksc.pdfviewer;

import com.shockwave.pdfium.UnderlineInk;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class UnderlineMarkerTest {

    private static final float EVERYWHERE_LEFT = Float.NEGATIVE_INFINITY;
    private static final float EVERYWHERE_RIGHT = Float.POSITIVE_INFINITY;
    private static final int YELLOW = 0xFFFFF176;

    @Test
    public void anUnderlineUsesTheDeeperInkByDayAndThePaletteColorAtNight() {
        assertEquals(0xFFE5D439, UnderlineMarker.color(YELLOW, false));
        assertEquals(UnderlineInk.of(YELLOW), UnderlineMarker.color(YELLOW, false));
        assertEquals(YELLOW, UnderlineMarker.color(YELLOW, true));
    }

    @Test
    public void anUnderlineOnAnUprightPageRunsAlongTheTextBottom() {
        float[] frame = UnderlineMarker.frame(10f, 50f, 110f, 50f, 10f, 30f);

        assertEquals(100f, frame[0], 0.001f);
        assertEquals(0f, frame[1], 0.001f);
        assertEquals(20f, frame[2], 0.001f);
    }

    @Test
    public void anUnderlineOnAQuarterTurnedPageRunsDownTheScreenAndKeepsTheLineHeight() {
        float[] frame = UnderlineMarker.frame(50f, 10f, 50f, 110f, 70f, 10f);

        assertEquals(100f, frame[0], 0.001f);
        assertEquals(90f, frame[1], 0.001f);
        assertEquals(20f, frame[2], 0.001f);
    }

    @Test
    public void anUnderlineWithNoLengthHasNoFrame() {
        assertNull(UnderlineMarker.frame(5f, 5f, 5f, 5f, 5f, 0f));
    }

    @Test
    public void theLineFollowsTheTextHeightAboveAFloor() {
        assertEquals(2f, UnderlineMarker.width(40f, 1f), 0.001f);
        assertEquals(3f, UnderlineMarker.width(10f, 3f), 0.001f);
    }

    @Test
    public void largeTextGetsALineNoThickerThanTheCap() {
        assertEquals(2.5f, UnderlineMarker.width(100f, 1f), 0.001f);
        assertEquals(6.5625f, UnderlineMarker.width(400f, 2.625f), 0.001f);
        assertEquals(6.5625f, UnderlineMarker.width(131.25f, 2.625f), 0.001f);
    }

    @Test
    public void aWaveAlternatesAboveAndBelowTheLineAndEndsOnIt() {
        float[] strokes = strokes(0f, 36f, 50f, 2f);
        int perBend = UnderlineMarker.WAVE_STROKES_PER_BEND;
        assertEquals(3 * perBend * 4, strokes.length);
        float[] peaks = {49f, 51f, 49f};
        float[] ends = {12f, 24f, 36f};
        for (int bend = 0; bend < 3; bend++) {
            int middle = (bend * perBend + perBend / 2 - 1) * 4;
            int last = ((bend + 1) * perBend - 1) * 4;
            assertEquals(ends[bend] - 6f, strokes[middle + 2], 0.001f);
            assertEquals(peaks[bend], strokes[middle + 3], 0.001f);
            assertEquals(ends[bend], strokes[last + 2], 0.001f);
            assertEquals(50f, strokes[last + 3], 0.001f);
        }
    }

    @Test
    public void aShortLastBendIsFlattenedAndStopsAtTheRightEdge() {
        float[] strokes = strokes(0f, 18f, 50f, 2f);
        int perBend = UnderlineMarker.WAVE_STROKES_PER_BEND;
        assertEquals(2 * perBend * 4, strokes.length);
        int middle = (perBend + perBend / 2 - 1) * 4;
        assertEquals(15f, strokes[middle + 2], 0.001f);
        assertEquals(50.5f, strokes[middle + 3], 0.001f);
        assertEquals(18f, strokes[strokes.length - 2], 0.001f);
        assertEquals(50f, strokes[strokes.length - 1], 0.001f);
    }

    @Test
    public void anEmptySpanHasNoWave() {
        assertEquals(0, UnderlineMarker.waveStrokeValues(5f, 5f, EVERYWHERE_LEFT, EVERYWHERE_RIGHT, 2f));
        assertEquals(0, UnderlineMarker.waveStrokeValues(5f, 50f, EVERYWHERE_LEFT, EVERYWHERE_RIGHT, 0f));
        assertEquals(0, UnderlineMarker.waveStrokeValues(5f, Float.NaN, EVERYWHERE_LEFT, EVERYWHERE_RIGHT, 2f));
    }

    @Test
    public void waveStrokesFollowTheWaveFromEndToEndWithoutGaps() {
        float[] strokes = strokes(0f, 36f, 50f, 2f);
        assertEquals(0f, strokes[0], 0f);
        assertEquals(50f, strokes[1], 0f);
        for (int i = 4; i < strokes.length; i += 4) {
            assertEquals(strokes[i - 2], strokes[i], 0f);
            assertEquals(strokes[i - 1], strokes[i + 1], 0f);
        }
    }

    @Test
    public void waveStrokesAreWrittenAfterTheOnesAlreadyInTheBuffer() {
        int values = UnderlineMarker.waveStrokeValues(0f, 12f, EVERYWHERE_LEFT, EVERYWHERE_RIGHT, 2f);
        float[] buffer = new float[values + 4];
        int end = UnderlineMarker.waveStrokes(buffer, 4, 0f, 12f, EVERYWHERE_LEFT, EVERYWHERE_RIGHT, 50f, 2f);
        assertEquals(values + 4, end);
        assertEquals(0f, buffer[0], 0f);
        assertEquals(50f, buffer[5], 0f);
    }

    @Test
    public void onlyTheVisiblePartOfAWaveIsBuiltAndItKeepsItsPlaceInTheWave() {
        float[] whole = strokes(0f, 120f, 50f, 2f);
        float[] visible = visibleStrokes(0f, 120f, 40f, 70f, 50f, 2f);
        int perBend = UnderlineMarker.WAVE_STROKES_PER_BEND;
        assertEquals(3 * perBend * 4, visible.length);
        assertArrayEquals(Arrays.copyOfRange(whole, 3 * perBend * 4, 6 * perBend * 4), visible, 0f);
    }

    @Test
    public void aWaveOutsideTheVisiblePartHasNoStrokes() {
        assertEquals(0, UnderlineMarker.waveStrokeValues(0f, 120f, 200f, 300f, 2f));
        assertEquals(0, UnderlineMarker.waveStrokeValues(0f, 120f, -300f, -200f, 2f));
    }

    @Test
    public void aWaveFarLongerThanTheScreenBuildsOnlyWhatIsVisible() {
        float[] visible = visibleStrokes(-1e9f, 1e9f, 0f, 1080f, 50f, 2f);
        assertEquals(90 * UnderlineMarker.WAVE_STROKES_PER_BEND * 4, visible.length, 2 * UnderlineMarker.WAVE_STROKES_PER_BEND * 4);
        for (int i = 0; i < visible.length; i += 2) {
            assertTrue(visible[i] >= -1100f && visible[i] <= 2200f);
        }
    }

    @Test
    public void aWaveNeverBuildsMoreThanTheBendLimit() {
        int limit = UnderlineMarker.MAX_WAVE_BENDS * UnderlineMarker.WAVE_STROKES_PER_BEND * 4;
        assertEquals(limit, UnderlineMarker.waveStrokeValues(-1e9f, 1e9f, EVERYWHERE_LEFT, EVERYWHERE_RIGHT, 2f));
        assertEquals(limit, UnderlineMarker.waveStrokeValues(0f, Float.MAX_VALUE, 0f, Float.MAX_VALUE, 0.001f));
        float[] strokes = new float[limit];
        assertEquals(limit, UnderlineMarker.waveStrokes(strokes, 0, -1e9f, 1e9f, EVERYWHERE_LEFT, EVERYWHERE_RIGHT, 50f, 2f));
    }

    private static float[] strokes(float left, float right, float centerY, float width) {
        return visibleStrokes(left, right, EVERYWHERE_LEFT, EVERYWHERE_RIGHT, centerY, width);
    }

    private static float[] visibleStrokes(float left, float right, float visibleLeft, float visibleRight,
                                          float centerY, float width) {
        float[] strokes = new float[UnderlineMarker.waveStrokeValues(left, right, visibleLeft, visibleRight, width)];
        assertEquals(strokes.length,
                UnderlineMarker.waveStrokes(strokes, 0, left, right, visibleLeft, visibleRight, centerY, width));
        return strokes;
    }
}
