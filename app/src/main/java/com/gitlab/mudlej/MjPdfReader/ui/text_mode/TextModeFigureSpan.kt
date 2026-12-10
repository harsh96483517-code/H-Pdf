// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.text.Layout
import android.text.Spannable
import android.text.Spanned
import android.text.style.AlignmentSpan
import android.text.style.ReplacementSpan
import androidx.annotation.MainThread
import kotlin.math.ceil

data class TextModeFigureKey(
    val pageIndex: Int,
    val left: Float,
    val bottom: Float,
    val right: Float,
    val top: Float,
    val widthPx: Int,
    val heightPx: Int,
)

class TextModeFigureSpan(
    val pageIndex: Int,
    val region: TextModeFigureSpanMarker,
    private val bitmaps: TextModeFigureBitmaps?,
) : ReplacementSpan() {

    var widthPx = 1
        private set
    var heightPx = 1
        private set
    val drawnBounds = RectF()
    var onMissing: (() -> Unit)? = null
    private var cornerRadiusPx = 0f
    private var lineSpacing = 1f
    private val clipPath = Path()

    val key: TextModeFigureKey
        get() = TextModeFigureKey(pageIndex, region.left, region.bottom, region.right, region.top, widthPx, heightPx)

    val bitmapLoaded: Boolean
        get() = bitmaps?.cached(key) != null

    @MainThread
    fun resize(contentWidthPx: Int, viewportHeightPx: Int, density: Float, lineSpacingMultiplier: Float) {
        val size = TextModeFigureGeometry.inlineSize(
            TextModeFigureGeometry.displayedWidth(region),
            TextModeFigureGeometry.displayedHeight(region),
            contentWidthPx,
            viewportHeightPx,
            density,
        )
        widthPx = size.widthPx
        heightPx = size.heightPx
        cornerRadiusPx = CORNER_RADIUS_DP * density
        lineSpacing = if (lineSpacingMultiplier > 0f && lineSpacingMultiplier.isFinite()) lineSpacingMultiplier else 1f
        drawnBounds.setEmpty()
    }

    @MainThread
    fun describe(description: CharSequence) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            contentDescription = description
        }
    }

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) {
            val lastLine = text == null || end >= text.length
            val ascent = if (lastLine) heightPx else ceil(heightPx / lineSpacing).toInt()
            fm.ascent = -ascent
            fm.top = -ascent
            fm.descent = 0
            fm.bottom = 0
        }
        return widthPx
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
        drawnBounds.set(x, top.toFloat(), x + widthPx, (top + heightPx).toFloat())
        val bitmap = bitmaps?.cached(key)
        if (bitmap == null || bitmap.isRecycled) {
            canvas.drawRoundRect(drawnBounds, cornerRadiusPx, cornerRadiusPx, placeholderPaint)
            onMissing?.invoke()
            return
        }
        drawBitmap(canvas, bitmap)
    }

    private fun drawBitmap(canvas: Canvas, bitmap: Bitmap) {
        canvas.drawRoundRect(drawnBounds, cornerRadiusPx, cornerRadiusPx, backingPaint)
        val saved = canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(drawnBounds, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)
        canvas.clipPath(clipPath)
        canvas.drawBitmap(bitmap, null, drawnBounds, bitmapPaint)
        canvas.restoreToCount(saved)
    }

    companion object {
        private const val CORNER_RADIUS_DP = 4f
        private const val PLACEHOLDER_COLOR = 0x33808080

        private val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PLACEHOLDER_COLOR }
        private val backingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        fun install(text: CharSequence, pageIndex: Int, bitmaps: TextModeFigureBitmaps?): CharSequence {
            if (text !is Spannable) return text
            val markers = text.getSpans(0, text.length, TextModeFigureSpanMarker::class.java)
            for (marker in markers) {
                val start = text.getSpanStart(marker)
                val end = text.getSpanEnd(marker)
                text.removeSpan(marker)
                if (start < 0 || end <= start) continue
                text.setSpan(TextModeFigureSpan(pageIndex, marker, bitmaps), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text.setSpan(AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return text
        }

        fun spansIn(text: CharSequence?): Array<TextModeFigureSpan> {
            if (text !is Spanned) return emptyArray()
            return text.getSpans(0, text.length, TextModeFigureSpan::class.java)
                .sortedBy { text.getSpanStart(it) }
                .toTypedArray()
        }
    }
}
