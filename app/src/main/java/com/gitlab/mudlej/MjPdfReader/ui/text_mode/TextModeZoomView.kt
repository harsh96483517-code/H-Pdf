// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class TextModeZoomView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var bitmap: Bitmap? = null
        private set

    var scale = 1f
        private set
    private var translateX = 0f
    private var translateY = 0f
    private val baseRect = RectF()
    private val displayedRect = RectF()
    private val drawMatrix = Matrix()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val backingPaint = Paint().apply { color = Color.WHITE }
    private val scroller = OverScroller(context)
    private var animator: ValueAnimator? = null
    private var lastFlingX = 0
    private var lastFlingY = 0
    private var pendingState: FloatArray? = null

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoomBy(detector.scaleFactor, detector.focusX, detector.focusY)
                return true
            }
        },
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: MotionEvent): Boolean = true

            override fun onScroll(first: MotionEvent?, event: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                if (scaleDetector.isInProgress) return true
                translateX -= distanceX
                translateY -= distanceY
                clampAndInvalidate()
                return true
            }

            override fun onFling(first: MotionEvent?, event: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                startFling(velocityX, velocityY)
                return true
            }

            override fun onDoubleTap(event: MotionEvent): Boolean {
                val target = if (scale > 1.05f) 1f else DOUBLE_TAP_SCALE
                animateZoomTo(target, event.x, event.y)
                return true
            }
        },
    )

    init {
        isClickable = true
        isFocusable = true
    }

    fun setBitmap(newBitmap: Bitmap) {
        bitmap = newBitmap
        updateBaseRect()
        applyPendingState()
        clampAndInvalidate()
    }

    fun saveState(): FloatArray {
        if (bitmap == null || displayedRect.width() <= 0f || displayedRect.height() <= 0f) {
            return pendingState ?: floatArrayOf(1f, 0.5f, 0.5f)
        }
        val centerX = (width / 2f - displayedRect.left) / displayedRect.width()
        val centerY = (height / 2f - displayedRect.top) / displayedRect.height()
        return floatArrayOf(scale, centerX, centerY)
    }

    fun restoreState(state: FloatArray?) {
        if (state == null || state.size < 3) return
        pendingState = state
        applyPendingState()
        clampAndInvalidate()
    }

    override fun onSizeChanged(newWidth: Int, newHeight: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(newWidth, newHeight, oldWidth, oldHeight)
        updateBaseRect()
        applyPendingState()
        clampAndInvalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            scroller.forceFinished(true)
            animator?.cancel()
        }
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            performClick()
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val current = bitmap ?: return
        if (current.isRecycled || displayedRect.isEmpty) return
        canvas.drawRect(displayedRect, backingPaint)
        drawMatrix.setScale(displayedRect.width() / current.width, displayedRect.height() / current.height)
        drawMatrix.postTranslate(displayedRect.left, displayedRect.top)
        canvas.drawBitmap(current, drawMatrix, bitmapPaint)
    }

    override fun computeScroll() {
        if (!scroller.computeScrollOffset()) return
        translateX += scroller.currX - lastFlingX
        translateY += scroller.currY - lastFlingY
        lastFlingX = scroller.currX
        lastFlingY = scroller.currY
        clampAndInvalidate()
        postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        scroller.forceFinished(true)
        super.onDetachedFromWindow()
    }

    private fun updateBaseRect() {
        val current = bitmap
        if (current == null || width <= 0 || height <= 0) {
            baseRect.setEmpty()
            return
        }
        val fit = min(width.toFloat() / current.width, height.toFloat() / current.height)
        val fittedWidth = current.width * fit
        val fittedHeight = current.height * fit
        val left = (width - fittedWidth) / 2f
        val top = (height - fittedHeight) / 2f
        baseRect.set(left, top, left + fittedWidth, top + fittedHeight)
    }

    private fun applyPendingState() {
        val state = pendingState ?: return
        if (baseRect.isEmpty) return
        pendingState = null
        scale = state[0].coerceIn(1f, MAX_SCALE)
        val displayedWidth = baseRect.width() * scale
        val displayedHeight = baseRect.height() * scale
        translateX = width / 2f - state[1] * displayedWidth - baseRect.left * scale
        translateY = height / 2f - state[2] * displayedHeight - baseRect.top * scale
    }

    private fun zoomBy(factor: Float, focusX: Float, focusY: Float) {
        val target = (scale * factor).coerceIn(1f, MAX_SCALE)
        val applied = target / scale
        translateX = focusX - (focusX - translateX) * applied
        translateY = focusY - (focusY - translateY) * applied
        scale = target
        clampAndInvalidate()
    }

    private fun animateZoomTo(target: Float, focusX: Float, focusY: Float) {
        animator?.cancel()
        scroller.forceFinished(true)
        val start = scale
        animator = ValueAnimator.ofFloat(start, target).apply {
            duration = ZOOM_ANIMATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { animation ->
                val value = animation.animatedValue as Float
                zoomBy(value / scale, focusX, focusY)
            }
            start()
        }
    }

    private fun startFling(velocityX: Float, velocityY: Float) {
        if (displayedRect.isEmpty) return
        val minX = min(0f, width - displayedRect.width()).roundToInt()
        val minY = min(0f, height - displayedRect.height()).roundToInt()
        val startX = displayedRect.left.roundToInt()
        val startY = displayedRect.top.roundToInt()
        lastFlingX = startX
        lastFlingY = startY
        scroller.fling(
            startX, startY, velocityX.roundToInt(), velocityY.roundToInt(),
            minX, max(minX, 0), minY, max(minY, 0),
        )
        postInvalidateOnAnimation()
    }

    private fun clampAndInvalidate() {
        if (baseRect.isEmpty) {
            displayedRect.setEmpty()
            invalidate()
            return
        }
        val displayedWidth = baseRect.width() * scale
        val displayedHeight = baseRect.height() * scale
        translateX = clampTranslation(translateX, baseRect.left * scale, displayedWidth, width.toFloat())
        translateY = clampTranslation(translateY, baseRect.top * scale, displayedHeight, height.toFloat())
        val left = baseRect.left * scale + translateX
        val top = baseRect.top * scale + translateY
        displayedRect.set(left, top, left + displayedWidth, top + displayedHeight)
        invalidate()
    }

    private fun clampTranslation(translation: Float, scaledStart: Float, displayedSize: Float, viewSize: Float): Float {
        if (displayedSize <= viewSize) return (viewSize - displayedSize) / 2f - scaledStart
        val start = scaledStart + translation
        val clampedStart = start.coerceIn(viewSize - displayedSize, 0f)
        return clampedStart - scaledStart
    }

    companion object {
        const val MAX_SCALE = 8f
        const val DOUBLE_TAP_SCALE = 2.5f
        private const val ZOOM_ANIMATION_MS = 220L
    }
}
