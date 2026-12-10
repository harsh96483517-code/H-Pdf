// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VectorFigureFinderTest {

    private fun path(left: Float, bottom: Float, right: Float, top: Float) =
        floatArrayOf(left, bottom, right, top, PageObjectRegions.KIND_PATH.toFloat())

    private fun image(left: Float, bottom: Float, right: Float, top: Float) =
        floatArrayOf(left, bottom, right, top, PageObjectRegions.KIND_IMAGE.toFloat())

    private fun regions(objects: List<FloatArray>): PageObjectRegions {
        val raw = DoubleArray(objects.size * PageObjectRegions.VALUES_PER_OBJECT)
        objects.forEachIndexed { index, values ->
            for (field in 0 until PageObjectRegions.VALUES_PER_OBJECT) {
                raw[index * PageObjectRegions.VALUES_PER_OBJECT + field] = values[field].toDouble()
            }
        }
        return PageObjectRegions.fromRaw(raw, PAGE_WIDTH, PAGE_HEIGHT)
    }

    private fun line(text: String, left: Float, baseline: Float, size: Float = 8f) =
        FigureTextLine(left, baseline, left + text.length * size * 0.5f, baseline + size, text)

    private val chart = listOf(
        path(100f, 400f, 400f, 401f),
        path(100f, 400f, 101f, 600f),
        path(120f, 400f, 160f, 500f),
        path(180f, 400f, 220f, 560f),
        path(240f, 400f, 280f, 450f),
        path(300f, 400f, 340f, 590f),
    )

    private val body = listOf(
        line("The yearly sales grew in every region that the company serves today", 72f, 720f),
        line("and the report below shows the totals for each of the four years.", 72f, 708f),
    )

    private val axisLabels = listOf(
        line("2019", 130f, 386f),
        line("2020", 190f, 386f),
        line("2021", 250f, 386f),
        line("2022", 310f, 386f),
    )

    private val legend = line("Units", 350f, 580f)
    private val caption = line("Figure 1: Sales by year", 100f, 360f)

    private fun chartLines() = body + axisLabels + legend + caption

    private fun candidates(objects: List<FloatArray>, lines: List<FigureTextLine>, repeating: RepeatingImages = RepeatingImages.NONE) =
        VectorFigureFinder.candidates(regions(objects), lines, repeating)

    private fun verdicts(objects: List<FloatArray>, lines: List<FigureTextLine>) =
        candidates(objects, lines).map { it.verdict }

    private fun layout(objects: List<FloatArray>, lines: List<FigureTextLine>, detect: Boolean = true) =
        FigureRegionFinder.layout(regions(objects), lines, RepeatingImages.NONE, detect)

    @Test
    fun touchingAndNearPathsClusterAndFarPathsStayApart() {
        val clusters = VectorFigureFinder.cluster(
            listOf(
                FigureRegion(100f, 100f, 150f, 150f, PageObjectRegions.KIND_PATH),
                FigureRegion(152f, 120f, 200f, 160f, PageObjectRegions.KIND_PATH),
                FigureRegion(300f, 100f, 350f, 150f, PageObjectRegions.KIND_PATH),
            )
        )
        assertEquals(2, clusters.size)
        val joined = clusters.single { it.members.size == 2 }
        assertEquals(FigureRegion(100f, 100f, 200f, 160f, PageObjectRegions.KIND_PATH), joined.bounds)
    }

    @Test
    fun clustersThatGrowIntoEachOtherMergeOnALaterPass() {
        val clusters = VectorFigureFinder.cluster(
            listOf(
                FigureRegion(100f, 100f, 300f, 101f, PageObjectRegions.KIND_PATH),
                FigureRegion(100f, 100f, 101f, 300f, PageObjectRegions.KIND_PATH),
                FigureRegion(200f, 200f, 220f, 220f, PageObjectRegions.KIND_PATH),
            )
        )
        assertEquals(1, clusters.size)
    }

    @Test
    fun aBarChartIsAcceptedAndItsAxisLabelsJoinTheRegion() {
        val found = layout(chart, chartLines())
        assertEquals(listOf(VectorVerdict.ACCEPTED), found.candidates.map { it.verdict })
        val region = found.regions.single()
        assertEquals(PageObjectRegions.KIND_PATH, region.kind)
        assertEquals(386f, region.bottom)
        assertEquals(600f, region.top)
    }

    @Test
    fun textInsideAnAcceptedChartIsLeftOutAndTheCaptionAndBodyStay() {
        val lines = chartLines()
        val found = layout(chart, lines)
        val removed = lines.filterIndexed { index, _ -> found.removedLines[index] }.map { it.text }
        assertEquals(listOf("2019", "2020", "2021", "2022", "Units"), removed)
    }

    @Test
    fun aLongLineInsideAnAcceptedRegionStaysInTheText() {
        val long = line("Total sales over the four years were one million units", 110f, 570f, size = 4f)
        val lines = chartLines() + long
        val found = layout(chart, lines)
        assertEquals(VectorVerdict.ACCEPTED, found.candidates.single().verdict)
        assertFalse(found.removedLines[lines.indexOf(long)])
    }

    @Test
    fun aPageFrameIsNeverAFigure() {
        assertTrue(VectorFigureFinder.pathObjects(regions(listOf(path(10f, 10f, 602f, 782f)))).isEmpty())
        val frame = listOf(
            path(20f, 20f, 592f, 21f), path(20f, 771f, 592f, 772f), path(20f, 20f, 21f, 772f), path(591f, 20f, 592f, 772f),
        )
        assertEquals(listOf(VectorVerdict.PAGE_COVER), verdicts(frame, body))
    }

    @Test
    fun aSingleRuleIsTooSmall() {
        assertEquals(listOf(VectorVerdict.TOO_SMALL), verdicts(listOf(path(72f, 500f, 540f, 501f)), body))
    }

    @Test
    fun aClusterOfTwoPathsHasTooFewPaths() {
        val two = listOf(path(100f, 300f, 300f, 450f), path(150f, 350f, 250f, 400f))
        assertEquals(listOf(VectorVerdict.FEW_PATHS), verdicts(two, body))
    }

    @Test
    fun boxedTextHasNoDrawing() {
        val box = listOf(
            path(100f, 300f, 500f, 400f),
            path(100f, 300f, 500f, 301f), path(100f, 399f, 500f, 400f), path(100f, 300f, 101f, 400f), path(499f, 300f, 500f, 400f),
            path(110f, 360f, 490f, 375f), path(110f, 330f, 490f, 345f),
        )
        val lines = body + line("Note: see the list of changes", 120f, 364f) + line("published on the first page", 120f, 334f)
        assertEquals(listOf(VectorVerdict.NO_DRAWING), verdicts(box, lines))
    }

    @Test
    fun equalWidthStripsAreNotADrawing() {
        val strips = (0 until 5).map { path(100f, 300f + it * 20f, 400f, 318f + it * 20f) }
        assertEquals(listOf(VectorVerdict.NO_DRAWING), verdicts(strips, body))
    }

    @Test
    fun aRuledTableWithTextIsATable() {
        val rows = (0..5).map { path(100f, 300f + it * 30f, 500f, 300.5f + it * 30f) }
        val columns = listOf(100f, 200f, 300f, 400f, 500f).map { path(it, 300f, it + 0.5f, 450.5f) }
        val shading = listOf(path(205f, 335f, 295f, 355f), path(305f, 395f, 395f, 415f))
        val cells = (0 until 5).flatMap { row ->
            listOf(line("Name $row", 110f, 310f + row * 30f), line("Value", 410f, 310f + row * 30f))
        }
        assertEquals(listOf(VectorVerdict.TABLE), verdicts(rows + columns + shading, body + cells))
    }

    @Test
    fun severalLongLinesInsideMakeItProse() {
        val prose = listOf(
            line("The first long sentence of prose sits inside the chart box", 110f, 560f, size = 4f),
            line("and a second long sentence of prose follows right below it", 110f, 552f, size = 4f),
        )
        assertEquals(listOf(VectorVerdict.PROSE), verdicts(chart, body + prose))
    }

    @Test
    fun largeTextInsideIsAHeadingNotAFigure() {
        val heading = line("Annual report", 150f, 520f, size = 24f)
        assertEquals(listOf(VectorVerdict.HEADING_TEXT), verdicts(chart, body + heading))
    }

    @Test
    fun aSmallIconBesideSeveralLinesIsATextPanel() {
        val panel = listOf(
            path(100f, 300f, 500f, 450f),
            path(125f, 400f, 145f, 420f),
            path(128f, 403f, 142f, 417f),
        )
        val lines = body + listOf(
            line("Warning about the device", 160f, 420f),
            line("Keep it away from water", 160f, 400f),
            line("Read the manual first", 160f, 380f),
        )
        assertEquals(listOf(VectorVerdict.TEXT_PANEL), verdicts(panel, lines))
    }

    @Test
    fun aWideStripAtThePageEdgeIsABanner() {
        val banner = listOf(
            path(0f, 0f, 612f, 2f),
            path(40f, 2f, 100f, 58f),
            path(300f, 2f, 360f, 58f),
            path(500f, 2f, 560f, 58f),
            path(0f, 58f, 612f, 60f),
        )
        assertEquals(listOf(VectorVerdict.BANNER), verdicts(banner, body))
    }

    @Test
    fun aRegionThatRepeatsAcrossPagesIsRejected() {
        val bounds = FigureRegion(100f, 400f, 400f, 600f, PageObjectRegions.KIND_PATH)
        val repeating = RepeatingImages(listOf(RepeatingImageRectangle.of(bounds)))
        assertEquals(listOf(VectorVerdict.REPEATING), candidates(chart, chartLines(), repeating).map { it.verdict })
    }

    @Test
    fun anAcceptedChartMergesWithAnImageItTouches() {
        val found = layout(chart + listOf(image(400f, 450f, 480f, 550f)), chartLines())
        val region = found.regions.single()
        assertEquals(PageObjectRegions.KIND_PATH, region.kind)
        assertEquals(480f, region.right)
        assertEquals(100f, region.left)
    }

    @Test
    fun anImageStaysWhenTheMergeWouldCoverThePage() {
        val photo = image(0f, 0f, 612f, 560f)
        val tallChart = chart + listOf(path(350f, 400f, 390f, 700f), path(100f, 400f, 101f, 700f))
        val found = layout(tallChart + listOf(photo), chartLines())
        assertEquals(VectorVerdict.ACCEPTED, found.candidates.single().verdict)
        assertEquals(listOf(FigureRegion(0f, 0f, 612f, 560f, PageObjectRegions.KIND_IMAGE)), found.regions)
        assertTrue(found.removedLines.none { it })
    }

    @Test
    fun withoutTextLinesNoVectorFigureIsMade() {
        val found = layout(chart, emptyList())
        assertTrue(found.regions.isEmpty())
        assertTrue(found.candidates.isEmpty())
    }

    @Test
    fun theSwitchOffGivesTheImageResultAndRemovesNothing() {
        val objects = chart + listOf(image(72f, 100f, 300f, 300f))
        val lines = chartLines()
        val off = layout(objects, lines, detect = false)
        val summaries = lines.map { StructuredLineSummary(it.text, it.bottom, it.left, it.right, it.height) }
        assertEquals(FigureRegionFinder.find(regions(objects), summaries), off.regions)
        assertTrue(off.candidates.isEmpty())
        assertEquals(lines.size, off.removedLines.size)
        assertTrue(off.removedLines.none { it })
    }

    @Test
    fun repeatableObjectsAddVectorClustersOnlyWhenDetectionIsOn() {
        val page = regions(chart + listOf(image(72f, 100f, 300f, 300f)))
        assertEquals(FigureRegionFinder.imageObjects(page), FigureRegionFinder.repeatableObjects(page, false))
        val on = FigureRegionFinder.repeatableObjects(page, true)
        assertTrue(on.contains(FigureRegion(100f, 400f, 400f, 600f, PageObjectRegions.KIND_PATH)))
    }

    @Test
    fun aPageMayHoldFiguresWithAnImageOrEnoughPaths() {
        assertTrue(FigureRegionFinder.mayHoldFigures(regions(listOf(image(72f, 100f, 300f, 300f)))))
        assertTrue(FigureRegionFinder.mayHoldFigures(regions(chart.take(3)), true))
        assertFalse(FigureRegionFinder.mayHoldFigures(regions(chart.take(3)), false))
        assertFalse(FigureRegionFinder.mayHoldFigures(regions(chart.take(2)), true))
    }

    @Test
    fun cjkLettersCountDouble() {
        assertEquals(8, FigureTextLine(0f, 0f, 10f, 10f, "環境保護").letterCount)
        assertEquals(4, FigureTextLine(0f, 0f, 10f, 10f, "ab c d").letterCount)
        assertEquals(6, FigureTextLine(0f, 0f, 10f, 10f, "ひカ한").letterCount)
        assertEquals(3, FigureTextLine(0f, 0f, 10f, 10f, "ー。a").letterCount)
    }

    @Test
    fun wideScriptsMatchTheUnicodeScriptsOfHanKanaAndHangul() {
        val wide = setOf(
            Character.UnicodeScript.HAN,
            Character.UnicodeScript.HIRAGANA,
            Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.HANGUL,
        )
        for (codePoint in 0..Character.MAX_CODE_POINT) {
            val script = Character.UnicodeScript.of(codePoint)
            if (script == Character.UnicodeScript.UNKNOWN) continue
            assertEquals("U+%04X is %s".format(codePoint, script), script in wide, isWideScript(codePoint))
        }
    }

    private companion object {
        const val PAGE_WIDTH = 612f
        const val PAGE_HEIGHT = 792f
    }
}
