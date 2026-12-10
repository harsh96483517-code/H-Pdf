// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.controls

import android.content.pm.ActivityInfo
import com.gitlab.mudlej.MjPdfReader.data.BackupManager
import com.gitlab.mudlej.MjPdfReader.data.BackupSetting
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class FullscreenMemoryTest {

    private class FakeStore(
        override var baseline: FullscreenSettings = FullscreenSettings(),
    ) : FullscreenSettingsStore {
        var saved: FullscreenSettings = baseline
        override var enabled = true
        override fun load() = saved
        override fun save(settings: FullscreenSettings) {
            saved = settings
        }
        override fun clear() {
            saved = baseline
        }
    }

    private val store = FakeStore()
    private val session = FullscreenMemorySession()
    private val memory = FullscreenMemory(store, FullscreenMemoryEntry()) { session }

    private val locked = FullscreenSettings(zoomLock = true, zoom = 2f, horizontalLock = true)

    @Test
    fun leavingWithARememberedItemSavesTheWholeConfiguration() {
        memory.offerOnEntry(FullscreenSettings())
        val current = FullscreenSettings(zoomLock = true, rotationLock = RotationLock.LANDSCAPE, hideMargins = true)
        memory.onLeave(current)
        assertEquals(current, store.saved)
    }

    @Test
    fun leavingAtTheBaselineClearsAConfigurationSavedBeforeThisEntryWhenThereWasNone() {
        memory.offerOnEntry(FullscreenSettings())
        memory.onLeave(FullscreenSettings())
        assertTrue(store.saved.isBaseline(store.baseline))
    }

    @Test
    fun theOfferNamesOnlySavedItemsThatDifferFromTheCurrentState() {
        store.saved = FullscreenSettings(zoomLock = true, zoom = 2f, horizontalLock = true, hideMargins = true)
        val offer = memory.offerOnEntry(FullscreenSettings(horizontalLock = true))
        assertEquals(listOf(FullscreenSetting.ZOOM_LOCK, FullscreenSetting.HIDE_MARGINS), offer)
    }

    @Test
    fun noSavedConfigurationMeansNoOffer() {
        assertEquals(emptyList<FullscreenSetting>(), memory.offerOnEntry(FullscreenSettings()))
    }

    @Test
    fun aSavedConfigurationThatMatchesTheCurrentStateIsNotOffered() {
        store.saved = locked
        assertEquals(emptyList<FullscreenSetting>(), memory.offerOnEntry(locked))
    }

    @Test
    fun restoreReturnsTheSavedConfiguration() {
        store.saved = FullscreenSettings(zoomLock = true, zoom = 2f, rotationLock = RotationLock.PORTRAIT, autoScroll = true)
        memory.offerOnEntry(FullscreenSettings())
        assertEquals(store.saved, memory.restore())
    }

    @Test
    fun afterRestoreLeavingAtTheBaselineClearsTheSavedConfiguration() {
        store.saved = locked
        memory.offerOnEntry(FullscreenSettings())
        memory.restore()
        memory.onLeave(FullscreenSettings())
        assertTrue(store.saved.isBaseline(store.baseline))
    }

    @Test
    fun startFreshClearsTheSavedConfiguration() {
        store.saved = locked
        memory.offerOnEntry(FullscreenSettings())
        memory.startFresh()
        assertTrue(store.saved.isBaseline(store.baseline))
        memory.onLeave(FullscreenSettings())
        assertTrue(store.saved.isBaseline(store.baseline))
    }

    @Test
    fun anUnansweredOfferKeepsTheSavedConfigurationOnABaselineExit() {
        store.saved = locked
        memory.offerOnEntry(FullscreenSettings())
        memory.onLeave(FullscreenSettings())
        assertEquals(locked, store.saved)
    }

    @Test
    fun anUnansweredOfferIsReplacedWhenTheUserLeavesWithOtherSettings() {
        store.saved = locked
        memory.offerOnEntry(FullscreenSettings())
        memory.onLeave(FullscreenSettings(autoScroll = true))
        assertEquals(FullscreenSettings(autoScroll = true), store.saved)
    }

    @Test
    fun hideForSessionSuppressesTheOfferWithoutClearing() {
        store.saved = locked
        memory.offerOnEntry(FullscreenSettings())
        memory.hideForSession()
        memory.onLeave(FullscreenSettings())
        assertEquals(locked, store.saved)
        assertEquals(emptyList<FullscreenSetting>(), memory.offerOnEntry(FullscreenSettings()))
        memory.onLeave(FullscreenSettings())
        assertEquals(locked, store.saved)
    }

    @Test
    fun aNewSessionOffersAgainAfterHideForSession() {
        store.saved = locked
        memory.hideForSession()
        val freshProcess = FullscreenMemory(store, FullscreenMemoryEntry()) { FullscreenMemorySession() }
        assertEquals(
            listOf(FullscreenSetting.ZOOM_LOCK, FullscreenSetting.HORIZONTAL_LOCK),
            freshProcess.offerOnEntry(FullscreenSettings()),
        )
    }

    @Test
    fun aSnapshotWhileLeavingTheReaderSavesAndALaterBaselineExitClears() {
        store.saved = locked
        memory.offerOnEntry(FullscreenSettings())
        memory.remember(FullscreenSettings(zoomLock = true, zoom = 2f))
        assertEquals(FullscreenSettings(zoomLock = true, zoom = 2f), store.saved)
        memory.onLeave(FullscreenSettings())
        assertTrue(store.saved.isBaseline(store.baseline))
    }

    @Test
    fun aSnapshotAtTheBaselineWhileTheOfferIsUnansweredKeepsTheSavedConfiguration() {
        store.saved = locked
        memory.offerOnEntry(FullscreenSettings())
        memory.remember(FullscreenSettings())
        assertEquals(locked, store.saved)
    }

    @Test
    fun anEntryWithoutAnOfferKeepsTheSavedConfigurationOnABaselineExit() {
        store.saved = locked
        memory.onLeave(FullscreenSettings())
        assertEquals(locked, store.saved)
    }

    @Test
    fun turnedOffItSavesNothingOffersNothingAndClears() {
        store.saved = locked
        store.enabled = false
        assertEquals(emptyList<FullscreenSetting>(), memory.offerOnEntry(FullscreenSettings()))
        assertTrue(store.saved.isBaseline(store.baseline))
        memory.onLeave(locked)
        assertTrue(store.saved.isBaseline(store.baseline))
        memory.remember(locked)
        assertTrue(store.saved.isBaseline(store.baseline))
    }

    @Test
    fun restoreFallsBackToTheBaselineWhenTheFeatureIsOff() {
        store.baseline = FullscreenSettings(hideMargins = true)
        store.saved = FullscreenSettings(zoomLock = true, zoom = 2f, hideMargins = true)
        store.enabled = false
        assertEquals(store.baseline, memory.restore())
    }

    @Test
    fun aBaselineWithHideMarginsOnDoesNotRememberHideMarginsOrRememberItWhenTurnedOff() {
        val baseline = FullscreenSettings(hideMargins = true)
        store.baseline = baseline
        store.saved = baseline
        assertTrue(FullscreenSettings(hideMargins = true).isBaseline(baseline))
        assertEquals(emptyList<FullscreenSetting>(), FullscreenSettings(hideMargins = true).remembered(baseline))
        assertEquals(listOf(FullscreenSetting.HIDE_MARGINS), FullscreenSettings(hideMargins = false).remembered(baseline))
    }

    @Test
    fun rememberedItemsAreTheOnesThatDifferFromTheBaseline() {
        assertEquals(emptyList<FullscreenSetting>(), FullscreenSettings().remembered(FullscreenSettings()))
        assertEquals(
            listOf(
                FullscreenSetting.ZOOM_LOCK,
                FullscreenSetting.ROTATION_LOCK,
                FullscreenSetting.HIDE_MARGINS,
                FullscreenSetting.AUTO_SCROLL,
            ),
            FullscreenSettings(zoomLock = true, zoom = 2f, rotationLock = RotationLock.LANDSCAPE, hideMargins = true, autoScroll = true)
                .remembered(FullscreenSettings()),
        )
    }

    @Test
    fun changesFromTheCurrentStateListOnlySavedItemsThatDifferFromIt() {
        val saved = FullscreenSettings(zoomLock = true, zoom = 2f, horizontalLock = true, autoScroll = true)
        val current = FullscreenSettings(zoomLock = true, zoom = 2f, autoScroll = true)
        assertEquals(listOf(FullscreenSetting.HORIZONTAL_LOCK), saved.changesFrom(current, FullscreenSettings()))
    }

    @Test
    fun aZoomWithinOnePercentIsNotAChange() {
        val saved = FullscreenSettings(zoomLock = true, zoom = 2f)
        val current = FullscreenSettings(zoomLock = true, zoom = 2.01f)
        assertEquals(emptyList<FullscreenSetting>(), saved.changesFrom(current, FullscreenSettings()))
        assertEquals(emptyList<FullscreenSetting>(), current.changesFrom(saved, FullscreenSettings()))
        assertEquals(emptyList<FullscreenSetting>(), saved.remembered(saved))
    }

    @Test
    fun aZoomBeyondOnePercentIsAChange() {
        val saved = FullscreenSettings(zoomLock = true, zoom = 2f)
        val current = FullscreenSettings(zoomLock = true, zoom = 2.1f)
        assertEquals(listOf(FullscreenSetting.ZOOM_LOCK), saved.changesFrom(current, FullscreenSettings()))
        assertEquals(listOf(FullscreenSetting.ZOOM_LOCK), saved.remembered(FullscreenSettings()))
    }

    @Test
    fun aZoomIsIgnoredWhileTheZoomLockIsOff() {
        assertTrue(FullscreenSettings(zoom = 2f).isBaseline(FullscreenSettings()))
        assertEquals(emptyList<FullscreenSetting>(), FullscreenSettings(zoom = 2f).changesFrom(FullscreenSettings(), FullscreenSettings()))
        assertEquals(
            listOf(FullscreenSetting.ZOOM_LOCK),
            FullscreenSettings(zoomLock = true, zoom = 2f).changesFrom(FullscreenSettings(zoom = 2f), FullscreenSettings()),
        )
    }

    @Test
    fun theStorageStringWritesTheFieldsInOrderAndRoundTrips() {
        val settings = FullscreenSettings(
            zoomLock = true,
            zoom = 2.35f,
            horizontalLock = true,
            rotationLock = RotationLock.PORTRAIT,
            hideMargins = true,
            autoScroll = true,
        )
        val text = settings.toStorageString()
        assertEquals("zoomLock=1;zoom=2.35;horizontalLock=1;rotation=PORTRAIT;hideMargins=1;autoScroll=1", text)
        assertEquals(settings, FullscreenSettings.fromStorageString(text, FullscreenSettings()))
    }

    @Test
    fun theStorageStringOmitsTheZoomWithoutAZoomLock() {
        assertEquals(
            "zoomLock=0;horizontalLock=0;hideMargins=0;autoScroll=0",
            FullscreenSettings(zoom = 2f).toStorageString(),
        )
    }

    @Test
    fun theStorageStringUsesADotForTheDecimalPointWhateverTheLocale() {
        val locale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertTrue(FullscreenSettings(zoomLock = true, zoom = 1.5f).toStorageString().contains("zoom=1.5"))
            assertEquals(
                FullscreenSettings(zoomLock = true, zoom = 1.5f),
                FullscreenSettings.fromStorageString("zoomLock=1;zoom=1.5", FullscreenSettings()),
            )
        } finally {
            Locale.setDefault(locale)
        }
    }

    @Test
    fun blankTextGivesTheBaseline() {
        val baseline = FullscreenSettings(hideMargins = true, horizontalLock = true)
        assertEquals(baseline, FullscreenSettings.fromStorageString(null, baseline))
        assertEquals(baseline, FullscreenSettings.fromStorageString("", baseline))
        assertEquals(baseline, FullscreenSettings.fromStorageString("   ", baseline))
    }

    @Test
    fun unknownKeysAndBadValuesAreIgnored() {
        val baseline = FullscreenSettings(hideMargins = true)
        val parsed = FullscreenSettings.fromStorageString(
            "brightness=0.3;garbage;zoomLock=maybe;horizontalLock=1;rotation=SIDEWAYS;autoScroll=2;hideMargins=0",
            baseline,
        )
        assertEquals(FullscreenSettings(horizontalLock = true), parsed)
    }

    @Test
    fun missingKeysTakeTheBaseline() {
        val baseline = FullscreenSettings(hideMargins = true, rotationLock = RotationLock.LANDSCAPE)
        val parsed = FullscreenSettings.fromStorageString("autoScroll=1", baseline)
        assertEquals(FullscreenSettings(rotationLock = RotationLock.LANDSCAPE, hideMargins = true, autoScroll = true), parsed)
    }

    @Test
    fun aZoomIsDroppedWhenTheZoomLockIsOff() {
        assertEquals(FullscreenSettings(), FullscreenSettings.fromStorageString("zoomLock=0;zoom=2", FullscreenSettings()))
        assertNull(FullscreenSettings.fromStorageString("zoom=2", FullscreenSettings()).zoom)
    }

    @Test
    fun anUnusableZoomIsDropped() {
        assertNull(FullscreenSettings.fromStorageString("zoomLock=1;zoom=0", FullscreenSettings()).zoom)
        assertNull(FullscreenSettings.fromStorageString("zoomLock=1;zoom=-2", FullscreenSettings()).zoom)
        assertNull(FullscreenSettings.fromStorageString("zoomLock=1;zoom=NaN", FullscreenSettings()).zoom)
        assertNull(FullscreenSettings.fromStorageString("zoomLock=1;zoom=Infinity", FullscreenSettings()).zoom)
        assertEquals(3f, FullscreenSettings.fromStorageString("zoomLock=1;zoom=3", FullscreenSettings()).zoom)
    }

    @Test
    fun theDocumentStoreWritesNullForTheBaseline() {
        val baseline = FullscreenSettings(hideMargins = true)
        val writes = mutableListOf<String?>()
        val documentStore = DocumentFullscreenSettingsStore(
            isEnabled = { true },
            currentBaseline = { baseline },
            read = { writes.lastOrNull() },
            write = { value -> writes.add(value) },
        )
        documentStore.save(documentStore.baseline)
        assertEquals(listOf<String?>(null), writes)
        assertEquals(baseline, documentStore.load())
        documentStore.save(FullscreenSettings(hideMargins = false))
        assertEquals("zoomLock=0;horizontalLock=0;hideMargins=0;autoScroll=0", writes.last())
        documentStore.save(FullscreenSettings(zoomLock = true, zoom = 2f, hideMargins = true))
        assertEquals("zoomLock=1;zoom=2.0;horizontalLock=0;hideMargins=1;autoScroll=0", writes.last())
        documentStore.save(FullscreenSettings(hideMargins = true))
        assertNull(writes.last())
        documentStore.clear()
        assertNull(writes.last())
        assertEquals(5, writes.size)
    }

    @Test
    fun theDocumentStoreReportsTheFeatureSwitchAndTheBaseline() {
        val baseline = FullscreenSettings(hideMargins = true)
        val documentStore = DocumentFullscreenSettingsStore(
            isEnabled = { false },
            currentBaseline = { baseline },
            read = { "autoScroll=1" },
            write = {},
        )
        assertFalse(documentStore.enabled)
        assertEquals(baseline, documentStore.baseline)
        assertEquals(FullscreenSettings(hideMargins = true, autoScroll = true), documentStore.load())
    }

    @Test
    fun onlyPortraitAndLandscapeAreRotationLocks() {
        assertEquals(RotationLock.PORTRAIT, RotationLock.of(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT))
        assertEquals(RotationLock.LANDSCAPE, RotationLock.of(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE))
        assertNull(RotationLock.of(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED))
        assertNull(RotationLock.of(ActivityInfo.SCREEN_ORIENTATION_USER))
    }

    @Test
    fun theSwitchIsBackedUpAndTheSavedSettingsAreNot() {
        listOf(
            "savedFullscreenZoomLock",
            "savedFullscreenHorizontalLock",
            "savedFullscreenRotationLock",
            "savedFullscreenBrightness",
        ).forEach { key ->
            assertFalse(key, Preferences.backupSettingKinds.containsKey(key))
        }
        val switchKind = Preferences.backupSettingKinds.getValue(Preferences.rememberFullscreenSettingsKey)
        assertEquals(Preferences.kindBoolean, switchKind)
        val (puts, _) = BackupManager.validateSettings(
            listOf(BackupSetting(Preferences.rememberFullscreenSettingsKey, switchKind, "false")),
        )
        assertEquals(1, puts.size)
    }
}
