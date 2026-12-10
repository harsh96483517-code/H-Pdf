// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentTextProfileBuilderTest {

    private fun page(vararg lines: Pair<String, Float>, fontName: String = BODY_FONT, weight: Int = 400, flags: Int = 0): PageCharMetrics {
        val builder = StructuredPageMetricsBuilder()
        lines.forEachIndexed { index, (text, size) ->
            builder.textLine(text, 72f, 760f - index * 14f, size = size, fontName = fontName, weight = weight, flags = flags)
        }
        return builder.build()
    }

    private fun build(pages: List<PageCharMetrics>, outline: List<DocumentOutlineEntry> = emptyList()) =
        DocumentTextProfileBuilder.build(pages.mapIndexed { index, metrics -> index to metrics }, outline) { it }

    @Test
    fun samplesAreEvenlySpreadAndCappedAtTwelve() {
        assertEquals(emptyList<Int>(), DocumentTextProfileBuilder.samplePageIndexes(0))
        assertEquals(listOf(0, 1, 2), DocumentTextProfileBuilder.samplePageIndexes(3))
        assertEquals((0 until 12).toList(), DocumentTextProfileBuilder.samplePageIndexes(12))
        val large = DocumentTextProfileBuilder.samplePageIndexes(1000)
        assertEquals(12, large.size)
        assertEquals(0, large.first())
        assertEquals(999, large.last())
        assertEquals(large.sorted(), large)
        assertEquals(12, DocumentTextProfileBuilder.samplePageIndexes(13).distinct().size)
    }

    @Test
    fun bodySizeIsTheMostCommonCharacterSizeAcrossPages() {
        val title = page("A Long Title Line For The Cover" to 24f)
        val body = page("short body text" to 10f, "more body text here" to 10f)
        val profile = build(listOf(title, body))
        assertEquals(10f, profile.bodySize)
        assertEquals(listOf(0, 1), profile.sampledPages.map { it.pageIndex })
        assertEquals("A Long Title Line For The Cover", profile.sampledPages[0].lines.single().text)
    }

    @Test
    fun effectiveSizeDecidesTheBodySizeOverTheRawSize() {
        val metrics = StructuredPageMetricsBuilder()
            .line(72f, 760f, size = 10f, fontName = BODY_FONT, effectiveSize = 9.5f) { text("body text at an effective size", rawFontSize = 1f) }
            .build()
        assertEquals(9.5f, build(listOf(metrics)).bodySize)
    }

    @Test
    fun generatedCharactersAndSpacesAreLeftOut() {
        val metrics = StructuredPageMetricsBuilder()
            .textLine("Heading Words", 72f, 760f, size = 20f, fontName = BODY_FONT)
            .textLine("x", 72f, 740f, size = 10f, fontName = BODY_FONT)
            .textLine("generated characters without a font name", 72f, 720f, size = 10f)
            .build()
        assertEquals(20f, build(listOf(metrics)).bodySize)
        assertEquals(13, build(listOf(metrics)).sampledCharCount)
    }

    @Test
    fun monoDominantNeedsNinetyPercentOfSampledCharacters() {
        val mono = page("all of this text is mono" to 10f, fontName = "Courier")
        val tenPercent = page("aa" to 10f)
        val twentyPercent = page("aaaaaa" to 10f)
        assertTrue(build(listOf(mono)).monoDominant)
        assertTrue(build(listOf(mono, tenPercent)).monoDominant)
        assertFalse(build(listOf(mono, twentyPercent)).monoDominant)
        assertTrue(build(listOf(page("flagged text" to 10f, flags = StructuredFontTraits.FIXED_PITCH_FLAG))).monoDominant)
        assertFalse(build(emptyList()).monoDominant)
    }

    @Test
    fun bodyBoldWhenMostBodySizeCharactersAreBold() {
        assertTrue(build(listOf(page("bold body text everywhere" to 10f, weight = 700))).bodyBold)
        assertFalse(build(listOf(page("regular body text everywhere" to 10f))).bodyBold)
    }

    @Test
    fun outlineEntriesAreGroupedByPageAndUnplacedOnesDropped() {
        val outline = listOf(
            DocumentOutlineEntry("Introduction", 0, 0),
            DocumentOutlineEntry("Background", 1, 0),
            DocumentOutlineEntry("Methods", 0, 3),
            DocumentOutlineEntry("Nowhere", 0, -1),
            DocumentOutlineEntry("  ", 0, 2),
        )
        val profile = build(listOf(page("body" to 10f)), outline)
        assertEquals(listOf("Introduction", "Background"), profile.outlineFor(0).map { it.title })
        assertEquals(listOf("Methods"), profile.outlineFor(3).map { it.title })
        assertEquals(emptyList<DocumentOutlineEntry>(), profile.outlineFor(2))
        assertEquals(setOf(0, 3), profile.outlineByPage.keys)
    }

    @Test
    fun samplesTakenInAnyOrderAndAddedInPageOrderGiveTheSequentialProfile() {
        val pages = (0 until 5).map { index ->
            page(
                "Journal of Things, page header" to 9f,
                "body text on page $index with words" to 10f,
                "a bold heading" to 14f,
                "${index + 1}" to 9f,
                weight = if (index == 2) 700 else 400,
            )
        }
        val logo = PageObjectRegions(
            floatArrayOf(40f), floatArrayOf(760f), floatArrayOf(120f), floatArrayOf(800f),
            intArrayOf(PageObjectRegions.KIND_IMAGE), 612f, 792f,
        )
        val regions = pages.indices.map { index -> if (index == 3) null else logo }
        val sequential = DocumentTextProfileBuilder { it }
        pages.forEachIndexed { index, metrics -> sequential.addPage(index, metrics, regions[index]) }
        sequential.addPageImages(5, logo)
        val samples = (pages.indices.reversed().map { index -> DocumentTextProfileBuilder.sample(index, pages[index], regions[index]) { it } } +
            DocumentTextProfileBuilder.sample(5, null, logo) { it }).sortedBy { it.pageIndex }
        val merged = DocumentTextProfileBuilder { it }
        samples.forEach(merged::add)

        val expected = sequential.build(emptyList(), 40)
        val actual = merged.build(emptyList(), 40)
        assertEquals(expected.bodySize, actual.bodySize)
        assertEquals(expected.bodyBold, actual.bodyBold)
        assertEquals(expected.monoDominant, actual.monoDominant)
        assertEquals(expected.sampledCharCount, actual.sampledCharCount)
        assertEquals(expected.sampledPages.map { it.pageIndex }, actual.sampledPages.map { it.pageIndex })
        assertEquals(expected.sampledPages.map { it.lines }, actual.sampledPages.map { it.lines })
        assertEquals(expected.repeatingLines.signatures, actual.repeatingLines.signatures)
        assertEquals(expected.repeatingImages.rectangles, actual.repeatingImages.rectangles)
        assertFalse(actual.repeatingImages.isEmpty)
        assertEquals(listOf(0, 1, 2, 3, 4), actual.sampledPages.map { it.pageIndex })
    }

    @Test
    fun aSampleWithoutCharactersAddsOnlyItsImages() {
        val logo = PageObjectRegions(
            floatArrayOf(40f), floatArrayOf(760f), floatArrayOf(120f), floatArrayOf(800f),
            intArrayOf(PageObjectRegions.KIND_IMAGE), 612f, 792f,
        )
        val builder = DocumentTextProfileBuilder { it }
        for (index in 0 until 3) builder.add(DocumentTextProfileBuilder.sample(index, null, logo) { it })
        val profile = builder.build(emptyList(), 3)
        assertEquals(0, profile.sampledCharCount)
        assertTrue(profile.sampledPages.isEmpty())
        assertEquals(1, profile.repeatingImages.rectangles.size)
    }

    @Test
    fun aFullPageScanOnEveryPageIsNotARepeatingImage() {
        val scan = PageObjectRegions(
            floatArrayOf(0f), floatArrayOf(0f), floatArrayOf(612f), floatArrayOf(792f),
            intArrayOf(PageObjectRegions.KIND_IMAGE), 612f, 792f,
        )
        val builder = DocumentTextProfileBuilder { it }
        for (index in 0 until 4) builder.add(DocumentTextProfileBuilder.sample(index, null, scan) { it })
        assertTrue(builder.build(emptyList(), 4).repeatingImages.isEmpty)
    }

    @Test
    fun photosInTheSameBodyFrameOnEveryPageAreNotRepeatingImages() {
        val photo = PageObjectRegions(
            floatArrayOf(72f), floatArrayOf(300f), floatArrayOf(540f), floatArrayOf(600f),
            intArrayOf(PageObjectRegions.KIND_IMAGE), 612f, 792f,
        )
        val builder = DocumentTextProfileBuilder { it }
        for (index in 0 until 4) builder.add(DocumentTextProfileBuilder.sample(index, null, photo) { it })
        assertTrue(builder.build(emptyList(), 4).repeatingImages.isEmpty)
    }

    @Test
    fun aRepeatingFooterImageIsStillFound() {
        val badge = PageObjectRegions(
            floatArrayOf(260f), floatArrayOf(20f), floatArrayOf(352f), floatArrayOf(60f),
            intArrayOf(PageObjectRegions.KIND_IMAGE), 612f, 792f,
        )
        val builder = DocumentTextProfileBuilder { it }
        for (index in 0 until 3) builder.add(DocumentTextProfileBuilder.sample(index, null, badge) { it })
        assertEquals(1, builder.build(emptyList(), 3).repeatingImages.rectangles.size)
    }

    private companion object {
        const val BODY_FONT = "Body-Regular"
    }
}
