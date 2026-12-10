// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.pdf

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageCharMetricsHeadingTagTest {

    private fun record(headingTagLevel: Double, codePoint: Double = 65.0, fontNameIndex: Double = 0.0) = doubleArrayOf(
        1.0, 2.0, 3.0, 4.0, 12.0, 400.0, codePoint, 0.0, 32.0, 12.0, fontNameIndex, headingTagLevel,
    )

    @Test
    fun sizesThatAreNotWholeTwelveValueRecordsAreRejected() {
        for (size in listOf(1, 9, 11, 13, 22, 23, 25)) {
            assertNull("size=$size", PageCharMetrics.fromRawWithHeadingTags(DoubleArray(size), emptyArray()))
        }
        assertNull(PageCharMetrics.fromRawWithHeadingTags(doubleArrayOf(), arrayOf("Courier")))
    }

    @Test
    fun twelveValueRecordsUnpackEveryFieldInOrder() {
        val metrics = requireNotNull(PageCharMetrics.fromRawWithHeadingTags(
            doubleArrayOf(
                1.25, 2.5, 3.75, 4.0, 1.0, 400.0, 65.0, 0.5, 3.0, 12.5, 1.0, 2.0,
                11.25, 12.5, 13.75, 14.0, 24.5, 700.0, 66.0, 1.5, 8.0, 24.5, 0.0, 0.0,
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
        assertArrayEquals(intArrayOf(2, 0), metrics.headingTagLevel)
    }

    @Test
    fun everyLevelFromOneToSixIsKept() {
        val values = (1..6).flatMap { record(it.toDouble()).toList() }.toDoubleArray()
        val metrics = requireNotNull(PageCharMetrics.fromRawWithHeadingTags(values, arrayOf("Helvetica")))
        assertArrayEquals(intArrayOf(1, 2, 3, 4, 5, 6), metrics.headingTagLevel)
    }

    @Test
    fun invalidLevelsBecomeNone() {
        val levels = listOf(-1.0, 7.0, 100.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0.0)
        val values = levels.flatMap { record(it).toList() }.toDoubleArray()
        val metrics = requireNotNull(PageCharMetrics.fromRawWithHeadingTags(values, arrayOf("Helvetica")))
        assertArrayEquals(IntArray(levels.size), metrics.headingTagLevel)
    }

    @Test
    fun elevenValueRecordsHaveNoHeadingTags() {
        val metrics = requireNotNull(PageCharMetrics.fromRaw(
            doubleArrayOf(1.0, 2.0, 3.0, 4.0, 12.0, 400.0, 65.0, 0.0, 32.0, 12.0, 0.0),
            arrayOf("Helvetica"),
        ))
        assertArrayEquals(intArrayOf(0), metrics.headingTagLevel)
        assertEquals("Helvetica", metrics.fontNameAt(0))
    }

    @Test
    fun nineValueRecordsHaveNoHeadingTags() {
        val metrics = requireNotNull(PageCharMetrics.fromRaw(doubleArrayOf(1.0, 2.0, 3.0, 4.0, 12.0, 400.0, 65.0, 0.0, 32.0)))
        assertArrayEquals(intArrayOf(0), metrics.headingTagLevel)
    }

    @Test
    fun nineParameterConstructorDefaultsToNoHeadingTags() {
        val metrics = PageCharMetrics(
            2, FloatArray(2), FloatArray(2), FloatArray(2), FloatArray(2), FloatArray(2),
            IntArray(2), IntArray(2), FloatArray(2), IntArray(2),
        )
        assertArrayEquals(intArrayOf(0, 0), metrics.headingTagLevel)
    }

    @Test
    fun fontNameIndexStaysSanitizedInTheTwelveValueForm() {
        val metrics = requireNotNull(PageCharMetrics.fromRawWithHeadingTags(record(1.0, fontNameIndex = 3.0), arrayOf("Helvetica")))
        assertArrayEquals(intArrayOf(PageCharMetrics.NO_FONT_NAME), metrics.fontNameIndex)
        assertArrayEquals(intArrayOf(1), metrics.headingTagLevel)
    }
}
