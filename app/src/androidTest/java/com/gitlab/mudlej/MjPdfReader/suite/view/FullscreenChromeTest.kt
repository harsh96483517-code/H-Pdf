// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.view

import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import com.github.barteksc.pdfviewer.scroll.DefaultScrollHandle
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import com.gitlab.mudlej.MjPdfReader.ui.tableofcontents.TableOfContentsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class FullscreenChromeTest : ViewTestCase() {

    @Test
    @TestId("VIEW-01")
    fun enteringFullscreenHidesEveryPieceOfChrome() {
        openReader()

        enterFullscreen()

        ViewUi.assertVisibility("entering fullscreen", R.id.appBarBottomShadow, View.GONE)
        ViewUi.assertVisibility("entering fullscreen", R.id.bottomBar, View.GONE)
        ViewUi.assertVisibility(
            "the overlay panel is hidden on entry, because toggleFullscreen calls hideAll",
            R.id.fullScreenButtonsLayout,
            View.GONE,
        )
        ViewUi.awaitSystemBarsHidden()
        settledFullQuality()
    }

    @Test
    @TestId("VIEW-04")
    fun theExitFullscreenButtonRestoresTheChrome() {
        openReader()
        enterFullscreen()

        revealOverlay()
        tapOverlayButton(R.id.exitFullScreenButton)

        ViewUi.awaitActionBar(showing = true)
        ViewUi.awaitVisibility(R.id.appBarBottomShadow, View.VISIBLE)
        Await.until("the status bars report visible again") { ViewUi.statusBarsVisible() }
        ViewUi.awaitVisibility(R.id.fullScreenButtonsLayout, View.GONE, OVERLAY_TIMEOUT_MS)
    }

    @Test
    @TestId("VIEW-60")
    fun pageCornersAreSquareInFullscreenAndRoundedAgainOnExit() {
        openReader()
        val rounded = TestEnvironment.targetContext.resources.getDimension(R.dimen.corner_small)
        assertEquals("pages are rounded outside fullscreen by default", rounded, settledFullQuality().cornerRadius)

        enterFullscreen()
        Await.until("page corners are square in fullscreen") { state().cornerRadius == 0f }

        revealOverlay()
        tapOverlayButton(R.id.exitFullScreenButton)
        ViewUi.awaitActionBar(showing = true)
        Await.until("page corners are rounded again after leaving fullscreen") { state().cornerRadius == rounded }
    }

    @Test
    @TestId("VIEW-61")
    fun pageCornersStaySquareOutsideFullscreenWhenTheSettingIsOff() {
        SettingsSeeder.seed(Preferences.roundedPageCornersKey, false)
        openReader()
        assertEquals("pages are square with the setting off", 0f, settledFullQuality().cornerRadius)

        enterFullscreen()
        revealOverlay()
        tapOverlayButton(R.id.exitFullScreenButton)
        ViewUi.awaitActionBar(showing = true)
        assertEquals("leaving fullscreen does not round the pages", 0f, settledFullQuality().cornerRadius)
    }

    @Test
    @TestId("VIEW-80")
    fun removingPageBordersFillsTheScreenWidthWithSquarePagesInAndOutOfFullscreen() {
        openReader()
        val deskMargin = TestEnvironment.targetContext.resources.getDimensionPixelSize(R.dimen.reader_desk_margin)
        assertEquals("pages sit inside the side margin by default", deskMargin, pdfViewLeft())
        ViewUi.reader().finish()

        SettingsSeeder.seed(Preferences.removePageBordersKey, true)
        openReader()
        assertEquals("pages are square with the borders removed", 0f, settledFullQuality().cornerRadius)
        assertEquals("pages start at the screen edge with the borders removed", 0, pdfViewLeft())
        assertEquals("pages end at the screen edge with the borders removed", screenWidth(), pdfViewRight())

        enterFullscreen()
        revealOverlay()
        tapOverlayButton(R.id.exitFullScreenButton)
        ViewUi.awaitActionBar(showing = true)
        assertEquals("leaving fullscreen does not round the pages", 0f, settledFullQuality().cornerRadius)
        assertEquals("leaving fullscreen does not bring the side margin back", 0, pdfViewLeft())
    }

    private fun pdfViewLeft(): Int = ViewUi.onView(R.id.pdfView) { it.left }

    private fun pdfViewRight(): Int = ViewUi.onView(R.id.pdfView) { it.right }

    private fun screenWidth(): Int = ViewUi.onView(R.id.pdfView) { (it.parent as View).width }

    @Test
    @TestId("VIEW-06")
    fun aDisabledBottomBarStaysHiddenAfterLeavingFullscreen() {
        openReader()

        enterFullscreen()
        ViewUi.assertVisibility("in fullscreen", R.id.bottomBar, View.GONE)

        revealOverlay()
        tapOverlayButton(R.id.exitFullScreenButton)
        ViewUi.awaitActionBar(showing = true)

        ViewUi.assertVisibility("after leaving fullscreen", R.id.bottomBar, View.GONE)
        assertFalse(
            "fullscreen must not write the bottom bar preference, but the store holds " +
                "${SettingsSeeder.preferences.all[Preferences.bottomBarEnabledKey]}",
            SettingsSeeder.preferences.contains(Preferences.bottomBarEnabledKey),
        )
    }

    @Test
    @TestId("VIEW-07")
    fun autoFullscreenEntersFullscreenWhenTheDocumentFinishesLoading() {
        SettingsSeeder.seed(Preferences.autoFullScreenKey, true)

        openReader()

        ViewUi.awaitActionBar(showing = false)
        ViewUi.awaitSystemBarsHidden()
        ViewUi.assertVisibility("after an automatic entry", R.id.fullScreenButtonsLayout, View.GONE)
    }

    @Test
    @TestId("VIEW-08")
    @TestDuration(DurationCategory.NORMAL)
    fun fullscreenSurvivesBackgroundingAndReturning() {
        val file = openReader()
        enterFullscreen()
        val identityBefore = readerIdentity()

        backgroundAndReturn(file)

        ViewUi.awaitActionBar(showing = false)
        assertEquals(
            "returning to the reader must resume the same activity rather than build a new one",
            identityBefore,
            readerIdentity(),
        )
        assertFalse("the action bar must still report not showing", ViewUi.actionBarShowing())
        ViewUi.awaitSystemBarsHidden()
    }

    @Test
    @TestId("VIEW-09")
    fun fullscreenSurvivesRotation() {
        openReader()
        enterFullscreen()
        val identityBefore = readerIdentity()

        TestEnvironment.uiDevice.setOrientationLeft()
        reader.awaitState("the reader reconfigures to a landscape viewport", Await.LONG_TIMEOUT_MS) {
            it.viewWidth != null && it.viewHeight != null && it.viewWidth!! > it.viewHeight!!
        }
        settledFullQuality()

        assertEquals(
            "MainActivity declares configChanges, so a rotation must hold fullscreen in place on the same instance",
            identityBefore,
            readerIdentity(),
        )
        assertFalse("the action bar must report not showing after the rotation", ViewUi.actionBarShowing())
        ViewUi.awaitSystemBarsHidden()
        ViewUi.assertVisibility("after the rotation", R.id.appBarBottomShadow, View.GONE)
    }

    @Test
    @TestId("VIEW-11")
    fun tappingThePageOutsideFullscreenNeverShowsTheOverlayPanel() {
        openReader()

        tapCanvas()
        Await.until("the scroll handle appears, which confirms the tap was handled", Await.SCROLL_HANDLE_TIMEOUT_MS) {
            TestEnvironment.uiDevice.hasObject(By.desc(DefaultScrollHandle.DEBUG_HANDLE_DESCRIPTION))
        }

        ViewUi.assertVisibility("outside fullscreen", R.id.fullScreenButtonsLayout, View.GONE)
        ViewUi.assertVisibility("outside fullscreen", R.id.brightnessLayout, View.GONE)
        ViewUi.assertVisibility("outside fullscreen", R.id.autoScrollLayout, View.GONE)
        assertTrue("the action bar must stay on screen outside fullscreen", ViewUi.actionBarShowing())
    }

    @Test
    @TestId("VIEW-58")
    fun fullscreenIsRestoredAfterAnotherWindowStealsAndReturnsFocus() {
        openReader()
        enterFullscreenWithOverlay()

        val tableOfContents = ViewUi.overlayButtonWithDescription(ViewUi.string(R.string.table_of_contents))
        assertTrue(
            "the table of contents button must be in the default overlay panel, which is the only entry point " +
                "to another window while the toolbar is hidden",
            tableOfContents != null,
        )
        TestEnvironment.onMainThread { tableOfContents!!.performClick() }
        Screens.awaitResumed(TableOfContentsActivity::class.java, Await.LONG_TIMEOUT_MS)

        TestEnvironment.uiDevice.pressBack()
        Screens.awaitResumed(MainActivity::class.java, Await.LONG_TIMEOUT_MS)
        Await.until("the reader reports window focus again", Await.LONG_TIMEOUT_MS) { ViewUi.hasWindowFocus() }

        ViewUi.awaitSystemBarsHidden()
        assertFalse("the action bar must still report not showing", ViewUi.actionBarShowing())
    }

    @Test
    @TestId("VIEW-61")
    @TestDuration(DurationCategory.NORMAL)
    fun theFullscreenPageReachesTheWindowEdgeOnTheCutoutSide() {
        openReader()
        enterFullscreen()
        ViewUi.awaitSystemBarsHidden()

        val portrait = ViewUi.pageFit()
        assumeTrue("this test needs a display cutout, but the window reports $portrait", portrait.hasCutout)
        Await.untilValue(
            condition = "the fullscreen page reaches the window edge on every cutout side in portrait",
            read = { ViewUi.pageFit() },
        ) { it.reachesCutoutEdges() }

        TestEnvironment.uiDevice.setOrientationLeft()
        reader.awaitState("the reader reconfigures to a landscape viewport", Await.LONG_TIMEOUT_MS) {
            it.viewWidth != null && it.viewHeight != null && it.viewWidth!! > it.viewHeight!!
        }
        Await.untilValue(
            condition = "the fullscreen page reaches the window edge on every cutout side in landscape",
            read = { ViewUi.pageFit() },
        ) { it.hasCutout && it.reachesCutoutEdges() }

        exitFullscreenFromOverlay()
        Await.until("the status bars report visible again") { ViewUi.statusBarsVisible() }
        Await.untilValue(
            condition = "after leaving fullscreen in landscape the toolbar sits right below the status bar and the page fills the rest inside the system bars",
            read = { ViewUi.pageFit() },
        ) { it.toolbarAndPageFillTheSpaceInsideTheBars() }

        TestEnvironment.uiDevice.setOrientationNatural()
        reader.awaitState("the reader reconfigures to a portrait viewport", Await.LONG_TIMEOUT_MS) {
            it.viewWidth != null && it.viewHeight != null && it.viewWidth!! < it.viewHeight!!
        }
        Await.untilValue(
            condition = "back in portrait the toolbar sits right below the status bar and the page fills the rest inside the system bars",
            read = { ViewUi.pageFit() },
        ) { it.toolbarAndPageFillTheSpaceInsideTheBars() }
    }
}
