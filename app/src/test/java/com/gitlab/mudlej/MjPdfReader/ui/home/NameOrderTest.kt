// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import java.time.LocalDateTime
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NameOrderTest {
    @get:Rule val files = TemporaryFolder()
    private val sorts = HomeSortOrder.entries.flatMap { listOf(HomeSort(it), HomeSort(it, reversed = true)) }

    private fun item(number: Int, name: String = "Part ${number % 40}"): HomeItem =
        homeRecordItem(files.newFile("file-$number.pdf"), name).copy(
            lastModified = (number % 7) * 1_000L,
            sizeBytes = (number % 5) * 10L,
            length = (number % 4) * 25,
            pageNumber = number % 11,
            lastOpened = if (number % 3 == 0) HomeItem.NEVER_OPENED else LocalDateTime.of(2026, 1, 1 + number % 9, 0, 0),
        )

    private fun library(count: Int = 400) = (0 until count).map { item(it) }.shuffled(Random(7))

    private fun assertSortsLikeAPlainSort(names: NameOrder, items: List<HomeItem>, remember: Boolean = false) {
        for (sort in sorts) {
            assertEquals("${sort.order} reversed=${sort.reversed}", items.sortedWith(sort.comparator), names.sort(items, sort, remember))
        }
    }

    @Test fun sortsLikeAPlainSortBeforeAnyOrderIsRemembered() {
        assertSortsLikeAPlainSort(NameOrder(), library())
    }

    @Test fun sortsLikeAPlainSortFromARememberedOrder() {
        val names = NameOrder()
        val items = library()
        assertSortsLikeAPlainSort(names, items, remember = true)
        assertSortsLikeAPlainSort(names, items.shuffled(Random(11)), remember = true)
    }

    @Test fun sortsAPartOfTheRememberedLibrary() {
        val names = NameOrder()
        val items = library()
        names.sort(items, HomeSort(HomeSortOrder.NAME), remember = true)
        assertSortsLikeAPlainSort(names, items.filterIndexed { index, _ -> index % 3 == 0 })
        assertSortsLikeAPlainSort(names, items.take(5))
        assertSortsLikeAPlainSort(names, emptyList())
    }

    @Test fun sortsRowsThatWereNotRemembered() {
        val names = NameOrder()
        val items = library()
        names.sort(items, HomeSort(HomeSortOrder.NAME), remember = true)
        val added = (1_000 until 1_060).map { item(it) }
        assertSortsLikeAPlainSort(names, (added + items).shuffled(Random(3)))
        assertSortsLikeAPlainSort(names, added + items.take(4))
        assertSortsLikeAPlainSort(names, (added + items).shuffled(Random(5)), remember = true)
        assertSortsLikeAPlainSort(names, items, remember = true)
    }

    @Test fun sortsARowWhoseNameChangedSinceItWasRemembered() {
        val names = NameOrder()
        val items = library()
        names.sort(items, HomeSort(HomeSortOrder.NAME), remember = true)
        val renamed = items.mapIndexed { index, item -> if (index % 9 == 0) item.copy(sortKey = "zz ${index % 13}") else item }
        assertSortsLikeAPlainSort(names, renamed)
        assertSortsLikeAPlainSort(names, renamed, remember = true)
        assertSortsLikeAPlainSort(names, renamed)
    }

    @Test fun sortsRowsThatShareAKey() {
        val names = NameOrder()
        val items = library(60)
        val twin = items.first().copy(hash = "twin", sizeBytes = 999)
        names.sort(items + twin, HomeSort(HomeSortOrder.NAME), remember = true)
        for (sort in sorts) {
            assertEquals(
                "${sort.order} reversed=${sort.reversed}",
                (items + twin).sortedWith(sort.comparator).map { it.hash }.toSet(),
                names.sort(items + twin, sort, remember = true).map { it.hash }.toSet(),
            )
            assertEquals(61, names.sort(items + twin, sort).size)
        }
    }

    @Test fun sameNamesFallBackToTheLocationInBothDirections() {
        val names = NameOrder()
        val items = (0 until 30).map { item(it, name = "Same ${it % 3}") }.shuffled(Random(2))
        assertSortsLikeAPlainSort(names, items, remember = true)
        assertSortsLikeAPlainSort(names, items.reversed())
    }
}
