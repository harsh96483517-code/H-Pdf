// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.history

import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import android.view.View
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.Screens
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import com.gitlab.mudlej.MjPdfReader.ui.tableofcontents.TableOfContentsActivity
import org.hamcrest.CoreMatchers.allOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class JumpBackSnackbarTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val hist = HistoryReader()

    @Test
    @TestId("HIST-30")
    fun aTableOfContentsJumpOffersAWayBackToTheContents() {
        open(HistoryFixtures.TOC) { _ ->
            TableOfContentsRoute.openFromReader(hist)
            TableOfContentsRoute.tapEntry(HistoryFixtures.TOC_RESULTS_TITLE)

            Screens.awaitGone(TableOfContentsActivity::class.java)
            hist.reader.awaitPageIndex(HistoryFixtures.TOC_RESULTS_PAGE)
            JumpBackSnackbars.awaitText(JumpBackSnackbars.backToTableOfContents())

            JumpBackSnackbars.tapMessage()

            TableOfContentsRoute.awaitResumed()
        }
    }

    @Test
    @TestId("HIST-31")
    fun aLinkJumpOffersAWayBackNamingTheOriginPage() {
        open(HistoryFixtures.LINKS) { _ ->
            hist.jumpToPage(HistoryFixtures.LINK_ORIGIN_PAGE + 1)
            hist.reader.awaitFullQualityRender()

            hist.tapAtPageFraction(HistoryFixtures.LINK_CENTRE_X_FRACTION, HistoryFixtures.LINK_CENTRE_Y_FRACTION)

            hist.reader.awaitPageIndex(HistoryFixtures.LINK_DESTINATION_PAGE)
            val expected = JumpBackSnackbars.backToPage(HistoryFixtures.LINK_ORIGIN_PAGE + 1)
            JumpBackSnackbars.awaitText(expected)
            assertEquals("the snackbar names the page the link was followed from", expected, JumpBackSnackbars.requireSingle())

            JumpBackSnackbars.tapMessage()

            hist.reader.awaitPageIndex(HistoryFixtures.LINK_ORIGIN_PAGE)
            JumpBackSnackbars.awaitGone()
        }
    }

    @Test
    @TestId("HIST-32")
    @TestDuration(DurationCategory.LONG)
    fun theJumpBackSnackbarDoesNotTimeOutAndDoneDismissesIt() {
        open(HistoryFixtures.LINKS) { _ ->
            hist.jumpToPage(HistoryFixtures.LINK_ORIGIN_PAGE + 1)
            hist.reader.awaitFullQualityRender()
            hist.tapAtPageFraction(HistoryFixtures.LINK_CENTRE_X_FRACTION, HistoryFixtures.LINK_CENTRE_Y_FRACTION)
            hist.reader.awaitPageIndex(HistoryFixtures.LINK_DESTINATION_PAGE)

            val expected = JumpBackSnackbars.backToPage(HistoryFixtures.LINK_ORIGIN_PAGE + 1)
            JumpBackSnackbars.awaitText(expected)

            repeat(PAGE_TURNS) { hist.turnPageForward() }
            JumpBackSnackbars.holdShown(expected, OBSERVATION_WINDOW_MS)

            val pageBeforeDone = hist.reader.readState().page
            JumpBackSnackbars.tapDone()

            JumpBackSnackbars.awaitGone()
            assertEquals(
                "dismissing the offer must not move the reader",
                pageBeforeDone,
                hist.reader.readState().page,
            )
        }
    }

    @Test
    @TestId("HIST-33")
    @TestDuration(DurationCategory.NORMAL)
    fun aSecondJumpReplacesTheFirstSnackbar() {
        open(HistoryFixtures.LINKS) { _ ->
            hist.jumpToPage(HistoryFixtures.LINK_ORIGIN_PAGE + 1)
            hist.reader.awaitFullQualityRender()
            hist.tapAtPageFraction(HistoryFixtures.LINK_CENTRE_X_FRACTION, HistoryFixtures.LINK_CENTRE_Y_FRACTION)
            hist.reader.awaitPageIndex(HistoryFixtures.LINK_DESTINATION_PAGE)
            JumpBackSnackbars.awaitText(JumpBackSnackbars.backToPage(HistoryFixtures.LINK_ORIGIN_PAGE + 1))

            hist.jumpToPage(HistoryFixtures.SECOND_LINK_ORIGIN_PAGE + 1)
            hist.reader.awaitFullQualityRender()
            hist.tapAtPageFraction(HistoryFixtures.LINK_CENTRE_X_FRACTION, HistoryFixtures.LINK_CENTRE_Y_FRACTION)
            hist.reader.awaitPageIndex(HistoryFixtures.SECOND_LINK_DESTINATION_PAGE)

            val expected = JumpBackSnackbars.backToPage(HistoryFixtures.SECOND_LINK_ORIGIN_PAGE + 1)
            JumpBackSnackbars.awaitText(expected)
            assertEquals(
                "two jumps must never leave two competing offers on screen",
                expected,
                JumpBackSnackbars.requireSingle(),
            )
        }
    }

    @Test
    @TestId("HIST-49")
    fun turningTheBackToPopupOffDismissesTheOneOnScreen() {
        open(HistoryFixtures.TOC) { scenario ->
            TableOfContentsRoute.openFromReader(hist)
            TableOfContentsRoute.tapEntry(HistoryFixtures.TOC_RESULTS_TITLE)
            Screens.awaitGone(TableOfContentsActivity::class.java)
            JumpBackSnackbars.awaitText(JumpBackSnackbars.backToTableOfContents())

            scenario.moveToState(Lifecycle.State.STARTED)
            TestEnvironment.defaultPreferences.edit()
                .putBoolean(Preferences.showJumpBackPopupKey, false)
                .commit()
            scenario.moveToState(Lifecycle.State.RESUMED)

            JumpBackSnackbars.awaitGone()
        }
    }

    @Test
    @TestId("HIST-50")
    @TestDuration(DurationCategory.NORMAL)
    fun theHideOptionIsAnIconInTheSameRowAndSilencesThePopup() {
        open(HistoryFixtures.TOC) { _ ->
            TableOfContentsRoute.openFromReader(hist)
            TableOfContentsRoute.tapEntry(HistoryFixtures.TOC_RESULTS_TITLE)
            Screens.awaitGone(TableOfContentsActivity::class.java)
            JumpBackSnackbars.awaitText(JumpBackSnackbars.backToTableOfContents())
            JumpBackSnackbars.tapMessage()
            TableOfContentsRoute.awaitResumed()
            TableOfContentsRoute.tapEntry(HistoryFixtures.TOC_RESULTS_TITLE)
            Screens.awaitGone(TableOfContentsActivity::class.java)
            JumpBackSnackbars.awaitText(JumpBackSnackbars.backToTableOfContents())

            val row = TestEnvironment.onMainThread {
                val activity = checkNotNull(TestEnvironment.resumedActivity())
                val hide = activity.findViewById<View>(R.id.jump_back_hide_for_session)
                val message = activity.findViewById<TextView>(JumpBackSnackbars.MESSAGE_ID)
                val done = activity.findViewById<TextView>(com.google.android.material.R.id.snackbar_action)
                PopupRow(
                    hideShown = hide?.isShown == true,
                    hideDescription = hide?.contentDescription?.toString(),
                    hideCentre = hide?.let(::centreY),
                    doneCentre = centreY(done),
                    messageTop = screenTop(message),
                    messageBottom = screenTop(message) + message.height,
                    doneEllipsized = done.layout?.let { layout -> (0 until layout.lineCount).any { layout.getEllipsisCount(it) > 0 } } == true,
                )
            }

            assertTrue("the second popup offers Hide for this session", row.hideShown)
            assertEquals(
                "the hide icon is described by the hide string",
                TestEnvironment.targetContext.getString(R.string.jump_back_hide_for_session),
                row.hideDescription,
            )
            assertTrue(
                "the hide icon sits in the message row, read ${row.hideCentre} against ${row.messageTop}..${row.messageBottom}",
                row.hideCentre != null && row.hideCentre in row.messageTop..row.messageBottom,
            )
            assertTrue(
                "Done sits in the message row, read ${row.doneCentre} against ${row.messageTop}..${row.messageBottom}",
                row.doneCentre in row.messageTop..row.messageBottom,
            )
            assertTrue("Done keeps its whole label", !row.doneEllipsized)

            onView(allOf(withId(R.id.jump_back_hide_for_session), isDisplayed())).perform(click())
            JumpBackSnackbars.awaitGone()
            TableOfContentsRoute.openFromReader(hist)
            TableOfContentsRoute.tapEntry(HistoryFixtures.TOC_RESULTS_TITLE)
            Screens.awaitGone(TableOfContentsActivity::class.java)
            Await.assertThroughout(
                condition = "a hidden popup does not come back in the same session",
                windowMs = OBSERVATION_WINDOW_MS / 5,
            ) { JumpBackSnackbars.texts().isEmpty() }
        }
    }

    private class PopupRow(
        val hideShown: Boolean,
        val hideDescription: String?,
        val hideCentre: Int?,
        val doneCentre: Int,
        val messageTop: Int,
        val messageBottom: Int,
        val doneEllipsized: Boolean,
    )

    private fun screenTop(view: View): Int {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        return location[1]
    }

    private fun centreY(view: View): Int = screenTop(view) + view.height / 2

    private fun open(name: String, block: (ActivityScenario<MainActivity>) -> Unit) {
        ActivityScenario.launch<MainActivity>(HistoryReader.viewIntent(name)).use { scenario ->
            hist.awaitReady()
            hist.reader.awaitPageIndex(0)
            block(scenario)
        }
    }

    private companion object {
        const val PAGE_TURNS = 3
        const val OBSERVATION_WINDOW_MS = 10_000L
    }
}
