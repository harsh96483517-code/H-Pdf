// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FigureRegionFinderTest {

    private val textLines = listOf(StructuredLineSummary("Body text", 700f, 72f, 540f, 10f))

    private fun regions(vararg objects: FloatArray, width: Float = PAGE_WIDTH, height: Float = PAGE_HEIGHT): PageObjectRegions {
        val raw = DoubleArray(objects.size * PageObjectRegions.VALUES_PER_OBJECT)
        objects.forEachIndexed { index, values ->
            val kind = if (values.size > 4) values[4] else PageObjectRegions.KIND_IMAGE.toFloat()
            for (field in 0 until 4) raw[index * PageObjectRegions.VALUES_PER_OBJECT + field] = values[field].toDouble()
            raw[index * PageObjectRegions.VALUES_PER_OBJECT + 4] = kind.toDouble()
        }
        return PageObjectRegions.fromRaw(raw, width, height)
    }

    private fun box(left: Float, bottom: Float, right: Float, top: Float, kind: Int = PageObjectRegions.KIND_IMAGE) =
        floatArrayOf(left, bottom, right, top, kind.toFloat())

    private fun find(regions: PageObjectRegions, lines: List<StructuredLineSummary> = textLines, repeating: RepeatingImages = RepeatingImages.NONE) =
        FigureRegionFinder.find(regions, lines, repeating)

    @Test
    fun regionsUnderFivePercentOfAPageSideAreDropped() {
        val found = find(regions(box(72f, 600f, 92f, 700f), box(72f, 300f, 400f, 310f), box(72f, 100f, 172f, 200f)))
        assertEquals(listOf(FigureRegion(72f, 100f, 172f, 200f, PageObjectRegions.KIND_IMAGE)), found)
    }

    @Test
    fun aRegionAtTheFivePercentFloorIsKept() {
        val side = 0.05f * PAGE_HEIGHT
        assertEquals(1, find(regions(box(72f, 0f, 72f + side, side))).size)
    }

    @Test
    fun aPageCoveringImageIsDroppedOnlyWhenThePageHasText() {
        val scan = regions(box(0f, 0f, PAGE_WIDTH, PAGE_HEIGHT))
        assertTrue(find(scan).isEmpty())
        assertEquals(1, find(scan, lines = emptyList()).size)
        val large = regions(box(50f, 50f, PAGE_WIDTH - 50f, PAGE_HEIGHT - 50f))
        assertEquals(1, find(large).size)
    }

    @Test
    fun aBackgroundImageDoesNotSwallowAFigureOnTopOfIt() {
        val found = find(regions(box(0f, 0f, PAGE_WIDTH, PAGE_HEIGHT), box(100f, 300f, 400f, 500f)))
        assertEquals(listOf(FigureRegion(100f, 300f, 400f, 500f, PageObjectRegions.KIND_IMAGE)), found)
    }

    @Test
    fun pathObjectsAreIgnored() {
        assertTrue(find(regions(box(72f, 100f, 400f, 400f, PageObjectRegions.KIND_PATH))).isEmpty())
    }

    @Test
    fun slicedImageStripsMergeIntoOneFigure() {
        val strips = (0 until 10).map { index ->
            val bottom = 300f + index * 11f
            box(100f, bottom, 500f, bottom + 10f)
        }.toTypedArray()
        assertEquals(listOf(FigureRegion(100f, 300f, 500f, 409f, PageObjectRegions.KIND_IMAGE)), find(regions(*strips)))
    }

    @Test
    fun aRegionTouchingOnlyTheMergedBoxJoinsInALaterPass() {
        val tiles = regions(
            box(100f, 100f, 200f, 110f),
            box(100f, 100f, 110f, 200f),
            box(190f, 190f, 300f, 300f),
        )
        assertEquals(listOf(FigureRegion(100f, 100f, 300f, 300f, PageObjectRegions.KIND_IMAGE)), find(tiles))
    }

    @Test
    fun regionsMoreThanTwoPointsApartStaySeparate() {
        val found = find(regions(box(72f, 400f, 272f, 600f), box(275f, 400f, 475f, 600f)))
        assertEquals(2, found.size)
    }

    @Test
    fun overlappingImagesMerge() {
        val found = find(regions(box(72f, 400f, 272f, 600f), box(200f, 500f, 400f, 700f)))
        assertEquals(listOf(FigureRegion(72f, 400f, 400f, 700f, PageObjectRegions.KIND_IMAGE)), found)
    }

    @Test
    fun atMostTwelveFiguresAreKeptAndTheyAreTheLargest() {
        val objects = (0 until 15).map { index ->
            val left = 40f + (index % 5) * 110f
            val bottom = 60f + (index / 5) * 240f
            val side = 40f + index * 4f
            box(left, bottom, left + side, bottom + side)
        }.toTypedArray()
        val found = find(regions(*objects))
        assertEquals(FigureRegionFinder.MAX_FIGURES_PER_PAGE, found.size)
        val smallestKept = found.minOf { it.width }
        assertEquals(52f, smallestKept)
    }

    @Test
    fun figuresComeInReadingOrderFromTheTop() {
        val found = find(regions(box(300f, 100f, 500f, 300f), box(72f, 500f, 272f, 700f), box(300f, 500f, 500f, 700f)))
        assertEquals(listOf(72f, 300f, 300f), found.map { it.left })
        assertEquals(listOf(700f, 700f, 300f), found.map { it.top })
    }

    @Test
    fun regionsAreClippedToThePage() {
        val found = find(regions(box(-50f, 600f, 200f, 900f)))
        assertEquals(listOf(FigureRegion(0f, 600f, 200f, PAGE_HEIGHT, PageObjectRegions.KIND_IMAGE)), found)
    }

    @Test
    fun invertedAndNonFiniteRectanglesAreHandled() {
        val found = find(
            regions(
                box(300f, 400f, 100f, 200f),
                floatArrayOf(Float.NaN, 0f, 100f, 100f, 1f),
                floatArrayOf(0f, 0f, Float.POSITIVE_INFINITY, 100f, 1f),
            )
        )
        assertEquals(listOf(FigureRegion(100f, 200f, 300f, 400f, PageObjectRegions.KIND_IMAGE)), found)
    }

    @Test
    fun regionsAreClippedToACropBoxThatDoesNotStartAtTheOrigin() {
        val raw = doubleArrayOf(622.4, 377.5, 755.6, 476.8, 1.0)
        val offset = PageObjectRegions.fromRaw(raw, 283.5f, 170f, 453f, 335.8f, 736.5f, 505.8f)
        assertEquals(listOf(FigureRegion(622.4f, 377.5f, 736.5f, 476.8f, PageObjectRegions.KIND_IMAGE)), find(offset))
    }

    @Test
    fun aRotatedPageKeepsRegionsInItsUnrotatedBox() {
        val raw = doubleArrayOf(60.0, 600.0, 500.0, 780.0, 1.0)
        val rotated = PageObjectRegions.fromRaw(raw, 842f, 595f, 0f, 0f, 595f, 842f)
        assertEquals(listOf(FigureRegion(60f, 600f, 500f, 780f, PageObjectRegions.KIND_IMAGE)), find(rotated))
    }

    @Test
    fun aPageWithoutASizeHasNoFigures() {
        assertTrue(find(regions(box(72f, 100f, 300f, 300f), width = 0f)).isEmpty())
    }

    @Test
    fun repeatingImagesAreDropped() {
        val logo = box(40f, 720f, 160f, 780f)
        val figure = box(72f, 200f, 400f, 500f)
        val repeating = RepeatingImages(listOf(RepeatingImageRectangle(40, 720, 160, 780)))
        val found = find(regions(floatArrayOf(40.6f, 719.2f, 159.5f, 781.9f, 1f), figure), repeating = repeating)
        assertEquals(listOf(FigureRegion(72f, 200f, 400f, 500f, PageObjectRegions.KIND_IMAGE)), found)
        assertEquals(2, find(regions(logo, figure)).size)
    }

    @Test
    fun anImageIsRepeatingOnAtLeastHalfOfTheSampledPagesAndThreeOrMore() {
        val logo = RepeatingImageRectangle(40, 720, 160, 780)
        val other = RepeatingImageRectangle(72, 200, 400, 500)
        fun pages(withLogo: Int, total: Int) = (0 until total).map { if (it < withLogo) setOf(logo, other.copy(left = it)) else emptySet() }
        assertEquals(listOf(logo), RepeatingImages.find(pages(6, 12)).rectangles)
        assertTrue(RepeatingImages.find(pages(5, 12)).isEmpty)
        assertEquals(listOf(logo), RepeatingImages.find(pages(3, 4)).rectangles)
        assertTrue(RepeatingImages.find(pages(2, 2)).isEmpty)
        assertTrue(RepeatingImages.find(pages(2, 3)).isEmpty)
        assertEquals(listOf(logo), RepeatingImages.find(pages(3, 5)).rectangles)
    }

    @Test
    fun theProfileRecordsRoundedImageRectanglesOfSampledPages() {
        val builder = DocumentTextProfileBuilder { it }
        val metrics = StructuredPageMetricsBuilder().textLine("Body text on the page", 72f, 700f).build()
        for (pageIndex in 0 until 4) {
            val shift = if (pageIndex == 0) 0.3f else 0f
            val page = regions(box(40f + shift, 720f, 160f, 780f), box(72f, 100f + pageIndex * 50f, 300f, 300f + pageIndex * 50f))
            builder.addPage(pageIndex, metrics, page)
        }
        val profile = builder.build(emptyList(), 40)
        assertEquals(listOf(RepeatingImageRectangle(40, 720, 160, 780)), profile.repeatingImages.rectangles)
        val withoutRegions = DocumentTextProfileBuilder { it }
        for (pageIndex in 0 until 4) withoutRegions.addPage(pageIndex, metrics)
        assertTrue(withoutRegions.build(emptyList(), 40).repeatingImages.isEmpty)
    }

    companion object {
        const val PAGE_WIDTH = 612f
        const val PAGE_HEIGHT = 792f
    }
}
