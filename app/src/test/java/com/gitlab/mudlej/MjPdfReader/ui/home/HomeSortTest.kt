// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HomeSortTest {
    @get:Rule val files = TemporaryFolder()

    private fun item(
        name: String,
        lastModified: Long = 0,
        size: Long = 0,
        pages: Int = 0,
        page: Int = 0,
        openedDay: Int? = null,
    ): HomeItem = homeRecordItem(files.newFile("$name.pdf"), name).copy(
        lastModified = lastModified,
        sizeBytes = size,
        length = pages,
        pageNumber = page,
        lastOpened = openedDay?.let { LocalDateTime.of(2026, 1, it, 0, 0) } ?: unopened,
    )

    private val unopened = LocalDateTime.parse(PdfRecord.UNSET_DATE)

    private fun titles(order: HomeSortOrder, reversed: Boolean, items: List<HomeItem>) =
        items.sortedWith(HomeSort(order, reversed).comparator).map { it.title }

    @Test fun naturalOrderComparesDigitRunsAsNumbers() {
        val names = listOf("ch 10", "ch 2", "ch 1", "ch 02", "ch", "ch 2a", "ch 100")
        assertEquals(listOf("ch", "ch 1", "ch 2", "ch 02", "ch 2a", "ch 10", "ch 100"), names.sortedWith(NaturalOrder))
    }

    @Test fun naturalOrderReadsArabicIndicDigitsByValue() {
        val names = listOf("جزء ١٠", "جزء ٢", "جزء ١")
        assertEquals(listOf("جزء ١", "جزء ٢", "جزء ١٠"), names.sortedWith(NaturalOrder))
    }

    @Test fun naturalOrderHandlesNumbersLongerThanALong() {
        val big = "v" + "9".repeat(30)
        val bigger = "v1" + "0".repeat(30)
        assertTrue(NaturalOrder.compare(big, bigger) < 0)
        assertEquals(0, NaturalOrder.compare("v007", "v007"))
    }

    private fun mixedScriptNames(count: Int, seed: Long): List<String> {
        val pieces = listOf("0", "1", "2", "9", "٠", "١", "٢", "۲", "a", "b", "z", "ب", "ت", " ", ".", "_", "-")
        val random = java.util.Random(seed)
        return (0 until count).map {
            (0 until random.nextInt(7)).joinToString("") { pieces[random.nextInt(pieces.size)] }
        }
    }

    @Test fun naturalOrderIsOneConsistentOrderAcrossDigitScripts() {
        val names = mixedScriptNames(160, seed = 11)
        for (a in names) {
            for (b in names) {
                val ab = Integer.signum(NaturalOrder.compare(a, b))
                assertEquals("$a against $b", -ab, Integer.signum(NaturalOrder.compare(b, a)))
                for (c in names) {
                    if (ab <= 0 && NaturalOrder.compare(b, c) <= 0) {
                        assertTrue("$a, $b, $c", NaturalOrder.compare(a, c) <= 0)
                    }
                }
            }
        }
        assertTrue(NaturalOrder.compare("2", "١") > 0)
        assertTrue(NaturalOrder.compare("١", "a") < 0)
        assertTrue(NaturalOrder.compare("2", "a") < 0)
    }

    @Test fun mixedScriptNamesSortTheSameFromAnyStartingOrder() {
        val names = mixedScriptNames(600, seed = 5).distinct()
        val sorted = names.sortedWith(NaturalOrder)
        for (seed in 1L..5L) {
            val again = names.shuffled(java.util.Random(seed)).sortedWith(NaturalOrder)
            assertTrue(sorted.indices.all { NaturalOrder.compare(sorted[it], again[it]) == 0 })
        }
        assertEquals(0, NaturalOrder.compare("2 a", "٢ a"))
    }

    @Test fun nameSortUsesNaturalOrderAndReverses() {
        val items = listOf(item("Vol 10"), item("vol 2"), item("Vol 1"))
        assertEquals(listOf("Vol 1", "vol 2", "Vol 10"), titles(HomeSortOrder.NAME, false, items))
        assertEquals(listOf("Vol 10", "vol 2", "Vol 1"), titles(HomeSortOrder.NAME, true, items))
    }

    @Test fun valueSortsStartWithTheLargestOrNewestAndReverse() {
        val small = item("Small", lastModified = 1_000, size = 10, pages = 5, page = 0, openedDay = 1)
        val middle = item("Middle", lastModified = 2_000, size = 20, pages = 50, page = 9, openedDay = 2)
        val large = item("Large", lastModified = 3_000, size = 30, pages = 500, page = 499, openedDay = 3)
        val items = listOf(middle, small, large)
        for (order in listOf(
            HomeSortOrder.LAST_OPENED, HomeSortOrder.DATE_MODIFIED, HomeSortOrder.SIZE, HomeSortOrder.PAGE_COUNT,
        )) {
            assertEquals(order.name, listOf("Large", "Middle", "Small"), titles(order, false, items))
            assertEquals(order.name, listOf("Small", "Middle", "Large"), titles(order, true, items))
        }
    }

    @Test fun progressSortsByPercentRead() {
        val quarter = item("Quarter", pages = 100, page = 24, openedDay = 1)
        val done = item("Done", pages = 10, page = 9, openedDay = 1)
        val half = item("Half", pages = 4, page = 1, openedDay = 1)
        val items = listOf(half, quarter, done)
        assertEquals(listOf("Done", "Half", "Quarter"), titles(HomeSortOrder.PROGRESS, false, items))
        assertEquals(listOf("Quarter", "Half", "Done"), titles(HomeSortOrder.PROGRESS, true, items))
    }

    @Test fun unknownValuesSortLastInBothDirections() {
        val known = listOf(
            item("Known A", lastModified = 1_000, size = 10, pages = 10, page = 3, openedDay = 1),
            item("Known B", lastModified = 2_000, size = 20, pages = 20, page = 3, openedDay = 2),
        )
        val unknown = listOf(item("Unknown B"), item("Unknown A"))
        for (order in listOf(
            HomeSortOrder.LAST_OPENED, HomeSortOrder.DATE_MODIFIED, HomeSortOrder.SIZE, HomeSortOrder.PAGE_COUNT,
        )) {
            for (reversed in listOf(false, true)) {
                val sorted = titles(order, reversed, unknown + known)
                assertEquals("$order reversed=$reversed", listOf("Unknown A", "Unknown B"), sorted.takeLast(2))
            }
        }
    }

    @Test fun booksNeverStartedCountAsZeroProgress() {
        val items = listOf(
            item("Fresh B"), item("Half", pages = 4, page = 1, openedDay = 1), item("Fresh A"),
            item("Done", pages = 10, page = 9, openedDay = 1),
        )
        assertEquals(listOf("Done", "Half", "Fresh A", "Fresh B"), titles(HomeSortOrder.PROGRESS, false, items))
        assertEquals(listOf("Fresh A", "Fresh B", "Half", "Done"), titles(HomeSortOrder.PROGRESS, true, items))
    }

    @Test fun anOpenedBookWithNoPageCountHasUnknownProgressAndSortsLast() {
        val items = listOf(
            item("No Count", openedDay = 2), item("Fresh"), item("Half", pages = 4, page = 1, openedDay = 1),
            item("Done", pages = 10, page = 9, openedDay = 1),
        )
        assertEquals(listOf("Done", "Half", "Fresh", "No Count"), titles(HomeSortOrder.PROGRESS, false, items))
        assertEquals(listOf("Fresh", "Half", "Done", "No Count"), titles(HomeSortOrder.PROGRESS, true, items))
    }

    @Test fun namesKeepTheirLettersForTheLanguageInUse() {
        val before = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("tr"))
            val items = listOf(item("Jale"), item("ibis"), item("Istanbul"), item("Hasan"), item("Report.PDF"))
            assertEquals(
                listOf("Hasan", "Istanbul", "ibis", "Jale", "Report.PDF"),
                titles(HomeSortOrder.NAME, false, items),
            )
            assertEquals("Report", items.last().sortKey)
        } finally {
            java.util.Locale.setDefault(before)
        }
    }

    @Test fun equalValuesFallBackToNaturalNameOrder() {
        val items = listOf(item("Part 10", size = 5), item("Part 9", size = 5), item("Part 1", size = 5))
        assertEquals(listOf("Part 1", "Part 9", "Part 10"), titles(HomeSortOrder.SIZE, false, items))
        assertEquals(listOf("Part 1", "Part 9", "Part 10"), titles(HomeSortOrder.SIZE, true, items))
    }

    @Test fun onlyNameSortsAscendingByDefault() {
        for (order in HomeSortOrder.entries) {
            assertEquals(order.name, order != HomeSortOrder.NAME, HomeSort.descendingByDefault(order))
        }
    }

    @Test fun accentedNamesSortBesideTheirBaseLetter() {
        val items = listOf(item("Zola"), item("Étude"), item("Eagle"), item("Fox"), item("Ärger"), item("Eyre"))
        assertEquals(
            listOf("Ärger", "Eagle", "Étude", "Eyre", "Fox", "Zola"),
            titles(HomeSortOrder.NAME, false, items),
        )
        assertEquals(
            listOf("Zola", "Fox", "Eyre", "Étude", "Eagle", "Ärger"),
            titles(HomeSortOrder.NAME, true, items),
        )
    }

    @Test fun alefWithHamzaOrMaddaSortsAsAlef() {
        val items = listOf(item("بدر"), item("إسلام"), item("أحمد"), item("ابراهيم"), item("آدم"), item("ٱلله"))
        assertEquals(
            listOf("ابراهيم", "أحمد", "آدم", "إسلام", "ٱلله", "بدر"),
            titles(HomeSortOrder.NAME, false, items),
        )
        val same = listOf(item("اسم"), item("أسم"), item("إسم"))
        assertEquals(titles(HomeSortOrder.NAME, false, same), titles(HomeSortOrder.NAME, false, same.reversed()))
    }

    @Test fun composedAndDecomposedAccentsSortAsTheSameName() {
        val composed = item("\u00e9tude 2")
        val decomposed = item("e\u0301tude 10")
        assertEquals(listOf(composed, decomposed), listOf(decomposed, composed).sortedWith(HomeSort(HomeSortOrder.NAME).comparator))
    }

    @Test fun numbersStayInNumberOrderAcrossAccents() {
        val items = listOf(item("etude 10"), item("Étude 2"), item("etude 1"), item("Étude 03"), item("Étude 100"))
        assertEquals(
            listOf("etude 1", "Étude 2", "Étude 03", "etude 10", "Étude 100"),
            titles(HomeSortOrder.NAME, false, items),
        )
    }

    @Test fun digitRunsAreWrittenWithTheirLengthFirst() {
        assertEquals("volume", NaturalOrder.numbered("volume"))
        assertEquals("volume 112", NaturalOrder.numbered("volume 2"))
        assertEquals("volume 112", NaturalOrder.numbered("volume 002"))
        assertEquals("110", NaturalOrder.numbered("000"))
        assertEquals("1210 a 111", NaturalOrder.numbered("١٠ a ۱"))
        assertEquals("3120" + "7".repeat(120), NaturalOrder.numbered("7".repeat(120)))
    }

    @Test fun numbersOfAnyLengthKeepTheirOrderInTheWrittenForm() {
        val numbers = listOf(
            "0", "1", "9", "10", "99", "100",
            "9".repeat(9), "1" + "0".repeat(9), "9".repeat(10),
            "9".repeat(99), "1" + "0".repeat(99), "9".repeat(100), "1" + "0".repeat(100),
            "9".repeat(250),
        )
        for (lower in numbers.indices) {
            for (higher in lower + 1 until numbers.size) {
                val small = "scan ${numbers[lower]} of"
                val big = "scan ${numbers[higher]} of"
                assertTrue("$small before $big", NaturalOrder.compare(small, big) < 0)
                assertTrue("$small before $big when written", NaturalOrder.numbered(small) < NaturalOrder.numbered(big))
            }
        }
    }

    @Test fun collatedNamesAreOneConsistentOrder() {
        val pieces = listOf("0", "1", "9", "١", "a", "b", "é", "e\u0301", "z", "ب", "أ", "ا", " ", "_", "-")
        val random = java.util.Random(23)
        val names = (0 until 120).map {
            (0 until random.nextInt(6)).joinToString("") { pieces[random.nextInt(pieces.size)] }
        }
        val items = names.mapIndexed { index, name -> homeRecordItem(files.newFile("law-$index.pdf"), name) }
        for (sort in listOf(HomeSort(HomeSortOrder.NAME), HomeSort(HomeSortOrder.NAME, reversed = true))) {
            val comparator = sort.comparator
            for (a in items) {
                for (b in items) {
                    val ab = Integer.signum(comparator.compare(a, b))
                    assertEquals("${a.title} against ${b.title}", -ab, Integer.signum(comparator.compare(b, a)))
                    for (c in items) {
                        if (ab <= 0 && comparator.compare(b, c) <= 0) {
                            assertTrue("${a.title}, ${b.title}, ${c.title}", comparator.compare(a, c) <= 0)
                        }
                    }
                }
            }
            val sorted = items.sortedWith(sort.comparator)
            for (seed in 1L..4L) assertEquals(sorted, items.shuffled(java.util.Random(seed)).sortedWith(sort.comparator))
        }
    }

    @Test fun namesFollowTheLanguageInUse() {
        val before = java.util.Locale.getDefault()
        val names = NameOrder()
        val items = listOf(item("Zebra"), item("Öl"), item("Oboe"), item("Pan"))
        try {
            java.util.Locale.setDefault(java.util.Locale.ENGLISH)
            assertEquals(
                listOf("Oboe", "Öl", "Pan", "Zebra"),
                names.sort(items, HomeSort(HomeSortOrder.NAME), remember = true).map { it.title },
            )
            java.util.Locale.setDefault(java.util.Locale("sv"))
            assertEquals(
                listOf("Oboe", "Pan", "Zebra", "Öl"),
                names.sort(items, HomeSort(HomeSortOrder.NAME), remember = true).map { it.title },
            )
            assertEquals(
                listOf("Oboe", "Pan", "Zebra", "Öl"),
                items.sortedWith(HomeSort(HomeSortOrder.NAME).comparator).map { it.title },
            )
        } finally {
            java.util.Locale.setDefault(before)
        }
    }
}
