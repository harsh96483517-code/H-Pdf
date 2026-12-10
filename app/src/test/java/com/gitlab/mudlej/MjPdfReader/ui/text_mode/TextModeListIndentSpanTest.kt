// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import org.junit.Assert.assertEquals
import org.junit.Test

class TextModeListIndentSpanTest {

    @Test
    fun wrappedLinesHangPastTheMarker() {
        val span = TextModeListIndentSpan("• ")
        span.resize(42, 25)
        assertEquals(42, span.getLeadingMargin(true))
        assertEquals(67, span.getLeadingMargin(false))
    }

    @Test
    fun anUnmeasuredSpanAddsNoMargin() {
        val span = TextModeListIndentSpan("1. ")
        assertEquals(0, span.getLeadingMargin(true))
        assertEquals(0, span.getLeadingMargin(false))
    }

    @Test
    fun negativeSizesAreClampedToZero() {
        val span = TextModeListIndentSpan("a) ")
        span.resize(-5, -3)
        assertEquals(0, span.getLeadingMargin(true))
        assertEquals(0, span.getLeadingMargin(false))
    }

    @Test
    fun theSpanKeepsItsMarker() {
        assertEquals("(iv) ", TextModeListIndentSpan("(iv) ").marker)
    }
}
