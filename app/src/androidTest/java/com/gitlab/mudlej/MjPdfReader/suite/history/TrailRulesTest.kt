// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.history

import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.actions.ToolbarItems
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ConfigurableAction
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class TrailRulesTest {

    @get:Rule
    val rules = SuiteRules.standard()

    private val hist = HistoryReader()

    @Test
    @TestId("HIST-38")
    fun aJumpToThePageYouAreAlreadyOnRecordsNothing() {
        openAlpha {
            hist.goToPageWithoutMoving(1)

            hist.assertBackStackStaysEmpty()
            assertEquals("a no-op jump must not move the reader", 0 as Int?, hist.reader.readState().page)

            assertFalse("a no-op jump must leave Navigation History greyed out", hist.isNavigationHistoryTileEnabled())
        }
    }

    @Test
    @TestId("HIST-39")
    fun revisitingAPageAlreadyInTheTrailDoesNotDuplicateIt() {
        openAlpha {
            hist.jumpToPage(5)
            hist.jumpToPage(1)
            hist.jumpToPage(11)

            val rows = hist.openNavigationHistory().awaitRowCount(3)
            assertEquals(
                "the trail holds a single row for page one",
                1,
                rows.count { it.title == page(1) },
            )
            assertEquals(
                "the trail holds a single row for page five",
                1,
                rows.count { it.title == page(5) },
            )
            assertEquals("the page just reached is the current one", page(11), rows[0].title)
        }
    }

    @Test
    @TestId("HIST-40")
    @TestDuration(DurationCategory.LONG)
    fun theBackStackIsCappedAtFiftyEntries() {
        SettingsSeeder.seed(Preferences.primaryButtonActionKey, ConfigurableAction.GO_TO_PAGE.id)
        ActivityScenario.launch<MainActivity>(HistoryReader.viewIntent(HistoryFixtures.LARGE)).use {
            hist.awaitReady()
            hist.reader.awaitPageIndex(0)
            ToolbarItems.awaitLabel(ToolbarItems.primaryId, TestEnvironment.appString(R.string.go_to_page))

            val visited = mutableListOf(0)
            for (jump in 1..JUMPS) {
                val pageIndex = jump * PAGE_STEP
                ToolbarItems.tapPrimary()
                hist.enterGoToPage(pageIndex + 1)
                hist.reader.awaitPageIndex(pageIndex)
                visited += pageIndex
            }

            hist.awaitBackStackSize(CAP)
            val backStack = hist.backStackPages()
            assertEquals(
                "the oldest entries are dropped once the cap is reached",
                visited.take(JUMPS).drop(JUMPS - CAP),
                backStack,
            )
            assertEquals(
                "the first surviving entry is the origin the sixth jump recorded",
                visited[JUMPS - CAP],
                backStack.first(),
            )
            assertFalse("the page the reading started on is gone", backStack.contains(0))
        }
    }

    @Test
    @TestId("HIST-46")
    fun theNavigationHistorySnackbarFollowsAJumpMadeWhileItIsOpen() {
        openAlpha {
            hist.jumpToPage(5)

            val controls = hist.openNavigationSnackbar()
            controls.tapBack()
            hist.reader.awaitPageIndex(0)
            Await.until("Jump Forward is enabled after jumping back") { controls.isForwardEnabled() }
            assertFalse("Jump Back is disabled at the start of the trail", controls.isBackEnabled())

            hist.jumpToPage(10)

            assertTrue("the snackbar stays open across a jump made from the menu", controls.isShown())
            Await.until("Jump Back is enabled after the new jump") { controls.isBackEnabled() }
            assertFalse("the new jump clears the forward trail", controls.isForwardEnabled())
            controls.close()
        }
    }

    @Test
    @TestId("HIST-48")
    fun theNavigationHistorySnackbarComesBackAfterAnotherMessageUntilItIsClosed() {
        openAlpha {
            hist.jumpToPage(5)
            val controls = hist.openNavigationSnackbar()

            tapDocumentTitle()
            Await.until("the title message takes the place of the Navigation History snackbar") {
                isMessageShown() && !controls.isShown()
            }
            Await.until("the Navigation History snackbar comes back once the title message ends", Await.LONG_TIMEOUT_MS) {
                !isMessageShown() && controls.isShown()
            }
            assertTrue("Jump Back stays enabled after the snackbar comes back", controls.isBackEnabled())

            controls.close()
            controls.awaitGone()
            tapDocumentTitle()
            Await.until("the title message shows after the snackbar is closed") { isMessageShown() }
            Await.until("the title message ends", Await.LONG_TIMEOUT_MS) { !isMessageShown() }
            assertFalse("a closed Navigation History snackbar stays closed after a message", controls.isShown())
        }
    }

    private fun tapDocumentTitle() {
        onView(withId(R.id.actionbarTitle)).perform(click())
        TestEnvironment.waitForIdleSync()
    }

    private fun isMessageShown(): Boolean =
        TestEnvironment.uiDevice.hasObject(By.res(TestEnvironment.targetPackage, "snackbar_text"))

    private fun openAlpha(block: () -> Unit) {
        ActivityScenario.launch<MainActivity>(HistoryReader.viewIntent(HistoryFixtures.ALPHA)).use {
            hist.awaitReady()
            hist.reader.awaitPageIndex(0)
            block()
        }
    }

    private fun page(oneBasedPage: Int) = NavigationHistoryScreen.pageLabel(oneBasedPage)

    private companion object {
        const val JUMPS = 55
        const val CAP = 50
        const val PAGE_STEP = 8
    }
}
