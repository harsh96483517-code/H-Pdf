// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.navigation

internal object SearchBarPlacement {

    fun topMargin(baseMargin: Int, parentTopInWindow: Int, statusBarBottom: Int, appBarBottom: Int): Int {
        val coveredBottom = maxOf(statusBarBottom, appBarBottom)
        return baseMargin + (coveredBottom - parentTopInWindow).coerceAtLeast(0)
    }
}
