// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data

import com.gitlab.mudlej.MjPdfReader.support.InMemorySharedPreferences
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ConfigurableAction
import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderMenuQuickActionsPreferencesTest {

    @Test
    fun unsetPreferencesUseTheTwelveDefaultActionsInTheirDefaultOrder() {
        val preferences = Preferences(InMemorySharedPreferences())

        assertEquals(ConfigurableAction.defaultReaderMenuQuickActionIds, preferences.getReaderMenuQuickActions())
        assertEquals(
            ConfigurableAction.defaultReaderMenuQuickOrder.map { it.id },
            preferences.getReaderMenuQuickActionOrder(),
        )
    }

    @Test
    fun savedSelectionAndOrderAreReadBack() {
        val preferences = Preferences(InMemorySharedPreferences())

        preferences.setReaderMenuQuickActions(setOf("settings", "search"))
        preferences.setReaderMenuQuickActionOrder(listOf("settings", "search", "about"))

        assertEquals(setOf("settings", "search"), preferences.getReaderMenuQuickActions())
        assertEquals(listOf("settings", "search", "about"), preferences.getReaderMenuQuickActionOrder())
    }

    @Test
    fun savedEmptySelectionStaysEmpty() {
        val preferences = Preferences(InMemorySharedPreferences())

        preferences.setReaderMenuQuickActions(emptySet())

        assertEquals(emptySet<String>(), preferences.getReaderMenuQuickActions())
    }

    @Test
    fun shortMenuKeysAreBackedUpWithTheirStoredKinds() {
        assertEquals(Preferences.kindStringSet, Preferences.backupSettingKinds[Preferences.readerMenuQuickActionsKey])
        assertEquals(Preferences.kindString, Preferences.backupSettingKinds[Preferences.readerMenuQuickActionOrderKey])
    }

    @Test
    fun shortMenuSettingsSurviveImport() {
        val (puts, skipped) = BackupManager.validateSettings(
            listOf(
                BackupSetting(Preferences.readerMenuQuickActionsKey, Preferences.kindStringSet, null, listOf("search", "about")),
                BackupSetting(Preferences.readerMenuQuickActionOrderKey, Preferences.kindString, "about,search"),
            ),
        )
        val stored = InMemorySharedPreferences()
        val editor = stored.edit()
        puts.forEach { it(editor) }
        editor.apply()

        assertEquals(0, skipped)
        assertEquals(setOf("search", "about"), Preferences(stored).getReaderMenuQuickActions())
        assertEquals(listOf("about", "search"), Preferences(stored).getReaderMenuQuickActionOrder())
    }
}
