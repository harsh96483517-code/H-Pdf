// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import kotlin.math.roundToInt

class DocumentTextProfileSample internal constructor(
    val pageIndex: Int,
    internal val lines: List<StructuredLineSummary>?,
    internal val images: Set<RepeatingImageRectangle>?,
    internal val charsBySize: Map<Float, Int>,
    internal val boldCharsBySize: Map<Float, Int>,
    internal val sampledChars: Int,
    internal val monoChars: Int,
)

class DocumentTextProfileBuilder(private val mapPresentationForms: (String) -> String) {

    private val charsBySize = HashMap<Float, Int>()
    private val boldCharsBySize = HashMap<Float, Int>()
    private var sampledChars = 0
    private var monoChars = 0
    private val sampledPages = ArrayList<DocumentSampledPage>()
    private val sampledImages = HashMap<Int, Set<RepeatingImageRectangle>>()

    fun addPage(pageIndex: Int, metrics: PageCharMetrics, objectRegions: PageObjectRegions?) {
        add(sample(pageIndex, metrics, objectRegions, mapPresentationForms))
    }

    fun addPageImages(pageIndex: Int, objectRegions: PageObjectRegions) {
        add(sample(pageIndex, null, objectRegions, mapPresentationForms))
    }

    fun addPage(pageIndex: Int, metrics: PageCharMetrics) {
        add(sample(pageIndex, metrics, null, mapPresentationForms))
    }

    fun add(sample: DocumentTextProfileSample) {
        if (sample.lines != null) {
            for ((size, chars) in sample.charsBySize) charsBySize[size] = (charsBySize[size] ?: 0) + chars
            for ((size, chars) in sample.boldCharsBySize) boldCharsBySize[size] = (boldCharsBySize[size] ?: 0) + chars
            sampledChars += sample.sampledChars
            monoChars += sample.monoChars
            sampledPages.add(DocumentSampledPage(sample.pageIndex, sample.lines))
        }
        if (sample.images != null) sampledImages[sample.pageIndex] = sample.images
    }

    fun build(outline: List<DocumentOutlineEntry>, pageCount: Int = sampledPages.size): DocumentTextProfile {
        var bodySize = 0f
        var bodyChars = -1
        for ((size, chars) in charsBySize) {
            if (chars > bodyChars || (chars == bodyChars && size < bodySize)) {
                bodySize = size
                bodyChars = chars
            }
        }
        return DocumentTextProfile(
            bodySize = bodySize,
            bodyBold = bodyChars > 0 && (boldCharsBySize[bodySize] ?: 0) * 2 >= bodyChars,
            monoDominant = sampledChars > 0 && monoChars >= MONO_DOMINANT_FRACTION * sampledChars,
            sampledCharCount = sampledChars,
            outlineByPage = outline.filter { it.pageIndex >= 0 && it.title.isNotBlank() }.groupBy { it.pageIndex },
            sampledPages = sampledPages.toList(),
            pageCount = pageCount,
            repeatingLines = RepeatingLines.find(sampledPages, pageCount),
            repeatingImages = RepeatingImages.find(sampledImages.values.toList()),
        )
    }

    companion object {
        const val SAMPLE_PAGE_LIMIT = 12
        private const val MONO_DOMINANT_FRACTION = 0.9f

        fun sample(
            pageIndex: Int,
            metrics: PageCharMetrics?,
            objectRegions: PageObjectRegions?,
            mapPresentationForms: (String) -> String,
        ): DocumentTextProfileSample {
            val quarterTurns = metrics?.let(StructuredTextAnalyzer::pageTurn)?.quarterTurns ?: 0
            val images = objectRegions?.let { regions ->
                FigureRegionFinder.repeatableObjects(regions)
                    .filter { RepeatingImages.inPageBand(it, regions, quarterTurns) }
                    .mapTo(HashSet(), RepeatingImageRectangle::of)
            }
            if (metrics == null) return DocumentTextProfileSample(pageIndex, null, images, emptyMap(), emptyMap(), 0, 0)
            val charsBySize = HashMap<Float, Int>()
            val boldCharsBySize = HashMap<Float, Int>()
            var sampledChars = 0
            var monoChars = 0
            val traits = StructuredFontTraits.forPage(metrics.fontNames)
            for (i in 0 until metrics.count) {
                if (!isSampledChar(metrics, i)) continue
                val bucket = (metrics.effectiveFontSizeOrGlyphHeight(i) * 2).roundToInt() / 2f
                if (bucket <= 0f) continue
                charsBySize[bucket] = (charsBySize[bucket] ?: 0) + 1
                if (metrics.fontWeight[i] >= StructuredFontTraits.BOLD_WEIGHT) {
                    boldCharsBySize[bucket] = (boldCharsBySize[bucket] ?: 0) + 1
                }
                sampledChars++
                if (traits.isMono(metrics, i)) monoChars++
            }
            val lines = StructuredTextAnalyzer.lineSummaries(metrics, mapPresentationForms)
            return DocumentTextProfileSample(pageIndex, lines, images, charsBySize, boldCharsBySize, sampledChars, monoChars)
        }

        fun samplePageIndexes(pageCount: Int, limit: Int = SAMPLE_PAGE_LIMIT): List<Int> {
            if (pageCount <= 0 || limit <= 0) return emptyList()
            if (pageCount <= limit) return (0 until pageCount).toList()
            if (limit == 1) return listOf(0)
            val spread = (0 until limit).map { step -> ((step.toLong() * (pageCount - 1)) / (limit - 1)).toInt() }.distinct()
            return alternateParity(spread)
        }

        private fun alternateParity(indexes: List<Int>): List<Int> {
            val result = indexes.toMutableList()
            for (step in 1 until result.size - 1) {
                if (result[step] % 2 == step % 2) continue
                if (result[step] + 1 < result[step + 1]) {
                    result[step]++
                } else if (result[step] - 1 > result[step - 1]) {
                    result[step]--
                }
            }
            return result
        }

        fun build(
            sampledPages: List<Pair<Int, PageCharMetrics>>,
            outline: List<DocumentOutlineEntry>,
            mapPresentationForms: (String) -> String,
        ): DocumentTextProfile = build(sampledPages, outline, sampledPages.size, mapPresentationForms)

        fun build(
            sampledPages: List<Pair<Int, PageCharMetrics>>,
            outline: List<DocumentOutlineEntry>,
            pageCount: Int,
            mapPresentationForms: (String) -> String,
        ): DocumentTextProfile {
            val builder = DocumentTextProfileBuilder(mapPresentationForms)
            for ((pageIndex, metrics) in sampledPages) builder.addPage(pageIndex, metrics)
            return builder.build(outline, pageCount)
        }

        private fun isSampledChar(metrics: PageCharMetrics, index: Int): Boolean {
            if (metrics.fontNameIndex[index] == PageCharMetrics.NO_FONT_NAME) return false
            val codePoint = metrics.codePoint[index]
            if (codePoint <= 0x20 || codePoint in 0x7F..0x9F) return false
            if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)) return false
            if (codePoint == 0xFFFE || codePoint == 0xFEFF || codePoint == 0xFFFD) return false
            return Character.getType(codePoint) != Character.FORMAT.toInt()
        }
    }
}
