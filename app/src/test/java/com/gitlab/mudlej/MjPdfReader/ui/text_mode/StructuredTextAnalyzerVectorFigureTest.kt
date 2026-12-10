// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredTextAnalyzerVectorFigureTest {

    private val chartPaths = listOf(
        floatArrayOf(100f, 400f, 400f, 401f),
        floatArrayOf(100f, 400f, 101f, 600f),
        floatArrayOf(120f, 400f, 160f, 500f),
        floatArrayOf(180f, 400f, 220f, 560f),
        floatArrayOf(240f, 400f, 280f, 450f),
        floatArrayOf(300f, 400f, 340f, 590f),
    )

    private fun regions(): PageObjectRegions {
        val raw = DoubleArray(chartPaths.size * PageObjectRegions.VALUES_PER_OBJECT)
        chartPaths.forEachIndexed { index, box ->
            for (field in 0 until 4) raw[index * PageObjectRegions.VALUES_PER_OBJECT + field] = box[field].toDouble()
            raw[index * PageObjectRegions.VALUES_PER_OBJECT + 4] = PageObjectRegions.KIND_PATH.toDouble()
        }
        return PageObjectRegions.fromRaw(raw, PAGE_WIDTH, PAGE_HEIGHT)
    }

    private fun metrics(): PageCharMetrics = StructuredPageMetricsBuilder()
        .textLine("The yearly sales grew in every region that the company serves today", 72f, 720f)
        .textLine("and the report below shows the totals for each of the four years.", 72f, 708f)
        .textLine("Units", 350f, 580f, size = 8f)
        .textLine("Figure 1: Sales by year", 100f, 360f)
        .textLine("The chart above shows that the last year was the strongest one by far.", 72f, 300f)
        .build()

    private fun analyze(metrics: PageCharMetrics, detectVectorFigures: Boolean): StructuredPage =
        checkNotNull(
            StructuredTextAnalyzer.analyze(
                metrics, true, true, true, false, null, 0, regions(), true, detectVectorFigures,
            ) { it }
        )

    @Test
    fun theOverloadWithoutTheSwitchDetectsVectorFigures() {
        val metrics = metrics()
        val plain = StructuredTextAnalyzer.analyze(metrics, true, true, true, false, null, 0, regions(), true) { it }
        assertEquals(analyze(metrics, true).blocks, checkNotNull(plain).blocks)
    }

    @Test
    fun withDetectionOffTheChartLabelStaysInTheText() {
        val off = analyze(metrics(), false)
        assertTrue(off.blocks.none { it is StructuredBlock.Figure })
        assertTrue(off.blocks.any { it.text.contains("Units") })
    }

    @Test
    fun withDetectionOnTheChartIsAFigureAndItsLabelLeavesTheText() {
        val page = analyze(metrics(), true)
        val figures = page.blocks.filterIsInstance<StructuredBlock.Figure>()
        assertEquals(1, figures.size)
        assertEquals(PageObjectRegions.KIND_PATH, figures.single().kind)
        assertFalse(page.blocks.any { it !is StructuredBlock.Figure && it.text.contains("Units") })
        assertTrue(page.blocks.any { it.text.contains("Figure 1: Sales by year") })
        assertTrue(page.blocks.any { it.text.contains("strongest") })
    }

    @Test
    fun theFigureIsPlacedBetweenTheTextAboveAndTheCaptionBelow() {
        val page = analyze(metrics(), true)
        val figureIndex = page.blocks.indexOfFirst { it is StructuredBlock.Figure }
        val captionIndex = page.blocks.indexOfFirst { it.text.contains("Figure 1") }
        val introIndex = page.blocks.indexOfFirst { it.text.contains("yearly sales") }
        assertTrue(introIndex < figureIndex)
        assertTrue(figureIndex < captionIndex)
    }

    private companion object {
        const val PAGE_WIDTH = 612f
        const val PAGE_HEIGHT = 792f
    }
}
