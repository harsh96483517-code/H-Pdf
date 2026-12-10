// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import kotlin.math.max
import kotlin.math.min

data class FigureRegion(
    val left: Float,
    val bottom: Float,
    val right: Float,
    val top: Float,
    val kind: Int,
) {
    val width: Float get() = right - left
    val height: Float get() = top - bottom
    val area: Float get() = width * height
}

object FigureRegionFinder {

    const val MIN_SIDE_FRACTION = 0.05f
    const val MAX_PAGE_COVER_WITH_TEXT = 0.85f
    const val MERGE_GAP = 2f
    const val MAX_FIGURES_PER_PAGE = 12
    const val MAX_MERGE_INPUT = 2000
    const val DETECT_VECTOR_FIGURES = true
    private const val MAX_MERGE_PASSES = 8
    private const val PLACEMENT_TOP_TOLERANCE = 2f
    private const val MIN_HORIZONTAL_OVERLAP = 1f

    fun imageObjects(regions: PageObjectRegions): List<FigureRegion> {
        val cropLeft = regions.cropLeft
        val cropBottom = regions.cropBottom
        val cropRight = regions.cropRight
        val cropTop = regions.cropTop
        if (!cropLeft.isFinite() || !cropBottom.isFinite() || !cropRight.isFinite() || !cropTop.isFinite()) return emptyList()
        if (cropRight <= cropLeft || cropTop <= cropBottom) return emptyList()
        val count = minOf(regions.count, regions.left.size, regions.bottom.size, regions.right.size, regions.top.size)
        val result = ArrayList<FigureRegion>()
        for (index in 0 until count) {
            if (regions.kind[index] != PageObjectRegions.KIND_IMAGE) continue
            val x1 = regions.left[index]
            val y1 = regions.bottom[index]
            val x2 = regions.right[index]
            val y2 = regions.top[index]
            if (!x1.isFinite() || !y1.isFinite() || !x2.isFinite() || !y2.isFinite()) continue
            val left = min(x1, x2).coerceIn(cropLeft, cropRight)
            val right = max(x1, x2).coerceIn(cropLeft, cropRight)
            val bottom = min(y1, y2).coerceIn(cropBottom, cropTop)
            val top = max(y1, y2).coerceIn(cropBottom, cropTop)
            if (right <= left || top <= bottom) continue
            result.add(FigureRegion(left, bottom, right, top, PageObjectRegions.KIND_IMAGE))
        }
        return result
    }

    fun mayHoldFigures(regions: PageObjectRegions, detectVectorFigures: Boolean = DETECT_VECTOR_FIGURES): Boolean {
        var paths = 0
        val vectors = vectorDetection(regions, detectVectorFigures)
        for (kind in regions.kind) {
            if (kind == PageObjectRegions.KIND_IMAGE) return true
            if (kind == PageObjectRegions.KIND_PATH && vectors && ++paths >= VectorFigureFinder.MIN_PATHS) return true
        }
        return false
    }

    fun repeatableObjects(
        regions: PageObjectRegions,
        detectVectorFigures: Boolean = DETECT_VECTOR_FIGURES,
    ): List<FigureRegion> {
        val images = imageObjects(regions)
        if (!vectorDetection(regions, detectVectorFigures)) return images
        return images + VectorFigureFinder.repeatableClusters(regions)
    }

    fun vectorDetection(regions: PageObjectRegions, detectVectorFigures: Boolean): Boolean =
        detectVectorFigures && !regions.truncated

    fun find(
        regions: PageObjectRegions,
        lines: List<StructuredLineSummary>,
        repeatingImages: RepeatingImages = RepeatingImages.NONE,
    ): List<FigureRegion> = findImages(
        regions,
        lines.map { FigureTextLine(it.minX, it.baseline, it.maxX, it.baseline + it.fontSize, it.text) },
        repeatingImages,
    )

    fun layout(
        regions: PageObjectRegions,
        lines: List<FigureTextLine>,
        repeatingImages: RepeatingImages,
        detectVectorFigures: Boolean,
    ): FigureLayout {
        val images = findImages(regions, lines, repeatingImages)
        if (!vectorDetection(regions, detectVectorFigures)) return FigureLayout(images, BooleanArray(lines.size), emptyList())
        return VectorFigureFinder.layout(regions, lines, repeatingImages, images)
    }

    private fun findImages(
        regions: PageObjectRegions,
        lines: List<FigureTextLine>,
        repeatingImages: RepeatingImages,
    ): List<FigureRegion> {
        val hasText = lines.isNotEmpty()
        val pageWidth = regions.cropRight - regions.cropLeft
        val pageHeight = regions.cropTop - regions.cropBottom
        val pageArea = pageWidth * pageHeight
        fun coversPage(region: FigureRegion) = hasText && region.area > MAX_PAGE_COVER_WITH_TEXT * pageArea

        var candidates = imageObjects(regions)
        if (candidates.isEmpty()) return emptyList()
        if (!repeatingImages.isEmpty) candidates = candidates.filterNot { repeatingImages.matches(it) }
        candidates = candidates.filterNot(::coversPage)
        if (candidates.size > MAX_MERGE_INPUT) candidates = candidates.sortedByDescending { it.area }.take(MAX_MERGE_INPUT)
        return merge(candidates)
            .filter { it.width >= MIN_SIDE_FRACTION * pageWidth && it.height >= MIN_SIDE_FRACTION * pageHeight }
            .filterNot(::coversPage)
            .sortedByDescending { it.area }
            .take(MAX_FIGURES_PER_PAGE)
            .sortedWith(compareByDescending<FigureRegion> { it.top }.thenBy { it.left })
    }

    fun merge(regions: List<FigureRegion>): List<FigureRegion> {
        var current = regions
        repeat(MAX_MERGE_PASSES) {
            val merged = mergePass(current)
            if (merged.size == current.size) return merged
            current = merged
        }
        return current
    }

    private fun mergePass(regions: List<FigureRegion>): List<FigureRegion> {
        if (regions.size < 2) return regions
        val sorted = regions.sortedBy { it.left }
        val parent = IntArray(sorted.size) { it }
        fun root(index: Int): Int {
            var node = index
            while (parent[node] != node) {
                parent[node] = parent[parent[node]]
                node = parent[node]
            }
            return node
        }
        for (i in sorted.indices) {
            val a = sorted[i]
            for (j in i + 1 until sorted.size) {
                val b = sorted[j]
                if (b.left > a.right + MERGE_GAP) break
                if (b.bottom <= a.top + MERGE_GAP && a.bottom <= b.top + MERGE_GAP) {
                    val rootA = root(i)
                    val rootB = root(j)
                    if (rootA != rootB) parent[rootB] = rootA
                }
            }
        }
        val groups = LinkedHashMap<Int, FigureRegion>()
        for (index in sorted.indices) {
            val region = sorted[index]
            val key = root(index)
            val existing = groups[key]
            groups[key] = if (existing == null) {
                region
            } else {
                FigureRegion(
                    min(existing.left, region.left),
                    min(existing.bottom, region.bottom),
                    max(existing.right, region.right),
                    max(existing.top, region.top),
                    existing.kind,
                )
            }
        }
        return groups.values.toList()
    }

    fun figureBlocks(regions: List<FigureRegion>, page: PageObjectRegions): List<StructuredBlock.Figure> = regions.map {
        StructuredBlock.Figure(
            it.left, it.bottom, it.right, it.top, page.pageWidth, page.pageHeight, it.kind,
            page.cropLeft, page.cropBottom, page.pageRotation,
        )
    }

    fun place(blocks: List<StructuredBlock>, figures: List<StructuredBlock.Figure>): List<StructuredBlock> {
        if (figures.isEmpty()) return blocks
        val ordered = figures.sortedWith(compareByDescending<StructuredBlock.Figure> { it.top }.thenBy { it.left })
        val slots = IntArray(ordered.size)
        val afterColumn = BooleanArray(ordered.size)
        for (index in ordered.indices) {
            val found = slot(blocks, ordered[index].bounds)
            slots[index] = found.index
            afterColumn[index] = found.afterColumn
        }
        var changed = true
        while (changed) {
            changed = false
            for (upper in ordered.indices) {
                for (lower in ordered.indices) {
                    if (slots[lower] >= slots[upper]) continue
                    val above = ordered[upper].bounds
                    val below = ordered[lower].bounds
                    if (above.bottom < below.top - PLACEMENT_TOP_TOLERANCE) continue
                    if (!above.overlapsHorizontally(below, MIN_HORIZONTAL_OVERLAP)) continue
                    slots[upper] = slots[lower]
                    afterColumn[upper] = afterColumn[lower]
                    changed = true
                }
            }
        }
        val before = arrayOfNulls<MutableList<StructuredBlock.Figure>>(blocks.size + 1)
        for (index in ordered.indices.sortedBy { if (afterColumn[it]) 0 else 1 }) {
            (before[slots[index]] ?: ArrayList<StructuredBlock.Figure>().also { before[slots[index]] = it }).add(ordered[index])
        }
        val result = ArrayList<StructuredBlock>(blocks.size + figures.size)
        for (index in 0..blocks.size) {
            before[index]?.let(result::addAll)
            if (index < blocks.size) result.add(blocks[index])
        }
        return result
    }

    private class Slot(val index: Int, val afterColumn: Boolean)

    private fun slot(blocks: List<StructuredBlock>, bounds: StructuredBounds): Slot {
        var lastOverlap = -1
        for (index in blocks.indices) {
            val block = blocks[index]
            if (block is StructuredBlock.Figure || block.bounds.isEmpty) continue
            if (!block.bounds.overlapsHorizontally(bounds, MIN_HORIZONTAL_OVERLAP)) continue
            if (block.bounds.top <= bounds.top + PLACEMENT_TOP_TOLERANCE) return Slot(index, false)
            lastOverlap = index
        }
        return Slot(if (lastOverlap >= 0) lastOverlap + 1 else blocks.size, true)
    }
}
