// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics

class StructuredPageMetricsBuilder {

    private val left = ArrayList<Float>()
    private val bottom = ArrayList<Float>()
    private val right = ArrayList<Float>()
    private val top = ArrayList<Float>()
    private val fontSize = ArrayList<Float>()
    private val fontWeight = ArrayList<Int>()
    private val codePoint = ArrayList<Int>()
    private val angleRadians = ArrayList<Float>()
    private val fontFlags = ArrayList<Int>()
    private val effectiveFontSize = ArrayList<Float>()
    private val fontNameIndex = ArrayList<Int>()
    private val fontNames = ArrayList<String>()

    fun char(
        codePoint: Int,
        left: Float = 0f,
        bottom: Float = 0f,
        right: Float = 0f,
        top: Float = 0f,
        fontSize: Float = 0f,
        fontWeight: Int = 400,
        angleRadians: Float = 0f,
        fontFlags: Int = 0,
        fontName: String? = null,
        effectiveFontSize: Float = 0f,
    ): StructuredPageMetricsBuilder {
        this.left.add(left)
        this.bottom.add(bottom)
        this.right.add(right)
        this.top.add(top)
        this.fontSize.add(fontSize)
        this.fontWeight.add(fontWeight)
        this.codePoint.add(codePoint)
        this.angleRadians.add(angleRadians)
        this.fontFlags.add(fontFlags)
        this.effectiveFontSize.add(effectiveFontSize)
        this.fontNameIndex.add(fontName?.let(::nameIndex) ?: PageCharMetrics.NO_FONT_NAME)
        return this
    }

    private fun nameIndex(name: String): Int {
        val existing = fontNames.indexOf(name)
        if (existing >= 0) return existing
        fontNames.add(name)
        return fontNames.size - 1
    }

    fun lineBreak(): StructuredPageMetricsBuilder {
        char(0x0D)
        char(0x0A)
        return this
    }

    fun line(
        x: Float,
        baseline: Float,
        size: Float = 10f,
        weight: Int = 400,
        flags: Int = 0,
        angle: Float = 0f,
        rightToLeft: Boolean = false,
        fontName: String? = null,
        effectiveSize: Float = 0f,
        content: LineScope.() -> Unit,
    ): StructuredPageMetricsBuilder {
        if (codePoint.isNotEmpty()) lineBreak()
        LineScope(x, baseline, size, weight, flags, angle, rightToLeft, fontName, effectiveSize).content()
        return this
    }

    fun textLine(
        text: String,
        x: Float,
        baseline: Float,
        size: Float = 10f,
        weight: Int = 400,
        flags: Int = 0,
        angle: Float = 0f,
        rightToLeft: Boolean = false,
        fontName: String? = null,
        effectiveSize: Float = 0f,
    ): StructuredPageMetricsBuilder {
        return line(x, baseline, size, weight, flags, angle, rightToLeft, fontName, effectiveSize) { text(text) }
    }

    fun build(): PageCharMetrics {
        return PageCharMetrics(
            codePoint.size,
            left.toFloatArray(),
            bottom.toFloatArray(),
            right.toFloatArray(),
            top.toFloatArray(),
            fontSize.toFloatArray(),
            fontWeight.toIntArray(),
            codePoint.toIntArray(),
            angleRadians.toFloatArray(),
            fontFlags.toIntArray(),
            effectiveFontSize.toFloatArray(),
            fontNameIndex.toIntArray(),
            fontNames.toTypedArray(),
        )
    }

    inner class LineScope(
        private var cursor: Float,
        private val baseline: Float,
        private val size: Float,
        private val weight: Int,
        private val flags: Int,
        private val angle: Float,
        private val rightToLeft: Boolean,
        private val fontName: String?,
        private val effectiveSize: Float,
    ) {
        fun moveTo(x: Float) {
            cursor = x
        }

        fun text(
            text: String,
            size: Float = this.size,
            weight: Int = this.weight,
            flags: Int = this.flags,
            rise: Float = 0f,
            charWidth: Float = size * CHAR_WIDTH_FACTOR,
            fontName: String? = this.fontName,
            effectiveSize: Float = this.effectiveSize,
            charWidths: ((Int) -> Float)? = null,
            rawFontSize: Float = size,
        ) {
            var offset = 0
            while (offset < text.length) {
                val value = text.codePointAt(offset)
                offset += Character.charCount(value)
                val width = charWidths?.invoke(value) ?: charWidth
                val start = if (rightToLeft) cursor - width else cursor
                val end = if (rightToLeft) cursor else cursor + width
                char(
                    codePoint = value,
                    left = start,
                    bottom = baseline + rise,
                    right = end,
                    top = baseline + rise + size,
                    fontSize = rawFontSize,
                    fontWeight = weight,
                    angleRadians = angle,
                    fontFlags = flags,
                    fontName = fontName,
                    effectiveFontSize = effectiveSize,
                )
                cursor = if (rightToLeft) start else end
            }
        }
    }

    companion object {
        const val CHAR_WIDTH_FACTOR = 0.5f
    }
}
