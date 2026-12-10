// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.pdf

class PageObjectRegions(
    val left: FloatArray,
    val bottom: FloatArray,
    val right: FloatArray,
    val top: FloatArray,
    val kind: IntArray,
    val pageWidth: Float,
    val pageHeight: Float,
    val cropLeft: Float = 0f,
    val cropBottom: Float = 0f,
    val cropRight: Float = pageWidth,
    val cropTop: Float = pageHeight,
    val pageRotation: Int = 0,
    val truncated: Boolean = false,
) {
    val count: Int get() = kind.size

    companion object {
        const val VALUES_PER_OBJECT = 5
        const val KIND_IMAGE = 1
        const val KIND_PATH = 2
        const val MAX_RENDER_SIDE_PX = 4096
        const val MAX_RENDER_PIXELS = 16_000_000L

        fun fromRaw(
            raw: DoubleArray,
            pageWidth: Float,
            pageHeight: Float,
            cropLeft: Float = 0f,
            cropBottom: Float = 0f,
            cropRight: Float = pageWidth,
            cropTop: Float = pageHeight,
            pageRotation: Int = 0,
            truncated: Boolean = false,
        ): PageObjectRegions {
            val count = raw.size / VALUES_PER_OBJECT
            val left = FloatArray(count)
            val bottom = FloatArray(count)
            val right = FloatArray(count)
            val top = FloatArray(count)
            val kind = IntArray(count)
            for (index in 0 until count) {
                val base = index * VALUES_PER_OBJECT
                left[index] = raw[base].toFloat()
                bottom[index] = raw[base + 1].toFloat()
                right[index] = raw[base + 2].toFloat()
                top[index] = raw[base + 3].toFloat()
                kind[index] = raw[base + 4].toInt()
            }
            return PageObjectRegions(
                left, bottom, right, top, kind, pageWidth, pageHeight, cropLeft, cropBottom, cropRight, cropTop,
                normalizedRotation(pageRotation), truncated,
            )
        }

        fun fromPageGeometry(raw: DoubleArray, geometry: FloatArray, truncated: Boolean = false): PageObjectRegions? {
            if (geometry.size < 5) return null
            val cropLeft = geometry[0]
            val cropBottom = geometry[1]
            val cropRight = geometry[2]
            val cropTop = geometry[3]
            if (!cropLeft.isFinite() || !cropBottom.isFinite() || !cropRight.isFinite() || !cropTop.isFinite() ||
                cropRight <= cropLeft || cropTop <= cropBottom
            ) {
                return null
            }
            val rotation = geometry[4]
            return fromRaw(
                raw, cropRight - cropLeft, cropTop - cropBottom, cropLeft, cropBottom, cropRight, cropTop,
                if (rotation.isFinite()) rotation.toInt() else 0, truncated,
            )
        }

        fun normalizedRotation(quarterTurns: Int): Int = ((quarterTurns % 4) + 4) % 4

        fun isRenderableSize(widthPx: Int, heightPx: Int): Boolean {
            return widthPx in 1..MAX_RENDER_SIDE_PX && heightPx in 1..MAX_RENDER_SIDE_PX &&
                widthPx.toLong() * heightPx.toLong() <= MAX_RENDER_PIXELS
        }

        fun isRenderableRegion(left: Float, bottom: Float, right: Float, top: Float): Boolean {
            return left.isFinite() && bottom.isFinite() && right.isFinite() && top.isFinite() &&
                right > left && top > bottom
        }
    }
}
