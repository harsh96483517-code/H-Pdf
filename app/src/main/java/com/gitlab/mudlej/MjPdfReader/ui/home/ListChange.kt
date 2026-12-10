// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

internal class ListChange private constructor(
    private val presented: List<HomeItem>,
    val distance: Int,
    private val span: Span,
    private val appends: Boolean,
) {
    class Span(
        val start: Int,
        val removed: Int,
        val inserted: Int,
        val startChanged: Boolean = false,
        val endChanged: Boolean = false,
    )

    fun replaces(current: List<HomeItem>): Boolean = current !== presented || distance > DIFF_LIMIT

    fun keepsOrder(current: List<HomeItem>): Boolean = current === presented && appends

    fun span(current: List<HomeItem>, items: List<HomeItem>): Span =
        if (current === presented) span else Span(0, current.size, items.size)

    companion object {
        const val DIFF_LIMIT = 1_000

        fun between(presented: List<HomeItem>, items: List<HomeItem>): ListChange {
            var start = 0
            val shared = minOf(presented.size, items.size)
            while (start < shared && presented[start].stableKey == items[start].stableKey) start++
            var presentedEnd = presented.size
            var itemsEnd = items.size
            while (presentedEnd > start && itemsEnd > start &&
                presented[presentedEnd - 1].stableKey == items[itemsEnd - 1].stableKey
            ) {
                presentedEnd--
                itemsEnd--
            }
            val removed = presentedEnd - start
            val inserted = itemsEnd - start
            val distance = removed + inserted - 2 * kept(presented, start, presentedEnd, items, itemsEnd)
            val appends = start == presented.size
            if (distance <= DIFF_LIMIT) return ListChange(presented, distance, Span(start, removed, inserted), appends)
            val startChanged = (0 until start).any { presented[it] != items[it] }
            val endChanged = (itemsEnd until items.size).any { presented[it - inserted + removed] != items[it] }
            return ListChange(presented, distance, Span(start, removed, inserted, startChanged, endChanged), appends)
        }

        private fun kept(
            presented: List<HomeItem>,
            start: Int,
            presentedEnd: Int,
            items: List<HomeItem>,
            itemsEnd: Int,
        ): Int {
            if (presentedEnd == start || itemsEnd == start) return 0
            val positions = HashMap<String, Int>((presentedEnd - start) * 2)
            for (index in start until presentedEnd) positions[presented[index].stableKey] = index
            val tails = IntArray(minOf(presentedEnd, itemsEnd) - start)
            var kept = 0
            for (index in start until itemsEnd) {
                val position = positions[items[index].stableKey] ?: continue
                var low = 0
                var high = kept
                while (low < high) {
                    val middle = (low + high) ushr 1
                    if (tails[middle] < position) low = middle + 1 else high = middle
                }
                if (low == tails.size) continue
                tails[low] = position
                if (low == kept) kept++
            }
            return kept
        }
    }
}
