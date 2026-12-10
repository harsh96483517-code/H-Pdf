// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

data class RepeatingImageRectangle(
    val left: Int,
    val bottom: Int,
    val right: Int,
    val top: Int,
) {
    fun matches(region: FigureRegion): Boolean =
        abs(region.left - left) <= RepeatingImages.MATCH_TOLERANCE &&
            abs(region.bottom - bottom) <= RepeatingImages.MATCH_TOLERANCE &&
            abs(region.right - right) <= RepeatingImages.MATCH_TOLERANCE &&
            abs(region.top - top) <= RepeatingImages.MATCH_TOLERANCE

    companion object {
        fun of(region: FigureRegion) = RepeatingImageRectangle(
            region.left.roundToInt(),
            region.bottom.roundToInt(),
            region.right.roundToInt(),
            region.top.roundToInt(),
        )
    }
}

class RepeatingImages(val rectangles: List<RepeatingImageRectangle>) {

    val isEmpty: Boolean
        get() = rectangles.isEmpty()

    fun matches(region: FigureRegion): Boolean = rectangles.any { it.matches(region) }

    companion object {
        const val MIN_PAGES = 3
        const val MATCH_TOLERANCE = 2f
        const val BAND_FRACTION = 0.15f
        val NONE = RepeatingImages(emptyList())

        fun inPageBand(region: FigureRegion, regions: PageObjectRegions, quarterTurns: Int = 0): Boolean {
            val box = FloatArray(4)
            val crop = FloatArray(4)
            StructuredPageTurn.turnBox(quarterTurns, region.left, region.bottom, region.right, region.top, box)
            StructuredPageTurn.turnBox(quarterTurns, regions.cropLeft, regions.cropBottom, regions.cropRight, regions.cropTop, crop)
            val depth = BAND_FRACTION * (crop[3] - crop[1])
            return box[1] >= crop[3] - depth || box[3] <= crop[1] + depth
        }

        fun find(sampledPages: List<Set<RepeatingImageRectangle>>): RepeatingImages {
            if (sampledPages.size < MIN_PAGES) return NONE
            val threshold = max(MIN_PAGES, (sampledPages.size + 1) / 2)
            val pagesByRectangle = HashMap<RepeatingImageRectangle, Int>()
            for (page in sampledPages) {
                for (rectangle in page) pagesByRectangle[rectangle] = (pagesByRectangle[rectangle] ?: 0) + 1
            }
            val repeating = pagesByRectangle.filterValues { it >= threshold }.keys
                .sortedWith(compareByDescending<RepeatingImageRectangle> { it.top }.thenBy { it.left }.thenBy { it.bottom }.thenBy { it.right })
            return if (repeating.isEmpty()) NONE else RepeatingImages(repeating)
        }
    }
}
