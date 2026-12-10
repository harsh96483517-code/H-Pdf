// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.pdf

internal data class PageThumbnailSize(val width: Int, val height: Int) {
    companion object {
        private const val MAX_ASPECT = 4

        fun fit(widthPx: Int, pageWidth: Int, pageHeight: Int): PageThumbnailSize {
            val height = (widthPx.toFloat() * pageHeight / pageWidth).toInt().coerceAtLeast(1)
            val maxHeight = widthPx * MAX_ASPECT
            if (height <= maxHeight) {
                return PageThumbnailSize(widthPx, height)
            }
            val width = (maxHeight.toFloat() * pageWidth / pageHeight).toInt().coerceAtLeast(1)
            return PageThumbnailSize(width, maxHeight)
        }
    }
}
