// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

class DocumentTextProfile(
    val bodySize: Float,
    val bodyBold: Boolean,
    val monoDominant: Boolean,
    val sampledCharCount: Int,
    val outlineByPage: Map<Int, List<DocumentOutlineEntry>>,
    val sampledPages: List<DocumentSampledPage>,
    val pageCount: Int = sampledPages.size,
    val repeatingLines: RepeatingLines = RepeatingLines.NONE,
    val repeatingImages: RepeatingImages = RepeatingImages.NONE,
) {
    fun outlineFor(pageIndex: Int): List<DocumentOutlineEntry> = outlineByPage[pageIndex].orEmpty()
}

data class DocumentOutlineEntry(
    val title: String,
    val depth: Int,
    val pageIndex: Int,
)

class DocumentSampledPage(
    val pageIndex: Int,
    val lines: List<StructuredLineSummary>,
)

data class StructuredLineSummary(
    val text: String,
    val baseline: Float,
    val minX: Float,
    val maxX: Float,
    val fontSize: Float,
    val cells: List<StructuredLineCell> = emptyList(),
)

data class StructuredLineCell(
    val start: Float,
    val end: Float,
)
