// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.controls

internal object OverlayPanelPlacement {

    fun topMargin(baseTopMargin: Int, cutoutClearance: Int, searchBarBottomInParent: Int, gap: Int): Int {
        val belowSearchBar = if (searchBarBottomInParent > 0) searchBarBottomInParent + gap else 0
        return maxOf(baseTopMargin, cutoutClearance, belowSearchBar)
    }

    fun cutoutClearance(cutoutBottomInWindow: Int, parentTopInWindow: Int, gap: Int): Int {
        return (cutoutBottomInWindow - parentTopInWindow).coerceAtLeast(0) + gap
    }
}
