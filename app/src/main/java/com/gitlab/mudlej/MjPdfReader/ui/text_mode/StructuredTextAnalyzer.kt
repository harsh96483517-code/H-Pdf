// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object StructuredTextAnalyzer {

    private const val ROTATION_ANGLE_THRESHOLD = 0.0873f
    private const val ROTATED_FRACTION_LIMIT = 0.20f
    private const val HARD_BREAK_BASELINE_FACTOR = 0.75f
    private const val SOFT_BREAK_BASELINE_FACTOR = 0.30f
    private const val FALLBACK_SIZE_HEIGHT_FACTOR = 0.85f
    private const val BODY_SIZE_TOLERANCE = 0.2f
    private const val MEDIAN_GAP_FALLBACK_FACTOR = 1.3f
    private const val GAP_MERGE_FACTOR = 1.45f
    private const val SIZE_MERGE_TOLERANCE_FACTOR = 0.15f
    private const val SIZE_MERGE_TOLERANCE_MIN = 0.75f
    private const val FULL_WIDTH_FACTOR = 0.70f
    private const val LOOSE_WIDTH_FACTOR = 0.55f
    private const val INDENT_START_FACTOR = 0.6f
    private const val INDENT_BASE_FACTOR = 0.3f
    private const val SHORT_RUN_MIN_LINES = 3
    private const val HEADING_MAX_CHARS = 120
    private const val HEADING_MAX_LINES = 2
    private const val BOLD_WEIGHT = 600
    private const val BOLD_FRACTION_THRESHOLD = 0.8f
    private const val BODY_BOLD_MIN_CHARS = 200
    private const val HEADING_MIN_LETTERS = 2
    private const val H1_RATIO = 1.35f
    private const val H2_RATIO = 1.18f
    private const val H3_RATIO = 1.08f
    private const val H3_BOLD_RATIO = 0.98f
    private const val CODE_LINE_MONO_FRACTION = 0.6f
    private const val CODE_ADVANCE_TOLERANCE = 0.12f
    private const val CODE_UNIFORM_ADVANCE_FRACTION = 0.8f
    private const val CODE_MIN_CHARS = 3
    private const val OUTLINE_MIN_CHARS = 4
    private const val OUTLINE_TRAILING_SLACK = 8
    private const val OUTLINE_MAX_LEVEL = 3
    private const val CODE_INDENT_MAX_CELLS = 40
    private const val SCRIPT_SIZE_FACTOR = 0.85f
    private const val SCRIPT_HEIGHT_FACTOR = 0.8f
    private const val SCRIPT_OFFSET_FACTOR = 0.2f
    private const val SCRIPT_MAX_FRACTION = 0.3f
    private const val DETRACK_MIN_SINGLES = 5
    private const val DETRACK_GAP_FACTOR = 1.6f
    private const val DROP_CAP_SIZE_RATIO = 1.8f
    private const val CELL_GAP_FACTOR = 1.5f
    private const val PHRASE_CONTINUERS = ":,/&+"
    private const val DASH_ITEM_MAX_LINES = 1
    private const val DASH_LIST_MIN_ITEMS = 2
    private val WORD_TRAILING_PUNCTUATION = charArrayOf(',', '.', ';', ':', ')', '!', '?')
    private val NUMBERED_HEADING_START = Regex("^\\p{Nd}+(\\.\\p{Nd}+)*[.)]?\\s")
    private const val HEADING_END_DISQUALIFIERS = ",;،؛"
    private val DOT_LEADER = Regex("(\\.\\s?){4,}|…{2,}|(·\\s?){4,}")
    private const val HEADING_TAG_LINE_FRACTION = 0.6f
    private const val HEADING_TAG_PAGE_FRACTION = 0.5f
    private const val HEADING_TAG_PAGE_MIN_CHARS = 200
    private const val HEADING_TAG_MAX_LEVEL = 3

    fun analyze(
        metrics: PageCharMetrics,
        joinParagraphs: Boolean,
        detectHeadings: Boolean,
        detectCodeBlocks: Boolean,
        mapPresentationForms: (String) -> String,
    ): StructuredPage? {
        return analyze(metrics, joinParagraphs, detectHeadings, detectCodeBlocks, null, -1, mapPresentationForms)
    }

    fun analyze(
        metrics: PageCharMetrics,
        joinParagraphs: Boolean,
        detectHeadings: Boolean,
        detectCodeBlocks: Boolean,
        profile: DocumentTextProfile?,
        pageIndex: Int,
        mapPresentationForms: (String) -> String,
    ): StructuredPage? {
        return analyze(metrics, joinParagraphs, detectHeadings, detectCodeBlocks, false, profile, pageIndex, mapPresentationForms)
    }

    fun analyze(
        metrics: PageCharMetrics,
        joinParagraphs: Boolean,
        detectHeadings: Boolean,
        detectCodeBlocks: Boolean,
        hidePageHeadersAndFooters: Boolean,
        profile: DocumentTextProfile?,
        pageIndex: Int,
        mapPresentationForms: (String) -> String,
    ): StructuredPage? {
        return analyze(
            metrics, joinParagraphs, detectHeadings, detectCodeBlocks, hidePageHeadersAndFooters, profile, pageIndex,
            null, false, mapPresentationForms,
        )
    }

    fun analyze(
        metrics: PageCharMetrics,
        joinParagraphs: Boolean,
        detectHeadings: Boolean,
        detectCodeBlocks: Boolean,
        hidePageHeadersAndFooters: Boolean,
        profile: DocumentTextProfile?,
        pageIndex: Int,
        objectRegions: PageObjectRegions?,
        showImages: Boolean,
        mapPresentationForms: (String) -> String,
    ): StructuredPage? {
        return analyze(
            metrics, joinParagraphs, detectHeadings, detectCodeBlocks, hidePageHeadersAndFooters, profile, pageIndex,
            objectRegions, showImages, FigureRegionFinder.DETECT_VECTOR_FIGURES, mapPresentationForms,
        )
    }

    fun analyze(
        metrics: PageCharMetrics,
        joinParagraphs: Boolean,
        detectHeadings: Boolean,
        detectCodeBlocks: Boolean,
        hidePageHeadersAndFooters: Boolean,
        profile: DocumentTextProfile?,
        pageIndex: Int,
        objectRegions: PageObjectRegions?,
        showImages: Boolean,
        detectVectorFigures: Boolean,
        mapPresentationForms: (String) -> String,
    ): StructuredPage? {
        val turn = uprightTurn(metrics) ?: return analyzeUpright(
            metrics, joinParagraphs, detectHeadings, detectCodeBlocks, hidePageHeadersAndFooters, profile, pageIndex,
            objectRegions, showImages, detectVectorFigures, mapPresentationForms,
        )
        val page = analyzeUpright(
            turn.metrics(metrics), joinParagraphs, detectHeadings, detectCodeBlocks, hidePageHeadersAndFooters,
            turn.profile(profile), pageIndex, objectRegions?.let(turn::regions), showImages, detectVectorFigures,
            mapPresentationForms,
        )
        return page?.let { turn.restoreFigures(it, objectRegions) }
    }

    fun pageTurn(metrics: PageCharMetrics): StructuredPageTurn? = uprightTurn(metrics)

    fun hasTurnedText(metrics: PageCharMetrics): Boolean = metrics.count > 0 && isRotated(metrics) && hasPrintableChar(metrics)

    private fun uprightTurn(metrics: PageCharMetrics): StructuredPageTurn? {
        if (metrics.count == 0 || !isRotated(metrics)) return null
        return StructuredPageTurn.detect(metrics)
    }

    private fun uprightMetrics(metrics: PageCharMetrics): PageCharMetrics = uprightTurn(metrics)?.metrics(metrics) ?: metrics

    private fun analyzeUpright(
        metrics: PageCharMetrics,
        joinParagraphs: Boolean,
        detectHeadings: Boolean,
        detectCodeBlocks: Boolean,
        hidePageHeadersAndFooters: Boolean,
        profile: DocumentTextProfile?,
        pageIndex: Int,
        objectRegions: PageObjectRegions?,
        showImages: Boolean,
        detectVectorFigures: Boolean,
        mapPresentationForms: (String) -> String,
    ): StructuredPage? {
        val separator = if (joinParagraphs) "\n\n" else "\n"
        fun figuresOnly(): StructuredPage? {
            if (!showImages || objectRegions == null) return null
            return analyzeFigures(objectRegions, profile, pageIndex, hidePageHeadersAndFooters, separator, detectVectorFigures)
        }
        if (metrics.count == 0) return figuresOnly()
        if (isRotated(metrics)) return if (hasPrintableChar(metrics)) null else figuresOnly()
        val monoDominant = profile?.monoDominant == true
        val pageLines = clusterLines(metrics, StructuredFontTraits.forPage(metrics.fontNames), monoDominant, mapPresentationForms)
        if (pageLines.isEmpty()) return figuresOnly()
        val figureLayout = if (detectVectorFigures && showImages && objectRegions != null) {
            val repeatingImages = if (hidePageHeadersAndFooters) profile?.repeatingImages ?: RepeatingImages.NONE else RepeatingImages.NONE
            FigureRegionFinder.layout(objectRegions, pageLines.map(::figureTextLine), repeatingImages, true)
        } else {
            null
        }
        val removedLines = figureLayout?.let { layout ->
            pageLines.filterIndexedTo(HashSet()) { index, _ -> layout.removedLines[index] }
        }.orEmpty()
        val keptPageLines = if (removedLines.isEmpty()) pageLines else pageLines.filterNot { it in removedLines }
        val visibleLines = hideRepeatingLines(pageLines, profile, pageIndex, hidePageHeadersAndFooters)
        val lines = if (removedLines.isEmpty()) visibleLines else visibleLines.filterNot { it in removedLines }
        if (lines.isEmpty()) {
            if (figureLayout == null || objectRegions == null || figureLayout.regions.isEmpty()) return null
            return StructuredPage(FigureRegionFinder.figureBlocks(figureLayout.regions, objectRegions), separator)
        }
        val stats = computePageStats(lines, keptPageLines)
        val headingBodySize = max(profile?.bodySize ?: 0f, stats.bodySize)
        val boldRule = !(profile?.bodyBold ?: stats.bodyBold)
        val outlineLevels = if (detectHeadings && profile != null) {
            outlineLevels(lines, profile.outlineFor(pageIndex), detectCodeBlocks)
        } else {
            IntArray(lines.size)
        }
        val tagLevels = if (detectHeadings) headingTagLevels(lines) else IntArray(lines.size)
        val levels = IntArray(lines.size) { index ->
            val line = lines[index]
            when {
                !detectHeadings || (detectCodeBlocks && line.isCode) -> 0
                tagLevels[index] > 0 -> tagLevels[index]
                outlineLevels[index] > 0 -> outlineLevels[index]
                else -> headingLevel(line, headingBodySize, boldRule, isSplitTitle(lines, index))
            }
        }
        var paragraphs = mergeParagraphs(lines, levels, stats, joinParagraphs, detectCodeBlocks, null)
        var demotedBlocks: IntArray? = null
        for (paragraph in paragraphs) {
            if (paragraph.level <= 0 || paragraph.isCode) continue
            val trusted = (paragraph.firstIndex..paragraph.lastIndex).all { tagLevels[it] > 0 || outlineLevels[it] > 0 }
            if (!qualifiesAsHeading(paragraph, trusted)) {
                val blocks = demotedBlocks ?: IntArray(lines.size) { -1 }.also { demotedBlocks = it }
                for (index in paragraph.firstIndex..paragraph.lastIndex) {
                    levels[index] = 0
                    blocks[index] = paragraph.firstIndex
                }
            }
        }
        if (demotedBlocks != null) paragraphs = mergeParagraphs(lines, levels, stats, joinParagraphs, detectCodeBlocks, demotedBlocks)
        val listItems = listItemFlags(paragraphs)
        val blocks = paragraphs.mapIndexed { index, paragraph -> toBlock(paragraph, listItems[index]) }
        val placed = if (figureLayout != null && objectRegions != null) {
            FigureRegionFinder.place(blocks, FigureRegionFinder.figureBlocks(figureLayout.regions, objectRegions))
        } else if (showImages && objectRegions != null) {
            val repeatingImages = if (hidePageHeadersAndFooters) profile?.repeatingImages ?: RepeatingImages.NONE else RepeatingImages.NONE
            val regions = FigureRegionFinder.layout(objectRegions, pageLines.map(::figureTextLine), repeatingImages, false).regions
            val figures = FigureRegionFinder.figureBlocks(regions, objectRegions)
            FigureRegionFinder.place(blocks, figures)
        } else {
            blocks
        }
        return StructuredPage(placed, separator)
    }

    fun analyzeFigures(
        objectRegions: PageObjectRegions,
        profile: DocumentTextProfile?,
        pageIndex: Int,
        hidePageHeadersAndFooters: Boolean,
        blockSeparator: String = "\n\n",
        detectVectorFigures: Boolean = FigureRegionFinder.DETECT_VECTOR_FIGURES,
    ): StructuredPage? {
        val repeatingImages = if (hidePageHeadersAndFooters) profile?.repeatingImages ?: RepeatingImages.NONE else RepeatingImages.NONE
        val regions = FigureRegionFinder.layout(objectRegions, emptyList(), repeatingImages, detectVectorFigures).regions
        if (regions.isEmpty()) return null
        return StructuredPage(FigureRegionFinder.figureBlocks(regions, objectRegions), blockSeparator)
    }

    fun lineSummaries(metrics: PageCharMetrics, mapPresentationForms: (String) -> String): List<StructuredLineSummary> {
        if (metrics.count == 0) return emptyList()
        val upright = uprightMetrics(metrics)
        val lines = clusterLines(upright, StructuredFontTraits.forPage(upright.fontNames), false, mapPresentationForms)
        return lines.map(::lineSummary)
    }

    fun figureTextLines(metrics: PageCharMetrics, monoDominant: Boolean, mapPresentationForms: (String) -> String): List<FigureTextLine> {
        if (metrics.count == 0) return emptyList()
        val lines = clusterLines(metrics, StructuredFontTraits.forPage(metrics.fontNames), monoDominant, mapPresentationForms)
        return lines.map(::figureTextLine)
    }

    private fun figureTextLine(line: TextLine) = FigureTextLine(line.minX, line.bottom, line.maxX, line.top, line.text)

    private fun lineSummary(line: TextLine) =
        StructuredLineSummary(line.text, line.baseline, line.minX, line.maxX, line.fontSize, line.cells)

    private fun hideRepeatingLines(
        lines: List<TextLine>,
        profile: DocumentTextProfile?,
        pageIndex: Int,
        hidePageHeadersAndFooters: Boolean,
    ): List<TextLine> {
        if (!hidePageHeadersAndFooters || profile == null || profile.repeatingLines.isEmpty || lines.isEmpty()) return lines
        val summaries = lines.map(::lineSummary)
        val hidden = profile.repeatingLines.hiddenLines(pageIndex, summaries)
        if (hidden.none { it }) return lines
        return lines.filterIndexed { index, _ -> !hidden[index] }
    }

    private class Cell(
        val text: String,
        val isValid: Boolean,
        val isSpace: Boolean,
        val bottom: Float,
        val height: Float,
        val width: Float,
        val fontSize: Float,
        var gap: Float,
        val left: Float = 0f,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val mono: Boolean = false,
    )

    private class CellGroup(val isSpace: Boolean, val cells: MutableList<Cell>)

    private class InlineMark(val start: Int, val end: Int, val superscript: Boolean)

    private class StyleRun(val start: Int, val end: Int)

    private class LineAccumulator {
        val cells = ArrayList<Cell>()
        val unresolvedSpaces = ArrayList<Cell>()
        var rightEdgeAtSpace = 0f
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minBottom = Float.MAX_VALUE
        var maxTop = -Float.MAX_VALUE
        var sumBottom = 0f
        var sumHeight = 0f
        var validCount = 0
        var lastValidLeft = 0f
        var lastValidRight = 0f
        var maxWeight = 0
        var boldCount = 0
        var styledBoldCount = 0
        var italicCount = 0
        var monoCount = 0
        var rtlLetters = 0
        var ltrLetters = 0
        val headingTagCounts = IntArray(PageCharMetrics.MAX_HEADING_TAG_LEVEL + 1)
    }

    private class TextLine(
        val text: String,
        val marks: List<InlineMark>,
        val minX: Float,
        val maxX: Float,
        val baseline: Float,
        val fontSize: Float,
        val maxWeight: Int,
        val boldFraction: Float,
        val validCharCount: Int,
        val boldCharCount: Int,
        val italicCharCount: Int,
        val boldRuns: List<StyleRun>,
        val italicRuns: List<StyleRun>,
        val avgCharWidth: Float,
        val isCode: Boolean,
        val rtlDominant: Boolean,
        val gutter: ClosedFloatingPointRange<Float>?,
        val headingTagLevel: Int = 0,
        val headingTaggedCharCount: Int = 0,
        val cells: List<StructuredLineCell> = emptyList(),
        val bottom: Float,
        val top: Float,
    ) {
        val bounds: StructuredBounds get() = StructuredBounds(minX, bottom, maxX, top)
    }

    private class PageStats(
        val bodySize: Float,
        val medianGap: Float,
        val bodyMinX: Float,
        val bodyMaxX: Float,
        val typicalWidth: Float,
        val bodyBold: Boolean = false,
    )

    private class Paragraph(
        val lines: MutableList<TextLine>,
        val level: Int,
        val isCode: Boolean,
        val firstIndex: Int,
        var lastIndex: Int,
        var dropCapPrefix: String = "",
    )

    private fun hasPrintableChar(metrics: PageCharMetrics): Boolean {
        for (i in 0 until metrics.count) {
            if (metrics.codePoint[i] < 0x21) continue
            if (metrics.right[i] - metrics.left[i] > 0f && metrics.top[i] - metrics.bottom[i] > 0f) return true
        }
        return false
    }

    private fun isRotated(metrics: PageCharMetrics): Boolean {
        var printable = 0
        var angled = 0
        for (i in 0 until metrics.count) {
            if (metrics.codePoint[i] < 0x21) continue
            if (metrics.right[i] - metrics.left[i] <= 0f || metrics.top[i] - metrics.bottom[i] <= 0f) continue
            printable++
            if (abs(metrics.angleRadians[i]) > ROTATION_ANGLE_THRESHOLD) angled++
        }
        return printable == 0 || angled > ROTATED_FRACTION_LIMIT * printable
    }

    private fun clusterLines(
        metrics: PageCharMetrics,
        traits: StructuredFontTraits,
        monoDominant: Boolean,
        mapPresentationForms: (String) -> String,
    ): List<TextLine> {
        val lines = ArrayList<TextLine>()
        var accumulator = LineAccumulator()
        val pendingCells = ArrayList<Cell>()
        var softBreakPending = false
        var joinWrapPending = false

        fun appendNoStatsText(text: String) {
            val cell = Cell(text, false, false, 0f, 0f, 0f, 0f, -1f)
            if (softBreakPending) pendingCells.add(cell) else accumulator.cells.add(cell)
        }

        fun appendNoStats(codePoint: Int) {
            appendNoStatsText(expandCodePoint(codePoint, mapPresentationForms))
        }

        fun appendSpace() {
            val cell = Cell(" ", false, true, 0f, 0f, 0f, 0f, -1f)
            if (accumulator.unresolvedSpaces.isEmpty()) {
                accumulator.rightEdgeAtSpace = accumulator.lastValidRight
            }
            accumulator.cells.add(cell)
            accumulator.unresolvedSpaces.add(cell)
        }

        fun finalizeLine() {
            toTextLine(accumulator, monoDominant)?.let(lines::add)
            accumulator = LineAccumulator()
        }

        for (i in 0 until metrics.count) {
            val codePoint = metrics.codePoint[i]
            if (codePoint == 0x0A || codePoint == 0x0D) {
                if (!joinWrapPending) softBreakPending = true
                continue
            }
            if (codePoint == 0xFFFE || codePoint == 0x02) {
                if (!joinWrapPending && accumulator.cells.isNotEmpty()) {
                    accumulator.cells.add(Cell("­", false, false, 0f, 0f, 0f, 0f, -1f))
                }
                joinWrapPending = true
                continue
            }
            joinWrapPending = false

            val width = metrics.right[i] - metrics.left[i]
            val height = metrics.top[i] - metrics.bottom[i]

            if (codePoint == 0) {
                if (width > 0f) appendNoStats(0xFFFD)
                continue
            }
            if (isWhitespace(codePoint)) {
                if (!softBreakPending && accumulator.cells.isNotEmpty()) appendSpace()
                continue
            }
            if (codePoint < 0x20 || codePoint == 0xFEFF) continue
            if (isBidiControl(codePoint)) {
                appendNoStats(codePoint)
                continue
            }
            if (isCombiningMark(codePoint)) {
                val markText = expandCodePoint(codePoint, mapPresentationForms).replace("\u200B", "")
                if (markText.isNotEmpty()) appendNoStatsText(markText)
                continue
            }
            if (width <= 0f || height <= 0f) {
                appendNoStats(codePoint)
                continue
            }

            if (accumulator.validCount > 0) {
                val refHeight = accumulator.sumHeight / accumulator.validCount
                val lineBaseline = accumulator.sumBottom / accumulator.validCount
                val baselineShift = abs(metrics.bottom[i] - lineBaseline)
                val xReset = if (accumulator.rtlLetters > accumulator.ltrLetters) {
                    metrics.left[i] > accumulator.lastValidLeft + refHeight
                } else {
                    metrics.left[i] < accumulator.lastValidRight - refHeight
                }
                val breakLine = baselineShift > HARD_BREAK_BASELINE_FACTOR * refHeight ||
                    (xReset && (softBreakPending || baselineShift > SOFT_BREAK_BASELINE_FACTOR * refHeight))
                if (breakLine) {
                    finalizeLine()
                } else if (softBreakPending) {
                    appendSpace()
                }
            }
            if (pendingCells.isNotEmpty()) {
                accumulator.cells.addAll(pendingCells)
                pendingCells.clear()
            }
            appendValidChar(accumulator, metrics, traits, i, width, height, mapPresentationForms)
            softBreakPending = false
        }
        if (pendingCells.isNotEmpty()) accumulator.cells.addAll(pendingCells)
        finalizeLine()
        return lines
    }

    private fun appendValidChar(
        accumulator: LineAccumulator,
        metrics: PageCharMetrics,
        traits: StructuredFontTraits,
        i: Int,
        width: Float,
        height: Float,
        mapPresentationForms: (String) -> String,
    ) {
        val codePoint = metrics.codePoint[i]
        val bold = traits.isBold(metrics, i)
        val italic = traits.isItalic(metrics, i)
        val mono = traits.isMono(metrics, i)
        if (accumulator.unresolvedSpaces.isNotEmpty()) {
            val gap = metrics.left[i] - accumulator.rightEdgeAtSpace
            for (space in accumulator.unresolvedSpaces) {
                space.gap = gap
            }
            accumulator.unresolvedSpaces.clear()
        }
        accumulator.cells.add(
            Cell(
                text = expandCodePoint(codePoint, mapPresentationForms),
                isValid = true,
                isSpace = false,
                bottom = metrics.bottom[i],
                height = height,
                width = width,
                fontSize = metrics.effectiveFontSizeOrGlyphHeight(i),
                gap = -1f,
                left = metrics.left[i],
                bold = bold,
                italic = italic,
                mono = mono,
            )
        )
        accumulator.minX = min(accumulator.minX, metrics.left[i])
        accumulator.maxX = max(accumulator.maxX, metrics.right[i])
        accumulator.minBottom = min(accumulator.minBottom, metrics.bottom[i])
        accumulator.maxTop = max(accumulator.maxTop, metrics.top[i])
        accumulator.sumBottom += metrics.bottom[i]
        accumulator.sumHeight += height
        accumulator.validCount++
        accumulator.lastValidLeft = metrics.left[i]
        accumulator.lastValidRight = metrics.right[i]
        val weight = metrics.fontWeight[i]
        if (weight > 0) {
            accumulator.maxWeight = max(accumulator.maxWeight, weight)
            if (weight >= BOLD_WEIGHT) accumulator.boldCount++
        }
        if (bold) accumulator.styledBoldCount++
        if (italic) accumulator.italicCount++
        if (mono) accumulator.monoCount++
        val headingTag = metrics.headingTagLevel.getOrElse(i) { 0 }
        if (headingTag in 1..PageCharMetrics.MAX_HEADING_TAG_LEVEL) accumulator.headingTagCounts[headingTag]++
        if (Character.isLetter(codePoint)) {
            if (isRtlCodePoint(codePoint)) accumulator.rtlLetters++ else accumulator.ltrLetters++
        }
    }

    private fun toTextLine(accumulator: LineAccumulator, monoDominant: Boolean): TextLine? {
        if (accumulator.validCount == 0) return null
        val validCells = accumulator.cells.filter { it.isValid }
        val baseline = median(validCells.map { it.bottom })
        val refHeight = median(validCells.map { it.height })
        val avgCharWidth = median(validCells.map { it.width })
        val sizes = validCells.mapNotNull { cell -> cell.fontSize.takeIf { it > 0f } }
        val lineSize = if (sizes.isNotEmpty()) median(sizes) else FALLBACK_SIZE_HEIGHT_FACTOR * refHeight
        val isCode = !monoDominant &&
            accumulator.monoCount >= CODE_LINE_MONO_FRACTION * accumulator.validCount &&
            hasUniformAdvance(validCells)

        var gutter: ClosedFloatingPointRange<Float>? = null
        var rightEdge = accumulator.minX
        for (cell in validCells.sortedBy { it.left }) {
            val start = rightEdge + 1.5f * refHeight
            val end = cell.left - 1.5f * refHeight
            if (end > start && (gutter == null || end - start > gutter.endInclusive - gutter.start)) {
                gutter = start..end
            }
            rightEdge = max(rightEdge, cell.left + cell.width)
        }

        var cells: List<Cell> = accumulator.cells
        if (!isCode) {
            cells = collapseSpaces(detrack(cells))
        }
        cells = trimSpaces(cells)

        val textBuilder = StringBuilder()
        val rawMarks = ArrayList<InlineMark>()
        val boldRuns = StyleRunCollector()
        val italicRuns = StyleRunCollector()
        for (cell in cells) {
            val start = textBuilder.length
            textBuilder.append(cell.text)
            if (!isCode) {
                boldRuns.add(cell, cell.bold, start, textBuilder.length)
                italicRuns.add(cell, cell.italic, start, textBuilder.length)
            }
            if (isCode || !cell.isValid || cell.text.isEmpty() || !cell.text[0].isLetterOrDigit()) continue
            val deviation = cell.bottom - baseline
            val smaller = (cell.fontSize > 0f && lineSize > 0f && cell.fontSize < SCRIPT_SIZE_FACTOR * lineSize) ||
                cell.height < SCRIPT_HEIGHT_FACTOR * refHeight
            if (smaller &&
                abs(deviation) > SCRIPT_OFFSET_FACTOR * refHeight &&
                abs(deviation) <= HARD_BREAK_BASELINE_FACTOR * refHeight
            ) {
                rawMarks.add(InlineMark(start, textBuilder.length, deviation > 0f))
            }
        }
        val text = textBuilder.toString()
        if (text.isBlank()) return null

        val marks = mergeMarks(rawMarks)
        val markedChars = marks.sumOf { it.end - it.start }
        val finalMarks = if (markedChars > SCRIPT_MAX_FRACTION * text.length) emptyList() else marks

        return TextLine(
            text = text,
            marks = finalMarks,
            minX = accumulator.minX,
            maxX = accumulator.maxX,
            baseline = baseline,
            fontSize = lineSize,
            maxWeight = accumulator.maxWeight,
            boldFraction = accumulator.boldCount.toFloat() / accumulator.validCount,
            validCharCount = accumulator.validCount,
            boldCharCount = if (isCode) 0 else accumulator.styledBoldCount,
            italicCharCount = if (isCode) 0 else accumulator.italicCount,
            boldRuns = boldRuns.finish(),
            italicRuns = italicRuns.finish(),
            avgCharWidth = avgCharWidth,
            isCode = isCode,
            rtlDominant = accumulator.rtlLetters > accumulator.ltrLetters,
            gutter = gutter,
            headingTagLevel = lineHeadingTagLevel(accumulator),
            headingTaggedCharCount = accumulator.headingTagCounts.sum(),
            cells = lineCells(validCells, refHeight),
            bottom = accumulator.minBottom,
            top = accumulator.maxTop,
        )
    }

    private fun lineCells(validCells: List<Cell>, refHeight: Float): List<StructuredLineCell> {
        val cells = ArrayList<StructuredLineCell>()
        var start = 0f
        var rightEdge = -Float.MAX_VALUE
        for (cell in validCells.sortedBy { it.left }) {
            if (rightEdge == -Float.MAX_VALUE) {
                start = cell.left
            } else if (cell.left - rightEdge > CELL_GAP_FACTOR * refHeight) {
                cells.add(StructuredLineCell(start, rightEdge))
                start = cell.left
            }
            rightEdge = max(rightEdge, cell.left + cell.width)
        }
        if (rightEdge != -Float.MAX_VALUE) cells.add(StructuredLineCell(start, rightEdge))
        return cells
    }

    private class StyleRunCollector {
        private val runs = ArrayList<StyleRun>()
        private var runStart = -1
        private var runEnd = -1

        fun add(cell: Cell, styled: Boolean, start: Int, end: Int) {
            if (!cell.isValid) {
                if (!cell.isSpace && runStart >= 0 && runEnd == start) runEnd = end
                return
            }
            if (styled) {
                if (runStart < 0) runStart = start
                runEnd = end
            } else {
                close()
            }
        }

        fun finish(): List<StyleRun> {
            close()
            return runs
        }

        private fun close() {
            if (runStart >= 0 && runEnd > runStart) runs.add(StyleRun(runStart, runEnd))
            runStart = -1
            runEnd = -1
        }
    }

    private fun hasUniformAdvance(cells: List<Cell>): Boolean {
        val advances = cells.filter { it.mono && it.fontSize > 0f && it.width > 0f }.map { it.width / it.fontSize }
        if (advances.isEmpty()) return false
        val typical = median(advances)
        val uniform = advances.count { abs(it - typical) <= CODE_ADVANCE_TOLERANCE * typical }
        return uniform >= CODE_UNIFORM_ADVANCE_FRACTION * advances.size
    }

    private fun detrack(cells: List<Cell>): List<Cell> {
        val groups = ArrayList<CellGroup>()
        for (cell in cells) {
            val last = groups.lastOrNull()
            if (last != null && last.isSpace == cell.isSpace) {
                last.cells.add(cell)
            } else {
                groups.add(CellGroup(cell.isSpace, mutableListOf(cell)))
            }
        }

        fun isSingleLetterToken(group: CellGroup): Boolean {
            if (group.isSpace || group.cells.size != 1) return false
            val cell = group.cells[0]
            return cell.isValid && cell.text.length == 1 && cell.text[0].isLetterOrDigit()
        }

        val tokenCount = groups.count { !it.isSpace }
        val singles = groups.count { isSingleLetterToken(it) }
        if (singles < DETRACK_MIN_SINGLES || singles * 2 < tokenCount) return cells

        fun flanked(index: Int): Boolean {
            val before = groups.getOrNull(index - 1) ?: return false
            val after = groups.getOrNull(index + 1) ?: return false
            return isSingleLetterToken(before) && isSingleLetterToken(after)
        }

        val letterGaps = ArrayList<Float>()
        for (index in groups.indices) {
            val group = groups[index]
            if (group.isSpace && flanked(index)) {
                val gap = group.cells[0].gap
                if (gap >= 0f) letterGaps.add(gap)
            }
        }
        val gapThreshold = if (letterGaps.isEmpty()) -1f else DETRACK_GAP_FACTOR * median(letterGaps)

        val result = ArrayList<Cell>(cells.size)
        for (index in groups.indices) {
            val group = groups[index]
            if (group.isSpace && flanked(index)) {
                val gap = group.cells[0].gap
                val isLetterGap = if (gapThreshold >= 0f) {
                    gap in 0f..gapThreshold || (gap < 0f && group.cells.size == 1)
                } else {
                    group.cells.size == 1
                }
                if (isLetterGap) continue
            }
            result.addAll(group.cells)
        }
        return result
    }

    private fun collapseSpaces(cells: List<Cell>): List<Cell> {
        val result = ArrayList<Cell>(cells.size)
        for (cell in cells) {
            if (cell.isSpace && result.lastOrNull()?.isSpace == true) continue
            result.add(cell)
        }
        return result
    }

    private fun trimSpaces(cells: List<Cell>): List<Cell> {
        var start = 0
        var end = cells.size
        while (start < end && cells[start].isSpace) start++
        while (end > start && cells[end - 1].isSpace) end--
        return cells.subList(start, end)
    }

    private fun mergeMarks(marks: List<InlineMark>): List<InlineMark> {
        val merged = ArrayList<InlineMark>()
        for (mark in marks) {
            val last = merged.lastOrNull()
            if (last != null && last.superscript == mark.superscript && last.end == mark.start) {
                merged[merged.size - 1] = InlineMark(last.start, mark.end, last.superscript)
            } else {
                merged.add(mark)
            }
        }
        return merged
    }

    private fun computePageStats(lines: List<TextLine>, sizeLines: List<TextLine> = lines): PageStats {
        val weightBySize = HashMap<Float, Int>()
        for (line in sizeLines) {
            val bucket = (line.fontSize * 2).roundToInt() / 2f
            if (bucket > 0f) weightBySize[bucket] = (weightBySize[bucket] ?: 0) + line.validCharCount
        }
        var bodySize = 0f
        var bestWeight = -1
        for ((size, weight) in weightBySize) {
            if (weight > bestWeight || (weight == bestWeight && size < bodySize)) {
                bodySize = size
                bestWeight = weight
            }
        }
        val bodyLines = if (bodySize > 0f) {
            lines.filter { abs(it.fontSize - bodySize) <= BODY_SIZE_TOLERANCE * bodySize }.ifEmpty { lines }
        } else {
            lines
        }
        val gaps = ArrayList<Float>()
        for (k in 0 until bodyLines.size - 1) {
            val drop = bodyLines[k].baseline - bodyLines[k + 1].baseline
            if (drop > 0f) gaps.add(drop)
        }
        val medianGap = if (gaps.isNotEmpty()) median(gaps) else MEDIAN_GAP_FALLBACK_FACTOR * bodySize
        val bodyMinX = median(bodyLines.map { it.minX })
        val bodyMaxX = median(bodyLines.map { it.maxX })
        val widths = bodyLines.map { it.maxX - it.minX }.sorted()
        val typicalWidth = if (widths.isNotEmpty()) widths[((widths.size - 1) * 9) / 10] else bodyMaxX - bodyMinX
        val bodyChars = bodyLines.sumOf { it.validCharCount }
        val bodyBoldChars = bodyLines.sumOf { (it.boldFraction * it.validCharCount).roundToInt() }
        return PageStats(bodySize, medianGap, bodyMinX, bodyMaxX, typicalWidth, bodyChars >= BODY_BOLD_MIN_CHARS && bodyBoldChars * 2 >= bodyChars)
    }

    private fun lineHeadingTagLevel(accumulator: LineAccumulator): Int {
        val counts = accumulator.headingTagCounts
        if (counts.sum() < HEADING_TAG_LINE_FRACTION * accumulator.validCount) return 0
        var level = 0
        for (candidate in 1 until counts.size) {
            if (counts[candidate] > 0 && (level == 0 || counts[candidate] > counts[level])) level = candidate
        }
        return level.coerceAtMost(HEADING_TAG_MAX_LEVEL)
    }

    private fun headingTagLevels(lines: List<TextLine>): IntArray {
        val levels = IntArray(lines.size)
        val taggedChars = lines.sumOf { it.headingTaggedCharCount }
        if (taggedChars == 0) return levels
        val validChars = lines.sumOf { it.validCharCount }
        if (validChars >= HEADING_TAG_PAGE_MIN_CHARS && taggedChars > HEADING_TAG_PAGE_FRACTION * validChars) return levels
        for (index in lines.indices) levels[index] = lines[index].headingTagLevel
        return levels
    }

    private fun headingLevel(line: TextLine, bodySize: Float, boldRule: Boolean, splitTitle: Boolean): Int {
        if (bodySize <= 0f) return 0
        val ratio = line.fontSize / bodySize
        val level = when {
            ratio >= H1_RATIO -> 1
            ratio >= H2_RATIO -> 2
            ratio >= H3_RATIO -> 3
            boldRule && ratio >= H3_BOLD_RATIO && line.boldFraction >= BOLD_FRACTION_THRESHOLD && line.maxWeight >= BOLD_WEIGHT -> 3
            else -> 0
        }
        if (level == 0) return 0
        if ((line.gutter != null && !(splitTitle && ratio >= H2_RATIO)) || DOT_LEADER.containsMatchIn(line.text)) return 0
        return level
    }

    private fun isSplitTitle(lines: List<TextLine>, index: Int): Boolean {
        val line = lines[index]
        val gutter = line.gutter ?: return false
        if (line.cells.size != 2) return false
        val previous = lines.getOrNull(index - 1) ?: return false
        val next = lines.getOrNull(index + 1) ?: return false
        if (previous.gutter != null || next.gutter != null) return false
        if (next.fontSize * H3_RATIO > line.fontSize || abs(next.minX - line.minX) > line.fontSize) return false
        val spaceBelow = line.baseline - next.baseline
        if (spaceBelow <= 0f || previous.baseline - line.baseline <= spaceBelow) return false
        return lines.none { other ->
            val otherGutter = other.gutter
            other !== line && otherGutter != null &&
                otherGutter.start < gutter.endInclusive && gutter.start < otherGutter.endInclusive
        }
    }

    private fun qualifiesAsHeading(paragraph: Paragraph, fromOutline: Boolean): Boolean {
        if (paragraph.lines.size > HEADING_MAX_LINES) return false
        var text = paragraph.lines.first().text
        for (k in 1 until paragraph.lines.size) text = TextModeTextFormatter.joinFragments(text, paragraph.lines[k].text)
        text = text.trimEnd('­')
        if (text.isEmpty() || text.length > HEADING_MAX_CHARS) return false
        if (fromOutline) return true
        if (text.count { it.isLetter() } < HEADING_MIN_LETTERS) return false
        if (text.last() in HEADING_END_DISQUALIFIERS) return false
        val numbered = NUMBERED_HEADING_START.containsMatchIn(text)
        if (text.last() == '.' && !numbered) return false
        if (TextModeTextFormatter.isListStart(text) && !numbered) return false
        return true
    }

    private fun outlineLevels(lines: List<TextLine>, entries: List<DocumentOutlineEntry>, detectCodeBlocks: Boolean): IntArray {
        val levels = IntArray(lines.size)
        if (entries.isEmpty()) return levels
        val keys = lines.map { outlineKey(it.text) }
        for (entry in entries) {
            val title = outlineKey(entry.title)
            if (title.length < OUTLINE_MIN_CHARS) continue
            val level = (entry.depth + 1).coerceIn(1, OUTLINE_MAX_LEVEL)
            var best = -1
            for (index in lines.indices) {
                if (levels[index] > 0 || (detectCodeBlocks && lines[index].isCode)) continue
                val key = keys[index]
                if (key.length < OUTLINE_MIN_CHARS) continue
                val matches = title.startsWith(key) ||
                    (key.startsWith(title) && key.length - title.length <= OUTLINE_TRAILING_SLACK)
                if (matches && (best < 0 || lines[index].fontSize > lines[best].fontSize)) best = index
            }
            if (best < 0) continue
            levels[best] = level
            var covered = keys[best]
            var next = best + 1
            while (covered.length < title.length && next < lines.size && levels[next] == 0) {
                val candidate = covered + keys[next]
                if (keys[next].isEmpty() || !title.startsWith(candidate)) break
                levels[next] = level
                covered = candidate
                next++
            }
        }
        return levels
    }

    private fun outlineKey(text: String): String {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase()
        val builder = StringBuilder(normalized.length)
        var offset = 0
        while (offset < normalized.length) {
            val codePoint = normalized.codePointAt(offset)
            if (Character.isLetterOrDigit(codePoint)) builder.appendCodePoint(codePoint)
            offset += Character.charCount(codePoint)
        }
        return builder.toString()
    }

    private fun mergeParagraphs(
        lines: List<TextLine>,
        levels: IntArray,
        stats: PageStats,
        joinParagraphs: Boolean,
        detectCodeBlocks: Boolean,
        demotedBlocks: IntArray?,
    ): List<Paragraph> {
        val shortRun = markShortRuns(lines, stats.typicalWidth)
        val tableRows = BooleanArray(lines.size)
        for (index in 0 until lines.size - 2) {
            val rows = lines.subList(index, index + 3)
            if (rows.any { it.isCode || it.gutter == null }) continue
            if (rows.zipWithNext().any { (a, b) ->
                    val gap = a.baseline - b.baseline
                    gap <= 0f || gap > GAP_MERGE_FACTOR * stats.medianGap
                }) continue
            if (rows.maxOf { it.gutter!!.start } < rows.minOf { it.gutter!!.endInclusive }) {
                for (row in index..index + 2) tableRows[row] = true
            }
        }
        val paragraphs = ArrayList<Paragraph>()
        for (index in lines.indices) {
            val line = lines[index]
            val current = paragraphs.lastOrNull()
            if (current != null && !tableRows[current.lastIndex] && !tableRows[index] &&
                canMerge(current, line, index, levels, shortRun, stats, joinParagraphs, detectCodeBlocks, demotedBlocks)
            ) {
                current.lines.add(line)
                current.lastIndex = index
            } else {
                paragraphs.add(
                    Paragraph(
                        lines = mutableListOf(line),
                        level = levels[index],
                        isCode = detectCodeBlocks && line.isCode,
                        firstIndex = index,
                        lastIndex = index,
                    )
                )
            }
        }
        return absorbDropCaps(paragraphs, stats)
    }

    private fun absorbDropCaps(paragraphs: List<Paragraph>, stats: PageStats): List<Paragraph> {
        if (stats.bodySize <= 0f) return paragraphs
        val result = ArrayList<Paragraph>(paragraphs.size)
        var index = 0
        while (index < paragraphs.size) {
            val paragraph = paragraphs[index]
            val next = paragraphs.getOrNull(index + 1)
            if (next != null && !next.isCode && next.level == 0 && isDropCap(paragraph, stats)) {
                next.dropCapPrefix = paragraph.lines.first().text
                index++
                continue
            }
            result.add(paragraph)
            index++
        }
        return result
    }

    private fun isDropCap(paragraph: Paragraph, stats: PageStats): Boolean {
        if (paragraph.isCode || paragraph.lines.size != 1 || paragraph.dropCapPrefix.isNotEmpty()) return false
        val line = paragraph.lines.first()
        return line.text.length == 1 &&
            line.text[0].isLetter() &&
            line.marks.isEmpty() &&
            line.fontSize >= DROP_CAP_SIZE_RATIO * stats.bodySize
    }

    private fun canMerge(
        current: Paragraph,
        next: TextLine,
        nextIndex: Int,
        levels: IntArray,
        shortRun: BooleanArray,
        stats: PageStats,
        joinParagraphs: Boolean,
        detectCodeBlocks: Boolean,
        demotedBlocks: IntArray?,
    ): Boolean {
        val last = current.lines.last()
        val nextIsCode = detectCodeBlocks && next.isCode
        if (current.isCode || nextIsCode) {
            if (!current.isCode || !nextIsCode) return false
            val gap = last.baseline - next.baseline
            return gap > 0f && gap <= GAP_MERGE_FACTOR * stats.medianGap
        }
        if (levels[nextIndex] != current.level) return false
        val gap = last.baseline - next.baseline
        val gapScale = if (current.level > 0 && stats.bodySize > 0f) {
            max(1f, min(last.fontSize, next.fontSize) / stats.bodySize)
        } else {
            1f
        }
        if (gap <= 0f || gap > GAP_MERGE_FACTOR * stats.medianGap * gapScale) return false
        if (stats.bodySize > 0f) {
            val tolerance = max(SIZE_MERGE_TOLERANCE_FACTOR * stats.bodySize, SIZE_MERGE_TOLERANCE_MIN)
            if (abs(next.fontSize - last.fontSize) > tolerance) return false
        }
        if (current.level > 0) return true
        if (!joinParagraphs) return false
        if (TextModeTextFormatter.isListStart(next.text)) return false
        val sameDemotedBlock = demotedBlocks != null && demotedBlocks[current.lastIndex] >= 0 &&
            demotedBlocks[current.lastIndex] == demotedBlocks[nextIndex]
        if (sameDemotedBlock && isBoldLine(last) == isBoldLine(next) && continuesPhrase(last.text, next.text)) return true
        val lastWidth = last.maxX - last.minX
        val fullEnough = lastWidth >= FULL_WIDTH_FACTOR * stats.typicalWidth ||
            TextModeTextFormatter.endsHyphenAfterLetter(last.text) ||
            (lastWidth >= LOOSE_WIDTH_FACTOR * stats.typicalWidth && !TextModeTextFormatter.endsWithTerminal(last.text))
        if (!fullEnough) return false
        if (!TextModeTextFormatter.isListStart(last.text)) {
            val indentStep = stats.bodySize
            if (last.rtlDominant || next.rtlDominant) {
                if (next.maxX < stats.bodyMaxX - INDENT_START_FACTOR * indentStep &&
                    last.maxX >= stats.bodyMaxX - INDENT_BASE_FACTOR * indentStep
                ) return false
            } else {
                if (next.minX > stats.bodyMinX + INDENT_START_FACTOR * indentStep &&
                    last.minX <= stats.bodyMinX + INDENT_BASE_FACTOR * indentStep
                ) return false
            }
        }
        if (shortRun[current.lastIndex] && shortRun[nextIndex]) return false
        return true
    }

    private fun isBoldLine(line: TextLine): Boolean = line.boldFraction >= BOLD_FRACTION_THRESHOLD

    private fun continuesPhrase(last: String, next: String): Boolean {
        if (last.isEmpty() || next.isEmpty() || !Character.isLetterOrDigit(next.codePointAt(0))) return false
        if (last.last() in PHRASE_CONTINUERS || TextModeTextFormatter.endsHyphenAfterLetter(last)) return true
        return isLowercaseWord(next.substringBefore(' '))
    }

    private fun isLowercaseWord(word: String): Boolean {
        val letters = word.trimEnd(*WORD_TRAILING_PUNCTUATION)
        return letters.isNotEmpty() && Character.isLowerCase(letters.codePointAt(0)) && letters.all { it.isLetter() }
    }

    private fun markShortRuns(lines: List<TextLine>, typicalWidth: Float): BooleanArray {
        val narrow = BooleanArray(lines.size) {
            lines[it].maxX - lines[it].minX < FULL_WIDTH_FACTOR * typicalWidth &&
                !TextModeTextFormatter.endsHyphenAfterLetter(lines[it].text)
        }
        val result = BooleanArray(lines.size)
        var runStart = -1
        for (i in 0..lines.size) {
            if (i < lines.size && narrow[i]) {
                if (runStart < 0) runStart = i
            } else {
                if (runStart >= 0 && i - runStart >= SHORT_RUN_MIN_LINES) {
                    for (j in runStart until i) result[j] = true
                }
                runStart = -1
            }
        }
        return result
    }

    private fun listItemFlags(paragraphs: List<Paragraph>): BooleanArray {
        val flags = BooleanArray(paragraphs.size)
        val shortDashItems = BooleanArray(paragraphs.size)
        for ((index, paragraph) in paragraphs.withIndex()) {
            if (paragraph.isCode) continue
            val text = paragraph.dropCapPrefix + paragraph.lines.first().text
            if (!TextModeTextFormatter.isListStart(text)) continue
            if (TextModeTextFormatter.isDashListStart(text)) {
                shortDashItems[index] = paragraph.lines.size <= DASH_ITEM_MAX_LINES
            } else {
                flags[index] = true
            }
        }
        var runStart = 0
        while (runStart < paragraphs.size) {
            if (!shortDashItems[runStart]) {
                runStart++
                continue
            }
            var runEnd = runStart
            while (runEnd + 1 < paragraphs.size && shortDashItems[runEnd + 1]) runEnd++
            if (runEnd - runStart + 1 >= DASH_LIST_MIN_ITEMS) {
                for (index in runStart..runEnd) flags[index] = true
            }
            runStart = runEnd + 1
        }
        return flags
    }

    private fun toBlock(paragraph: Paragraph, isListItem: Boolean): StructuredBlock {
        val bounds = paragraph.lines.fold(StructuredBounds.NONE) { union, line -> union.union(line.bounds) }
        if (paragraph.isCode && paragraph.lines.sumOf { it.validCharCount } >= CODE_MIN_CHARS) {
            return StructuredBlock.Code(codeBlockText(paragraph.lines), bounds)
        }

        val bases = IntArray(paragraph.lines.size)
        var joined = paragraph.dropCapPrefix + paragraph.lines.first().text
        bases[0] = paragraph.dropCapPrefix.length
        for (k in 1 until paragraph.lines.size) {
            val lineText = paragraph.lines[k].text
            joined = TextModeTextFormatter.joinFragments(joined, lineText)
            bases[k] = joined.length - lineText.length
        }
        if (joined.endsWith('­')) {
            joined = joined.dropLast(1)
        }

        val lineEnds = IntArray(paragraph.lines.size) { k ->
            if (k + 1 < paragraph.lines.size) bases[k + 1] else joined.length
        }
        val marks = ArrayList<StructuredMark>()
        for (k in paragraph.lines.indices) {
            for (mark in paragraph.lines[k].marks) {
                val markStart = bases[k] + mark.start
                val markEnd = bases[k] + mark.end
                if (markStart < 0 || markEnd > joined.length || markStart >= markEnd) continue
                val style = if (mark.superscript) StructuredMarkStyle.SUPERSCRIPT else StructuredMarkStyle.SUBSCRIPT
                marks.add(StructuredMark(markStart, markEnd, style))
            }
        }

        val isHeading = paragraph.level > 0 &&
            paragraph.lines.size <= HEADING_MAX_LINES &&
            joined.length <= HEADING_MAX_CHARS
        if (!isHeading) {
            val validChars = paragraph.lines.sumOf { it.validCharCount }
            if (paragraph.lines.sumOf { it.boldCharCount } * 2 < validChars) {
                marks.addAll(styleMarks(paragraph, joined, bases, lineEnds, StructuredMarkStyle.BOLD) { it.boldRuns })
            }
            if (paragraph.lines.sumOf { it.italicCharCount } * 2 < validChars) {
                marks.addAll(styleMarks(paragraph, joined, bases, lineEnds, StructuredMarkStyle.ITALIC) { it.italicRuns })
            }
        }
        return if (isHeading) {
            StructuredBlock.Heading(joined, marks, paragraph.level, bounds)
        } else {
            StructuredBlock.Paragraph(joined, marks, bounds, isListItem)
        }
    }

    private fun styleMarks(
        paragraph: Paragraph,
        joined: String,
        bases: IntArray,
        lineEnds: IntArray,
        style: StructuredMarkStyle,
        runsOf: (TextLine) -> List<StyleRun>,
    ): List<StructuredMark> {
        val merged = ArrayList<StructuredMark>()
        for (k in paragraph.lines.indices) {
            for (run in runsOf(paragraph.lines[k])) {
                val start = max(bases[k] + run.start, 0)
                var end = min(bases[k] + run.end, min(lineEnds[k], joined.length))
                while (end > start && joined[end - 1].isWhitespace()) end--
                if (start >= end || !isWholeWordRun(joined, start, end)) continue
                val last = merged.lastOrNull()
                if (last != null && last.end <= start && joined.substring(last.end, start).isBlank()) {
                    merged[merged.size - 1] = StructuredMark(last.start, end, style)
                } else {
                    merged.add(StructuredMark(start, end, style))
                }
            }
        }
        return merged
    }

    private fun isWholeWordRun(text: String, start: Int, end: Int): Boolean {
        if ((start until end).none { text[it].isLetterOrDigit() }) return false
        if (start > 0 && text[start - 1].isLetter() && text[start].isLetter()) return false
        if (end < text.length && text[end - 1].isLetter() && text[end].isLetter()) return false
        return true
    }

    private fun codeBlockText(lines: List<TextLine>): String {
        val blockMinX = lines.minOf { it.minX }
        val cellWidths = lines.mapNotNull { line -> line.avgCharWidth.takeIf { it > 0f } }
        val cellWidth = if (cellWidths.isEmpty()) 0f else median(cellWidths)
        return lines.joinToString("\n") { line ->
            val indentCells = if (cellWidth > 0f) {
                ((line.minX - blockMinX) / cellWidth).roundToInt().coerceIn(0, CODE_INDENT_MAX_CELLS)
            } else {
                0
            }
            " ".repeat(indentCells) + line.text
        }
    }

    private fun expandCodePoint(codePoint: Int, mapPresentationForms: (String) -> String): String {
        return when (codePoint) {
            0xFB00 -> "ff"
            0xFB01 -> "fi"
            0xFB02 -> "fl"
            0xFB03 -> "ffi"
            0xFB04 -> "ffl"
            0xFB05 -> "ft"
            0xFB06 -> "st"
            else -> {
                val raw = String(Character.toChars(codePoint))
                if (codePoint in 0xFB50..0xFEFF) {
                    Normalizer.normalize(mapPresentationForms(raw), Normalizer.Form.NFKC)
                } else {
                    raw
                }
            }
        }
    }

    private fun isCombiningMark(codePoint: Int): Boolean {
        if (codePoint in 0xFE70..0xFE7F) return true
        val type = Character.getType(codePoint)
        return type == Character.NON_SPACING_MARK.toInt() || type == Character.ENCLOSING_MARK.toInt()
    }

    private fun median(values: List<Float>): Float {
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    private fun isWhitespace(codePoint: Int): Boolean {
        return codePoint == 0x09 || codePoint == 0x20 || codePoint == 0xA0 || codePoint == 0x1680 ||
            codePoint in 0x2000..0x200A || codePoint == 0x202F || codePoint == 0x205F || codePoint == 0x3000
    }

    private fun isBidiControl(codePoint: Int): Boolean {
        return codePoint == 0x200E || codePoint == 0x200F ||
            codePoint in 0x202A..0x202E || codePoint in 0x2066..0x2069
    }

    private fun isRtlCodePoint(codePoint: Int): Boolean {
        return codePoint in 0x0590..0x08FF || codePoint in 0xFB1D..0xFDFF || codePoint in 0xFE70..0xFEFF
    }
}
