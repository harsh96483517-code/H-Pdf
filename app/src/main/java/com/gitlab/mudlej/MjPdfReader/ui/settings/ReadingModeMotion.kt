// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import com.gitlab.mudlej.MjPdfReader.data.ReadingMode
import kotlin.math.floor

internal object ReadingModeMotion {

    const val CYCLE_PAGES = 4
    const val PAGE_VARIANTS = 4

    private const val SCROLL_LOOP_MS = 2_400L
    private const val SNAP_LOOP_MS = 2_400L
    private const val SNAP_START = 0.78f
    private const val SCROLL_STILL = 0.35f
    private const val SLIDE_STILL = 0.4f

    fun loopMillis(mode: ReadingMode): Long = when (mode) {
        ReadingMode.CONTINUOUS, ReadingMode.DUAL_PAGE, ReadingMode.HORIZONTAL -> SCROLL_LOOP_MS
        ReadingMode.SINGLE_PAGE -> SNAP_LOOP_MS
    }

    fun position(mode: ReadingMode, value: Float): Float {
        val whole = floor(value)
        val loop = value - whole
        return whole + when (mode) {
            ReadingMode.CONTINUOUS, ReadingMode.DUAL_PAGE, ReadingMode.HORIZONTAL -> loop
            ReadingMode.SINGLE_PAGE -> step(loop, SNAP_START, ::easeOut)
        }
    }

    fun stillPosition(mode: ReadingMode): Float = when (mode) {
        ReadingMode.CONTINUOUS, ReadingMode.DUAL_PAGE -> SCROLL_STILL
        ReadingMode.HORIZONTAL -> SLIDE_STILL
        ReadingMode.SINGLE_PAGE -> 0f
    }

    fun variant(page: Int): Int = Math.floorMod(page, PAGE_VARIANTS)

    private fun step(loop: Float, start: Float, ease: (Float) -> Float): Float {
        if (loop <= start) return 0f
        return ease(((loop - start) / (1f - start)).coerceAtMost(1f))
    }

    private fun easeOut(x: Float): Float {
        val rest = 1f - x
        return 1f - rest * rest * rest
    }
}
