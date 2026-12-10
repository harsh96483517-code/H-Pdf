// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import kotlin.math.max
import kotlin.math.min

class StructuredPage(
    val blocks: List<StructuredBlock>,
    val blockSeparator: String,
) {
    fun plainText(): String {
        val builder = StringBuilder()
        for ((index, block) in blocks.withIndex()) {
            if (builder.isNotEmpty()) builder.append(separatorBefore(index))
            builder.append(block.text)
        }
        return builder.toString()
    }

    fun separatorBefore(index: Int): String = if (continuesList(index)) LIST_ITEM_SEPARATOR else blockSeparator

    fun continuesList(index: Int): Boolean =
        index > 0 && index < blocks.size && blocks[index - 1].isListItem && blocks[index].isListItem

    companion object {
        const val LIST_ITEM_SEPARATOR = "\n"
    }
}

data class StructuredBounds(
    val left: Float,
    val bottom: Float,
    val right: Float,
    val top: Float,
) {
    val isEmpty: Boolean
        get() = !(right > left && top > bottom)

    fun overlapsHorizontally(other: StructuredBounds, minimumOverlap: Float): Boolean =
        min(right, other.right) - max(left, other.left) > minimumOverlap

    fun union(other: StructuredBounds): StructuredBounds = when {
        isEmpty -> other
        other.isEmpty -> this
        else -> StructuredBounds(min(left, other.left), min(bottom, other.bottom), max(right, other.right), max(top, other.top))
    }

    companion object {
        val NONE = StructuredBounds(0f, 0f, 0f, 0f)
    }
}

sealed interface StructuredBlock {
    val text: String
    val marks: List<StructuredMark>
    val bounds: StructuredBounds
    val isListItem: Boolean get() = false

    data class Paragraph(
        override val text: String,
        override val marks: List<StructuredMark>,
        override val isListItem: Boolean = false,
    ) : StructuredBlock {
        override var bounds: StructuredBounds = StructuredBounds.NONE
            private set

        constructor(
            text: String,
            marks: List<StructuredMark>,
            bounds: StructuredBounds,
            isListItem: Boolean = false,
        ) : this(text, marks, isListItem) {
            this.bounds = bounds
        }
    }

    data class Heading(
        override val text: String,
        override val marks: List<StructuredMark>,
        val level: Int,
    ) : StructuredBlock {
        override var bounds: StructuredBounds = StructuredBounds.NONE
            private set

        constructor(text: String, marks: List<StructuredMark>, level: Int, bounds: StructuredBounds) : this(text, marks, level) {
            this.bounds = bounds
        }
    }

    data class Code(override val text: String) : StructuredBlock {
        override val marks: List<StructuredMark> get() = emptyList()
        override var bounds: StructuredBounds = StructuredBounds.NONE
            private set

        constructor(text: String, bounds: StructuredBounds) : this(text) {
            this.bounds = bounds
        }
    }

    data class Figure(
        val left: Float,
        val bottom: Float,
        val right: Float,
        val top: Float,
        val pageWidth: Float,
        val pageHeight: Float,
        val kind: Int,
        val cropLeft: Float = 0f,
        val cropBottom: Float = 0f,
        val pageRotation: Int = 0,
    ) : StructuredBlock {
        override val text: String get() = OBJECT_REPLACEMENT
        override val marks: List<StructuredMark> get() = emptyList()
        override val bounds: StructuredBounds get() = StructuredBounds(left, bottom, right, top)

        companion object {
            const val OBJECT_REPLACEMENT = "￼"
        }
    }
}

data class StructuredMark(
    val start: Int,
    val end: Int,
    val style: StructuredMarkStyle,
)

enum class StructuredMarkStyle {
    SUPERSCRIPT,
    SUBSCRIPT,
    BOLD,
    ITALIC,
}
