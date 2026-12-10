// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.Spanned
import android.text.style.LeadingMarginSpan
import kotlin.math.roundToInt

class TextModeListIndentSpan(val marker: String) : LeadingMarginSpan {

    private var indentPx = 0
    private var markerPx = 0

    fun measure(paint: Paint) {
        resize((paint.textSize * INDENT_EMS).roundToInt(), paint.measureText(marker).roundToInt())
    }

    fun resize(indentPx: Int, markerPx: Int) {
        this.indentPx = indentPx.coerceAtLeast(0)
        this.markerPx = markerPx.coerceAtLeast(0)
    }

    override fun getLeadingMargin(first: Boolean): Int = if (first) indentPx else indentPx + markerPx

    override fun drawLeadingMargin(
        canvas: Canvas,
        paint: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        first: Boolean,
        layout: Layout?,
    ) = Unit

    companion object {
        private const val INDENT_EMS = 1f

        fun spansIn(text: CharSequence): Array<TextModeListIndentSpan> =
            (text as? Spanned)?.getSpans(0, text.length, TextModeListIndentSpan::class.java) ?: emptyArray()
    }
}
