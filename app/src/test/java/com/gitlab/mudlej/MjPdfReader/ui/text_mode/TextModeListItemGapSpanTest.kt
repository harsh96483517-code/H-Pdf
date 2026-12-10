// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.graphics.Paint
import android.text.Spanned
import org.junit.Assert.assertEquals
import org.junit.Test

class TextModeListItemGapSpanTest {

    private class OneSpanText(private val text: String, private val span: Any, private val end: Int) : Spanned {
        override val length: Int get() = text.length
        override fun get(index: Int): Char = text[index]
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = text.subSequence(startIndex, endIndex)
        override fun toString(): String = text
        override fun <T : Any?> getSpans(start: Int, end: Int, type: Class<T>?): Array<T> = throw UnsupportedOperationException()
        override fun getSpanStart(tag: Any?): Int = if (tag === span) 0 else -1
        override fun getSpanEnd(tag: Any?): Int = if (tag === span) end else -1
        override fun getSpanFlags(tag: Any?): Int = 0
        override fun nextSpanTransition(start: Int, limit: Int, type: Class<*>?): Int = limit
    }

    private fun metrics(ascent: Int, descent: Int) = Paint.FontMetricsInt().apply {
        this.ascent = ascent
        this.descent = descent
        top = ascent
        bottom = descent
    }

    @Test
    fun theGapIsAThirdOfTheFontHeight() {
        assertEquals(10, TextModeListItemGapSpan.gapFor(-24, 6))
        assertEquals(14, TextModeListItemGapSpan.gapFor(-33, 9))
        assertEquals(0, TextModeListItemGapSpan.gapFor(0, 0))
    }

    @Test
    fun onlyTheLastLineOfTheItemGrows() {
        val span = TextModeListItemGapSpan()
        val text = OneSpanText("• First item that wraps\n• Second", span, 24)

        val wrapped = metrics(-24, 6)
        span.chooseHeight(text, 0, 12, 0, 30, wrapped)
        assertEquals(6, wrapped.descent)
        assertEquals(6, wrapped.bottom)

        val last = metrics(-24, 6)
        span.chooseHeight(text, 12, 24, 0, 30, last)
        assertEquals(-24, last.ascent)
        assertEquals(16, last.descent)
        assertEquals(16, last.bottom)
    }
}
