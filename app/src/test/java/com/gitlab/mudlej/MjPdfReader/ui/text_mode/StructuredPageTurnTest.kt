// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StructuredPageTurnTest {

    private val bodyLines = listOf(
        "The reader shows the text of every page in a column that fits",
        "the screen, and it keeps the order of the words as the author",
        "wrote them so that long documents stay easy to follow along.",
    )

    private fun uprightPage(): PageCharMetrics {
        val builder = StructuredPageMetricsBuilder().textLine("Getting Started", 72f, 760f, size = 14f)
        bodyLines.forEachIndexed { index, text -> builder.textLine(text, 72f, 730f - index * LINE_GAP) }
        builder.textLine("fun main() {", 72f, 680f, flags = StructuredFontTraits.FIXED_PITCH_FLAG)
        builder.textLine("}", 72f, 668f, flags = StructuredFontTraits.FIXED_PITCH_FLAG)
        bodyLines.forEachIndexed { index, text -> builder.textLine(text, 72f, 640f - index * LINE_GAP) }
        return builder.build()
    }

    private fun userSpace(upright: PageCharMetrics, quarterTurns: Int, angle: Float, turnedFraction: Float = 1f): PageCharMetrics {
        val back = (4 - quarterTurns) % 4
        val left = FloatArray(upright.count)
        val bottom = FloatArray(upright.count)
        val right = FloatArray(upright.count)
        val top = FloatArray(upright.count)
        val angles = FloatArray(upright.count)
        val box = FloatArray(4)
        val turnedUntil = (upright.count * turnedFraction).toInt()
        for (i in 0 until upright.count) {
            StructuredPageTurn.turnBox(back, upright.left[i], upright.bottom[i], upright.right[i], upright.top[i], box)
            left[i] = box[0]
            bottom[i] = box[1]
            right[i] = box[2]
            top[i] = box[3]
            angles[i] = if (i < turnedUntil) angle else 0f
        }
        return PageCharMetrics(
            upright.count, left, bottom, right, top, upright.fontSize, upright.fontWeight, upright.codePoint, angles,
            upright.fontFlags, upright.effectiveFontSize, upright.fontNameIndex, upright.fontNames, upright.headingTagLevel,
        )
    }

    private fun analyze(
        metrics: PageCharMetrics,
        objectRegions: PageObjectRegions? = null,
        profile: DocumentTextProfile? = null,
        hide: Boolean = false,
    ): StructuredPage? = StructuredTextAnalyzer.analyze(
        metrics, true, true, true, hide, profile, 0, objectRegions, objectRegions != null,
    ) { it }

    private fun assertSameAsUpright(quarterTurns: Int, angle: Float) {
        val upright = uprightPage()
        val expected = checkNotNull(analyze(upright))
        val turned = analyze(userSpace(upright, quarterTurns, angle))
        assertNotNull(turned)
        assertEquals(expected.blocks, checkNotNull(turned).blocks)
        assertEquals(StructuredBlock.Heading("Getting Started", emptyList(), 1), turned.blocks.first())
        assertTrue(turned.blocks.any { it is StructuredBlock.Code })
    }

    @Test
    fun quarterTurnPageReadsLikeTheUprightPage() {
        assertSameAsUpright(1, THREE_QUARTERS)
        assertEquals(1, StructuredPageTurn.detect(userSpace(uprightPage(), 1, THREE_QUARTERS))?.quarterTurns)
    }

    @Test
    fun halfTurnPageReadsLikeTheUprightPage() {
        assertSameAsUpright(2, HALF)
        assertEquals(2, StructuredPageTurn.detect(userSpace(uprightPage(), 2, HALF))?.quarterTurns)
    }

    @Test
    fun threeQuarterTurnPageReadsLikeTheUprightPage() {
        assertSameAsUpright(3, QUARTER)
        assertEquals(3, StructuredPageTurn.detect(userSpace(uprightPage(), 3, QUARTER))?.quarterTurns)
    }

    @Test
    fun anglesNearTheQuarterTurnStillCount() {
        assertSameAsUpright(1, THREE_QUARTERS + 0.05f)
    }

    @Test
    fun halfTurnAngleOnUprightGeometryKeepsTheGeometry() {
        val upright = uprightPage()
        val mirrored = userSpace(upright, 0, HALF)
        assertEquals(0, StructuredPageTurn.detect(mirrored)?.quarterTurns)
        assertEquals(checkNotNull(analyze(upright)).blocks, checkNotNull(analyze(mirrored)).blocks)
    }

    @Test
    fun rightToLeftTextOnATurnedPageFollowsTheAngle() {
        val first = "שלום עולם זה טקסט בעברית שנכתב משמאל לימין"
        val second = "והוא ממשיך בשורה השנייה של אותה הפסקה כאן"
        val upright = StructuredPageMetricsBuilder()
            .textLine(first, 500f, 760f, rightToLeft = true)
            .textLine(second, 500f, 748f, rightToLeft = true)
            .build()
        val turned = userSpace(upright, 1, THREE_QUARTERS)
        assertEquals(1, StructuredPageTurn.detect(turned)?.quarterTurns)
        assertEquals(listOf(StructuredBlock.Paragraph("$first $second", emptyList())), checkNotNull(analyze(turned)).blocks)
    }

    @Test
    fun aFewStrayAngledCharactersAreAllowed() {
        val turned = userSpace(uprightPage(), 1, THREE_QUARTERS, turnedFraction = 0.85f)
        assertNotNull(StructuredPageTurn.detect(turned))
        assertNotNull(analyze(turned))
    }

    @Test
    fun mixedAnglesStayNull() {
        val mixed = userSpace(uprightPage(), 1, THREE_QUARTERS, turnedFraction = 0.6f)
        assertNull(StructuredPageTurn.detect(mixed))
        assertNull(analyze(mixed))
    }

    @Test
    fun obliqueTextStaysNull() {
        val oblique = userSpace(uprightPage(), 0, 0.785f)
        assertNull(StructuredPageTurn.detect(oblique))
        assertNull(analyze(oblique))
    }

    @Test
    fun sidewaysAngleOnUprightGeometryStaysNull() {
        val sideways = userSpace(uprightPage(), 0, QUARTER)
        assertNull(StructuredPageTurn.detect(sideways))
        assertNull(analyze(sideways))
    }

    @Test
    fun aFigureOnATurnedPageKeepsItsUserSpaceRectangle() {
        val upright = StructuredPageMetricsBuilder().textLine("Results", 72f, 760f, size = 14f)
        bodyLines.forEachIndexed { index, text -> upright.textLine(text, 72f, 730f - index * LINE_GAP) }
        bodyLines.forEachIndexed { index, text -> upright.textLine(text, 72f, 430f - index * LINE_GAP) }
        val turned = userSpace(upright.build(), 1, THREE_QUARTERS)
        val raw = doubleArrayOf(-700.0, 72.0, -460.0, 540.0, PageObjectRegions.KIND_IMAGE.toDouble())
        val regions = PageObjectRegions.fromRaw(raw, 792f, 612f, -792f, 0f, 0f, 612f, 1)
        val page = checkNotNull(analyze(turned, regions))
        val figure = page.blocks.filterIsInstance<StructuredBlock.Figure>().single()
        assertEquals(StructuredBlock.Figure(-700f, 72f, -460f, 540f, 792f, 612f, PageObjectRegions.KIND_IMAGE, -792f, 0f, 1), figure)
        assertEquals("Results", page.blocks.first().text)
        val figureIndex = page.blocks.indexOf(figure)
        assertTrue(page.blocks[figureIndex - 1].text.startsWith("The reader"))
        assertTrue(page.blocks[figureIndex + 1].text.startsWith("The reader"))
    }

    @Test
    fun aRepeatingLogoInTheUprightHeaderOfATurnedPageIsFoundAndHidden() {
        val turned = userSpace(uprightPage(), 1, THREE_QUARTERS)
        val box = FloatArray(4)
        val crop = FloatArray(4)
        StructuredPageTurn.turnBox(3, 72f, 740f, 192f, 780f, box)
        StructuredPageTurn.turnBox(3, 0f, 0f, 612f, 792f, crop)
        val regions = PageObjectRegions(
            floatArrayOf(box[0]), floatArrayOf(box[1]), floatArrayOf(box[2]), floatArrayOf(box[3]),
            intArrayOf(PageObjectRegions.KIND_IMAGE), 792f, 612f, crop[0], crop[1], crop[2], crop[3],
        )
        val builder = DocumentTextProfileBuilder { it }
        for (index in 0 until 3) builder.add(DocumentTextProfileBuilder.sample(index, turned, regions) { it })
        val profile = builder.build(emptyList(), 3)

        assertEquals(
            listOf(RepeatingImageRectangle.of(FigureRegion(box[0], box[1], box[2], box[3], PageObjectRegions.KIND_IMAGE))),
            profile.repeatingImages.rectangles,
        )
        val shown = checkNotNull(analyze(turned, regions, profile, hide = false))
        val hidden = checkNotNull(analyze(turned, regions, profile, hide = true))
        assertEquals(1, shown.blocks.count { it is StructuredBlock.Figure })
        assertEquals(0, hidden.blocks.count { it is StructuredBlock.Figure })
    }

    @Test
    fun turnedRegionsKeepTheirSidesOrdered() {
        val regions = PageObjectRegions.fromRaw(doubleArrayOf(10.0, 20.0, 110.0, 70.0, 1.0), 600f, 800f, pageRotation = 1)
        for (quarterTurns in 1..3) {
            val turn = checkNotNull(StructuredPageTurn.detect(userSpace(uprightPage(), quarterTurns, listOf(0f, THREE_QUARTERS, HALF, QUARTER)[quarterTurns])))
            val turned = turn.regions(regions)
            assertTrue(turned.left[0] < turned.right[0] && turned.bottom[0] < turned.top[0])
            assertTrue(turned.cropLeft < turned.cropRight && turned.cropBottom < turned.cropTop)
            assertEquals(1, turned.pageRotation)
        }
    }

    @Test
    fun repeatingHeadersAreFoundAndHiddenInUprightSpace() {
        fun page(pageIndex: Int): PageCharMetrics {
            val builder = StructuredPageMetricsBuilder()
                .textLine("Quarterly Report of the Society", 72f, 780f, size = 9f)
                .textLine("Section ${'A' + pageIndex}", 72f, 740f, size = 16f)
            bodyLines.forEachIndexed { row, text -> builder.textLine("$text $pageIndex", 72f, 716f - row * 14f) }
            bodyLines.forEachIndexed { row, text -> builder.textLine(text, 72f, 400f - row * 14f) }
            return userSpace(builder.textLine("Page ${pageIndex + 1}", 300f, 40f, size = 9f).build(), 1, THREE_QUARTERS)
        }
        val profile = DocumentTextProfileBuilder.build((0 until 6).map { it to page(it) }, emptyList(), 30) { it }
        val summaries = StructuredTextAnalyzer.lineSummaries(page(2)) { it }
        assertEquals("Quarterly Report of the Society", summaries.maxByOrNull { it.baseline }?.text)
        val hidden = checkNotNull(StructuredTextAnalyzer.analyze(page(4), true, true, true, true, profile, 4) { it })
        assertTrue(!hidden.plainText().contains("Quarterly Report") && !hidden.plainText().contains("Page 5"))
        assertEquals("Section E", hidden.blocks.first().text)
    }

    private companion object {
        const val LINE_GAP = 12f
        const val QUARTER = 1.5708f
        const val HALF = 3.1416f
        const val THREE_QUARTERS = 4.7124f
    }
}
