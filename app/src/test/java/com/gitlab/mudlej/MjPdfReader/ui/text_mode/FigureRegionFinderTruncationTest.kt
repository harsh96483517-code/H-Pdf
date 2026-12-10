// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FigureRegionFinderTruncationTest {

    private val chart = listOf(
        floatArrayOf(100f, 400f, 400f, 401f, 2f),
        floatArrayOf(100f, 400f, 101f, 600f, 2f),
        floatArrayOf(120f, 400f, 160f, 500f, 2f),
        floatArrayOf(180f, 400f, 220f, 560f, 2f),
        floatArrayOf(240f, 400f, 280f, 450f, 2f),
        floatArrayOf(300f, 400f, 340f, 590f, 2f),
    )

    private val photo = floatArrayOf(100f, 100f, 300f, 250f, 1f)

    private val lines = listOf(
        FigureTextLine(72f, 720f, 340f, 728f, "The yearly sales grew in every region that the company serves today"),
        FigureTextLine(72f, 708f, 330f, 716f, "and the report below shows the totals for each of the four years."),
        FigureTextLine(130f, 386f, 146f, 394f, "2019"),
        FigureTextLine(190f, 386f, 206f, 394f, "2020"),
        FigureTextLine(100f, 360f, 192f, 368f, "Figure 1: Sales by year"),
    )

    private fun regions(objects: List<FloatArray>, truncated: Boolean): PageObjectRegions {
        val raw = DoubleArray(objects.size * PageObjectRegions.VALUES_PER_OBJECT)
        objects.forEachIndexed { index, values ->
            for (field in 0 until PageObjectRegions.VALUES_PER_OBJECT) {
                raw[index * PageObjectRegions.VALUES_PER_OBJECT + field] = values[field].toDouble()
            }
        }
        return PageObjectRegions.fromRaw(raw, 612f, 792f, truncated = truncated)
    }

    @Test
    fun aCompletePageFindsTheVectorChartAndThePhoto() {
        val found = FigureRegionFinder.layout(regions(chart + listOf(photo), truncated = false), lines, RepeatingImages.NONE, true)
        assertEquals(setOf(PageObjectRegions.KIND_PATH, PageObjectRegions.KIND_IMAGE), found.regions.map { it.kind }.toSet())
        assertTrue(found.removedLines.any { it })
    }

    @Test
    fun aTruncatedPageKeepsItsImagesAndSkipsVectorDetection() {
        val found = FigureRegionFinder.layout(regions(chart + listOf(photo), truncated = true), lines, RepeatingImages.NONE, true)
        assertEquals(listOf(FigureRegion(100f, 100f, 300f, 250f, PageObjectRegions.KIND_IMAGE)), found.regions)
        assertTrue(found.candidates.isEmpty())
        assertFalse(found.removedLines.any { it })
    }

    @Test
    fun aTruncatedPageWithOnlyPathsMayHoldNoFigures() {
        assertTrue(FigureRegionFinder.mayHoldFigures(regions(chart, truncated = false), detectVectorFigures = true))
        assertFalse(FigureRegionFinder.mayHoldFigures(regions(chart, truncated = true), detectVectorFigures = true))
        assertTrue(FigureRegionFinder.mayHoldFigures(regions(chart + listOf(photo), truncated = true), detectVectorFigures = true))
    }

    @Test
    fun aTruncatedPageGivesOnlyImagesToTheRepeatingProfile() {
        val complete = FigureRegionFinder.repeatableObjects(regions(chart + listOf(photo), truncated = false), detectVectorFigures = true)
        val truncated = FigureRegionFinder.repeatableObjects(regions(chart + listOf(photo), truncated = true), detectVectorFigures = true)
        assertTrue(complete.any { it.kind == PageObjectRegions.KIND_PATH })
        assertEquals(listOf(PageObjectRegions.KIND_IMAGE), truncated.map { it.kind })
    }

    @Test
    fun fromRawCarriesTheTruncatedFlagAndDefaultsToComplete() {
        assertFalse(PageObjectRegions.fromRaw(DoubleArray(0), 1f, 1f).truncated)
        assertTrue(PageObjectRegions.fromRaw(DoubleArray(0), 1f, 1f, truncated = true).truncated)
        assertTrue(PageObjectRegions.fromPageGeometry(DoubleArray(0), floatArrayOf(0f, 0f, 1f, 1f, 0f), truncated = true)!!.truncated)
    }
}
