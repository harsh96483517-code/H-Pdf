// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import androidx.core.graphics.drawable.DrawableCompat
import com.gitlab.mudlej.MjPdfReader.R
import com.google.android.material.color.MaterialColors
import kotlin.math.max

class TitleLinesPreviewDrawable(
    context: Context,
    private val lines: Int,
    private val grid: Boolean,
) : Drawable() {

    private val resources = context.resources
    private val padding = resources.getDimension(R.dimen.title_lines_preview_padding)
    private val coverWidth = resources.getDimension(
        if (grid) R.dimen.title_lines_preview_grid_cover_width else R.dimen.title_lines_preview_list_cover_width
    )
    private val coverHeight = resources.getDimension(R.dimen.title_lines_preview_cover_height)
    private val barWidth = if (grid) coverWidth else resources.getDimension(R.dimen.title_lines_preview_list_bar_width)
    private val barHeight = resources.getDimension(R.dimen.title_lines_preview_bar_height)
    private val barGap = resources.getDimension(R.dimen.title_lines_preview_bar_gap)
    private val corner = resources.getDimension(R.dimen.title_lines_preview_corner)
    private val barsHeight = lines * barHeight + (lines - 1) * barGap

    private val cardPaint = fill(MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHighest, 0))
    private val coverPaint = fill(MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0))
    private val barPaint = fill(MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0))
    private val rect = RectF()

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    override fun getIntrinsicWidth(): Int {
        val content = if (grid) coverWidth else coverWidth + padding + barWidth
        return (content + 2 * padding).toInt()
    }

    override fun getIntrinsicHeight(): Int {
        val content = if (grid) coverHeight + padding + barsHeight else max(coverHeight, barsHeight)
        return (content + 2 * padding).toInt()
    }

    override fun draw(canvas: Canvas) {
        val box = bounds
        val rtl = DrawableCompat.getLayoutDirection(this) == View.LAYOUT_DIRECTION_RTL
        rect.set(box)
        canvas.drawRoundRect(rect, corner * 2, corner * 2, cardPaint)

        val coverTop = if (grid) box.top + padding else box.exactCenterY() - coverHeight / 2
        val coverStart = if (rtl) box.right - padding - coverWidth else box.left + padding
        rect.set(coverStart, coverTop, coverStart + coverWidth, coverTop + coverHeight)
        canvas.drawRoundRect(rect, corner, corner, coverPaint)

        val barsTop = if (grid) coverTop + coverHeight + padding else box.exactCenterY() - barsHeight / 2
        val barsStart = when {
            grid -> coverStart
            rtl -> coverStart - padding - barWidth
            else -> coverStart + coverWidth + padding
        }
        for (line in 0 until lines) {
            val top = barsTop + line * (barHeight + barGap)
            val width = if (line == lines - 1 && lines > 1) barWidth * LAST_LINE_FRACTION else barWidth
            val start = if (rtl) barsStart + barWidth - width else barsStart
            rect.set(start, top, start + width, top + barHeight)
            canvas.drawRoundRect(rect, barHeight / 2, barHeight / 2, barPaint)
        }
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        const val LAST_LINE_FRACTION = 0.6f
    }
}
