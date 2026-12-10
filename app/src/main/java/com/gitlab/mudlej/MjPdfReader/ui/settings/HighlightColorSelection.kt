// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.HighlightPalette

internal data class HighlightColorRow(val color: Int, val preset: HighlightPalette?, var enabled: Boolean) {
    val isCustom: Boolean get() = preset == null
}

internal enum class CustomColorAddResult { ADDED, ADDED_UNSELECTED, DUPLICATE }

internal class HighlightColorSelection(stored: List<Int>, custom: List<Int> = emptyList()) {
    private val mutableRows: MutableList<HighlightColorRow> = run {
        val selected = stored.toSet()
        val presets = HighlightPalette.selectable.map { HighlightColorRow(it.colorValue, it, it.colorValue in selected) }
        val presetColors = presets.map { it.color }.toSet()
        val customs = custom.filter { it !in presetColors }.distinct().map { HighlightColorRow(it, null, it in selected) }
        (presets + customs).toMutableList()
    }

    val rows: List<HighlightColorRow> get() = mutableRows
    private val enabledCount: Int get() = mutableRows.count { it.enabled }
    val canApply: Boolean get() = enabledCount == Preferences.highlightColorsCount
    val appliedColors: List<Int> get() = mutableRows.filter { it.enabled }.map { it.color }
    val customColors: List<Int> get() = mutableRows.filter { it.isCustom }.map { it.color }

    fun toggle(row: HighlightColorRow): Boolean {
        val target = !row.enabled
        if (target && enabledCount >= Preferences.highlightColorsCount) return false
        row.enabled = target
        return true
    }

    fun contains(color: Int): Boolean = mutableRows.any { it.color == color }

    fun addCustom(color: Int): CustomColorAddResult {
        if (contains(color)) return CustomColorAddResult.DUPLICATE
        val room = enabledCount < Preferences.highlightColorsCount
        mutableRows.add(HighlightColorRow(color, null, room))
        return if (room) CustomColorAddResult.ADDED else CustomColorAddResult.ADDED_UNSELECTED
    }

    fun removeCustom(row: HighlightColorRow): Boolean {
        if (!row.isCustom) return false
        return mutableRows.remove(row)
    }

    fun reset() {
        val defaults = HighlightPalette.defaultSelection.map { it.colorValue }.toSet()
        mutableRows.forEach { it.enabled = it.color in defaults }
    }
}
