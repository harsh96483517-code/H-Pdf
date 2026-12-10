// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.pdf

import kotlin.math.abs
import kotlin.math.sin

class PageCharMetrics(
    val count: Int,
    val left: FloatArray,
    val bottom: FloatArray,
    val right: FloatArray,
    val top: FloatArray,
    val fontSize: FloatArray,
    val fontWeight: IntArray,
    val codePoint: IntArray,
    val angleRadians: FloatArray,
    val fontFlags: IntArray,
    val effectiveFontSize: FloatArray = FloatArray(count),
    val fontNameIndex: IntArray = IntArray(count) { NO_FONT_NAME },
    val fontNames: Array<String> = emptyArray(),
    val headingTagLevel: IntArray = IntArray(count),
) {
    fun fontNameAt(index: Int): String? {
        val nameIndex = fontNameIndex.getOrElse(index) { NO_FONT_NAME }
        return fontNames.getOrNull(nameIndex)
    }

    fun effectiveFontSizeOrGlyphHeight(index: Int): Float {
        val effective = effectiveFontSize.getOrElse(index) { 0f }
        if (effective > 0f && effective.isFinite()) return effective
        val height = abs(top[index] - bottom[index])
        val width = abs(right[index] - left[index])
        val angle = angleRadians[index]
        val glyphHeight = if (angle.isFinite() && abs(sin(angle)) > SIDEWAYS_SINE) width else height
        return if (glyphHeight.isFinite()) glyphHeight else 0f
    }

    companion object {
        const val VALUES_PER_CHAR = 12
        const val NO_FONT_NAME = -1
        const val MAX_HEADING_TAG_LEVEL = 6
        private const val FONT_VALUES_PER_CHAR = 11
        private const val LEGACY_VALUES_PER_CHAR = 9
        private const val SIDEWAYS_SINE = 0.7071f

        fun fromRawWithHeadingTags(values: DoubleArray, fontNames: Array<String>): PageCharMetrics? =
            parse(values, VALUES_PER_CHAR, fontNames)

        fun fromRaw(values: DoubleArray, fontNames: Array<String>): PageCharMetrics? =
            parse(values, FONT_VALUES_PER_CHAR, fontNames)

        fun fromRaw(values: DoubleArray): PageCharMetrics? =
            parse(values, LEGACY_VALUES_PER_CHAR, emptyArray())

        private fun parse(values: DoubleArray, stride: Int, fontNames: Array<String>): PageCharMetrics? {
            if (values.isEmpty() || values.size % stride != 0) return null

            val count = values.size / stride
            val left = FloatArray(count)
            val bottom = FloatArray(count)
            val right = FloatArray(count)
            val top = FloatArray(count)
            val fontSize = FloatArray(count)
            val fontWeight = IntArray(count)
            val codePoint = IntArray(count)
            val angleRadians = FloatArray(count)
            val fontFlags = IntArray(count)
            val effectiveFontSize = FloatArray(count)
            val fontNameIndex = IntArray(count) { NO_FONT_NAME }
            val headingTagLevel = IntArray(count)
            val hasFontFields = stride >= FONT_VALUES_PER_CHAR
            val hasHeadingTags = stride >= VALUES_PER_CHAR
            for (i in 0 until count) {
                val base = i * stride
                left[i] = values[base].toFloat()
                bottom[i] = values[base + 1].toFloat()
                right[i] = values[base + 2].toFloat()
                top[i] = values[base + 3].toFloat()
                fontSize[i] = values[base + 4].toFloat()
                fontWeight[i] = values[base + 5].toInt()
                codePoint[i] = values[base + 6].toInt()
                angleRadians[i] = values[base + 7].toFloat()
                fontFlags[i] = values[base + 8].toInt()
                if (hasFontFields) {
                    effectiveFontSize[i] = positiveOrZero(values[base + 9])
                    fontNameIndex[i] = nameIndexOrNone(values[base + 10], fontNames.size)
                }
                if (hasHeadingTags) {
                    headingTagLevel[i] = headingTagLevelOrNone(values[base + 11])
                }
            }
            return PageCharMetrics(
                count, left, bottom, right, top, fontSize, fontWeight, codePoint, angleRadians, fontFlags,
                effectiveFontSize, fontNameIndex, fontNames, headingTagLevel,
            )
        }

        private fun headingTagLevelOrNone(value: Double): Int {
            if (value.isNaN()) return 0
            val level = value.toInt()
            return if (level in 1..MAX_HEADING_TAG_LEVEL) level else 0
        }

        private fun positiveOrZero(value: Double): Float {
            val size = value.toFloat()
            return if (size.isFinite() && size > 0f) size else 0f
        }

        private fun nameIndexOrNone(value: Double, nameCount: Int): Int {
            if (value.isNaN()) return NO_FONT_NAME
            val index = value.toInt()
            return if (index in 0 until nameCount) index else NO_FONT_NAME
        }
    }
}
