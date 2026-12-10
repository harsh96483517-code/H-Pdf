// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.view

import android.content.pm.ActivityInfo
import android.view.View
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.ConditionTimeoutException
import com.gitlab.mudlej.MjPdfReader.suite.core.Dialogs
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.ReaderProbe
import com.gitlab.mudlej.MjPdfReader.suite.core.Snackbars
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.data.Records
import com.gitlab.mudlej.MjPdfReader.suite.privacy.PrivacyReader
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.FullscreenMemorySession
import com.github.barteksc.pdfviewer.PDFView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class FullscreenMemoryTest : ViewTestCase() {

    @Test
    @TestId("VIEW-65")
    fun restoreBringsBackTheLocksSavedOnTheLastExit() {
        seedLongOverlayDelay()
        openReader()
        val fileHash = reader.awaitFileHashResolved()
        lockZoomAndHorizontalThenExit()
        val saved = awaitSavedSettings(fileHash)
        assertEquals("the record must store the zoom lock", true, saved.zoomLock)
        assertEquals("the record must store the horizontal lock", true, saved.horizontalLock)

        enterFullscreen()
        Snackbars.awaitText(locksPrompt())
        tapFullscreenMemoryButton(R.id.fullscreen_memory_restore)

        Snackbars.awaitGone()
        reader.awaitState("the zoom lock and the horizontal lock are back") {
            it.zoomLocked == true && it.horizontalSwipeLocked == true
        }
        revealOverlay()
        assertTrue("the zoom lock button reports checked", ViewUi.isChecked(R.id.toggleZoomLockButton))
        assertTrue("the horizontal lock button reports checked", ViewUi.isChecked(R.id.toggleHorizontalSwipeButton))
    }

    @Test
    @TestId("VIEW-66")
    @TestDuration(DurationCategory.SHORT)
    fun startFreshClearsTheSavedConfigurationAndKeepsTheDefaults() {
        seedLongOverlayDelay()
        openReader()
        val fileHash = reader.awaitFileHashResolved()
        lockZoomAndHorizontalThenExit()
        awaitSavedSettings(fileHash)

        enterFullscreen()
        Snackbars.awaitText(locksPrompt())
        tapFullscreenMemoryButton(R.id.fullscreen_memory_start_fresh)

        Snackbars.awaitGone()
        val state = state()
        assertEquals(false as Boolean?, state.zoomLocked)
        assertEquals(false as Boolean?, state.horizontalSwipeLocked)
        assertNoSavedConfiguration(fileHash)

        exitFullscreenFromOverlay()
        enterFullscreen()
        Snackbars.assertNoneWithin()
    }

    @Test
    @TestId("VIEW-67")
    fun hideForThisSessionSuppressesTheBarUntilANewSessionWithoutClearing() {
        seedLongOverlayDelay()
        openReader()
        val fileHash = reader.awaitFileHashResolved()
        lockZoomAndHorizontalThenExit()
        awaitSavedSettings(fileHash)

        enterFullscreen()
        Snackbars.awaitText(locksPrompt())
        tapFullscreenMemoryButton(R.id.fullscreen_memory_hide_for_session)
        Snackbars.awaitGone()

        exitFullscreenFromOverlay()
        val saved = awaitSavedSettings(fileHash)
        assertEquals("hiding the bar must keep the saved zoom lock", true, saved.zoomLock)
        assertEquals("hiding the bar must keep the saved horizontal lock", true, saved.horizontalLock)
        enterFullscreen()
        Snackbars.assertNoneWithin()

        exitFullscreenFromOverlay()
        TestEnvironment.onMainThread { FullscreenMemorySession.current = FullscreenMemorySession() }
        enterFullscreen()
        Snackbars.awaitText(locksPrompt())
    }

    @Test
    @TestId("VIEW-68")
    fun withTheSettingOffNothingIsSavedAndNoBarIsShown() {
        SettingsSeeder.seed(Preferences.rememberFullscreenSettingsKey, false)
        seedLongOverlayDelay()
        openReader()
        val fileHash = reader.awaitFileHashResolved()

        enterFullscreen()
        Snackbars.assertNoneWithin()
        assertNoSavedConfiguration(fileHash)

        revealOverlay()
        tapOverlayButton(R.id.toggleZoomLockButton)
        reader.awaitState("the viewer reports the zoom lock") { it.zoomLocked == true }
        tapOverlayButton(R.id.exitFullScreenButton)
        ViewUi.awaitActionBar(showing = true)
        assertNoSavedConfiguration(fileHash)

        enterFullscreen()
        Snackbars.assertNoneWithin()
    }

    @Test
    @TestId("VIEW-69")
    @TestDuration(DurationCategory.SHORT)
    fun noBarIsShownWithoutASavedConfiguration() {
        seedLongOverlayDelay()
        openReader()
        val fileHash = reader.awaitFileHashResolved()

        enterFullscreen()
        Snackbars.assertNoneWithin()

        exitFullscreenFromOverlay()
        assertNoSavedConfiguration(fileHash)
        enterFullscreen()
        Snackbars.assertNoneWithin()
    }

    @Test
    @TestId("VIEW-70")
    fun leavingTheReaderInFullscreenSavesAndTheNextEntryOffersIt() {
        seedLongOverlayDelay()
        val file = openReader()
        val fileHash = reader.awaitFileHashResolved()
        enterFullscreenWithOverlay()
        tapOverlayButton(R.id.toggleZoomLockButton)
        reader.awaitState("the viewer reports the zoom lock") { it.zoomLocked == true }

        finishReader()
        Records.awaitRow(fileHash, "the record stores the zoom lock after leaving in fullscreen") {
            it?.fullscreenSettings?.contains("zoomLock=1") == true
        }
        launchAt(file)
        assertFalse("a relaunch must not apply the saved lock by itself", state().zoomLocked == true)

        enterFullscreen()
        Snackbars.awaitText(prompt(R.string.zoom_lock))
    }

    @Test
    @TestId("VIEW-71")
    fun theExitTipComesFirstAndTheBarFollowsWhenItCloses() {
        SettingsSeeder.remove(Preferences.showExitFullscreenTipKey)
        seedLongOverlayDelay()
        val file = openReader()
        val fileHash = reader.awaitFileHashResolved()
        reopenWithSavedSettings(file, fileHash, SAVED_ZOOM_LOCK)

        enterFullscreen()
        awaitDialogWithTitle(R.string.exit_fullscreen_title)
        assertEquals("no bar may show under the exit tip", null, Snackbars.currentText())

        tapDialogNegative()
        awaitDialogWithTitleGone(R.string.exit_fullscreen_title)
        Snackbars.awaitText(prompt(R.string.zoom_lock))
    }

    @Test
    @TestId("VIEW-72")
    fun restoreBringsBackTheRotationLock() {
        seedLongOverlayDelay()
        val file = openReader()
        val fileHash = reader.awaitFileHashResolved()
        reopenWithSavedSettings(file, fileHash, SAVED_LANDSCAPE)
        val saved = awaitSavedSettings(fileHash)
        assertEquals("the record must store the rotation lock", ROTATION_LANDSCAPE, saved.rotationLock)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ViewUi.requestedOrientation())

        enterFullscreen()
        Snackbars.awaitText(prompt(R.string.fullscreen_memory_rotation_lock))
        tapFullscreenMemoryButton(R.id.fullscreen_memory_restore)

        Await.untilValue("the reader requests landscape", read = { ViewUi.requestedOrientation() }) {
            it == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        assertBrightnessNotOffered()
        assertTrue("Restore must not change the window brightness", ViewUi.screenBrightness() == NO_BRIGHTNESS_OVERRIDE)
        assertTrue("no saved settings may mention brightness, but the record holds $saved", !saved.mentionsBrightness)
        assertNoBrightnessKeys()

        finishReader()
        launchAt(file)
        enterFullscreen()
        Snackbars.awaitText(prompt(R.string.fullscreen_memory_rotation_lock))
        assertBrightnessNotOffered()
    }

    @Test
    @TestId("VIEW-75")
    @TestDuration(DurationCategory.LONG)
    fun eachPdfKeepsItsOwnFullscreenSettings() {
        seedLongOverlayDelay()
        openReader(ViewFixtures.NORMAL)
        val normalHash = reader.awaitFileHashResolved()
        lockZoomAndHorizontalThenExit()
        val normal = awaitSavedSettings(normalHash)
        assertEquals("the first book must store the zoom lock", true, normal.zoomLock)
        assertEquals("the first book must store the horizontal lock", true, normal.horizontalLock)

        val threePage = fixture(ViewFixtures.THREE_PAGE)
        launchAt(threePage)
        reader.awaitState("the second document is the one on screen", Await.LONG_TIMEOUT_MS) {
            it.pageCount == ViewFixtures.THREE_PAGE_PAGE_COUNT
        }
        val threePageHash = reader.awaitFileHashResolved()
        enterFullscreen()
        Snackbars.assertNoneWithin()
        exitFullscreenFromOverlay()

        enterFullscreenWithOverlay()
        tapOverlayButton(R.id.toggleHorizontalSwipeButton)
        reader.awaitState("the viewer reports the horizontal swipe lock") { it.horizontalSwipeLocked == true }
        tapOverlayButton(R.id.exitFullScreenButton)
        ViewUi.awaitActionBar(showing = true)
        val threePageSaved = awaitSavedSettings(threePageHash)
        assertEquals("the second book must store the horizontal lock", true, threePageSaved.horizontalLock)
        assertEquals("the second book must not hold the zoom lock", false, threePageSaved.zoomLock)

        launchAt(fixture(ViewFixtures.NORMAL))
        enterFullscreen()
        Snackbars.awaitText(locksPrompt())
        exitFullscreenFromOverlay()

        launchAt(threePage)
        enterFullscreen()
        Snackbars.awaitText(prompt(R.string.horizontal_lock_action))
    }

    @Test
    @TestId("VIEW-76")
    @TestDuration(DurationCategory.NORMAL)
    fun restoreBringsBackTheZoomLevelWithTheZoomLock() {
        seedLongOverlayDelay()
        val file = openReader()
        val fileHash = reader.awaitFileHashResolved()
        enterFullscreenWithOverlay()
        ViewUi.onView(R.id.pdfView) { (it as PDFView).debugSetZoomAtPageOrigin(0, ZOOM_LEVEL) }
        reader.awaitMotionSettled()
        tapOverlayButton(R.id.toggleZoomLockButton)
        reader.awaitState("the viewer reports the zoom lock") { it.zoomLocked == true }
        val zoomBeforeExit = awaitZoom(ZOOM_LEVEL)

        exitFullscreenFromOverlay()
        finishReader()
        Records.awaitRow(fileHash, "the record stores the zoom lock with its level") {
            it?.fullscreenSettings?.contains("zoomLock=1") == true
        }
        launchAt(file)
        enterFullscreen()
        Snackbars.awaitText(prompt(R.string.zoom_lock))
        tapFullscreenMemoryButton(R.id.fullscreen_memory_restore)

        reader.awaitState("the zoom lock is back") { it.zoomLocked == true }
        awaitZoom(zoomBeforeExit)
        revealOverlay()
        assertTrue("the zoom lock button reports checked", ViewUi.isChecked(R.id.toggleZoomLockButton))
    }

    @Test
    @TestId("VIEW-77")
    @TestDuration(DurationCategory.NORMAL)
    fun restoreBringsBackHideMarginsAndAutoScroll() {
        seedLongOverlayDelay()
        val file = openReader(ViewFixtures.MARGINS)
        val fileHash = reader.awaitFileHashResolved()
        hideMargins()
        enterFullscreenWithOverlay()
        tapOverlayButton(R.id.autoScrollButton)
        ViewUi.awaitVisibility(R.id.autoScrollLayout, View.VISIBLE)

        exitFullscreenFromOverlay()
        val saved = awaitSavedSettings(fileHash)
        assertEquals("the record must store Hide Margins", true, saved.hideMargins)
        assertEquals("the record must store Auto Scroll", true, saved.autoScroll)

        finishReader()
        launchAt(file)
        enterFullscreen()
        Snackbars.awaitText(prompt(R.string.crop_margins, R.string.auto_scroll))
        assertFalse("the reopened reader must start with the margins showing", marginsHidden())
        assertEquals(
            "the reopened reader must not scroll by itself",
            false as Boolean?,
            state().autoScrolling,
        )

        tapFullscreenMemoryButton(R.id.fullscreen_memory_restore)

        Await.until("Hide Margins is back") { marginsHidden() }
        Await.until("Auto Scroll is back and running") { state().autoScrolling == true }
        ViewUi.awaitVisibility(R.id.autoScrollLayout, View.VISIBLE)
    }

    @Test
    @TestId("VIEW-78")
    fun startFreshInIncognitoLeavesTheSavedSettingsForAfterIncognito() {
        seedLongOverlayDelay()
        openReader()
        val fileHash = reader.awaitFileHashResolved()
        lockZoomAndHorizontalThenExit()
        awaitSavedSettings(fileHash)

        val privacy = PrivacyReader(reader)
        privacy.toggleIncognito()
        privacy.awaitIncognitoIcon(visible = true, timeoutMs = Await.LONG_TIMEOUT_MS)
        awaitReaderReady()
        enterFullscreen()
        Snackbars.awaitText(locksPrompt())
        tapFullscreenMemoryButton(R.id.fullscreen_memory_start_fresh)
        Snackbars.awaitGone()
        exitFullscreenFromOverlay()

        privacy.toggleIncognito()
        privacy.awaitIncognitoIcon(visible = false, timeoutMs = Await.LONG_TIMEOUT_MS)
        awaitReaderReady()
        val saved = awaitSavedSettings(fileHash)
        assertEquals("an incognito Start Fresh must keep the saved zoom lock", true, saved.zoomLock)
        enterFullscreen()
        Snackbars.awaitText(locksPrompt())
    }

    @Test
    @TestId("VIEW-79")
    fun leavingIncognitoInFullscreenKeepsTheSavedSettings() {
        seedLongOverlayDelay()
        openReader()
        val fileHash = reader.awaitFileHashResolved()
        lockZoomAndHorizontalThenExit()
        awaitSavedSettings(fileHash)

        val privacy = PrivacyReader(reader)
        privacy.toggleIncognito()
        privacy.awaitIncognitoIcon(visible = true, timeoutMs = Await.LONG_TIMEOUT_MS)
        awaitReaderReady()
        enterFullscreen()
        Snackbars.awaitText(locksPrompt())
        tapFullscreenMemoryButton(R.id.fullscreen_memory_start_fresh)
        Snackbars.awaitGone()

        privacy.selectTextOnCurrentPage()
        privacy.tapFirstSwatch()
        Dialogs.awaitText(stringOf(R.string.edit_incognito_blocked_message))
        onView(withText(stringOf(R.string.incognito_exit))).inRoot(isDialog()).perform(click())
        Await.until("incognito is off", Await.LONG_TIMEOUT_MS) {
            ReaderProbe.resumedReaderOrNull()?.let { ReaderProbe.viewModel(it).incognito } == false
        }
        awaitReaderReady()

        Records.assertRowKeeps(fileHash, "leaving incognito keeps the saved zoom lock") { record ->
            record?.fullscreenSettings?.let(::SavedSettings)?.zoomLock == true
        }
    }

    private fun lockZoomAndHorizontalThenExit() {
        enterFullscreenWithOverlay()
        tapOverlayButton(R.id.toggleZoomLockButton)
        reader.awaitState("the viewer reports the zoom lock") { it.zoomLocked == true }
        tapOverlayButton(R.id.toggleHorizontalSwipeButton)
        reader.awaitState("the viewer reports the horizontal swipe lock") { it.horizontalSwipeLocked == true }
        tapOverlayButton(R.id.exitFullScreenButton)
        ViewUi.awaitActionBar(showing = true)
        val released = state()
        assertEquals("exit still releases the zoom lock", false as Boolean?, released.zoomLocked)
        assertEquals("exit still releases the horizontal lock", false as Boolean?, released.horizontalSwipeLocked)
    }

    private fun reopenWithSavedSettings(file: File, fileHash: String, settings: String) {
        Records.awaitRowExists(fileHash)
        finishReader()
        Records.database.pdfRecordDao().updateFullscreenSettings(fileHash, settings)
        launchAt(file)
        reader.awaitFileHashResolved()
    }

    private fun hideMargins() {
        val runsBefore = ViewCrop.runsSoFar()
        ViewActionsDialog.openAndTapWithoutAwaitingClose(R.string.crop_margins)
        Await.until("the reader reports Hide Margins") { marginsHidden() }
        ViewCrop.awaitDetectionFinished(runsBefore)
        ViewCrop.awaitStatusCardGone()
        settledFullQuality()
    }

    private fun marginsHidden(): Boolean = ReaderProbe.viewModel().cropMarginsEnabled

    private fun awaitRequestedOrientation(expected: Int) {
        Await.untilValue(
            condition = "the reader requests orientation $expected",
            timeoutMs = Await.LONG_TIMEOUT_MS,
            read = { ViewUi.requestedOrientation() },
        ) { it == expected }
    }

    private fun awaitZoom(expected: Float): Float = try {
        Await.until("the PDF view reaches zoom $expected") { abs(pdfZoom() - expected) <= expected * ZOOM_TOLERANCE }
        ViewMotion.assertStable(
            condition = "the PDF view settles at zoom $expected",
            windowMs = ZOOM_SETTLE_WINDOW_MS,
            tolerance = expected * ZOOM_TOLERANCE,
        ) { pdfZoom() }
    } catch (timeout: ConditionTimeoutException) {
        throw ConditionTimeoutException("${timeout.message}, the PDF view zoom reads ${pdfZoom()}")
    }

    private fun pdfZoom(): Float = ViewUi.onView(R.id.pdfView) { (it as PDFView).zoom }

    private fun assertBrightnessNotOffered() {
        val shown = Snackbars.currentText() ?: return
        assertTrue(
            "the restore bar must not offer brightness, but reads \"$shown\"",
            !shown.contains(ViewUi.string(R.string.brightness)),
        )
    }

    private fun assertNoBrightnessKeys() {
        val brightnessKeys = SettingsSeeder.preferences.all.keys.filter { it.contains("bright", ignoreCase = true) }
        assertTrue(
            "no preference may hold a brightness value, but the store holds $brightnessKeys",
            brightnessKeys.isEmpty(),
        )
    }

    private fun awaitSavedSettings(fileHash: String): SavedSettings =
        Records.awaitRow(fileHash, "the record for $fileHash stores fullscreen settings") {
            it?.fullscreenSettings?.let(::SavedSettings)?.let { saved -> !saved.isEmpty } == true
        }!!.fullscreenSettings!!.let(::SavedSettings)

    private fun assertNoSavedConfiguration(fileHash: String) {
        Records.assertRowKeeps(fileHash, "the record for $fileHash holds no saved fullscreen settings") {
            it?.fullscreenSettings == null
        }
    }

    private fun locksPrompt(): String = prompt(R.string.zoom_lock, R.string.horizontal_lock_action)

    private fun stringOf(resId: Int): String = ViewUi.string(resId)

    private fun prompt(vararg names: Int): String = stringOf(R.string.fullscreen_memory_restore_prompt).format(
        names.joinToString(stringOf(R.string.fullscreen_memory_item_separator)) { stringOf(it) },
    )

    private class SavedSettings(private val text: String) {
        private val pairs: Map<String, String> = text.split(";").mapNotNull { pair ->
            val separator = pair.indexOf("=")
            if (separator < 0) null else pair.substring(0, separator) to pair.substring(separator + 1)
        }.toMap()

        val isEmpty: Boolean get() = text.isBlank()
        val zoomLock: Boolean? get() = flag("zoomLock")
        val horizontalLock: Boolean? get() = flag("horizontalLock")
        val rotationLock: String? get() = pairs["rotation"]
        val hideMargins: Boolean? get() = flag("hideMargins")
        val autoScroll: Boolean? get() = flag("autoScroll")
        val mentionsBrightness: Boolean get() = pairs.keys.any { it.contains("bright", ignoreCase = true) }

        private fun flag(key: String): Boolean? = when (pairs[key]) {
            "1" -> true
            "0" -> false
            else -> null
        }
    }

    private companion object {
        const val ROTATION_LANDSCAPE = "LANDSCAPE"
        const val SAVED_ZOOM_LOCK = "zoomLock=1;horizontalLock=0;hideMargins=0;autoScroll=0"
        const val SAVED_LANDSCAPE = "zoomLock=0;horizontalLock=0;rotation=LANDSCAPE;hideMargins=0;autoScroll=0"
        const val ZOOM_LEVEL = 2.5f
        const val ZOOM_TOLERANCE = 0.02f
        const val ZOOM_SETTLE_WINDOW_MS = 300L
        const val NO_BRIGHTNESS_OVERRIDE = -1f
    }
}
