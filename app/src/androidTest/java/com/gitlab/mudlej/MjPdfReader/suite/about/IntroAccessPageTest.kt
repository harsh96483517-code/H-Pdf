// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.about

import android.content.Intent
import android.os.Build
import android.view.View
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.UiDevice
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.PermissionManager
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.Dialogs
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.Fixtures
import com.gitlab.mudlej.MjPdfReader.suite.robot.HomeRobot
import com.gitlab.mudlej.MjPdfReader.suite.robot.IntroRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.RealOnboarding
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.intro.MainIntroActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RealOnboarding
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class IntroAccessPageTest {
    @get:Rule
    val rules = SuiteRules.standard()

    private val home = HomeRobot()
    private val intro = IntroRobot()

    @After
    fun restoreAccessSimulation() {
        Fixtures.stopSimulatingAccess()
    }

    @Test
    @TestId("ABOUT-55")
    fun theAccessPageShowsTheButtonWithoutAccess() {
        Fixtures.simulateNoAllFilesAccess()
        openAccessPage()

        val page = intro.awaitSnapshot(ACCESS_PAGE)
        assertEquals("The second page must explain file access", string(R.string.intro_access_title), page.title?.toString())
        assertEquals("The four access explanations must appear in their intended order", listOf(
            R.string.intro_access_find,
            R.string.intro_access_recent,
            R.string.intro_access_without,
            R.string.intro_access_privacy,
        ).map(::string), page.featureTexts.map { it.toString() })
        assertAccessButtonIsOffered()
    }

    @Test
    @TestId("ABOUT-56")
    fun nextWithoutAccessRecommendsAccessAndNotNowMovesOn() {
        Fixtures.simulateNoAllFilesAccess()
        openAccessPage()
        assertAccessButtonIsOffered()

        intro.tapNext()
        awaitAccessRecommendation()
        assertEquals("The intro must wait on the access page while it asks", ACCESS_PAGE, intro.currentItem())
        Dialogs.tapNegative()
        Dialogs.awaitDialogTitleGone(R.string.intro_access_title)

        intro.awaitPage(ACCESS_PAGE + 1, string(R.string.intro_reading_title))
        assertFalse("Not now must leave file access denied", PermissionManager.hasFullAccess(TestEnvironment.targetContext))
    }

    @Test
    @TestId("ABOUT-59")
    fun skipStaysHiddenUntilTheAccessPageIsPassedWithoutAccess() {
        Fixtures.simulateNoAllFilesAccess()
        home.startFromLauncher()
        intro.awaitShown()
        intro.awaitPage(0, IntroRobot.pageTitle(0))
        assertEquals("Without access the welcome page must hide Skip", View.INVISIBLE, intro.skipButtonVisibility())

        intro.tapNext()
        intro.awaitPage(ACCESS_PAGE, string(R.string.intro_access_title))
        assertEquals("Without access the access page must hide Skip", View.INVISIBLE, intro.skipButtonVisibility())

        intro.tapNext()
        awaitAccessRecommendation()
        Dialogs.tapNegative()
        intro.awaitPage(ACCESS_PAGE + 1, string(R.string.intro_reading_title))
        assertEquals("Past the access page Skip must show again", View.VISIBLE, intro.skipButtonVisibility())
    }

    @Test
    @TestId("ABOUT-61")
    fun skipShowsOnTheFirstTwoPagesWithAccess() {
        Fixtures.ensureAllFilesAccess()
        home.startFromLauncher()
        intro.awaitShown()
        intro.awaitPage(0, IntroRobot.pageTitle(0))
        assertEquals("With access the welcome page must show Skip", View.VISIBLE, intro.skipButtonVisibility())

        intro.tapNext()
        intro.awaitPage(ACCESS_PAGE, string(R.string.intro_access_title))
        assertEquals("With access the access page must show Skip", View.VISIBLE, intro.skipButtonVisibility())
    }

    @Test
    @TestId("ABOUT-62")
    fun theMakeItYoursPageOpensTheColorThemes() {
        Fixtures.ensureAllFilesAccess()
        home.startFromLauncher()
        intro.awaitShown()
        val last = IntroRobot.EXPECTED_PAGE_COUNT - 1
        intro.advanceTo(last)
        intro.awaitPage(last, IntroRobot.pageTitle(last))
        assertTrue("The last page must offer the theme button", intro.actionButtonVisible(last))
        assertEquals("The theme button must read Pick a theme", string(R.string.intro_custom_pick_theme),
            intro.actionButtonText(last))

        intro.tapPageAction()

        Await.until("the Color Theme dialog opens from the intro") { intro.isColorThemeDialogShowing() }
        Screens.assertTopIs(MainIntroActivity::class.java)
    }

    @Test
    @TestId("ABOUT-60")
    fun theAllowAccessButtonAsksWithoutAnExtraDialog() {
        Fixtures.simulateNoAllFilesAccess()
        openAccessPage()
        assertAccessButtonIsOffered()

        intro.tapPageAction()

        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Await.until("the system file access screen opens straight from the button", Await.LONG_TIMEOUT_MS) {
                device.currentPackageName != TestEnvironment.targetPackage
            }
            repeat(BACK_PRESS_BUDGET) {
                if (device.currentPackageName == TestEnvironment.targetPackage) return@repeat
                device.pressBack()
                device.waitForIdle()
            }
        }
        Screens.awaitResumed(MainIntroActivity::class.java, Await.LONG_TIMEOUT_MS)
        assertFalse("The button must not put an app dialog in front of the system request", Dialogs.isAnyShowing())
        intro.awaitPage(ACCESS_PAGE, string(R.string.intro_access_title))
    }

    @Test
    @TestId("ABOUT-57")
    fun theAccessPageAcknowledgesGrantedAccessAndNextAdvances() {
        Fixtures.ensureAllFilesAccess()
        openAccessPage()

        assertFalse("Granted access must hide the unnecessary request button", intro.actionButtonVisible(ACCESS_PAGE))
        assertTrue("Granted access must show its confirmation", intro.actionStateVisible(ACCESS_PAGE))
        assertEquals("The confirmation must read Access allowed", string(R.string.intro_access_allowed),
            intro.actionStateText(ACCESS_PAGE))

        intro.tapNext()
        intro.awaitPage(ACCESS_PAGE + 1, string(R.string.intro_reading_title))
        assertFalse("The next page must not inherit the recycled access button", intro.actionButtonVisible(ACCESS_PAGE + 1))
        assertFalse("The next page must not inherit the recycled access confirmation", intro.actionStateVisible(ACCESS_PAGE + 1))
    }

    @Test
    @TestId("ABOUT-58")
    fun grantingAccessWhileTheIntroIsOpenRefreshesTheSamePage() {
        Fixtures.simulateNoAllFilesAccess()
        openAccessPage()
        assertAccessButtonIsOffered()

        val opened = Screens.awaitResumed(MainIntroActivity::class.java)
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        assertTrue("The system must accept the Home key", device.pressHome())
        Screens.awaitStage(opened, Stage.STOPPED)
        Fixtures.stopSimulatingAccess()
        TestEnvironment.onMainThread {
            opened.startActivity(
                Intent(opened, MainIntroActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }

        assertSame(
            "Returning must resume the intro that was left, not a new one",
            opened, Screens.awaitResumed(MainIntroActivity::class.java),
        )
        Await.until("the access page hides its request button after access is granted") {
            !intro.actionButtonVisible(ACCESS_PAGE)
        }
        assertTrue("Granted access must show its confirmation", intro.actionStateVisible(ACCESS_PAGE))
        assertEquals("The confirmation must read Access allowed", string(R.string.intro_access_allowed),
            intro.actionStateText(ACCESS_PAGE))
        assertEquals("The intro must stay on the access page", ACCESS_PAGE, intro.currentItem())
        intro.awaitPage(ACCESS_PAGE, string(R.string.intro_access_title))
    }

    private fun openAccessPage() {
        home.startFromLauncher()
        intro.awaitShown()
        intro.awaitPage(0, IntroRobot.pageTitle(0))
        intro.advanceTo(ACCESS_PAGE)
        intro.awaitPage(ACCESS_PAGE, string(R.string.intro_access_title))
    }

    private fun assertAccessButtonIsOffered() {
        assertTrue("Without access the page must offer the access button", intro.actionButtonVisible(ACCESS_PAGE))
        assertEquals("The request button must read Allow access", string(R.string.intro_access_allow),
            intro.actionButtonText(ACCESS_PAGE))
        assertFalse("Without access the page must hide the granted confirmation", intro.actionStateVisible(ACCESS_PAGE))
    }

    private fun awaitAccessRecommendation() {
        Dialogs.awaitDialogTitled(R.string.intro_access_title)
        onView(withId(android.R.id.message)).inRoot(isDialog())
            .check(matches(withText(R.string.intro_access_recommended)))
        onView(withId(android.R.id.button1)).inRoot(isDialog())
            .check(matches(withText(R.string.intro_access_allow)))
        onView(withId(android.R.id.button2)).inRoot(isDialog())
            .check(matches(withText(R.string.storage_permission_not_now)))
    }

    private fun string(resId: Int): String = TestEnvironment.targetContext.getString(resId)

    private companion object {
        const val ACCESS_PAGE = 1
        const val BACK_PRESS_BUDGET = 4
    }
}
