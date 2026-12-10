// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics

class StructuredFontTraits private constructor(
    private val monoNames: BooleanArray,
    private val boldNames: BooleanArray,
    private val italicNames: BooleanArray,
) {
    fun isMono(metrics: PageCharMetrics, index: Int): Boolean {
        val flags = metrics.fontFlags[index]
        if (flags >= 0 && flags and FIXED_PITCH_FLAG != 0) return true
        return nameTrait(monoNames, metrics, index)
    }

    fun isBold(metrics: PageCharMetrics, index: Int): Boolean {
        if (metrics.fontWeight[index] >= BOLD_WEIGHT) return true
        val flags = metrics.fontFlags[index]
        if (flags >= 0 && flags and FORCE_BOLD_FLAG != 0) return true
        return nameTrait(boldNames, metrics, index)
    }

    fun isItalic(metrics: PageCharMetrics, index: Int): Boolean {
        val flags = metrics.fontFlags[index]
        if (flags >= 0 && flags and ITALIC_FLAG != 0) return true
        return nameTrait(italicNames, metrics, index)
    }

    private fun nameTrait(traits: BooleanArray, metrics: PageCharMetrics, index: Int): Boolean {
        val nameIndex = metrics.fontNameIndex.getOrElse(index) { PageCharMetrics.NO_FONT_NAME }
        return nameIndex >= 0 && nameIndex < traits.size && traits[nameIndex]
    }

    companion object {
        const val FIXED_PITCH_FLAG = 1
        const val ITALIC_FLAG = 64
        const val FORCE_BOLD_FLAG = 262144
        const val BOLD_WEIGHT = 600

        private val SUBSET_PREFIX = Regex("^[A-Z]{6}\\+")
        private val NOT_LETTER_OR_DIGIT = Regex("[^a-z0-9]")
        private val MONO_NAME = Regex(
            "courier|mono(?!type|line|lith)|nimbusmon|consola|menlo|monaco|cmtt|cmitt|cmsltt|sftt|txtt|" +
                "lucidaconsole|lettergothic|sourcecode|(?<!american)typewriter|^pcr[rbo]"
        )
        private val BOLD_STYLE = Regex("bold|black|heavy", RegexOption.IGNORE_CASE)
        private val BOLD_CASED_STYLE = Regex("Demi|DEMI")
        private val ITALIC_STYLE = Regex("italic|oblique|slant", RegexOption.IGNORE_CASE)
        private val ITALIC_CASED_STYLE = Regex("Ital|It(?![a-z])")

        fun forPage(fontNames: Array<String>): StructuredFontTraits {
            val mono = BooleanArray(fontNames.size)
            val bold = BooleanArray(fontNames.size)
            val italic = BooleanArray(fontNames.size)
            for (index in fontNames.indices) {
                val name = fontNames[index]
                mono[index] = isMonoName(name)
                bold[index] = isBoldName(name)
                italic[index] = isItalicName(name)
            }
            return StructuredFontTraits(mono, bold, italic)
        }

        fun isMonoName(name: String): Boolean {
            val normalized = baseName(name).lowercase().replace(NOT_LETTER_OR_DIGIT, "")
            return MONO_NAME.containsMatchIn(normalized)
        }

        fun isBoldName(name: String): Boolean {
            val style = stylePart(name)
            return BOLD_STYLE.containsMatchIn(style) || BOLD_CASED_STYLE.containsMatchIn(style)
        }

        fun isItalicName(name: String): Boolean {
            val style = stylePart(name)
            return ITALIC_STYLE.containsMatchIn(style) || ITALIC_CASED_STYLE.containsMatchIn(style)
        }

        private fun baseName(name: String): String = name.replace(SUBSET_PREFIX, "")

        private fun stylePart(name: String): String {
            val base = baseName(name)
            val separator = base.indexOfFirst { it == '-' || it == ',' }
            return when {
                separator >= 0 -> base.substring(separator + 1)
                base.length > 1 -> base.substring(1)
                else -> ""
            }
        }
    }
}
