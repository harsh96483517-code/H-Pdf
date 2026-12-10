// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredTextAnalyzerFigureTest {

    private val bodyLines = listOf(
        "The reader shows the text of every page in a column that fits",
        "the screen, and it keeps the order of the words as the author",
        "wrote them so that long documents stay easy to follow along.",
    )

    private fun StructuredPageMetricsBuilder.body(firstBaseline: Float, x: Float = 72f, size: Float = 10f): StructuredPageMetricsBuilder {
        bodyLines.forEachIndexed { index, text -> textLine(text, x, firstBaseline - index * LINE_GAP, size = size) }
        return this
    }

    private fun regions(vararg boxes: FloatArray): PageObjectRegions {
        val raw = DoubleArray(boxes.size * PageObjectRegions.VALUES_PER_OBJECT)
        boxes.forEachIndexed { index, box ->
            for (field in 0 until 4) raw[index * PageObjectRegions.VALUES_PER_OBJECT + field] = box[field].toDouble()
            raw[index * PageObjectRegions.VALUES_PER_OBJECT + 4] = PageObjectRegions.KIND_IMAGE.toDouble()
        }
        return PageObjectRegions.fromRaw(raw, PAGE_WIDTH, PAGE_HEIGHT)
    }

    private fun analyze(
        metrics: PageCharMetrics,
        objectRegions: PageObjectRegions? = null,
        showImages: Boolean = true,
        profile: DocumentTextProfile? = null,
        hidePageHeadersAndFooters: Boolean = false,
        joinParagraphs: Boolean = true,
    ): StructuredPage {
        val page = StructuredTextAnalyzer.analyze(
            metrics, joinParagraphs, true, true, hidePageHeadersAndFooters, profile, 0, objectRegions, showImages,
        ) { it }
        assertNotNull(page)
        return checkNotNull(page)
    }

    private fun shape(page: StructuredPage): List<String> = page.blocks.map { block ->
        when (block) {
            is StructuredBlock.Figure -> "figure ${block.left.toInt()} ${block.top.toInt()}"
            is StructuredBlock.Heading -> "heading " + block.text
            else -> block.text.substringBefore(' ') + " " + block.bounds.left.toInt() + " " + block.bounds.top.toInt()
        }
    }

    private fun onePage() = StructuredPageMetricsBuilder()
        .textLine("Results", 72f, 760f, size = 14f)
        .body(730f)
        .body(430f)
        .build()

    private fun twoColumns() = StructuredPageMetricsBuilder()
        .body(740f, x = 40f, size = 8f)
        .body(500f, x = 40f, size = 8f)
        .body(740f, x = 320f, size = 8f)
        .body(500f, x = 320f, size = 8f)
        .build()

    @Test
    fun blocksCarryTheUnionOfTheirLinesAsBounds() {
        val page = analyze(onePage(), showImages = false)
        val heading = page.blocks[0]
        assertEquals(StructuredBounds(72f, 760f, 72f + "Results".length * 7f, 774f), heading.bounds)
        val paragraph = page.blocks[1]
        val widest = bodyLines.maxOf { it.length } * 5f
        assertEquals(StructuredBounds(72f, 730f - 2 * LINE_GAP, 72f + widest, 740f), paragraph.bounds)
    }

    @Test
    fun aFigureGoesBeforeTheFirstBlockBelowItsTop() {
        val page = analyze(onePage(), regions(floatArrayOf(72f, 450f, 372f, 690f)))
        assertEquals(listOf("heading Results", "The 72 740", "figure 72 690", "The 72 440"), shape(page))
    }

    @Test
    fun aFigureBelowAllTextGoesAtTheEnd() {
        val page = analyze(onePage(), regions(floatArrayOf(72f, 100f, 372f, 300f)))
        assertEquals("figure 72 300", shape(page).last())
        assertEquals(4, page.blocks.size)
    }

    @Test
    fun textBesideAFigureDoesNotPlaceIt() {
        val page = analyze(onePage(), regions(floatArrayOf(400f, 100f, 560f, 300f)))
        assertEquals("figure 400 300", shape(page).last())
    }

    @Test
    fun aFigureStaysInsideTheLeftColumn() {
        val page = analyze(twoColumns(), regions(floatArrayOf(40f, 540f, 288f, 700f)))
        assertEquals(listOf("The 40 748", "figure 40 700", "The 40 508", "The 320 748", "The 320 508"), shape(page))
    }

    @Test
    fun aFigureAtTheFootOfTheLeftColumnComesBeforeTheRightColumn() {
        val page = analyze(twoColumns(), regions(floatArrayOf(40f, 200f, 288f, 440f)))
        assertEquals(listOf("The 40 748", "The 40 508", "figure 40 440", "The 320 748", "The 320 508"), shape(page))
    }

    @Test
    fun aFigureStaysInsideTheRightColumn() {
        val page = analyze(twoColumns(), regions(floatArrayOf(320f, 540f, 568f, 700f)))
        assertEquals(listOf("The 40 748", "The 40 508", "The 320 748", "figure 320 700", "The 320 508"), shape(page))
    }

    @Test
    fun aFullWidthFigureGoesBetweenTheTitleAndTheColumns() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Study of Columns", 40f, 770f, size = 14f)
            .body(580f, x = 40f, size = 8f)
            .body(580f, x = 320f, size = 8f)
            .build()
        val page = analyze(metrics, regions(floatArrayOf(40f, 600f, 568f, 760f)))
        assertEquals(listOf("heading Study of Columns", "figure 40 760", "The 40 588", "The 320 588"), shape(page))
    }

    @Test
    fun twoFiguresBeforeOneBlockKeepTheirTopDownOrder() {
        val page = analyze(onePage(), regions(floatArrayOf(72f, 450f, 200f, 560f), floatArrayOf(72f, 580f, 200f, 690f)))
        assertEquals(listOf("heading Results", "The 72 740", "figure 72 690", "figure 72 560", "The 72 440"), shape(page))
    }

    @Test
    fun aLogoAboveABannerStaysAboveItWhenTheHeadingBesideItComesFirst() {
        val heading = StructuredBlock.Heading("Training", emptyList(), 2, StructuredBounds(200f, 690f, 400f, 710f))
        val paragraph = StructuredBlock.Paragraph("Body", emptyList(), StructuredBounds(40f, 500f, 560f, 660f))
        val logo = StructuredBlock.Figure(34f, 731f, 124f, 808f, PAGE_WIDTH, PAGE_HEIGHT, PageObjectRegions.KIND_IMAGE)
        val banner = StructuredBlock.Figure(34f, 679f, 559f, 724f, PAGE_WIDTH, PAGE_HEIGHT, PageObjectRegions.KIND_IMAGE)
        assertEquals(listOf(logo, banner, heading, paragraph), FigureRegionFinder.place(listOf(heading, paragraph), listOf(banner, logo)))
    }

    @Test
    fun figuresInDifferentColumnsDoNotPullEachOtherUp() {
        val left = StructuredBlock.Paragraph("Left", emptyList(), StructuredBounds(40f, 300f, 288f, 748f))
        val right = StructuredBlock.Paragraph("Right", emptyList(), StructuredBounds(320f, 100f, 568f, 520f))
        val leftFigure = StructuredBlock.Figure(40f, 100f, 288f, 280f, PAGE_WIDTH, PAGE_HEIGHT, PageObjectRegions.KIND_IMAGE)
        val rightFigure = StructuredBlock.Figure(320f, 540f, 568f, 748f, PAGE_WIDTH, PAGE_HEIGHT, PageObjectRegions.KIND_IMAGE)
        assertEquals(listOf(left, leftFigure, rightFigure, right), FigureRegionFinder.place(listOf(left, right), listOf(leftFigure, rightFigure)))
    }

    @Test
    fun aFigureIsAnObjectReplacementParagraph() {
        val page = analyze(onePage(), regions(floatArrayOf(72f, 450f, 372f, 690f)))
        val figure = page.blocks[2] as StructuredBlock.Figure
        assertEquals(StructuredBlock.Figure(72f, 450f, 372f, 690f, PAGE_WIDTH, PAGE_HEIGHT, PageObjectRegions.KIND_IMAGE), figure)
        assertEquals("￼", figure.text)
        assertTrue(figure.marks.isEmpty())
        assertTrue(page.plainText().contains(bodyLines.last() + "\n\n￼\n\n" + bodyLines.first()))
        val lines = analyze(onePage(), regions(floatArrayOf(72f, 450f, 372f, 690f)), joinParagraphs = false)
        assertTrue(lines.plainText().contains("\n￼\n"))
    }

    @Test
    fun aFigureCarriesTheCropOriginAndRotationOfItsPage() {
        val raw = doubleArrayOf(140.0, 500.0, 440.0, 700.0, 1.0)
        val regions = PageObjectRegions.fromRaw(raw, 600f, 800f, 100f, 50f, 700f, 850f, 1)
        val metrics = StructuredPageMetricsBuilder().textLine("Results", 172f, 760f, size = 14f).body(450f, x = 172f).build()
        val figure = analyze(metrics, regions).blocks.filterIsInstance<StructuredBlock.Figure>().single()
        assertEquals(StructuredBlock.Figure(140f, 500f, 440f, 700f, 600f, 800f, PageObjectRegions.KIND_IMAGE, 100f, 50f, 1), figure)
        val marker = TextModeFigureSpanMarker.of(figure)
        assertEquals(listOf(100f, 50f, 600f, 800f), listOf(marker.cropLeft, marker.cropBottom, marker.pageWidth, marker.pageHeight))
        assertEquals(1, marker.pageRotation)
    }

    @Test
    fun outputIsIdenticalWhenImagesAreOffOrRegionsAreMissing() {
        val images = regions(floatArrayOf(72f, 450f, 372f, 690f), floatArrayOf(72f, 100f, 372f, 300f))
        for (metrics in listOf(onePage(), twoColumns())) {
            for (join in listOf(true, false)) {
                val today = StructuredTextAnalyzer.analyze(metrics, join, true, true, false, null, 0) { it }
                checkNotNull(today)
                for (page in listOf(
                    analyze(metrics, images, showImages = false, joinParagraphs = join),
                    analyze(metrics, null, showImages = true, joinParagraphs = join),
                )) {
                    assertEquals(today.blocks, page.blocks)
                    assertEquals(today.blocks.map { it.bounds }, page.blocks.map { it.bounds })
                    assertEquals(today.plainText(), page.plainText())
                    assertEquals(today.blockSeparator, page.blockSeparator)
                }
                val shown = analyze(metrics, images, joinParagraphs = join)
                assertEquals(today.blocks, shown.blocks.filterNot { it is StructuredBlock.Figure })
            }
        }
    }

    @Test
    fun repeatingImagesAreDroppedOnlyWhenHeadersAndFootersAreHidden() {
        val logo = floatArrayOf(40f, 720f, 160f, 780f)
        val profile = DocumentTextProfile(
            10f, false, false, 1000, emptyMap(), emptyList(),
            repeatingImages = RepeatingImages(listOf(RepeatingImageRectangle(40, 720, 160, 780))),
        )
        val metrics = StructuredPageMetricsBuilder().body(600f).build()
        val hidden = analyze(metrics, regions(logo), profile = profile, hidePageHeadersAndFooters = true)
        assertTrue(hidden.blocks.none { it is StructuredBlock.Figure })
        val shown = analyze(metrics, regions(logo), profile = profile, hidePageHeadersAndFooters = false)
        assertEquals(1, shown.blocks.count { it is StructuredBlock.Figure })
    }

    @Test
    fun aPageWithoutTextGivesItsFiguresAlone() {
        val chart = floatArrayOf(72f, 300f, 540f, 700f)
        val page = StructuredTextAnalyzer.analyzeFigures(regions(chart, floatArrayOf(0f, 0f, PAGE_WIDTH, PAGE_HEIGHT)), null, 0, false)
        checkNotNull(page)
        assertEquals(listOf("figure 0 792"), shape(page))
        assertEquals(null, StructuredTextAnalyzer.analyzeFigures(regions(floatArrayOf(72f, 300f, 80f, 310f)), null, 0, false))
        val logoProfile = DocumentTextProfile(
            10f, false, false, 1000, emptyMap(), emptyList(),
            repeatingImages = RepeatingImages(listOf(RepeatingImageRectangle(72, 300, 540, 700))),
        )
        assertEquals(null, StructuredTextAnalyzer.analyzeFigures(regions(chart), logoProfile, 0, true))
        assertEquals(1, StructuredTextAnalyzer.analyzeFigures(regions(chart), logoProfile, 0, false)?.blocks?.size)
    }

    private fun analyzeTextless(
        metrics: PageCharMetrics,
        objectRegions: PageObjectRegions?,
        showImages: Boolean = true,
        profile: DocumentTextProfile? = null,
        hidePageHeadersAndFooters: Boolean = false,
        joinParagraphs: Boolean = true,
    ) = StructuredTextAnalyzer.analyze(
        metrics, joinParagraphs, true, true, hidePageHeadersAndFooters, profile, 0, objectRegions, showImages,
    ) { it }

    @Test
    fun aScannedPageWithoutTextShowsTheScanAsOneFigureWhenImagesAreOn() {
        val scan = regions(floatArrayOf(0f, 0f, PAGE_WIDTH, PAGE_HEIGHT), floatArrayOf(72f, 300f, 540f, 700f))
        val empty = StructuredPageMetricsBuilder().build()
        val page = checkNotNull(analyzeTextless(empty, scan))
        assertEquals(listOf("figure 0 792"), shape(page))
        assertEquals(null, analyzeTextless(empty, scan, showImages = false))
        assertEquals(null, analyzeTextless(empty, null))
    }

    @Test
    fun aChartOnlyPageWithBlankCharactersShowsTheChart() {
        val blank = StructuredPageMetricsBuilder().textLine("    ", 72f, 700f).build()
        val chart = regions(floatArrayOf(72f, 300f, 540f, 700f), floatArrayOf(72f, 100f, 300f, 280f))
        val page = checkNotNull(analyzeTextless(blank, chart))
        assertEquals(listOf("figure 72 700", "figure 72 280"), shape(page))
        assertEquals("\uFFFC\n\n\uFFFC", page.plainText())
        assertEquals("\uFFFC\n\uFFFC", checkNotNull(analyzeTextless(blank, chart, joinParagraphs = false)).plainText())
        assertEquals(null, analyzeTextless(blank, chart, showImages = false))
    }

    @Test
    fun textlessPagesKeepTheFloorRepeatingMergeAndCapRules() {
        val empty = StructuredPageMetricsBuilder().build()
        assertEquals(null, analyzeTextless(empty, regions(floatArrayOf(72f, 300f, 80f, 310f))))
        val strips = (0 until 10).map { floatArrayOf(100f, 300f + it * 11f, 500f, 310f + it * 11f) }.toTypedArray()
        assertEquals(listOf("figure 100 409"), shape(checkNotNull(analyzeTextless(empty, regions(*strips)))))
        val tiles = (0 until 15).map { index ->
            val left = 40f + (index % 5) * 110f
            val bottom = 60f + (index / 5) * 240f
            floatArrayOf(left, bottom, left + 40f + index * 4f, bottom + 40f + index * 4f)
        }.toTypedArray()
        assertEquals(FigureRegionFinder.MAX_FIGURES_PER_PAGE, checkNotNull(analyzeTextless(empty, regions(*tiles))).blocks.size)
        val profile = DocumentTextProfile(
            10f, false, false, 1000, emptyMap(), emptyList(),
            repeatingImages = RepeatingImages(listOf(RepeatingImageRectangle(40, 720, 160, 780))),
        )
        val logo = regions(floatArrayOf(40f, 720f, 160f, 780f))
        assertEquals(null, analyzeTextless(empty, logo, profile = profile, hidePageHeadersAndFooters = true))
        assertEquals(1, analyzeTextless(empty, logo, profile = profile)?.blocks?.size)
    }

    @Test
    fun aPageOfRotatedTextStaysNullWithFigures() {
        val rotated = StructuredPageMetricsBuilder().textLine("Sideways caption text", 72f, 700f, angle = 1.5708f).build()
        assertEquals(null, analyzeTextless(rotated, regions(floatArrayOf(72f, 300f, 540f, 700f))))
    }

    @Test
    fun aPageCoveringBackgroundIsNotAFigureOnATextPage() {
        val page = analyze(onePage(), regions(floatArrayOf(0f, 0f, PAGE_WIDTH, PAGE_HEIGHT)))
        assertTrue(page.blocks.none { it is StructuredBlock.Figure })
    }

    private companion object {
        const val LINE_GAP = 12f
        const val PAGE_WIDTH = 612f
        const val PAGE_HEIGHT = 792f
    }
}
