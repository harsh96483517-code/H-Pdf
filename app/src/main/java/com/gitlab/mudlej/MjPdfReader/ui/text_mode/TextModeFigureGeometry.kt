// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class TextModeFigureSize(val widthPx: Int, val heightPx: Int)

data class TextModeFigureSlot(val top: Int, val bottom: Int, val bytes: Long)

object TextModeFigureGeometry {

    const val MAX_UPSCALE = 2f
    const val MAX_VIEWPORT_HEIGHT_FRACTION = 0.8f
    const val VIEWER_SCREEN_WIDTHS = 3
    const val CACHE_HEAP_FRACTION = 8
    const val CACHE_MAX_BYTES = 48 * 1024 * 1024
    const val BYTES_PER_PIXEL = 4L
    private const val VIEWER_HEAP_FRACTION = 4L
    const val CACHE_SHARE_PER_FIGURE = 4

    fun displayedWidth(region: TextModeFigureSpanMarker): Float {
        val width = region.right - region.left
        val height = region.top - region.bottom
        return if (isQuarterTurned(region.pageRotation)) height else width
    }

    fun displayedHeight(region: TextModeFigureSpanMarker): Float {
        val width = region.right - region.left
        val height = region.top - region.bottom
        return if (isQuarterTurned(region.pageRotation)) width else height
    }

    fun isQuarterTurned(pageRotation: Int): Boolean = PageObjectRegions.normalizedRotation(pageRotation) % 2 == 1

    fun inlineSize(
        displayedWidthPoints: Float,
        displayedHeightPoints: Float,
        contentWidthPx: Int,
        viewportHeightPx: Int,
        density: Float,
    ): TextModeFigureSize {
        if (!(displayedWidthPoints > 0f) || !(displayedHeightPoints > 0f) || contentWidthPx <= 0) {
            return TextModeFigureSize(max(contentWidthPx, 1), 1)
        }
        val aspect = displayedHeightPoints / displayedWidthPoints
        var width = min(contentWidthPx.toFloat(), displayedWidthPoints * MAX_UPSCALE * max(density, 0f))
        if (!(width >= 1f)) width = 1f
        var height = width * aspect
        val maxHeight = viewportHeightPx * MAX_VIEWPORT_HEIGHT_FRACTION
        if (maxHeight >= 1f && height > maxHeight) {
            height = maxHeight
            width = height / aspect
        }
        return TextModeFigureSize(
            floor(width).toInt().coerceIn(1, max(contentWidthPx, 1)),
            floor(height).toInt().coerceAtLeast(1),
        )
    }

    fun viewerRenderSize(
        displayedWidthPoints: Float,
        displayedHeightPoints: Float,
        screenWidthPx: Int,
        screenWidths: Int,
        maxMemoryBytes: Long,
    ): TextModeFigureSize? {
        if (!(displayedWidthPoints > 0f) || !(displayedHeightPoints > 0f) || screenWidthPx <= 0 || screenWidths <= 0) {
            return null
        }
        val aspect = displayedHeightPoints / displayedWidthPoints
        var width = screenWidthPx.toDouble() * screenWidths
        var height = width * aspect
        val side = PageObjectRegions.MAX_RENDER_SIDE_PX.toDouble()
        if (width > side) {
            height *= side / width
            width = side
        }
        if (height > side) {
            width *= side / height
            height = side
        }
        val pixelLimit = min(PageObjectRegions.MAX_RENDER_PIXELS, maxMemoryBytes / VIEWER_HEAP_FRACTION / BYTES_PER_PIXEL)
            .toDouble()
        if (width * height > pixelLimit) {
            val scale = sqrt(pixelLimit / (width * height))
            width *= scale
            height *= scale
        }
        val size = TextModeFigureSize(floor(width).toInt().coerceAtLeast(1), floor(height).toInt().coerceAtLeast(1))
        return if (PageObjectRegions.isRenderableSize(size.widthPx, size.heightPx)) size else null
    }

    fun renderSizeWithin(widthPx: Int, heightPx: Int, cacheMaxBytes: Int): TextModeFigureSize {
        val width = widthPx.coerceAtLeast(1).toDouble()
        val height = heightPx.coerceAtLeast(1).toDouble()
        val side = PageObjectRegions.MAX_RENDER_SIDE_PX.toDouble()
        val byteLimit = cacheMaxBytes.toDouble() / CACHE_SHARE_PER_FIGURE
        val pixelLimit = min(PageObjectRegions.MAX_RENDER_PIXELS.toDouble(), byteLimit / BYTES_PER_PIXEL)
        var scale = min(1.0, min(side / width, side / height))
        if (width * height * scale * scale > pixelLimit) scale = sqrt(max(pixelLimit, 1.0) / (width * height))
        if (scale >= 1.0) return TextModeFigureSize(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1))
        return TextModeFigureSize(
            floor(width * scale).toInt().coerceAtLeast(1),
            floor(height * scale).toInt().coerceAtLeast(1),
        )
    }

    fun chooseFigures(
        slots: List<TextModeFigureSlot>,
        viewportTop: Int,
        viewportBottom: Int,
        prefetchPx: Int,
        budgetBytes: Long,
    ): List<Int> {
        fun distance(slot: TextModeFigureSlot): Int = when {
            slot.bottom <= viewportTop -> viewportTop - slot.bottom
            slot.top >= viewportBottom -> slot.top - viewportBottom
            else -> 0
        }
        val order = slots.indices
            .filter { distance(slots[it]) <= prefetchPx }
            .sortedWith(compareBy({ distance(slots[it]) }, { slots[it].top }))
        val chosen = ArrayList<Int>(order.size)
        var bytes = 0L
        for (index in order) {
            val next = bytes + slots[index].bytes.coerceAtLeast(0L)
            if (next > budgetBytes) break
            bytes = next
            chosen.add(index)
        }
        return chosen
    }

    fun cacheMaxBytes(maxMemoryBytes: Long): Int {
        return min(maxMemoryBytes / CACHE_HEAP_FRACTION, CACHE_MAX_BYTES.toLong()).coerceAtLeast(1L).toInt()
    }

    fun stripFigures(text: String): String {
        val replacement = StructuredBlock.Figure.OBJECT_REPLACEMENT
        if (!text.contains(replacement)) return text
        val builder = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            if (!text.startsWith(replacement, index)) {
                builder.append(text[index])
                index++
                continue
            }
            index += replacement.length
            var next = index
            while (next < text.length && text[next] == '\n') next++
            val followedByBreak = next > index
            val precededByBreak = builder.isNotEmpty() && builder[builder.length - 1] == '\n'
            if (followedByBreak && (precededByBreak || builder.isEmpty())) {
                index = next
            }
        }
        if (text.trimEnd('\n').endsWith(replacement)) {
            while (builder.isNotEmpty() && builder[builder.length - 1] == '\n') builder.setLength(builder.length - 1)
        }
        return builder.toString()
    }
}
