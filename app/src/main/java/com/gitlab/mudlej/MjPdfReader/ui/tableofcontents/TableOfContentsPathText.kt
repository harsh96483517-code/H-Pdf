// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.tableofcontents

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.DrawableCompat
import com.gitlab.mudlej.MjPdfReader.R
import kotlin.math.roundToInt

fun TextView.setTableOfContentsPath(path: String?) {
    text = path?.let(::withSeparatorIcons)
}

private fun TextView.withSeparatorIcons(path: String): CharSequence {
    var index = path.indexOf(TableOfContentsPathResolver.PATH_MARKER)
    if (index < 0) return path
    val iconSize = textSize.roundToInt()
    val text = SpannableString(path)
    while (index >= 0) {
        val icon = AppCompatResources.getDrawable(context, R.drawable.ic_path_separator) ?: return path
        icon.setBounds(0, 0, iconSize, iconSize)
        DrawableCompat.setLayoutDirection(icon, layoutDirection)
        text.setSpan(PathSeparatorSpan(icon), index, index + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        index = path.indexOf(TableOfContentsPathResolver.PATH_MARKER, index + 1)
    }
    return text
}

private class PathSeparatorSpan(private val icon: Drawable) : ReplacementSpan() {

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) {
            val metrics = paint.fontMetricsInt
            fm.ascent = metrics.ascent
            fm.descent = metrics.descent
            fm.top = metrics.top
            fm.bottom = metrics.bottom
        }
        return icon.bounds.width()
    }

    override fun draw(
        canvas: Canvas,
        text: CharSequence?,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint,
    ) {
        val metrics = paint.fontMetricsInt
        val centerY = y + (metrics.ascent + metrics.descent) / 2f
        canvas.save()
        canvas.translate(x, centerY - icon.bounds.height() / 2f)
        icon.draw(canvas)
        canvas.restore()
    }
}
