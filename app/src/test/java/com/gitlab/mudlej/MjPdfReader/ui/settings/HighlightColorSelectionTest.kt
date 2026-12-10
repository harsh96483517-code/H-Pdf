// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import org.junit.Assert.*
import org.junit.Test
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.support.InMemorySharedPreferences
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.HighlightPalette

class HighlightColorSelectionTest {
    private val defaults = HighlightPalette.defaultSelection.map { it.colorValue }

    @Test fun capRefusesAnotherColorButAllowsRemovingASelectedColor() {
        val selection = HighlightColorSelection(defaults)
        val extra = selection.rows.single { it.preset == HighlightPalette.TEAL }
        assertFalse(selection.toggle(extra))
        assertEquals(6, selection.appliedColors.size)
        assertTrue(selection.canApply)
        assertTrue(selection.toggle(selection.rows.first { it.enabled }))
        assertEquals(5, selection.appliedColors.size)
        assertFalse(selection.canApply)
        assertTrue(selection.toggle(extra))
        assertTrue(selection.canApply)
    }

    @Test fun unknownOrDuplicateStoredColorsLeaveApplyDisabled() {
        listOf(defaults.dropLast(1) + 0, defaults.dropLast(1) + defaults.first()).forEach { stored ->
            val selection = HighlightColorSelection(stored)
            assertEquals(5, selection.appliedColors.size)
            assertFalse(selection.canApply)
        }
    }

    @Test fun preferencesRepairMalformedStoredColorsBeforeCreatingSelection() {
        val preferences = Preferences(InMemorySharedPreferences(mapOf(
            Preferences.highlightColorsKey to "TEAL,TEAL,unknown",
        )))
        val selection = HighlightColorSelection(preferences.getHighlightColors())
        assertTrue(selection.canApply)
        assertEquals(listOf(HighlightPalette.YELLOW, HighlightPalette.ORANGE, HighlightPalette.PINK_RED,
            HighlightPalette.BLUE, HighlightPalette.GREEN, HighlightPalette.TEAL).map { it.colorValue }, selection.appliedColors)
    }

    @Test fun appliedColorsUsePaletteOrderRegardlessOfStoredOrder() {
        val selection = HighlightColorSelection(defaults.reversed())
        assertEquals(listOf(HighlightPalette.YELLOW, HighlightPalette.ORANGE, HighlightPalette.PINK_RED,
            HighlightPalette.BLUE, HighlightPalette.GREEN, HighlightPalette.PURPLE).map { it.colorValue }, selection.appliedColors)
    }

    @Test fun resetRestoresDefaultMembershipAndAllowsApply() {
        val selection = HighlightColorSelection(listOf(HighlightPalette.TEAL.colorValue))
        selection.reset()
        assertTrue(selection.canApply)
        assertEquals(defaults.toSet(), selection.appliedColors.toSet())
    }

    @Test fun customColorsFollowThePresetsAndKeepTheirSelection() {
        val selection = HighlightColorSelection(defaults.drop(1) + CYAN, listOf(CYAN, RED, HighlightPalette.TEAL.colorValue, CYAN))
        assertEquals(listOf(CYAN, RED), selection.rows.filter { it.isCustom }.map { it.color })
        assertEquals(HighlightPalette.selectable.size + 2, selection.rows.size)
        assertTrue(selection.rows.single { it.color == CYAN }.enabled)
        assertFalse(selection.rows.single { it.color == RED }.enabled)
        assertEquals(defaults.drop(1).toSet() + CYAN, selection.appliedColors.toSet())
        assertEquals(CYAN, selection.appliedColors.last())
        assertTrue(selection.canApply)
    }

    @Test fun addingACustomColorSelectsItOnlyWhenThereIsRoom() {
        val selection = HighlightColorSelection(defaults)
        assertEquals(CustomColorAddResult.ADDED_UNSELECTED, selection.addCustom(CYAN))
        assertFalse(selection.rows.last().enabled)
        assertEquals(listOf(CYAN), selection.customColors)
        assertTrue(selection.canApply)

        selection.toggle(selection.rows.first { it.enabled })
        assertEquals(CustomColorAddResult.ADDED, selection.addCustom(RED))
        assertTrue(selection.rows.last().enabled)
        assertEquals(RED, selection.appliedColors.last())
        assertTrue(selection.canApply)
    }

    @Test fun aColorAlreadyInTheListIsRefused() {
        val selection = HighlightColorSelection(defaults, listOf(CYAN))
        assertEquals(CustomColorAddResult.DUPLICATE, selection.addCustom(CYAN))
        assertEquals(CustomColorAddResult.DUPLICATE, selection.addCustom(HighlightPalette.TEAL.colorValue))
        assertEquals(listOf(CYAN), selection.customColors)
    }

    @Test fun removingACustomColorDropsItFromTheStripAndPresetsCannotBeRemoved() {
        val selection = HighlightColorSelection(defaults.drop(1) + CYAN, listOf(CYAN))
        assertFalse(selection.removeCustom(selection.rows.first()))
        assertTrue(selection.removeCustom(selection.rows.single { it.color == CYAN }))
        assertEquals(emptyList<Int>(), selection.customColors)
        assertEquals(5, selection.appliedColors.size)
        assertFalse(selection.canApply)
    }

    @Test fun resetKeepsCustomColorsButUnselectsThem() {
        val selection = HighlightColorSelection(defaults.drop(1) + CYAN, listOf(CYAN))
        selection.reset()
        assertEquals(listOf(CYAN), selection.customColors)
        assertEquals(defaults.toSet(), selection.appliedColors.toSet())
    }

    private companion object {
        val CYAN = 0xFF00FFFF.toInt()
        val RED = 0xFFFF0000.toInt()
    }
}
