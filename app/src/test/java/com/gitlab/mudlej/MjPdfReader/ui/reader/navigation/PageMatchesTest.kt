// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.navigation

import android.graphics.Rect
import org.junit.Assert.*
import org.junit.Test

class PageMatchesTest {
    private val first = arrayOf(Rect(), Rect())
    private val second = arrayOf(Rect())
    private val third = arrayOf(Rect())
    private val matches = PageMatches(3, linkedMapOf(4 to first, 5 to second, 6 to third))

    @Test fun theCurrentMatchIsLeftOutOfTheOtherMatches() {
        assertSameRects(first.toList() + third.toList(), matches.excluding(5))
    }

    @Test fun everyMatchIsShownWhenTheCurrentMatchIsOnAnotherPage() {
        assertSameRects(first.toList() + second.toList() + third.toList(), matches.excluding(9))
        assertEquals(4, matches.excluding(null).size)
    }

    @Test fun movingToAnotherMatchOnThePageBringsThePreviousOneBack() {
        val whileOnFirst = matches.excluding(4)
        assertSame(whileOnFirst, matches.excluding(4))
        val whileOnThird = matches.excluding(6)
        assertSameRects(first.toList() + second.toList(), whileOnThird)
    }

    @Test fun aMatchWithNoBoundsAddsNothing() {
        val page = PageMatches(2, linkedMapOf(1 to emptyArray(), 2 to second))
        assertSameRects(second.toList(), page.excluding(null))
        assertTrue(page.excluding(2).isEmpty())
    }

    private fun assertSameRects(expected: List<Rect>, actual: Array<Rect>) {
        assertEquals(expected.size, actual.size)
        expected.zip(actual.asList()).forEach { (want, got) -> assertSame(want, got) }
    }
}
