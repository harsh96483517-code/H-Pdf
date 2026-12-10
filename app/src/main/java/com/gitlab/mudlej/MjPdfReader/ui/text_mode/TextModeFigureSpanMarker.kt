// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

class TextModeFigureSpanMarker(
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
) {
    companion object {
        fun of(figure: StructuredBlock.Figure) = TextModeFigureSpanMarker(
            figure.left,
            figure.bottom,
            figure.right,
            figure.top,
            figure.pageWidth,
            figure.pageHeight,
            figure.kind,
            figure.cropLeft,
            figure.cropBottom,
            figure.pageRotation,
        )
    }
}
