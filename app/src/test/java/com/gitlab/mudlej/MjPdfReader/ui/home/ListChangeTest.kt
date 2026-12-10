// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListChangeTest {
    private fun rows(range: IntRange) = range.map {
        HomeItem.fromScan(ScannedPdfEntry("/books/book-$it.pdf", 100, 1_000, null))
    }

    @Test fun theSameRowsAreNoChange() {
        val rows = rows(1..5)

        assertEquals(0, ListChange.between(rows, rows(1..5)).distance)
        assertEquals(0, ListChange.between(emptyList(), emptyList()).distance)
    }

    @Test fun addedAndRemovedRowsCountOnceEach() {
        val rows = rows(1..10)

        assertEquals(3, ListChange.between(rows, rows + rows(11..13)).distance)
        assertEquals(10, ListChange.between(emptyList(), rows).distance)
        assertEquals(10, ListChange.between(rows, emptyList()).distance)
        assertEquals(2, ListChange.between(rows, rows.take(4) + rows.drop(6)).distance)
        assertEquals(4, ListChange.between(rows, rows.take(4) + rows(20..21) + rows.drop(6)).distance)
        assertEquals(20, ListChange.between(rows, rows(11..20)).distance)
    }

    @Test fun onlyAppendingToTheShownRowsKeepsTheirOrder() {
        val rows = rows(1..10)

        assertTrue(ListChange.between(rows, rows).keepsOrder(rows))
        assertTrue(ListChange.between(rows, rows + rows(11..13)).keepsOrder(rows))
        assertFalse(ListChange.between(rows, rows.dropLast(1)).keepsOrder(rows))
        assertFalse(ListChange.between(rows, rows(11..11) + rows).keepsOrder(rows))
        assertFalse(ListChange.between(rows, rows.reversed()).keepsOrder(rows))
        assertFalse(ListChange.between(rows, rows + rows(11..13)).keepsOrder(rows.toList()))
    }

    @Test fun aMovedRowCountsTwiceHoweverFarItMoved() {
        val rows = rows(1..50)

        assertEquals(2, ListChange.between(rows, listOf(rows.last()) + rows.dropLast(1)).distance)
        assertEquals(2, ListChange.between(rows, rows.drop(1) + rows.first()).distance)
        assertEquals(2, ListChange.between(rows, rows.take(10) + rows[30] + rows.subList(10, 30) + rows.drop(31)).distance)
    }

    @Test fun aReversedListCountsEveryRowButOneTwice() {
        val rows = rows(1..50)

        assertEquals(98, ListChange.between(rows, rows.reversed()).distance)
    }

    @Test fun aChangeOverTheLimitReplacesAndASmallerOneDiffs() {
        val few = rows(1..400)
        val many = rows(1..600)

        assertFalse(ListChange.between(few, few.reversed()).replaces(few))
        assertTrue(ListChange.between(many, many.reversed()).replaces(many))
        assertFalse(ListChange.between(many, many + rows(601..1_600)).replaces(many))
        assertTrue(ListChange.between(many, many + rows(601..1_601)).replaces(many))
    }

    @Test fun aChangeMeasuredAgainstOtherRowsReplacesEveryRow() {
        val rows = rows(1..5)
        val other = rows.toList()
        val change = ListChange.between(rows, rows)

        assertTrue(change.replaces(other))
        val span = change.span(other, rows + rows(6..7))
        assertEquals(listOf(0, 5, 7), listOf(span.start, span.removed, span.inserted))
    }

    @Test fun aLargeChangeSpansOnlyTheRowsBetweenTheUnchangedStartAndEnd() {
        val rows = rows(1..2_000)
        val items = rows.take(100) + rows.subList(100, 1_900).reversed() + rows.drop(1_900)
        val appended = rows + rows(2_001..3_500)

        val reordered = ListChange.between(rows, items).span(rows, items)
        val longer = ListChange.between(rows, appended).span(rows, appended)

        assertEquals(listOf(100, 1_800, 1_800), listOf(reordered.start, reordered.removed, reordered.inserted))
        assertFalse(reordered.startChanged || reordered.endChanged)
        assertEquals(listOf(2_000, 0, 1_500), listOf(longer.start, longer.removed, longer.inserted))
    }

    @Test fun aLargeChangeReportsChangedRowsOutsideItsSpan() {
        val rows = rows(1..2_000)
        val middle = rows.subList(100, 1_900).reversed()
        val startEdited = rows.take(100).mapIndexed { index, row -> if (index == 7) row.copy(pageNumber = 4) else row }
        val endEdited = rows.drop(1_900).mapIndexed { index, row -> if (index == 7) row.copy(pageNumber = 4) else row }

        val atStart = (startEdited + middle + rows.drop(1_900)).let { ListChange.between(rows, it).span(rows, it) }
        val atEnd = (rows.take(100) + middle + endEdited).let { ListChange.between(rows, it).span(rows, it) }

        assertTrue(atStart.startChanged && !atStart.endChanged)
        assertTrue(!atEnd.startChanged && atEnd.endChanged)
    }
}
