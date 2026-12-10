// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.pdf

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageCharMetricsFontFieldsTest {

    @Test
    fun emptyInputHasNoCharacters() {
        assertNull(PageCharMetrics.fromRaw(doubleArrayOf(), arrayOf("Courier")))
        assertNull(PageCharMetrics.fromRaw(doubleArrayOf(), emptyArray()))
    }

    @Test
    fun sizesThatAreNotWholeElevenValueRecordsAreRejected() {
        for (size in listOf(1, 9, 10, 12, 18, 21, 23)) {
            assertNull("size=$size", PageCharMetrics.fromRaw(DoubleArray(size), emptyArray()))
        }
    }

    @Test
    fun twoCharactersUnpackEveryFieldInOrder() {
        val metrics = requireNotNull(PageCharMetrics.fromRaw(
            doubleArrayOf(
                1.25, 2.5, 3.75, 4.0, 1.0, 400.0, 65.0, 0.5, 3.0, 12.5, 1.0,
                11.25, 12.5, 13.75, 14.0, 24.5, 700.0, 66.0, 1.5, 8.0, 24.5, 0.0,
            ),
            arrayOf("Times-Roman", "Courier"),
        ))

        assertEquals(2, metrics.count)
        assertArrayEquals(floatArrayOf(1.25f, 11.25f), metrics.left, 0f)
        assertArrayEquals(floatArrayOf(2.5f, 12.5f), metrics.bottom, 0f)
        assertArrayEquals(floatArrayOf(3.75f, 13.75f), metrics.right, 0f)
        assertArrayEquals(floatArrayOf(4f, 14f), metrics.top, 0f)
        assertArrayEquals(floatArrayOf(1f, 24.5f), metrics.fontSize, 0f)
        assertArrayEquals(intArrayOf(400, 700), metrics.fontWeight)
        assertArrayEquals(intArrayOf(65, 66), metrics.codePoint)
        assertArrayEquals(floatArrayOf(0.5f, 1.5f), metrics.angleRadians, 0f)
        assertArrayEquals(intArrayOf(3, 8), metrics.fontFlags)
        assertArrayEquals(floatArrayOf(12.5f, 24.5f), metrics.effectiveFontSize, 0f)
        assertArrayEquals(intArrayOf(1, 0), metrics.fontNameIndex)
        assertArrayEquals(arrayOf("Times-Roman", "Courier"), metrics.fontNames)
        assertEquals("Courier", metrics.fontNameAt(0))
        assertEquals("Times-Roman", metrics.fontNameAt(1))
    }

    @Test
    fun unknownFontNameIndexStaysUnknown() {
        val metrics = requireNotNull(PageCharMetrics.fromRaw(
            record(fontNameIndex = -1.0),
            arrayOf("Courier"),
        ))
        assertArrayEquals(intArrayOf(PageCharMetrics.NO_FONT_NAME), metrics.fontNameIndex)
        assertNull(metrics.fontNameAt(0))
    }

    @Test
    fun fontNameIndexOutOfRangeBecomesUnknown() {
        val values = record(fontNameIndex = 2.0) + record(fontNameIndex = -5.0) +
            record(fontNameIndex = Double.NaN) + record(fontNameIndex = 1.0)
        val metrics = requireNotNull(PageCharMetrics.fromRaw(values, arrayOf("Helvetica", "Courier")))
        assertArrayEquals(intArrayOf(-1, -1, -1, 1), metrics.fontNameIndex)
        assertNull(metrics.fontNameAt(0))
        assertEquals("Courier", metrics.fontNameAt(3))
    }

    @Test
    fun fontNameIndexWithNoNamesIsUnknown() {
        val metrics = requireNotNull(PageCharMetrics.fromRaw(record(fontNameIndex = 0.0), emptyArray()))
        assertArrayEquals(intArrayOf(-1), metrics.fontNameIndex)
    }

    @Test
    fun invalidEffectiveSizesBecomeZero() {
        val values = record(effectiveFontSize = -3.0) + record(effectiveFontSize = Double.NaN) +
            record(effectiveFontSize = Double.POSITIVE_INFINITY) + record(effectiveFontSize = 0.0)
        val metrics = requireNotNull(PageCharMetrics.fromRaw(values, emptyArray()))
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 0f), metrics.effectiveFontSize, 0f)
    }

    @Test
    fun effectiveSizeIsPreferredOverGlyphHeight() {
        val metrics = requireNotNull(PageCharMetrics.fromRaw(
            record(bottom = 100.0, top = 114.0, effectiveFontSize = 12.0),
            emptyArray(),
        ))
        assertEquals(12f, metrics.effectiveFontSizeOrGlyphHeight(0), 0f)
    }

    @Test
    fun zeroEffectiveSizeFallsBackToGlyphHeight() {
        val metrics = requireNotNull(PageCharMetrics.fromRaw(
            record(left = 10.0, right = 16.0, bottom = 100.0, top = 114.0, effectiveFontSize = 0.0),
            emptyArray(),
        ))
        assertEquals(14f, metrics.effectiveFontSizeOrGlyphHeight(0), 0f)
    }

    @Test
    fun sidewaysCharacterFallsBackToGlyphWidth() {
        val metrics = requireNotNull(PageCharMetrics.fromRaw(
            record(left = 10.0, right = 24.0, bottom = 100.0, top = 106.0, angle = Math.PI / 2, effectiveFontSize = 0.0),
            emptyArray(),
        ))
        assertEquals(14f, metrics.effectiveFontSizeOrGlyphHeight(0), 0.0001f)
    }

    @Test
    fun nineParameterConstructorDefaultsTheFontFields() {
        val metrics = PageCharMetrics(
            2,
            floatArrayOf(0f, 10f), floatArrayOf(0f, 0f), floatArrayOf(8f, 18f), floatArrayOf(12f, 12f),
            floatArrayOf(1f, 1f), intArrayOf(400, 400), intArrayOf(65, 66), floatArrayOf(0f, 0f), intArrayOf(0, 0),
        )
        assertArrayEquals(floatArrayOf(0f, 0f), metrics.effectiveFontSize, 0f)
        assertArrayEquals(intArrayOf(-1, -1), metrics.fontNameIndex)
        assertEquals(0, metrics.fontNames.size)
        assertNull(metrics.fontNameAt(1))
        assertEquals(12f, metrics.effectiveFontSizeOrGlyphHeight(1), 0f)
    }

    @Test
    fun nineValueLayoutStillParsesWithDefaultFontFields() {
        val metrics = requireNotNull(PageCharMetrics.fromRaw(doubleArrayOf(
            1.0, 2.0, 3.0, 4.0, 12.0, 400.0, 65.0, 0.0, 3.0,
        )))
        assertArrayEquals(floatArrayOf(0f), metrics.effectiveFontSize, 0f)
        assertArrayEquals(intArrayOf(-1), metrics.fontNameIndex)
        assertEquals(0, metrics.fontNames.size)
    }

    private fun record(
        left: Double = 1.0,
        bottom: Double = 2.0,
        right: Double = 3.0,
        top: Double = 4.0,
        angle: Double = 0.0,
        effectiveFontSize: Double = 12.0,
        fontNameIndex: Double = -1.0,
    ) = doubleArrayOf(left, bottom, right, top, 1.0, 400.0, 65.0, angle, 0.0, effectiveFontSize, fontNameIndex)
}
