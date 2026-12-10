// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data

import com.gitlab.mudlej.MjPdfReader.support.InMemorySharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PreferencesSharedCopyModeTest {
    @Test fun onlyAnExplicitLegacyTrueKeepsAutomaticCopies() {
        assertEquals(SharedCopyMode.ASK, sharedCopyModeFallback(false, false))
        assertEquals(SharedCopyMode.ASK, sharedCopyModeFallback(false, true))
        assertEquals(SharedCopyMode.ASK, sharedCopyModeFallback(true, false))
        assertEquals(SharedCopyMode.ALWAYS_COPY, sharedCopyModeFallback(true, true))
    }

    @Test fun aCleanStoreAsksWithoutWritingTheDefault() {
        val store = InMemorySharedPreferences()
        assertEquals("ASK", Preferences.sharedCopyModeDefault)
        assertEquals(SharedCopyMode.ASK, Preferences(store).getSharedCopyMode())
        assertEquals(emptyMap<String, Any?>(), store.snapshot())
    }

    @Test fun legacyTrueKeepsAutomaticCopiesWithoutWritingTheMode() {
        val store = InMemorySharedPreferences(mapOf(Preferences.keepSharedCopiesKey to true))
        assertEquals(SharedCopyMode.ALWAYS_COPY, Preferences(store).getSharedCopyMode())
        assertFalse(store.contains(Preferences.sharedCopyModeKey))
    }

    @Test fun legacyFalseAsksWithoutWritingTheMode() {
        val store = InMemorySharedPreferences(mapOf(Preferences.keepSharedCopiesKey to false))
        assertEquals(SharedCopyMode.ASK, Preferences(store).getSharedCopyMode())
        assertFalse(store.contains(Preferences.sharedCopyModeKey))
    }

    @Test fun everyStoredModeWinsOverLegacyTrue() {
        for (mode in SharedCopyMode.entries) {
            val store = InMemorySharedPreferences(mapOf(Preferences.keepSharedCopiesKey to true))
            val preferences = Preferences(store)
            preferences.setSharedCopyMode(mode)
            assertEquals(mode.name, store.getString(Preferences.sharedCopyModeKey, null))
            assertEquals(mode, preferences.getSharedCopyMode())
        }
    }

    @Test fun unknownModesAreRemovedAndUseTheSameLegacyFallbackAsMissingModes() {
        for (legacy in listOf(null, false, true)) {
            val values = mutableMapOf<String, Any?>(Preferences.sharedCopyModeKey to "UNKNOWN")
            if (legacy != null) values[Preferences.keepSharedCopiesKey] = legacy
            val store = InMemorySharedPreferences(values)
            val expected = if (legacy == true) SharedCopyMode.ALWAYS_COPY else SharedCopyMode.ASK
            assertEquals(expected, Preferences(store).getSharedCopyMode())
            assertFalse(store.contains(Preferences.sharedCopyModeKey))
            assertEquals(expected, Preferences(store).getSharedCopyMode())
        }
    }
}
