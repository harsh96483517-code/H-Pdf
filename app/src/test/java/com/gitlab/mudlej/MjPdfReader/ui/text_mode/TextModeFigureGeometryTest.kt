// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextModeFigureGeometryTest {

    private val figure = StructuredBlock.Figure.OBJECT_REPLACEMENT
    private val megabyte = 1024L * 1024L

    private fun region(width: Float, height: Float, rotation: Int = 0) = TextModeFigureSpanMarker(
        left = 100f,
        bottom = 200f,
        right = 100f + width,
        top = 200f + height,
        pageWidth = 612f,
        pageHeight = 792f,
        kind = 1,
        pageRotation = rotation,
    )

    @Test
    fun displayedSizeKeepsUprightAndHalfTurnedRegions() {
        for (rotation in listOf(0, 2, 4, -2)) {
            assertEquals(200f, TextModeFigureGeometry.displayedWidth(region(200f, 100f, rotation)))
            assertEquals(100f, TextModeFigureGeometry.displayedHeight(region(200f, 100f, rotation)))
        }
    }

    @Test
    fun displayedSizeSwapsOnQuarterTurns() {
        for (rotation in listOf(1, 3, -1, 5)) {
            assertEquals(100f, TextModeFigureGeometry.displayedWidth(region(200f, 100f, rotation)))
            assertEquals(200f, TextModeFigureGeometry.displayedHeight(region(200f, 100f, rotation)))
        }
    }

    @Test
    fun smallFigureIsCappedAtTwiceItsSizeInDp() {
        val size = TextModeFigureGeometry.inlineSize(100f, 50f, 1000, 2000, 2.75f)
        assertEquals(TextModeFigureSize(550, 275), size)
    }

    @Test
    fun wideFigureFillsTheContentWidth() {
        val size = TextModeFigureGeometry.inlineSize(500f, 250f, 1000, 2000, 2.75f)
        assertEquals(TextModeFigureSize(1000, 500), size)
    }

    @Test
    fun tallFigureIsCappedAtEightyPercentOfTheViewportWithItsAspectKept() {
        val size = TextModeFigureGeometry.inlineSize(100f, 1000f, 1000, 2000, 3f)
        assertEquals(1600, size.heightPx)
        assertEquals(160, size.widthPx)
    }

    @Test
    fun quarterTurnedRegionIsSizedFromItsDisplayedAspect() {
        val turned = region(400f, 100f, 1)
        val size = TextModeFigureGeometry.inlineSize(
            TextModeFigureGeometry.displayedWidth(turned),
            TextModeFigureGeometry.displayedHeight(turned),
            1000,
            4000,
            3f,
        )
        assertEquals(TextModeFigureSize(600, 2400), size)
    }

    @Test
    fun narrowerContentShrinksTheFigure() {
        val wide = TextModeFigureGeometry.inlineSize(500f, 250f, 1000, 2000, 2.75f)
        val narrow = TextModeFigureGeometry.inlineSize(500f, 250f, 700, 2000, 2.75f)
        assertEquals(TextModeFigureSize(700, 350), narrow)
        assertTrue(narrow.widthPx < wide.widthPx)
    }

    @Test
    fun unknownViewportLeavesHeightUncapped() {
        val size = TextModeFigureGeometry.inlineSize(100f, 1000f, 1000, 0, 3f)
        assertEquals(TextModeFigureSize(600, 6000), size)
    }

    @Test
    fun emptyRegionGivesAOnePixelHighLine() {
        assertEquals(TextModeFigureSize(1000, 1), TextModeFigureGeometry.inlineSize(0f, 50f, 1000, 2000, 2f))
        assertEquals(TextModeFigureSize(1000, 1), TextModeFigureGeometry.inlineSize(Float.NaN, 50f, 1000, 2000, 2f))
        assertEquals(TextModeFigureSize(1, 1), TextModeFigureGeometry.inlineSize(100f, 50f, 0, 2000, 2f))
    }

    @Test
    fun viewerRendersThreeScreenWidths() {
        val size = TextModeFigureGeometry.viewerRenderSize(300f, 200f, 1080, 3, 512 * megabyte)
        assertEquals(TextModeFigureSize(3240, 2160), size)
    }

    @Test
    fun viewerRenderStaysWithinTheSideLimit() {
        val size = TextModeFigureGeometry.viewerRenderSize(100f, 200f, 1080, 3, 512 * megabyte)!!
        assertEquals(4096, size.heightPx)
        assertEquals(2048, size.widthPx)
    }

    @Test
    fun viewerRenderStaysWithinThePixelLimit() {
        val size = TextModeFigureGeometry.viewerRenderSize(100f, 100f, 1440, 3, 2048 * megabyte)!!
        assertTrue(size.widthPx.toLong() * size.heightPx <= 16_000_000L)
        assertEquals(size.widthPx, size.heightPx)
    }

    @Test
    fun viewerRenderShrinksOnASmallHeap() {
        val size = TextModeFigureGeometry.viewerRenderSize(100f, 100f, 1080, 3, 64 * megabyte)!!
        assertTrue(size.widthPx.toLong() * size.heightPx * 4 <= 16 * megabyte)
    }

    @Test
    fun viewerRenderRefusesEmptyInput() {
        assertNull(TextModeFigureGeometry.viewerRenderSize(0f, 100f, 1080, 3, 512 * megabyte))
        assertNull(TextModeFigureGeometry.viewerRenderSize(100f, 100f, 0, 3, 512 * megabyte))
    }

    @Test
    fun cacheIsAnEighthOfTheHeapAndAtMostFortyEightMegabytes() {
        assertEquals(16 * megabyte, TextModeFigureGeometry.cacheMaxBytes(128 * megabyte).toLong())
        assertEquals(32 * megabyte, TextModeFigureGeometry.cacheMaxBytes(256 * megabyte).toLong())
        assertEquals(48 * megabyte, TextModeFigureGeometry.cacheMaxBytes(512 * megabyte).toLong())
        assertEquals(48 * megabyte, TextModeFigureGeometry.cacheMaxBytes(Long.MAX_VALUE).toLong())
    }

    @Test
    fun renderSizeKeepsAFigureThatFitsAQuarterOfTheCache() {
        val size = TextModeFigureGeometry.renderSizeWithin(1000, 1920, (48 * megabyte).toInt())
        assertEquals(TextModeFigureSize(1000, 1920), size)
    }

    @Test
    fun renderSizeShrinksAFigureLargerThanTheCacheWithItsAspectKept() {
        val cacheBytes = (4 * megabyte).toInt()
        val size = TextModeFigureGeometry.renderSizeWithin(1000, 2000, cacheBytes)
        assertTrue(size.widthPx.toLong() * size.heightPx * 4 <= cacheBytes / TextModeFigureGeometry.CACHE_SHARE_PER_FIGURE)
        assertEquals(2.0, size.heightPx.toDouble() / size.widthPx, 0.01)
        assertTrue(size.widthPx > 0)
    }

    @Test
    fun renderSizeStaysWithinTheSideLimit() {
        val size = TextModeFigureGeometry.renderSizeWithin(5000, 1000, Int.MAX_VALUE)
        assertEquals(TextModeFigureSize(4096, 819), size)
    }

    @Test
    fun renderSizeOfATinyCacheIsStillOnePixel() {
        val size = TextModeFigureGeometry.renderSizeWithin(1000, 1000, 1)
        assertEquals(TextModeFigureSize(1, 1), size)
    }

    @Test
    fun stripRemovesAFigureBetweenParagraphsWithItsSeparator() {
        assertEquals("one\n\ntwo", TextModeFigureGeometry.stripFigures("one\n\n$figure\n\ntwo"))
        assertEquals("one\ntwo", TextModeFigureGeometry.stripFigures("one\n$figure\ntwo"))
    }

    @Test
    fun stripRemovesStackedFigures() {
        assertEquals("one\n\ntwo", TextModeFigureGeometry.stripFigures("one\n\n$figure\n\n$figure\n\ntwo"))
    }

    @Test
    fun stripRemovesLeadingAndTrailingFigures() {
        assertEquals("two", TextModeFigureGeometry.stripFigures("$figure\n\ntwo"))
        assertEquals("one", TextModeFigureGeometry.stripFigures("one\n\n$figure"))
        assertEquals("one", TextModeFigureGeometry.stripFigures("one\n\n$figure\n\n"))
        assertEquals("", TextModeFigureGeometry.stripFigures(figure))
    }

    @Test
    fun stripLeavesTextWithoutFiguresUnchanged() {
        val text = "one\n\n\ntwo\n"
        assertEquals(text, TextModeFigureGeometry.stripFigures(text))
        assertFalse(TextModeFigureGeometry.stripFigures("a${figure}b").contains(figure))
        assertEquals("ab", TextModeFigureGeometry.stripFigures("a${figure}b"))
    }
}
