// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class RepeatingLinePages {
    EVERY_PAGE,
    EVEN_PAGES,
    ODD_PAGES,
}

sealed interface RepeatingNumber {
    fun matches(value: String, pageIndex: Int): Boolean

    data class Constant(val value: String) : RepeatingNumber {
        override fun matches(value: String, pageIndex: Int): Boolean = value == this.value
    }

    data class PageNumber(val offset: Long) : RepeatingNumber {
        override fun matches(value: String, pageIndex: Int): Boolean = value.toLongOrNull()?.minus(pageIndex) == offset
    }
}

data class RepeatingLineSignature(
    val key: String,
    val topBand: Boolean,
    val baseline: Float,
    val fontSize: Float,
    val pages: RepeatingLinePages,
    val numbers: List<RepeatingNumber> = emptyList(),
) {
    fun appliesTo(pageIndex: Int): Boolean = when (pages) {
        RepeatingLinePages.EVERY_PAGE -> true
        RepeatingLinePages.EVEN_PAGES -> pageIndex % 2 == 0
        RepeatingLinePages.ODD_PAGES -> pageIndex % 2 == 1
    }

    fun matches(line: RepeatingLines.LineKey, topBand: Boolean, pageIndex: Int): Boolean {
        if (this.topBand != topBand || key != line.key) return false
        if (abs(line.baseline - baseline) > RepeatingLines.baselineTolerance(fontSize)) return false
        if (abs(line.fontSize - fontSize) > RepeatingLines.sizeTolerance(fontSize)) return false
        if (line.numbers.size != numbers.size) return false
        return numbers.indices.all { numbers[it].matches(line.numbers[it], pageIndex) }
    }
}

class RepeatingLines(val signatures: List<RepeatingLineSignature>) {

    val isEmpty: Boolean
        get() = signatures.isEmpty()

    fun hiddenLines(pageIndex: Int, lines: List<StructuredLineSummary>): BooleanArray {
        val hidden = BooleanArray(lines.size)
        if (pageIndex < 0 || lines.isEmpty()) return hidden
        val active = signatures.filter { it.appliesTo(pageIndex) }
        if (active.isEmpty()) return hidden
        val bands = bands(lines)
        val keys = lines.map(::lineKey)
        val bodyKeys = HashSet<String>()
        for (index in lines.indices) {
            if (bands[index] == null && hasLetter(keys[index].key)) bodyKeys.add(keys[index].key)
        }
        val pageNumbered = BooleanArray(lines.size)
        fun hides(index: Int, topBand: Boolean): Boolean {
            if (bands[index] != topBand) return false
            val key = keys[index]
            if (key.key.isEmpty() || key.key in bodyKeys) return false
            val signature = active.firstOrNull { it.matches(key, topBand, pageIndex) } ?: return false
            pageNumbered[index] = signature.numbers.any { it is RepeatingNumber.PageNumber }
            return true
        }
        peel(lines, lines.indices.sortedByDescending { lines[it].baseline }, hidden) { hides(it, true) }
        peel(lines, lines.indices.sortedBy { lines[it].baseline }, hidden) { hides(it, false) }
        keepBodyContinuation(lines, hidden, bands, pageNumbered)
        keepTableHeader(lines, hidden, pageNumbered)
        if (hidden.all { it }) hidden.fill(false)
        return hidden
    }

    private fun keepBodyContinuation(
        lines: List<StructuredLineSummary>,
        hidden: BooleanArray,
        bands: Array<Boolean?>,
        pageNumbered: BooleanArray,
    ) {
        val visible = lines.indices.filter { !hidden[it] }
        if (visible.isEmpty()) return
        val pitch = bodyPitch(visible.map { lines[it] }) ?: return
        val bodySize = median(visible.map { lines[it].fontSize })
        for (topBand in listOf(true, false)) {
            val inward = if (topBand) -1f else 1f
            val group = lines.indices.filter { hidden[it] && bands[it] == topBand }.sortedBy { -inward * lines[it].baseline }
            for (index in group) {
                if (pageNumbered[index]) break
                val line = lines[index]
                val rowTolerance = SAME_ROW_FACTOR * line.fontSize
                val nearest = lines.indices
                    .filter { !hidden[it] && inward * (lines[it].baseline - line.baseline) > rowTolerance }
                    .minByOrNull { abs(lines[it].baseline - line.baseline) } ?: break
                val gap = abs(lines[nearest].baseline - line.baseline)
                val bodySized = abs(line.fontSize - bodySize) <= SEPARATION_SIZE_FACTOR * bodySize
                if (!bodySized || gap > SEPARATION_PITCH_FACTOR * pitch) break
                hidden[index] = false
            }
        }
    }

    private fun bodyPitch(lines: List<StructuredLineSummary>): Float? {
        val baselines = lines.sortedByDescending { it.baseline }
        val steps = ArrayList<Float>()
        for (index in 1 until baselines.size) {
            val step = baselines[index - 1].baseline - baselines[index].baseline
            if (step > SAME_ROW_FACTOR * max(baselines[index - 1].fontSize, baselines[index].fontSize)) steps.add(step)
        }
        if (steps.isEmpty()) return null
        steps.sort()
        return steps[(steps.size - 1) / 4]
    }

    private class Row(val indices: List<Int>, val baseline: Float, val fontSize: Float)

    private fun rowsFromTop(lines: List<StructuredLineSummary>): List<Row> {
        val rows = ArrayList<Row>()
        var current = ArrayList<Int>()
        for (index in lines.indices.sortedByDescending { lines[it].baseline }) {
            val first = current.firstOrNull()?.let { lines[it] }
            val line = lines[index]
            if (first != null && abs(line.baseline - first.baseline) > SAME_ROW_FACTOR * max(first.fontSize, line.fontSize)) {
                rows.add(row(lines, current))
                current = ArrayList()
            }
            current.add(index)
        }
        if (current.isNotEmpty()) rows.add(row(lines, current))
        return rows
    }

    private fun row(lines: List<StructuredLineSummary>, indices: List<Int>) =
        Row(indices, lines[indices.first()].baseline, indices.maxOf { lines[it].fontSize })

    private fun cells(lines: List<StructuredLineSummary>, indices: List<Int>): List<StructuredLineCell> =
        indices.flatMap { lines[it].cells }.sortedBy { it.start }

    private fun keepTableHeader(lines: List<StructuredLineSummary>, hidden: BooleanArray, pageNumbered: BooleanArray) {
        val rows = rowsFromTop(lines)
        val blockEnd = rows.indexOfFirst { row -> row.indices.none { hidden[it] } }
        if (blockEnd <= 0) return
        val hiddenCells = (0 until blockEnd).map { row -> cells(lines, rows[row].indices.filter { hidden[it] }) }
        val body = (blockEnd until min(rows.size, blockEnd + TABLE_BODY_ROW_SEARCH))
            .map { rows[it] to cells(lines, rows[it].indices) }
            .firstOrNull { (_, cells) -> cells.size >= TABLE_MIN_CELLS } ?: return
        val numbered = BooleanArray(blockEnd) { row -> rows[row].indices.any { pageNumbered[it] } }
        val headerRow = (0 until blockEnd).firstOrNull { row ->
            !numbered[row] && hiddenCells[row].size >= TABLE_MIN_CELLS &&
                alignedCells(hiddenCells[row], body.second, rows[row], body.first) >= TABLE_MIN_ALIGNED_CELLS
        } ?: return
        if ((headerRow until blockEnd).any { numbered[it] }) return
        val innerColumns = body.second.drop(1)
        var first = headerRow
        while (first > 0) {
            val above = rows[first - 1]
            if (numbered[first - 1]) break
            if (above.baseline - rows[first].baseline > TABLE_STACK_GAP_FACTOR * max(above.fontSize, rows[first].fontSize)) break
            if (alignedCells(hiddenCells[first - 1], innerColumns, above, body.first) < hiddenCells[first - 1].size) break
            first--
        }
        for (row in first until blockEnd) {
            for (index in rows[row].indices) hidden[index] = false
        }
    }

    private fun alignedCells(
        headerCells: List<StructuredLineCell>,
        bodyCells: List<StructuredLineCell>,
        header: Row,
        body: Row,
    ): Int {
        val tolerance = max(ALIGN_TOLERANCE_MIN, ALIGN_TOLERANCE_FACTOR * max(header.fontSize, body.fontSize))
        val used = BooleanArray(bodyCells.size)
        var aligned = 0
        for (cell in headerCells) {
            val match = bodyCells.indices.firstOrNull { index ->
                val other = bodyCells[index]
                !used[index] && (
                    abs(cell.start - other.start) <= tolerance ||
                        abs(cell.end - other.end) <= tolerance ||
                        abs(cell.start + cell.end - other.start - other.end) <= 2 * tolerance
                    )
            } ?: continue
            used[match] = true
            aligned++
        }
        return aligned
    }

    private fun peel(
        lines: List<StructuredLineSummary>,
        fromEdge: List<Int>,
        hidden: BooleanArray,
        hides: (Int) -> Boolean,
    ) {
        var barrier: StructuredLineSummary? = null
        for (index in fromEdge) {
            val line = lines[index]
            val stop = barrier
            if (stop != null && abs(line.baseline - stop.baseline) > SAME_ROW_FACTOR * max(stop.fontSize, line.fontSize)) return
            if (hides(index)) {
                hidden[index] = true
            } else if (barrier == null) {
                barrier = line
            }
        }
    }

    class LineKey(val key: String, val numbers: List<String>, val baseline: Float, val fontSize: Float)

    private class Occurrence(val pageIndex: Int, val line: LineKey)

    companion object {
        val NONE = RepeatingLines(emptyList())

        const val MIN_DOCUMENT_PAGES = 4
        private const val MIN_REPEATING_PAGES = 3
        private const val MIN_PARITY_PAGES = 2
        private const val BAND_FRACTION = 0.12f
        private const val MAX_BAND_LINES = 4
        private const val MIN_KEY_LETTERS = 2
        private const val MAX_NUMBER_DIGITS = 15
        private const val MIN_NUMBERS_WITHOUT_LETTERS = 2
        private const val SAME_ROW_FACTOR = 0.3f
        private const val SEPARATION_PITCH_FACTOR = 1.2f
        private const val SEPARATION_SIZE_FACTOR = 0.15f
        private const val TABLE_MIN_CELLS = 3
        private const val TABLE_MIN_ALIGNED_CELLS = 2
        private const val TABLE_BODY_ROW_SEARCH = 3
        private const val TABLE_STACK_GAP_FACTOR = 1.5f
        private const val ALIGN_TOLERANCE_MIN = 2f
        private const val ALIGN_TOLERANCE_FACTOR = 0.5f
        private const val BASELINE_TOLERANCE_FACTOR = 0.5f
        private const val BASELINE_TOLERANCE_MIN = 2f
        private const val SIZE_TOLERANCE_FACTOR = 0.2f
        private const val SIZE_TOLERANCE_MIN = 0.5f

        internal fun baselineTolerance(fontSize: Float): Float =
            max(BASELINE_TOLERANCE_MIN, BASELINE_TOLERANCE_FACTOR * fontSize)

        internal fun sizeTolerance(fontSize: Float): Float =
            max(SIZE_TOLERANCE_MIN, SIZE_TOLERANCE_FACTOR * fontSize)

        fun key(text: String): String = lineKey(StructuredLineSummary(text, 0f, 0f, 0f, 0f)).key

        private fun lineKey(line: StructuredLineSummary): LineKey {
            val normalized = Normalizer.normalize(line.text, Normalizer.Form.NFKC).lowercase()
            val key = StringBuilder(normalized.length)
            val numbers = ArrayList<String>()
            var number: StringBuilder? = null
            var offset = 0
            while (offset < normalized.length) {
                val codePoint = normalized.codePointAt(offset)
                if (Character.isDigit(codePoint)) {
                    if (number == null) {
                        number = StringBuilder()
                        if (key.lastOrNull() != '#') key.append('#')
                    }
                    number.append(Character.forDigit(Character.digit(codePoint, 10), 10))
                } else {
                    if (number != null) numbers.add(number.toString())
                    number = null
                    if (Character.isLetter(codePoint)) key.appendCodePoint(codePoint)
                }
                offset += Character.charCount(codePoint)
            }
            if (number != null) numbers.add(number.toString())
            val text = key.toString()
            val usable = text.contains('#') || text.length >= MIN_KEY_LETTERS
            return LineKey(if (usable) text else "", numbers, line.baseline, line.fontSize)
        }

        private fun hasLetter(key: String): Boolean = key.any { it != '#' }

        private fun bands(lines: List<StructuredLineSummary>): Array<Boolean?> {
            val bands = arrayOfNulls<Boolean>(lines.size)
            if (lines.isEmpty()) return bands
            val top = lines.maxOf { it.baseline }
            val bottom = lines.minOf { it.baseline }
            val depth = BAND_FRACTION * (top - bottom)
            val order = lines.indices.sortedByDescending { lines[it].baseline }
            for (index in order.take(MAX_BAND_LINES)) {
                if (lines[index].baseline >= top - depth) bands[index] = true
            }
            for (index in order.asReversed().take(MAX_BAND_LINES)) {
                if (bands[index] == null && lines[index].baseline <= bottom + depth) bands[index] = false
            }
            return bands
        }

        fun find(sampledPages: List<DocumentSampledPage>, pageCount: Int): RepeatingLines {
            if (pageCount < MIN_DOCUMENT_PAGES) return NONE
            val pages = sampledPages.filter { it.lines.isNotEmpty() }.distinctBy { it.pageIndex }
            if (pages.size < MIN_PARITY_PAGES * 2) return NONE
            val occurrences = LinkedHashMap<Triple<Boolean, String, Int>, MutableList<Occurrence>>()
            for (page in pages) {
                val bands = bands(page.lines)
                for ((index, line) in page.lines.withIndex()) {
                    val band = bands[index] ?: continue
                    if (line.fontSize <= 0f) continue
                    val key = lineKey(line)
                    if (key.key.isEmpty()) continue
                    occurrences.getOrPut(Triple(band, key.key, key.numbers.size)) { ArrayList() }.add(Occurrence(page.pageIndex, key))
                }
            }
            val evenPages = pages.count { it.pageIndex % 2 == 0 }
            val oddPages = pages.size - evenPages
            val signatures = ArrayList<RepeatingLineSignature>()
            for ((bandAndKey, found) in occurrences) {
                val remaining = found.toMutableList()
                while (remaining.isNotEmpty()) {
                    val cluster = largestCluster(remaining)
                    remaining.removeAll(cluster)
                    val clusterPages = cluster.map { it.pageIndex }.toSet()
                    if (clusterPages.size < MIN_PARITY_PAGES) break
                    val repeatsOn = repeatsOn(clusterPages, pages.size, evenPages, oddPages) ?: continue
                    val numbers = repeatingNumbers(cluster) ?: continue
                    if (!hasLetter(bandAndKey.second) && !looksLikePageNumbering(numbers)) continue
                    signatures.add(
                        RepeatingLineSignature(
                            key = bandAndKey.second,
                            topBand = bandAndKey.first,
                            baseline = median(cluster.map { it.line.baseline }),
                            fontSize = median(cluster.map { it.line.fontSize }),
                            pages = repeatsOn,
                            numbers = numbers,
                        )
                    )
                }
            }
            return if (signatures.isEmpty()) NONE else RepeatingLines(signatures)
        }

        private fun largestCluster(occurrences: List<Occurrence>): List<Occurrence> {
            var best: List<Occurrence> = emptyList()
            for (anchor in occurrences) {
                val tolerance = baselineTolerance(anchor.line.fontSize)
                val sizeTolerance = sizeTolerance(anchor.line.fontSize)
                val members = occurrences.filter {
                    abs(it.line.baseline - anchor.line.baseline) <= tolerance &&
                        abs(it.line.fontSize - anchor.line.fontSize) <= sizeTolerance
                }
                    .groupBy { it.pageIndex }
                    .map { (_, onPage) -> onPage.minBy { abs(it.line.baseline - anchor.line.baseline) } }
                if (members.size > best.size) best = members
            }
            return best
        }

        private fun repeatingNumbers(cluster: List<Occurrence>): List<RepeatingNumber>? {
            val count = cluster.first().line.numbers.size
            if (cluster.any { it.line.numbers.size != count }) return null
            return (0 until count).map { field ->
                val values = cluster.map { it.line.numbers[field] }
                when {
                    values.all { it == values.first() } -> RepeatingNumber.Constant(values.first())
                    values.any { it.length > MAX_NUMBER_DIGITS } -> return null
                    else -> {
                        val offsets = cluster.map { it.line.numbers[field].toLong() - it.pageIndex }
                        if (offsets.any { it != offsets.first() }) return null
                        RepeatingNumber.PageNumber(offsets.first())
                    }
                }
            }
        }

        private fun repeatsOn(clusterPages: Set<Int>, sampled: Int, evenPages: Int, oddPages: Int): RepeatingLinePages? {
            val even = clusterPages.count { it % 2 == 0 }
            val odd = clusterPages.size - even
            val evenRepeats = evenPages >= MIN_PARITY_PAGES && even >= max(MIN_PARITY_PAGES, half(evenPages))
            val oddRepeats = oddPages >= MIN_PARITY_PAGES && odd >= max(MIN_PARITY_PAGES, half(oddPages))
            return when {
                odd == 0 && evenRepeats -> RepeatingLinePages.EVEN_PAGES
                even == 0 && oddRepeats -> RepeatingLinePages.ODD_PAGES
                clusterPages.size >= max(MIN_REPEATING_PAGES, half(sampled)) -> RepeatingLinePages.EVERY_PAGE
                evenRepeats -> RepeatingLinePages.EVEN_PAGES
                oddRepeats -> RepeatingLinePages.ODD_PAGES
                else -> null
            }
        }

        private fun looksLikePageNumbering(numbers: List<RepeatingNumber>): Boolean =
            numbers.any { it is RepeatingNumber.PageNumber } || numbers.size >= MIN_NUMBERS_WITHOUT_LETTERS

        private fun half(count: Int): Int = (count + 1) / 2

        private fun median(values: List<Float>): Float {
            val sorted = values.sorted()
            return sorted[sorted.size / 2]
        }
    }
}
