// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import java.text.CollationKey
import java.text.Collator
import java.util.Locale

data class HomeSort(val order: HomeSortOrder, val reversed: Boolean = false) {

    val comparator: Comparator<HomeItem>
        get() {
            val collation = NameCollation.current()
            return byValue(collation).then(byName(collation))
        }

    val byValue: Comparator<HomeItem>
        get() = byValue(NameCollation.current())

    private fun byValue(collation: NameCollation): Comparator<HomeItem> {
        val descending = descendingByDefault(order) != reversed
        return Comparator { a, b ->
            val known = isKnown(order, a)
            if (known != isKnown(order, b)) return@Comparator if (known) -1 else 1
            if (descending) compareValue(order, b, a, collation) else compareValue(order, a, b, collation)
        }
    }

    companion object {
        internal fun byName(collation: NameCollation): Comparator<HomeItem> = Comparator { a, b ->
            val byName = collation.compare(a, b)
            if (byName != 0) byName else a.uri.toString().compareTo(b.uri.toString())
        }

        fun descendingByDefault(order: HomeSortOrder): Boolean = order != HomeSortOrder.NAME

        private fun isKnown(order: HomeSortOrder, item: HomeItem): Boolean = when (order) {
            HomeSortOrder.NAME -> true
            HomeSortOrder.PROGRESS -> item.length > 0 || !item.hasBeenOpened
            HomeSortOrder.LAST_OPENED -> item.hasBeenOpened
            HomeSortOrder.DATE_MODIFIED -> item.lastModified > 0
            HomeSortOrder.SIZE -> item.sizeBytes > 0
            HomeSortOrder.PAGE_COUNT -> item.length > 0
        }

        private fun compareValue(
            order: HomeSortOrder,
            a: HomeItem,
            b: HomeItem,
            collation: NameCollation,
        ): Int = when (order) {
            HomeSortOrder.NAME -> collation.compare(a, b)
            HomeSortOrder.LAST_OPENED -> a.lastOpened.compareTo(b.lastOpened)
            HomeSortOrder.DATE_MODIFIED -> a.lastModified.compareTo(b.lastModified)
            HomeSortOrder.SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
            HomeSortOrder.PAGE_COUNT -> a.length.compareTo(b.length)
            HomeSortOrder.PROGRESS -> a.progressPercent.compareTo(b.progressPercent)
        }
    }
}

internal class NameCollation(val locale: Locale) {
    private val collator = Collator.getInstance(locale).apply {
        decomposition = Collator.CANONICAL_DECOMPOSITION
    }

    fun keyOf(name: String): CollationKey {
        val text = alefFolded(NaturalOrder.numbered(name))
        return synchronized(collator) { collator.getCollationKey(text) }
    }

    private fun alefFolded(text: String): String {
        var folded = text
        for (form in ALEF_FORMS) folded = folded.replace(form, ALEF)
        return folded
    }

    fun compare(a: HomeItem, b: HomeItem): Int {
        val byKey = a.nameKey(this).compareTo(b.nameKey(this))
        return if (byKey != 0) byKey else NaturalOrder.compare(a.sortKey.lowercase(locale), b.sortKey.lowercase(locale))
    }

    fun <T> sorted(items: Collection<T>, name: (T) -> String): List<T> {
        val keyed = items.map { item -> name(item).let { Triple(keyOf(it), it, item) } }
        return keyed.sortedWith { a, b ->
            val byKey = a.first.compareTo(b.first)
            if (byKey != 0) byKey else NaturalOrder.compare(a.second, b.second)
        }.map { it.third }
    }

    companion object {
        private const val ALEF = '\u0627'
        private const val ALEF_FORMS = "\u0622\u0623\u0625\u0671"
        @Volatile private var latest: NameCollation? = null

        fun current(): NameCollation {
            val locale = Locale.getDefault()
            val known = latest
            if (known != null && known.locale == locale) return known
            return NameCollation(locale).also { latest = it }
        }
    }
}

class NameOrder {
    private class Ranks(val collation: NameCollation?, val byKey: Map<String, Int>)

    @Volatile private var ranks = Ranks(null, emptyMap())

    fun sort(items: List<HomeItem>, sort: HomeSort, remember: Boolean = false): List<HomeItem> {
        val named = byName(items, remember)
        return when {
            sort.order != HomeSortOrder.NAME -> named.sortedWith(sort.byValue)
            sort.reversed -> named.asReversed().sortedWith(sort.comparator)
            else -> named
        }
    }

    private fun byName(items: List<HomeItem>, remember: Boolean): List<HomeItem> {
        val collation = NameCollation.current()
        val known = ranks.takeIf { it.collation === collation }?.byKey.orEmpty()
        val rest = ArrayList<HomeItem>()
        val hinted = if (known.isEmpty()) items else hinted(items, known, rest)
        val sorted = hinted.sortedWith(HomeSort.byName(collation))
        val unchanged = rest.isEmpty() && sorted.size == known.size && sameOrder(hinted, sorted)
        if (remember && !unchanged) {
            val fresh = HashMap<String, Int>(sorted.size * 2)
            for (item in sorted) fresh.getOrPut(item.stableKey) { fresh.size }
            ranks = Ranks(collation, fresh)
        }
        return sorted
    }

    private fun hinted(items: List<HomeItem>, known: Map<String, Int>, rest: MutableList<HomeItem>): List<HomeItem> {
        val hinted = ArrayList<HomeItem>(items.size)
        if (items.size * FEW_ITEMS_RATIO < known.size) {
            val ranked = ArrayList<Pair<Int, HomeItem>>(items.size)
            for (item in items) {
                val rank = known[item.stableKey]
                if (rank == null) rest.add(item) else ranked.add(rank to item)
            }
            ranked.sortBy { it.first }
            ranked.mapTo(hinted) { it.second }
        } else {
            val slots = arrayOfNulls<HomeItem>(known.size)
            for (item in items) {
                val rank = known[item.stableKey]
                if (rank == null || slots[rank] != null) rest.add(item) else slots[rank] = item
            }
            slots.filterNotNullTo(hinted)
        }
        hinted.addAll(rest)
        return hinted
    }

    private fun sameOrder(first: List<HomeItem>, second: List<HomeItem>): Boolean {
        for (index in first.indices) if (first[index] !== second[index]) return false
        return true
    }

    private companion object {
        const val FEW_ITEMS_RATIO = 8
    }
}

object NaturalOrder : Comparator<String> {

    override fun compare(a: String, b: String): Int {
        var indexA = 0
        var indexB = 0
        var zeroTie = 0
        while (indexA < a.length && indexB < b.length) {
            if (Character.isDigit(a[indexA]) && Character.isDigit(b[indexB])) {
                val endA = digitRunEnd(a, indexA)
                val endB = digitRunEnd(b, indexB)
                val byNumber = compareNumbers(a, indexA, endA, b, indexB, endB)
                if (byNumber != 0) return byNumber
                if (zeroTie == 0) zeroTie = (endA - indexA).compareTo(endB - indexB)
                indexA = endA
                indexB = endB
            } else {
                val byChar = asciiDigit(a[indexA]).compareTo(asciiDigit(b[indexB]))
                if (byChar != 0) return byChar
                indexA++
                indexB++
            }
        }
        val byRest = (a.length - indexA).compareTo(b.length - indexB)
        return if (byRest != 0) byRest else zeroTie
    }

    fun numbered(name: String): String {
        var start = 0
        while (start < name.length && !Character.isDigit(name[start])) start++
        if (start == name.length) return name
        val out = StringBuilder(name.length + 8)
        var index = 0
        while (index < name.length) {
            if (!Character.isDigit(name[index])) {
                out.append(name[index++])
                continue
            }
            val end = digitRunEnd(name, index)
            val first = firstSignificant(name, index, end)
            val length = (end - first).toString()
            out.append('0' + length.length).append(length)
            for (digit in first until end) out.append('0' + Character.digit(name[digit], 10))
            index = end
        }
        return out.toString()
    }

    private fun asciiDigit(char: Char): Char =
        if (Character.isDigit(char)) '0' + Character.digit(char, 10) else char

    private fun digitRunEnd(text: String, start: Int): Int {
        var end = start
        while (end < text.length && Character.isDigit(text[end])) end++
        return end
    }

    private fun compareNumbers(a: String, startA: Int, endA: Int, b: String, startB: Int, endB: Int): Int {
        val firstA = firstSignificant(a, startA, endA)
        val firstB = firstSignificant(b, startB, endB)
        val byLength = (endA - firstA).compareTo(endB - firstB)
        if (byLength != 0) return byLength
        var indexA = firstA
        var indexB = firstB
        while (indexA < endA) {
            val byDigit = Character.digit(a[indexA], 10).compareTo(Character.digit(b[indexB], 10))
            if (byDigit != 0) return byDigit
            indexA++
            indexB++
        }
        return 0
    }

    private fun firstSignificant(text: String, start: Int, end: Int): Int {
        var index = start
        while (index < end - 1 && Character.digit(text[index], 10) == 0) index++
        return index
    }
}
