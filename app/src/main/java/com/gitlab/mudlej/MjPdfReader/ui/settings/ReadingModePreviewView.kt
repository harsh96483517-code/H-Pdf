// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.ReadingMode
import com.google.android.material.color.MaterialColors
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

class ReadingModePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var mode: ReadingMode = ReadingMode.CONTINUOUS
        set(value) {
            field = value
            animator.duration = ReadingModeMotion.loopMillis(value) * ReadingModeMotion.CYCLE_PAGES
            progress = ReadingModeMotion.stillPosition(value)
            invalidate()
        }

    val isAnimating: Boolean get() = animator.isStarted

    private var progress = ReadingModeMotion.stillPosition(mode)

    private val animator = ValueAnimator.ofFloat(0f, ReadingModeMotion.CYCLE_PAGES.toFloat()).apply {
        interpolator = LinearInterpolator()
        repeatCount = ValueAnimator.INFINITE
        duration = ReadingModeMotion.loopMillis(mode) * ReadingModeMotion.CYCLE_PAGES
        addUpdateListener {
            progress = it.animatedValue as Float
            invalidate()
        }
    }

    private val bodyPaint = fill(com.google.android.material.R.attr.colorSurfaceContainerHighest)
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.getDimension(R.dimen.reading_mode_preview_frame_stroke)
        color = MaterialColors.getColor(this@ReadingModePreviewView, com.google.android.material.R.attr.colorOutline)
    }
    private val screenPaint = fill(com.google.android.material.R.attr.colorPrimaryContainer)
    private val pagePaint = fill(com.google.android.material.R.attr.colorSurface)
    private val titlePaint = fill(androidx.appcompat.R.attr.colorPrimary)
    private val linePaint = fill(com.google.android.material.R.attr.colorOutline)
    private val figurePaint = fill(com.google.android.material.R.attr.colorTertiaryContainer)

    private val phone = RectF()
    private val screen = RectF()
    private val content = RectF()
    private val page = RectF()
    private val shape = RectF()
    private val screenClip = Path()

    private fun fill(attr: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(this@ReadingModePreviewView, attr)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateAnimation()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateAnimation()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateAnimation()
    }

    private fun updateAnimation() {
        val shouldRun = isAttachedToWindow && windowVisibility == VISIBLE && isShown && animatorsEnabled()
        if (shouldRun && !animator.isStarted) {
            animator.start()
        } else if (!shouldRun && animator.isStarted) {
            animator.cancel()
            progress = ReadingModeMotion.stillPosition(mode)
            invalidate()
        }
    }

    private fun animatorsEnabled(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return ValueAnimator.areAnimatorsEnabled()
        }
        return Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val availableWidth = (width - paddingLeft - paddingRight).toFloat()
        val availableHeight = (height - paddingTop - paddingBottom).toFloat()
        if (availableWidth <= 0f || availableHeight <= 0f) return

        val phoneHeight = min(availableHeight, availableWidth / PHONE_ASPECT)
        val phoneWidth = phoneHeight * PHONE_ASPECT
        val left = paddingLeft + (availableWidth - phoneWidth) / 2
        val top = paddingTop + (availableHeight - phoneHeight) / 2
        phone.set(left, top, left + phoneWidth, top + phoneHeight)
        val corner = phoneWidth * PHONE_CORNER
        val bezel = phoneWidth * PHONE_BEZEL
        screen.set(phone.left + bezel, phone.top + bezel * 2, phone.right - bezel, phone.bottom - bezel * 2)
        val screenCorner = corner - bezel

        val save = canvas.save()
        if (layoutDirection == LAYOUT_DIRECTION_RTL) {
            canvas.scale(-1f, 1f, phone.centerX(), phone.centerY())
        }
        canvas.drawRoundRect(phone, corner, corner, bodyPaint)
        canvas.drawRoundRect(screen, screenCorner, screenCorner, screenPaint)

        val inset = screen.width() * CONTENT_PADDING
        content.set(screen.left + inset, screen.top + inset, screen.right - inset, screen.bottom - inset)
        val contentCorner = (screenCorner - inset).coerceAtLeast(0f)
        screenClip.reset()
        screenClip.addRoundRect(content, contentCorner, contentCorner, Path.Direction.CW)
        val clip = canvas.save()
        canvas.clipPath(screenClip)
        val position = if (animator.isStarted) ReadingModeMotion.position(mode, progress) else progress
        when (mode) {
            ReadingMode.CONTINUOUS -> drawColumn(canvas, position, 1)
            ReadingMode.DUAL_PAGE -> drawColumn(canvas, position, 2)
            ReadingMode.HORIZONTAL, ReadingMode.SINGLE_PAGE -> drawRow(canvas, position)
        }
        canvas.restoreToCount(clip)
        canvas.drawRoundRect(phone, corner, corner, framePaint)
        canvas.restoreToCount(save)
    }

    private fun drawColumn(canvas: Canvas, position: Float, perRow: Int) {
        val gap = content.width() * if (perRow == 1) PAGE_GAP else PAIR_GAP
        val pageWidth = (content.width() - gap * (perRow - 1)) / perRow
        val pageHeight = pageWidth * PAGE_RATIO
        val pitch = pageHeight + gap
        val left = content.left
        val first = floor(position).toInt() - 1
        val last = first + ceil(content.height() / pitch).toInt() + 2
        for (row in first..last) {
            val top = content.top + (row - position) * pitch
            for (column in 0 until perRow) {
                val start = left + column * (pageWidth + gap)
                page.set(start, top, start + pageWidth, top + pageHeight)
                drawPage(canvas, page, row * perRow + column)
            }
        }
    }

    private fun drawRow(canvas: Canvas, position: Float) {
        val pageHeight = min(content.width() * PAGE_RATIO, content.height())
        val width = pageHeight / PAGE_RATIO
        val pitch = content.width() * (1f + PAGE_GAP)
        val top = content.centerY() - pageHeight / 2
        val first = floor(position).toInt() - 1
        for (index in first..first + 3) {
            val left = content.centerX() - width / 2 + (index - position) * pitch
            page.set(left, top, left + width, top + pageHeight)
            drawPage(canvas, page, index)
        }
    }

    private fun drawPage(canvas: Canvas, bounds: RectF, index: Int) {
        val corner = bounds.width() * PAGE_CORNER
        canvas.drawRoundRect(bounds, corner, corner, pagePaint)
        val variant = ReadingModeMotion.variant(index)
        val margin = bounds.width() * PAGE_MARGIN
        val line = bounds.width() * LINE_HEIGHT
        val lineGap = line * LINE_GAP
        val textWidth = bounds.width() - margin * 2
        var y = bounds.top + margin
        shape.set(bounds.left + margin, y, bounds.left + margin + textWidth * TITLE_WIDTHS[variant], y + line * TITLE_HEIGHT)
        canvas.drawRoundRect(shape, line, line, titlePaint)
        y = shape.bottom + lineGap * 2
        var row = 0
        while (y + line <= bounds.bottom - margin) {
            if (row == FIGURE_ROWS[variant]) {
                val figureHeight = min(textWidth * FIGURE_RATIO, bounds.bottom - margin - y)
                shape.set(bounds.left + margin, y, bounds.right - margin, y + figureHeight)
                canvas.drawRoundRect(shape, line, line, figurePaint)
                y = shape.bottom + lineGap * 2
            } else {
                val short = (row + variant) % PARAGRAPH_LINES == PARAGRAPH_LINES - 1
                val width = if (short) textWidth * SHORT_LINE else textWidth
                shape.set(bounds.left + margin, y, bounds.left + margin + width, y + line)
                canvas.drawRoundRect(shape, line / 2, line / 2, linePaint)
                y += line + lineGap
            }
            row++
        }
    }

    private companion object {
        const val PHONE_ASPECT = 0.52f
        const val PHONE_CORNER = 0.16f
        const val PHONE_BEZEL = 0.06f
        const val PAGE_RATIO = 1.36f
        const val PAGE_GAP = 0.08f
        const val PAGE_CORNER = 0.04f
        const val CONTENT_PADDING = 0.1f
        const val PAIR_GAP = 0.05f
        const val PAGE_MARGIN = 0.12f
        const val LINE_HEIGHT = 0.045f
        const val LINE_GAP = 1.3f
        const val TITLE_HEIGHT = 2f
        const val SHORT_LINE = 0.55f
        const val PARAGRAPH_LINES = 4
        const val FIGURE_RATIO = 0.5f
        val TITLE_WIDTHS = floatArrayOf(0.62f, 0.48f, 0.7f, 0.4f)
        val FIGURE_ROWS = intArrayOf(-1, 3, -1, 6)
    }
}
