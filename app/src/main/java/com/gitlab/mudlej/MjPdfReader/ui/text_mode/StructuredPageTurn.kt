// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class StructuredPageTurn private constructor(
    val quarterTurns: Int,
    private val angleQuarters: Int,
) {

    fun metrics(metrics: PageCharMetrics): PageCharMetrics {
        val count = metrics.count
        val left = FloatArray(count)
        val bottom = FloatArray(count)
        val right = FloatArray(count)
        val top = FloatArray(count)
        val angles = FloatArray(count)
        val box = FloatArray(4)
        for (i in 0 until count) {
            turnBox(quarterTurns, metrics.left[i], metrics.bottom[i], metrics.right[i], metrics.top[i], box)
            left[i] = box[0]
            bottom[i] = box[1]
            right[i] = box[2]
            top[i] = box[3]
            angles[i] = uprightAngle(metrics.angleRadians[i])
        }
        return PageCharMetrics(
            count, left, bottom, right, top, metrics.fontSize, metrics.fontWeight, metrics.codePoint, angles,
            metrics.fontFlags, metrics.effectiveFontSize, metrics.fontNameIndex, metrics.fontNames, metrics.headingTagLevel,
        )
    }

    fun regions(regions: PageObjectRegions): PageObjectRegions {
        val count = regions.count
        val left = FloatArray(count)
        val bottom = FloatArray(count)
        val right = FloatArray(count)
        val top = FloatArray(count)
        val box = FloatArray(4)
        for (i in 0 until count) {
            turnBox(quarterTurns, regions.left[i], regions.bottom[i], regions.right[i], regions.top[i], box)
            left[i] = box[0]
            bottom[i] = box[1]
            right[i] = box[2]
            top[i] = box[3]
        }
        turnBox(quarterTurns, regions.cropLeft, regions.cropBottom, regions.cropRight, regions.cropTop, box)
        val sideways = quarterTurns % 2 == 1
        return PageObjectRegions(
            left, bottom, right, top, regions.kind,
            if (sideways) regions.pageHeight else regions.pageWidth,
            if (sideways) regions.pageWidth else regions.pageHeight,
            box[0], box[1], box[2], box[3], regions.pageRotation, regions.truncated,
        )
    }

    fun profile(profile: DocumentTextProfile?): DocumentTextProfile? {
        if (profile == null || profile.repeatingImages.isEmpty || quarterTurns == 0) return profile
        val box = FloatArray(4)
        val turned = profile.repeatingImages.rectangles.map { rectangle ->
            turnBox(
                quarterTurns, rectangle.left.toFloat(), rectangle.bottom.toFloat(), rectangle.right.toFloat(),
                rectangle.top.toFloat(), box,
            )
            RepeatingImageRectangle(box[0].roundToInt(), box[1].roundToInt(), box[2].roundToInt(), box[3].roundToInt())
        }
        return DocumentTextProfile(
            profile.bodySize, profile.bodyBold, profile.monoDominant, profile.sampledCharCount, profile.outlineByPage,
            profile.sampledPages, profile.pageCount, profile.repeatingLines, RepeatingImages(turned),
        )
    }

    fun restoreFigures(page: StructuredPage, original: PageObjectRegions?): StructuredPage {
        if (original == null || page.blocks.none { it is StructuredBlock.Figure }) return page
        val back = (4 - quarterTurns) % 4
        val box = FloatArray(4)
        val blocks = page.blocks.map { block ->
            if (block !is StructuredBlock.Figure) return@map block
            turnBox(back, block.left, block.bottom, block.right, block.top, box)
            block.copy(
                left = box[0], bottom = box[1], right = box[2], top = box[3],
                pageWidth = original.pageWidth, pageHeight = original.pageHeight,
                cropLeft = original.cropLeft, cropBottom = original.cropBottom, pageRotation = original.pageRotation,
            )
        }
        return StructuredPage(blocks, page.blockSeparator)
    }

    private fun uprightAngle(angle: Float): Float {
        if (!angle.isFinite()) return angle
        var turned = angle - angleQuarters * QUARTER
        while (turned > PI.toFloat()) turned -= FULL
        while (turned <= -PI.toFloat()) turned += FULL
        return if (abs(turned) <= ANGLE_TOLERANCE) 0f else turned
    }

    companion object {
        const val ANGLE_TOLERANCE = 0.0873f
        const val DOMINANT_FRACTION = 0.8f
        private const val QUARTER = (PI / 2).toFloat()
        private const val FULL = (2 * PI).toFloat()
        private const val NEIGHBOUR_REACH = 3f
        private const val NEIGHBOUR_MIN_STEP = 0.1f

        fun detect(metrics: PageCharMetrics): StructuredPageTurn? {
            val quarters = IntArray(metrics.count) { -1 }
            val counts = IntArray(4)
            var printable = 0
            var rightToLeft = 0
            var leftToRight = 0
            for (i in 0 until metrics.count) {
                if (!isPrintable(metrics, i)) continue
                printable++
                val quarter = quarterOf(metrics.angleRadians[i])
                quarters[i] = quarter
                if (quarter >= 0) counts[quarter]++
                val codePoint = metrics.codePoint[i]
                if (Character.isLetter(codePoint)) {
                    if (isRightToLeft(codePoint)) rightToLeft++ else leftToRight++
                }
            }
            if (printable == 0) return null
            val dominant = counts.indices.maxByOrNull { counts[it] } ?: return null
            if (dominant == 0 || counts[dominant] < DOMINANT_FRACTION * printable) return null
            val byAngle = (4 - dominant) % 4
            val measured = measuredTurn(metrics, quarters, dominant) ?: return StructuredPageTurn(byAngle, dominant)
            return when (measured) {
                byAngle -> StructuredPageTurn(byAngle, dominant)
                (byAngle + 2) % 4 -> StructuredPageTurn(if (rightToLeft > leftToRight) byAngle else measured, dominant)
                else -> null
            }
        }

        fun turnBox(quarterTurns: Int, left: Float, bottom: Float, right: Float, top: Float, into: FloatArray) {
            val x1 = min(left, right)
            val x2 = max(left, right)
            val y1 = min(bottom, top)
            val y2 = max(bottom, top)
            when (((quarterTurns % 4) + 4) % 4) {
                1 -> set(into, y1, -x2, y2, -x1)
                2 -> set(into, -x2, -y2, -x1, -y1)
                3 -> set(into, -y2, x1, -y1, x2)
                else -> set(into, x1, y1, x2, y2)
            }
        }

        private fun set(into: FloatArray, left: Float, bottom: Float, right: Float, top: Float) {
            into[0] = left + 0f
            into[1] = bottom + 0f
            into[2] = right + 0f
            into[3] = top + 0f
        }

        private fun measuredTurn(metrics: PageCharMetrics, quarters: IntArray, dominant: Int): Int? {
            val votes = IntArray(4)
            var previous = -1
            for (i in 0 until metrics.count) {
                val codePoint = metrics.codePoint[i]
                if (codePoint == 0x0A || codePoint == 0x0D || codePoint == 0xFFFE || codePoint == 0x02) {
                    previous = -1
                    continue
                }
                if (quarters[i] != dominant) {
                    if (quarters[i] == -1 && isPrintable(metrics, i)) previous = -1
                    continue
                }
                if (previous >= 0) vote(metrics, previous, i)?.let { votes[it]++ }
                previous = i
            }
            val best = votes.indices.maxByOrNull { votes[it] } ?: return null
            return if (votes[best] == 0) null else best
        }

        private fun vote(metrics: PageCharMetrics, from: Int, to: Int): Int? {
            val dx = (metrics.left[to] + metrics.right[to]) / 2f - (metrics.left[from] + metrics.right[from]) / 2f
            val dy = (metrics.bottom[to] + metrics.top[to]) / 2f - (metrics.bottom[from] + metrics.top[from]) / 2f
            val size = max(metrics.right[from] - metrics.left[from], metrics.top[from] - metrics.bottom[from])
            val step = max(abs(dx), abs(dy))
            if (size <= 0f || step < NEIGHBOUR_MIN_STEP * size || step > NEIGHBOUR_REACH * size) return null
            return if (abs(dx) >= abs(dy)) {
                if (dx > 0f) 0 else 2
            } else {
                if (dy > 0f) 1 else 3
            }
        }

        private fun quarterOf(angle: Float): Int {
            if (!angle.isFinite()) return -1
            val turns = angle / QUARTER
            val nearest = turns.roundToInt()
            if (abs(angle - nearest * QUARTER) > ANGLE_TOLERANCE) return -1
            return ((nearest % 4) + 4) % 4
        }

        private fun isPrintable(metrics: PageCharMetrics, index: Int): Boolean {
            if (metrics.codePoint[index] < 0x21) return false
            return metrics.right[index] - metrics.left[index] > 0f && metrics.top[index] - metrics.bottom[index] > 0f
        }

        private fun isRightToLeft(codePoint: Int): Boolean {
            return codePoint in 0x0590..0x08FF || codePoint in 0xFB1D..0xFDFF || codePoint in 0xFE70..0xFEFF
        }
    }
}
