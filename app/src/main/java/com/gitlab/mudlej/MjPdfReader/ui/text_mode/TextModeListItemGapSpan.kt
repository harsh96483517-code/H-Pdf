// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.graphics.Paint
import android.text.Spanned
import android.text.style.LineHeightSpan
import kotlin.math.roundToInt

class TextModeListItemGapSpan : LineHeightSpan {

    override fun chooseHeight(
        text: CharSequence,
        start: Int,
        end: Int,
        spanstartv: Int,
        lineHeight: Int,
        fm: Paint.FontMetricsInt,
    ) {
        val spanned = text as? Spanned ?: return
        if (end != spanned.getSpanEnd(this)) return
        val gap = gapFor(fm.ascent, fm.descent)
        fm.descent += gap
        fm.bottom += gap
    }

    companion object {
        private const val LINE_FRACTION = 1f / 3f

        fun gapFor(ascent: Int, descent: Int): Int = ((descent - ascent) * LINE_FRACTION).roundToInt().coerceAtLeast(0)
    }
}
