// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class FigureTextLine(
    val left: Float,
    val bottom: Float,
    val right: Float,
    val top: Float,
    val text: String,
) {
    val width: Float get() = right - left
    val height: Float get() = top - bottom
    val area: Float get() = width * height
    val letterCount: Int = weightedLetters(text)

    fun overlapArea(left: Float, bottom: Float, right: Float, top: Float): Float {
        val width = min(this.right, right) - max(this.left, left)
        val height = min(this.top, top) - max(this.bottom, bottom)
        return if (width > 0f && height > 0f) width * height else 0f
    }
}

private fun weightedLetters(text: String): Int {
    var count = 0
    var index = 0
    while (index < text.length) {
        val codePoint = text.codePointAt(index)
        index += Character.charCount(codePoint)
        if (Character.isWhitespace(codePoint)) continue
        count += if (isWideScript(codePoint)) 2 else 1
    }
    return count
}

private val WIDE_SCRIPT_RANGES = intArrayOf(
    0x1100, 0x11FF, 0x2E80, 0x2E99, 0x2E9B, 0x2EF3, 0x2F00, 0x2FD5, 0x3005, 0x3005, 0x3007, 0x3007,
    0x3021, 0x3029, 0x302E, 0x302F, 0x3038, 0x303B, 0x3041, 0x3096, 0x309D, 0x309F, 0x30A1, 0x30FA,
    0x30FD, 0x30FF, 0x3131, 0x318E, 0x31F0, 0x321E, 0x3260, 0x327E, 0x32D0, 0x32FE, 0x3300, 0x3357,
    0x3400, 0x4DBF, 0x4E00, 0x9FFF, 0xA960, 0xA97C, 0xAC00, 0xD7A3, 0xD7B0, 0xD7C6, 0xD7CB, 0xD7FB,
    0xF900, 0xFA6D, 0xFA70, 0xFAD9, 0xFF66, 0xFF6F, 0xFF71, 0xFF9D, 0xFFA0, 0xFFBE, 0xFFC2, 0xFFC7,
    0xFFCA, 0xFFCF, 0xFFD2, 0xFFD7, 0xFFDA, 0xFFDC, 0x16FE2, 0x16FE3, 0x16FF0, 0x16FF1, 0x1AFF0,
    0x1AFF3, 0x1AFF5, 0x1AFFB, 0x1AFFD, 0x1AFFE, 0x1B000, 0x1B122, 0x1B132, 0x1B132, 0x1B150, 0x1B152,
    0x1B155, 0x1B155, 0x1B164, 0x1B167, 0x1F200, 0x1F200, 0x20000, 0x2A6DF, 0x2A700, 0x2B739, 0x2B740,
    0x2B81D, 0x2B820, 0x2CEA1, 0x2CEB0, 0x2EBE0, 0x2F800, 0x2FA1D, 0x30000, 0x3134A, 0x31350, 0x323AF,
)

internal fun isWideScript(codePoint: Int): Boolean {
    var low = 0
    var high = WIDE_SCRIPT_RANGES.size / 2 - 1
    while (low <= high) {
        val middle = (low + high) ushr 1
        when {
            codePoint < WIDE_SCRIPT_RANGES[middle * 2] -> high = middle - 1
            codePoint > WIDE_SCRIPT_RANGES[middle * 2 + 1] -> low = middle + 1
            else -> return true
        }
    }
    return false
}

enum class VectorVerdict {
    ACCEPTED,
    PAGE_COVER,
    TOO_SMALL,
    FEW_PATHS,
    NO_DRAWING,
    REPEATING,
    TABLE,
    BANNER,
    TEXT_PANEL,
    HEADING_TEXT,
    PROSE,
    DENSE_TEXT,
    CUT_TEXT,
}

class VectorCandidate(
    val bounds: FigureRegion,
    val pathCount: Int,
    val shapeCount: Int,
    val wordLines: Int,
    val longLines: Int,
    val textCover: Float,
    val cutLines: Int,
    val gridLines: Int,
    val drawingExtent: Float,
    val verdict: VectorVerdict,
    val region: FigureRegion,
)

class FigureLayout(
    val regions: List<FigureRegion>,
    val removedLines: BooleanArray,
    val candidates: List<VectorCandidate>,
)

object VectorFigureFinder {

    const val CLUSTER_GAP = 3f
    const val SHAPE_MIN_SIDE = 3.5f
    const val BACKGROUND_COVER = 0.5f
    const val INTERIOR_INSET_FRACTION = 0.05f
    const val INTERIOR_INSET_MIN = 6f
    const val PATH_PAGE_COVER = 0.85f
    const val FRAME_PAGE_SIDE = 0.9f
    const val MIN_WIDTH_FRACTION = 0.12f
    const val MIN_HEIGHT_FRACTION = 0.06f
    const val MIN_PATHS = 3
    const val MIN_SHAPES = 2
    const val LONG_LINE_LETTERS = 35
    const val MAX_LONG_LINES = 1
    const val MEDIUM_LINE_LETTERS = 20
    const val MEDIUM_LINE_WIDTH_FRACTION = 0.4f
    const val MAX_MEDIUM_LINES = 2
    const val HEADING_HEIGHT_RATIO = 1.5f
    const val HEADING_MIN_LETTERS = 4
    const val HEADING_PAGE_DIAGONAL_FRACTION = 0.018f
    const val WORD_LINE_LETTERS = 4
    const val GRID_SPAN_FRACTION = 0.9f
    const val GRID_EDGE_MARGIN = 3f
    const val GRID_BUCKET = 2f
    const val TABLE_MIN_ROWS = 1
    const val TABLE_MIN_COLUMNS = 2
    const val TABLE_MIN_GRID_LINES = 6
    const val TABLE_MIN_WORD_LINES = 6
    const val TABLE_MIN_LINES = 12
    const val UNIFORM_TOLERANCE = 1f
    const val PANEL_MIN_WORD_LINES = 3
    const val PANEL_MAX_DRAWING_EXTENT = 0.15f
    const val PANEL_WITH_LONG_LINE_MAX_DRAWING_EXTENT = 0.3f
    const val BANNER_MIN_WIDTH_FRACTION = 0.8f
    const val BANNER_MAX_HEIGHT_FRACTION = 0.15f
    const val BANNER_EDGE_FRACTION = 0.1f
    const val MAX_TEXT_COVER = 0.3f
    const val INSIDE_LINE_FRACTION = 0.5f
    const val HELD_TEXT_HEIGHTS = 1f
    const val CUT_LINE_LETTERS = 10
    const val MAX_CUT_LINES = 1
    const val REMOVED_LINE_FRACTION = 0.6f
    const val LABEL_DISTANCE_FACTOR = 1.2f
    const val LABEL_MAX_LETTERS = 24
    const val LABEL_PASSES = 2
    const val LABEL_NEIGHBOUR_GAP_FACTOR = 0.6f
    private val CAPTION_START = Regex("^\\p{L}{3,}\\.?\\s*\\p{Nd}")

    fun pathObjects(regions: PageObjectRegions): List<FigureRegion> {
        val cropLeft = regions.cropLeft
        val cropBottom = regions.cropBottom
        val cropRight = regions.cropRight
        val cropTop = regions.cropTop
        if (!cropLeft.isFinite() || !cropBottom.isFinite() || !cropRight.isFinite() || !cropTop.isFinite()) return emptyList()
        if (cropRight <= cropLeft || cropTop <= cropBottom) return emptyList()
        val pageWidth = cropRight - cropLeft
        val pageHeight = cropTop - cropBottom
        val count = minOf(regions.count, regions.left.size, regions.bottom.size, regions.right.size, regions.top.size)
        val result = ArrayList<FigureRegion>()
        for (index in 0 until count) {
            if (regions.kind[index] != PageObjectRegions.KIND_PATH) continue
            val x1 = regions.left[index]
            val y1 = regions.bottom[index]
            val x2 = regions.right[index]
            val y2 = regions.top[index]
            if (!x1.isFinite() || !y1.isFinite() || !x2.isFinite() || !y2.isFinite()) continue
            val left = min(x1, x2).coerceIn(cropLeft, cropRight)
            val right = max(x1, x2).coerceIn(cropLeft, cropRight)
            val bottom = min(y1, y2).coerceIn(cropBottom, cropTop)
            val top = max(y1, y2).coerceIn(cropBottom, cropTop)
            if (right < left || top < bottom || (right == left && top == bottom)) continue
            val path = FigureRegion(left, bottom, right, top, PageObjectRegions.KIND_PATH)
            if (path.area > PATH_PAGE_COVER * pageWidth * pageHeight) continue
            if (path.width >= FRAME_PAGE_SIDE * pageWidth && path.height >= FRAME_PAGE_SIDE * pageHeight) continue
            result.add(path)
        }
        return result
    }

    class PathCluster(val bounds: FigureRegion, val members: List<FigureRegion>)

    fun cluster(paths: List<FigureRegion>, gap: Float = CLUSTER_GAP): List<PathCluster> {
        if (paths.isEmpty()) return emptyList()
        val input = if (paths.size > FigureRegionFinder.MAX_MERGE_INPUT) {
            paths.sortedByDescending { it.area }.take(FigureRegionFinder.MAX_MERGE_INPUT)
        } else {
            paths
        }
        var groups: List<MutableList<FigureRegion>> = input.map { mutableListOf(it) }
        var bounds: List<FigureRegion> = input
        repeat(MAX_CLUSTER_PASSES) {
            val roots = unionOverlapping(bounds, gap)
            val merged = LinkedHashMap<Int, MutableList<FigureRegion>>()
            for (index in bounds.indices) merged.getOrPut(roots[index]) { ArrayList() }.addAll(groups[index])
            if (merged.size == bounds.size) return groups.zip(bounds) { members, box -> PathCluster(box, members) }
            groups = merged.values.toList()
            bounds = groups.map(::enclosing)
        }
        return groups.zip(bounds) { members, box -> PathCluster(box, members) }
    }

    private const val MAX_CLUSTER_PASSES = 8

    private fun enclosing(members: List<FigureRegion>): FigureRegion {
        var left = Float.MAX_VALUE
        var bottom = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        var top = -Float.MAX_VALUE
        for (member in members) {
            left = min(left, member.left)
            bottom = min(bottom, member.bottom)
            right = max(right, member.right)
            top = max(top, member.top)
        }
        return FigureRegion(left, bottom, right, top, PageObjectRegions.KIND_PATH)
    }

    private fun unionOverlapping(regions: List<FigureRegion>, gap: Float): IntArray {
        val order = regions.indices.sortedBy { regions[it].left }
        val parent = IntArray(regions.size) { it }
        fun root(index: Int): Int {
            var node = index
            while (parent[node] != node) {
                parent[node] = parent[parent[node]]
                node = parent[node]
            }
            return node
        }
        for (i in order.indices) {
            val a = regions[order[i]]
            for (j in i + 1 until order.size) {
                val b = regions[order[j]]
                if (b.left > a.right + gap) break
                if (b.bottom <= a.top + gap && a.bottom <= b.top + gap) {
                    val rootA = root(order[i])
                    val rootB = root(order[j])
                    if (rootA != rootB) parent[max(rootA, rootB)] = min(rootA, rootB)
                }
            }
        }
        return IntArray(regions.size) { root(it) }
    }

    fun repeatableClusters(regions: PageObjectRegions): List<FigureRegion> {
        val pageWidth = regions.cropRight - regions.cropLeft
        val pageHeight = regions.cropTop - regions.cropBottom
        return cluster(pathObjects(regions)).map { it.bounds }
            .filter { it.width >= MIN_WIDTH_FRACTION * pageWidth && it.height >= MIN_HEIGHT_FRACTION * pageHeight }
    }

    fun candidates(
        regions: PageObjectRegions,
        lines: List<FigureTextLine>,
        repeatingImages: RepeatingImages = RepeatingImages.NONE,
    ): List<VectorCandidate> {
        val pageWidth = regions.cropRight - regions.cropLeft
        val pageHeight = regions.cropTop - regions.cropBottom
        if (!(pageWidth > 0f) || !(pageHeight > 0f)) return emptyList()
        val hasText = lines.isNotEmpty()
        val bodyHeight = bodyLineHeight(lines)
        val headingHeight = min(
            if (bodyHeight > 0f) HEADING_HEIGHT_RATIO * bodyHeight else Float.MAX_VALUE,
            HEADING_PAGE_DIAGONAL_FRACTION * sqrt(pageWidth * pageWidth + pageHeight * pageHeight),
        )
        val images = FigureRegionFinder.imageObjects(regions)
        return cluster(pathObjects(regions)).map { cluster ->
            evaluate(cluster, regions, lines, images, hasText, headingHeight, repeatingImages)
        }
    }

    private fun bodyLineHeight(lines: List<FigureTextLine>): Float {
        val measured = lines.filter { it.letterCount > 0 && it.height > 0f }.sortedBy { it.height }
        val total = measured.sumOf { it.letterCount }
        if (total == 0) return 0f
        var seen = 0
        for (line in measured) {
            seen += line.letterCount
            if (2 * seen >= total) return line.height
        }
        return measured.last().height
    }

    private fun evaluate(
        cluster: PathCluster,
        regions: PageObjectRegions,
        lines: List<FigureTextLine>,
        images: List<FigureRegion>,
        hasText: Boolean,
        headingHeight: Float,
        repeatingImages: RepeatingImages,
    ): VectorCandidate {
        val pageWidth = regions.cropRight - regions.cropLeft
        val pageHeight = regions.cropTop - regions.cropBottom
        val box = cluster.bounds
        val sizeVerdict = when {
            hasText && box.area > FigureRegionFinder.MAX_PAGE_COVER_WITH_TEXT * pageWidth * pageHeight -> VectorVerdict.PAGE_COVER
            box.width >= FRAME_PAGE_SIDE * pageWidth && box.height >= FRAME_PAGE_SIDE * pageHeight -> VectorVerdict.PAGE_COVER
            box.width < MIN_WIDTH_FRACTION * pageWidth || box.height < MIN_HEIGHT_FRACTION * pageHeight -> VectorVerdict.TOO_SMALL
            cluster.members.size < MIN_PATHS -> VectorVerdict.FEW_PATHS
            else -> null
        }
        if (sizeVerdict != null) return VectorCandidate(box, cluster.members.size, 0, 0, 0, 0f, 0, 0, 0f, sizeVerdict, box)
        val drawings = cluster.members.filter { isDrawing(it, box, lines, images) }
        val shapes = drawings.size
        val extent = if (drawings.isEmpty() || box.area <= 0f) 0f else enclosing(drawings).area / box.area
        val text = textInside(box, lines, headingHeight)
        val grid = gridLines(cluster)
        val verdict = when {
            shapes < MIN_SHAPES || isUniform(cluster) -> VectorVerdict.NO_DRAWING
            !repeatingImages.isEmpty && repeatingImages.matches(box) -> VectorVerdict.REPEATING
            grid.isTable && (text.wordLines >= TABLE_MIN_WORD_LINES || text.lines >= TABLE_MIN_LINES) -> VectorVerdict.TABLE
            isBanner(box, regions) -> VectorVerdict.BANNER
            isTextPanel(text, extent) -> VectorVerdict.TEXT_PANEL
            else -> textVerdict(text)
        }
        val region = if (verdict == VectorVerdict.ACCEPTED) expandWithLabels(box, lines, headingHeight) else box
        return VectorCandidate(
            box, cluster.members.size, shapes, text.wordLines, text.longLines, text.cover, text.cutLines, grid.lines, extent,
            verdict, region,
        )
    }

    private fun textVerdict(text: TextInside): VectorVerdict = when {
        text.headingLines > 0 -> VectorVerdict.HEADING_TEXT
        text.longLines > MAX_LONG_LINES || text.mediumLines > MAX_MEDIUM_LINES -> VectorVerdict.PROSE
        text.cover > MAX_TEXT_COVER -> VectorVerdict.DENSE_TEXT
        text.cutLines > MAX_CUT_LINES -> VectorVerdict.CUT_TEXT
        else -> VectorVerdict.ACCEPTED
    }

    private fun isUniform(cluster: PathCluster): Boolean {
        val first = cluster.members.first()
        return cluster.members.all { abs(it.width - first.width) <= UNIFORM_TOLERANCE } ||
            cluster.members.all { abs(it.height - first.height) <= UNIFORM_TOLERANCE }
    }

    private fun isTextPanel(text: TextInside, extent: Float): Boolean {
        if (text.wordLines < PANEL_MIN_WORD_LINES) return false
        return extent < PANEL_MAX_DRAWING_EXTENT || (text.longLines > 0 && extent < PANEL_WITH_LONG_LINE_MAX_DRAWING_EXTENT)
    }

    private fun isBanner(box: FigureRegion, page: PageObjectRegions): Boolean {
        val pageWidth = page.cropRight - page.cropLeft
        val pageHeight = page.cropTop - page.cropBottom
        if (box.width < BANNER_MIN_WIDTH_FRACTION * pageWidth || box.height > BANNER_MAX_HEIGHT_FRACTION * pageHeight) return false
        val edge = BANNER_EDGE_FRACTION * pageHeight
        return box.bottom <= page.cropBottom + edge || box.top >= page.cropTop - edge
    }

    private class Grid(val rows: Int, val columns: Int) {
        val lines: Int get() = rows + columns
        val isTable: Boolean get() = rows >= TABLE_MIN_ROWS && columns >= TABLE_MIN_COLUMNS && lines >= TABLE_MIN_GRID_LINES
    }

    private fun gridLines(cluster: PathCluster): Grid {
        val box = cluster.bounds
        val rows = HashMap<Int, Float>()
        val columns = HashMap<Int, Float>()
        fun addRow(y: Float, length: Float) {
            if (y <= box.bottom + GRID_EDGE_MARGIN || y >= box.top - GRID_EDGE_MARGIN) return
            val key = (y / GRID_BUCKET).toInt()
            rows[key] = (rows[key] ?: 0f) + length
        }
        fun addColumn(x: Float, length: Float) {
            if (x <= box.left + GRID_EDGE_MARGIN || x >= box.right - GRID_EDGE_MARGIN) return
            val key = (x / GRID_BUCKET).toInt()
            columns[key] = (columns[key] ?: 0f) + length
        }
        for (path in cluster.members) {
            if (path.height <= SHAPE_MIN_SIDE) {
                addRow((path.bottom + path.top) / 2f, path.width)
            } else if (path.width <= SHAPE_MIN_SIDE) {
                addColumn((path.left + path.right) / 2f, path.height)
            } else {
                addRow(path.bottom, path.width)
                addRow(path.top, path.width)
                addColumn(path.left, path.height)
                addColumn(path.right, path.height)
            }
        }
        return Grid(
            rows.values.count { it >= GRID_SPAN_FRACTION * box.width },
            columns.values.count { it >= GRID_SPAN_FRACTION * box.height },
        )
    }

    private fun isDrawing(path: FigureRegion, cluster: FigureRegion, lines: List<FigureTextLine>, images: List<FigureRegion>): Boolean {
        if (path.width <= SHAPE_MIN_SIDE || path.height <= SHAPE_MIN_SIDE) return false
        if (path.area >= BACKGROUND_COVER * cluster.area) return false
        val insetX = max(INTERIOR_INSET_MIN, INTERIOR_INSET_FRACTION * cluster.width)
        val insetY = max(INTERIOR_INSET_MIN, INTERIOR_INSET_FRACTION * cluster.height)
        if (path.right <= cluster.left + insetX || path.left >= cluster.right - insetX) return false
        if (path.top <= cluster.bottom + insetY || path.bottom >= cluster.top - insetY) return false
        if (images.any { holdsImage(path, it) }) return false
        return lines.none { line -> holdsText(path, line) }
    }

    private fun holdsImage(path: FigureRegion, image: FigureRegion): Boolean {
        val width = min(path.right, image.right) - max(path.left, image.left)
        val height = min(path.top, image.top) - max(path.bottom, image.bottom)
        return width > 0f && height > 0f && width * height >= INSIDE_LINE_FRACTION * image.area
    }

    private fun holdsText(path: FigureRegion, line: FigureTextLine): Boolean {
        if (line.height <= 0f || line.letterCount == 0) return false
        val overlapWidth = min(path.right, line.right) - max(path.left, line.left)
        val overlapHeight = min(path.top, line.top) - max(path.bottom, line.bottom)
        if (overlapHeight < INSIDE_LINE_FRACTION * line.height) return false
        return overlapWidth >= min(line.width * INSIDE_LINE_FRACTION, HELD_TEXT_HEIGHTS * line.height)
    }

    private class TextInside(
        val lines: Int,
        val wordLines: Int,
        val longLines: Int,
        val mediumLines: Int,
        val headingLines: Int,
        val cover: Float,
        val cutLines: Int,
    )

    private fun textInside(box: FigureRegion, lines: List<FigureTextLine>, headingHeight: Float): TextInside {
        var inside = 0
        var words = 0
        var long = 0
        var medium = 0
        var heading = 0
        var covered = 0f
        var cut = 0
        for (line in lines) {
            val overlap = line.overlapArea(box.left, box.bottom, box.right, box.top)
            if (overlap <= 0f) continue
            if (line.area > 0f && overlap >= INSIDE_LINE_FRACTION * line.area) {
                inside++
                covered += overlap
                if (line.letterCount >= LONG_LINE_LETTERS) long++
                if (line.letterCount >= MEDIUM_LINE_LETTERS && line.width >= MEDIUM_LINE_WIDTH_FRACTION * box.width) medium++
                if (line.letterCount >= WORD_LINE_LETTERS) words++
                if (line.height >= headingHeight && line.letterCount >= HEADING_MIN_LETTERS) heading++
            } else if (line.letterCount >= CUT_LINE_LETTERS) {
                cut++
            }
        }
        val cover = if (box.area > 0f) covered / box.area else 0f
        return TextInside(inside, words, long, medium, heading, cover, cut)
    }

    private fun expandWithLabels(box: FigureRegion, lines: List<FigureTextLine>, headingHeight: Float): FigureRegion {
        var region = box
        repeat(LABEL_PASSES) {
            var grown = region
            for (line in lines) {
                if (line.area <= 0f || line.overlapArea(region.left, region.bottom, region.right, region.top) >= INSIDE_LINE_FRACTION * line.area) continue
                if (!isLabel(line, region, lines)) continue
                grown = FigureRegion(
                    min(grown.left, line.left), min(grown.bottom, line.bottom),
                    max(grown.right, line.right), max(grown.top, line.top), grown.kind,
                )
            }
            if (grown == region) return region
            val text = textInside(grown, lines, headingHeight)
            if (textVerdict(text) != VectorVerdict.ACCEPTED) return region
            region = grown
        }
        return region
    }

    private fun isLabel(line: FigureTextLine, region: FigureRegion, lines: List<FigureTextLine>): Boolean {
        if (line.letterCount == 0 || line.letterCount > LABEL_MAX_LETTERS) return false
        if (CAPTION_START.containsMatchIn(line.text.trim())) return false
        val reach = LABEL_DISTANCE_FACTOR * line.height
        val dx = max(0f, max(region.left - line.right, line.left - region.right))
        val dy = max(0f, max(region.bottom - line.top, line.bottom - region.top))
        if (dx > reach || dy > reach) return false
        if (dx > 0f && dy > 0f) return false
        return lines.none { other ->
            other !== line && other.letterCount > 0 &&
                other.overlapArea(region.left, region.bottom, region.right, region.top) < INSIDE_LINE_FRACTION * other.area &&
                min(other.right, line.right) - max(other.left, line.left) > 0f &&
                max(other.bottom - line.top, line.bottom - other.top) < LABEL_NEIGHBOUR_GAP_FACTOR * line.height
        }
    }

    fun layout(
        regions: PageObjectRegions,
        lines: List<FigureTextLine>,
        repeatingImages: RepeatingImages,
        imageRegions: List<FigureRegion>,
    ): FigureLayout {
        if (lines.isEmpty()) return FigureLayout(imageRegions, BooleanArray(0), emptyList())
        val candidates = candidates(regions, lines, repeatingImages)
        val accepted = candidates.filter { it.verdict == VectorVerdict.ACCEPTED }.map { it.region }
        val pageArea = (regions.cropRight - regions.cropLeft) * (regions.cropTop - regions.cropBottom)
        val combined = mergeKinds(imageRegions + accepted)
            .filterNot { it.area > FigureRegionFinder.MAX_PAGE_COVER_WITH_TEXT * pageArea }
        val merged = (combined + imageRegions.filter { image -> combined.none { contains(it, image) } })
            .sortedByDescending { it.area }
            .take(FigureRegionFinder.MAX_FIGURES_PER_PAGE)
            .sortedWith(compareByDescending<FigureRegion> { it.top }.thenBy { it.left })
        val cutouts = accepted.filter { vector -> merged.any { contains(it, vector) } }
        val removed = BooleanArray(lines.size) { index ->
            val line = lines[index]
            line.area > 0f && line.letterCount < LONG_LINE_LETTERS &&
                cutouts.any { line.overlapArea(it.left, it.bottom, it.right, it.top) >= REMOVED_LINE_FRACTION * line.area }
        }
        return FigureLayout(merged, removed, candidates)
    }

    private fun contains(outer: FigureRegion, inner: FigureRegion): Boolean =
        outer.left <= inner.left && outer.bottom <= inner.bottom && outer.right >= inner.right && outer.top >= inner.top

    private fun mergeKinds(regions: List<FigureRegion>): List<FigureRegion> {
        var current = regions
        repeat(MAX_CLUSTER_PASSES) {
            val roots = unionOverlapping(current, FigureRegionFinder.MERGE_GAP)
            val merged = LinkedHashMap<Int, FigureRegion>()
            for (index in current.indices) {
                val region = current[index]
                val existing = merged[roots[index]]
                merged[roots[index]] = if (existing == null) {
                    region
                } else {
                    val kind = if (existing.kind == PageObjectRegions.KIND_PATH || region.kind == PageObjectRegions.KIND_PATH) {
                        PageObjectRegions.KIND_PATH
                    } else {
                        PageObjectRegions.KIND_IMAGE
                    }
                    FigureRegion(
                        min(existing.left, region.left), min(existing.bottom, region.bottom),
                        max(existing.right, region.right), max(existing.top, region.top), kind,
                    )
                }
            }
            if (merged.size == current.size) return current
            current = merged.values.toList()
        }
        return current
    }
}
