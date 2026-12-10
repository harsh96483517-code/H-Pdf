// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.pdf

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageObjectRegionsTest {

    @Test
    fun fromRawReadsFiveValuesPerObjectInOrder() {
        val raw = doubleArrayOf(
            10.0, 20.0, 110.0, 220.0, 1.0,
            30.5, 40.25, 60.75, 80.0, 2.0,
        )
        val regions = PageObjectRegions.fromRaw(raw, 612f, 792f)
        assertEquals(2, regions.count)
        assertArrayEquals(floatArrayOf(10f, 30.5f), regions.left, 0f)
        assertArrayEquals(floatArrayOf(20f, 40.25f), regions.bottom, 0f)
        assertArrayEquals(floatArrayOf(110f, 60.75f), regions.right, 0f)
        assertArrayEquals(floatArrayOf(220f, 80f), regions.top, 0f)
        assertArrayEquals(intArrayOf(PageObjectRegions.KIND_IMAGE, PageObjectRegions.KIND_PATH), regions.kind)
    }

    @Test
    fun fromRawIgnoresTrailingPartialObject() {
        val raw = doubleArrayOf(1.0, 2.0, 3.0, 4.0, 1.0, 5.0, 6.0, 7.0)
        val regions = PageObjectRegions.fromRaw(raw, 100f, 100f)
        assertEquals(1, regions.count)
        assertEquals(1, regions.left.size)
        assertEquals(4f, regions.top[0], 0f)
    }

    @Test
    fun fromRawWithNoValuesGivesNoObjects() {
        val regions = PageObjectRegions.fromRaw(DoubleArray(0), 100f, 200f)
        assertEquals(0, regions.count)
        assertEquals(100f, regions.pageWidth, 0f)
        assertEquals(200f, regions.pageHeight, 0f)
    }

    @Test
    fun fromRawDefaultsCropToPageSizeFromTheOriginAndRotationToZero() {
        val regions = PageObjectRegions.fromRaw(DoubleArray(0), 595f, 842f)
        assertEquals(0f, regions.cropLeft, 0f)
        assertEquals(0f, regions.cropBottom, 0f)
        assertEquals(595f, regions.cropRight, 0f)
        assertEquals(842f, regions.cropTop, 0f)
        assertEquals(0, regions.pageRotation)
    }

    @Test
    fun fromRawKeepsGivenCropAndNormalizesRotation() {
        val regions = PageObjectRegions.fromRaw(DoubleArray(0), 560f, 720f, 130f, 230f, 690f, 950f, 5)
        assertEquals(130f, regions.cropLeft, 0f)
        assertEquals(230f, regions.cropBottom, 0f)
        assertEquals(690f, regions.cropRight, 0f)
        assertEquals(950f, regions.cropTop, 0f)
        assertEquals(1, regions.pageRotation)
        assertEquals(3, PageObjectRegions.fromRaw(DoubleArray(0), 1f, 1f, pageRotation = -1).pageRotation)
    }

    @Test
    fun fromRawTurnsNonNumericKindIntoZero() {
        val raw = doubleArrayOf(1.0, 2.0, 3.0, 4.0, Double.NaN)
        val regions = PageObjectRegions.fromRaw(raw, 10f, 10f)
        assertEquals(0, regions.kind[0])
    }

    @Test
    fun fromPageGeometryUsesTheCropBoxInUserSpace() {
        val raw = doubleArrayOf(300.0, 400.0, 420.0, 460.0, 1.0)
        val geometry = floatArrayOf(130f, 230f, 690f, 950f, 1f)
        val regions = present(PageObjectRegions.fromPageGeometry(raw, geometry))
        assertEquals(1, regions.count)
        assertEquals(560f, regions.pageWidth, 0f)
        assertEquals(720f, regions.pageHeight, 0f)
        assertEquals(130f, regions.cropLeft, 0f)
        assertEquals(230f, regions.cropBottom, 0f)
        assertEquals(690f, regions.cropRight, 0f)
        assertEquals(950f, regions.cropTop, 0f)
        assertEquals(1, regions.pageRotation)
        assertEquals(300f, regions.left[0], 0f)
    }

    @Test
    fun fromPageGeometryRejectsMissingOrEmptyBoxes() {
        val raw = DoubleArray(0)
        assertNull(PageObjectRegions.fromPageGeometry(raw, FloatArray(0)))
        assertNull(PageObjectRegions.fromPageGeometry(raw, floatArrayOf(0f, 0f, 100f, 100f)))
        assertNull(PageObjectRegions.fromPageGeometry(raw, floatArrayOf(0f, 0f, 0f, 100f, 0f)))
        assertNull(PageObjectRegions.fromPageGeometry(raw, floatArrayOf(0f, 100f, 100f, 50f, 0f)))
        assertNull(PageObjectRegions.fromPageGeometry(raw, floatArrayOf(Float.NaN, 0f, 100f, 100f, 0f)))
        assertNull(PageObjectRegions.fromPageGeometry(raw, floatArrayOf(0f, 0f, Float.POSITIVE_INFINITY, 100f, 0f)))
    }

    @Test
    fun fromPageGeometryTreatsUnreadableRotationAsUpright() {
        val regions = present(
            PageObjectRegions.fromPageGeometry(DoubleArray(0), floatArrayOf(0f, 0f, 100f, 100f, Float.NaN)),
        )
        assertEquals(0, regions.pageRotation)
    }

    @Test
    fun renderableSizeStopsAtTheSideAndPixelLimits() {
        assertTrue(PageObjectRegions.isRenderableSize(1, 1))
        assertTrue(PageObjectRegions.isRenderableSize(4096, 3906))
        assertTrue(PageObjectRegions.isRenderableSize(3906, 4096))
        assertFalse(PageObjectRegions.isRenderableSize(4096, 3907))
        assertFalse(PageObjectRegions.isRenderableSize(4097, 1))
        assertFalse(PageObjectRegions.isRenderableSize(1, 4097))
        assertFalse(PageObjectRegions.isRenderableSize(0, 10))
        assertFalse(PageObjectRegions.isRenderableSize(10, -1))
        assertFalse(PageObjectRegions.isRenderableSize(Int.MAX_VALUE, Int.MAX_VALUE))
    }

    @Test
    fun renderableRegionNeedsFiniteNonEmptyBounds() {
        assertTrue(PageObjectRegions.isRenderableRegion(10f, 20f, 30f, 40f))
        assertFalse(PageObjectRegions.isRenderableRegion(10f, 20f, 10f, 40f))
        assertFalse(PageObjectRegions.isRenderableRegion(10f, 40f, 30f, 20f))
        assertFalse(PageObjectRegions.isRenderableRegion(Float.NaN, 20f, 30f, 40f))
        assertFalse(PageObjectRegions.isRenderableRegion(10f, 20f, Float.POSITIVE_INFINITY, 40f))
    }

    private fun <T> present(value: T?): T {
        assertNotNull(value)
        return value!!
    }
}
