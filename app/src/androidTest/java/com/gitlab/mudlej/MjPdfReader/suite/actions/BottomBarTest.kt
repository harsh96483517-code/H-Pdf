// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.actions

import com.gitlab.mudlej.MjPdfReader.data.DualPageStep
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.core.Snackbars
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.core.Toasts
import com.gitlab.mudlej.MjPdfReader.suite.rules.SuiteRules
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ConfigurableAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import com.gitlab.mudlej.MjPdfReader.suite.core.Dialogs
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.suite.robot.SelectionRobot
import com.gitlab.mudlej.MjPdfReader.suite.selection.SelectionCard

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class BottomBarTest {

    private val suite = SuiteRules.standard()
    private val cleanup = ActionsCleanupRule.forFixtures(ActionsFixtures.NORMAL)

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(suite).around(cleanup)

    private val act = ActionsRobot()
    private val reader = act.reader()
    private val selection = SelectionRobot()

    @Test
    @TestId("ACT-18")
    fun aCleanInstallShowsNoBottomBarEvenThoughSevenActionsAreSelectedForIt() {
        act.openReader {
            BottomBar.assertStaysHidden()
            ActionsPreferences.assertUnset(Preferences.bottomBarEnabledKey)
            assertEquals(
                "a clean install resolves seven bottom bar actions even while the bar itself is off",
                ActionsPreferences.DEFAULT_BOTTOM_BAR_SIZE,
                Preferences(SettingsSeeder.preferences).getBottomBarActions().size,
            )
        }
    }

    @Test
    @TestId("ACT-19")
    fun theEnabledBottomBarIsExactlyTheShippedDefaultSetInTheShippedOrder() {
        ActionsPreferences.seedBottomBarEnabled(true)

        act.openReader {
            BottomBar.awaitVisible()
            BottomBar.awaitChildCount(ActionsPreferences.DEFAULT_BOTTOM_BAR_SIZE)
            BottomBar.awaitLabels(
                listOf(
                    ActionLabels.switchTheme(pdfDarkTheme = false),
                    ActionLabels.of(ConfigurableAction.TABLE_OF_CONTENTS),
                    ActionLabels.of(ConfigurableAction.SEARCH),
                    ActionLabels.of(ConfigurableAction.TEXT_MODE),
                    ActionLabels.of(ConfigurableAction.GO_TO_PAGE),
                    ActionLabels.bookmark(currentPageBookmarked = false),
                    ActionLabels.of(ConfigurableAction.SETTINGS),
                )
            )
        }
    }

    @Test
    @TestId("ACT-20")
    fun aCustomSelectionAndOrderIsWhatTheReaderBuilds() {
        ActionsPreferences.seedBottomBar(
            selected = listOf(
                ConfigurableAction.PRINT,
                ConfigurableAction.SHARE,
                ConfigurableAction.SCREENSHOT,
            ),
            order = listOf(
                ConfigurableAction.SCREENSHOT,
                ConfigurableAction.SHARE,
                ConfigurableAction.PRINT,
            ),
        )

        act.openReader {
            BottomBar.awaitVisible()
            BottomBar.awaitChildCount(3)
            BottomBar.awaitLabels(
                listOf(
                    ActionLabels.of(ConfigurableAction.SCREENSHOT),
                    ActionLabels.of(ConfigurableAction.SHARE),
                    ActionLabels.of(ConfigurableAction.PRINT),
                )
            )
        }
    }

    @Test
    @TestId("ACT-21")
    fun aBottomBarButtonRunsItsRealHandler() {
        ActionsPreferences.seedBottomBarEnabled(true)

        act.openReader {
            BottomBar.awaitVisible()
            reader.awaitPageIndex(0)

            BottomBar.tap(ActionLabels.of(ConfigurableAction.GO_TO_PAGE))

            GoToPageEntry.awaitShown()
            assertEquals(
                "the go to page entry opens on the page the reader is showing, one based",
                (reader.readState().page ?: -1) + 1,
                GoToPageEntry.currentEntryPage(),
            )
            assertEquals(
                "the entry names the open document's length",
                ActionsFixtures.NORMAL_PAGES,
                GoToPageEntry.pageCount(),
            )
        }
    }

    @Test
    @TestId("ACT-22")
    fun aLongPressNamesAnIconOnlyButtonInsteadOfRunningIt() {
        ActionsPreferences.seedBottomBarEnabled(true)

        act.openReader {
            BottomBar.awaitVisible()

            BottomBar.longPress(ActionLabels.of(ConfigurableAction.SEARCH))

            Toasts.awaitText(ActionLabels.of(ConfigurableAction.SEARCH))
            assertFalse(
                "the long press must be consumed, so the search dialog must not have opened",
                anyTextEntryDialogShown(),
            )
        }
    }

    @Test
    @TestId("ACT-23")
    fun anUnavailableActionIsDroppedFromTheBarRatherThanBuiltAndRefused() {
        ActionsPreferences.seedBottomBar(
            selected = listOf(
                ConfigurableAction.READING_DIRECTION,
                ConfigurableAction.DUAL_PAGE,
                ConfigurableAction.SEARCH,
            ),
            order = listOf(
                ConfigurableAction.READING_DIRECTION,
                ConfigurableAction.DUAL_PAGE,
                ConfigurableAction.SEARCH,
            ),
        )
        SettingsSeeder.seedReadingMode(
            singlePage = false,
            horizontalScroll = false,
            dualPage = false,
        )

        act.openReader {
            BottomBar.awaitVisible()
            BottomBar.awaitChildCount(2)
            BottomBar.awaitLabels(
                listOf(
                    ActionLabels.dualPage(DualPageStep.OFF),
                    ActionLabels.of(ConfigurableAction.SEARCH),
                )
            )
            BottomBar.assertNoLabel(ActionLabels.of(ConfigurableAction.READING_DIRECTION))
        }
    }

    @Test
    @TestId("ACT-24")
    fun anEnabledButEmptyBarTakesNoReadingSpace() {
        ActionsPreferences.seedEmptyBottomBar()

        act.openReader {
            BottomBar.awaitChildCount(0)
            BottomBar.assertStaysHidden()
        }
    }

    @Test
    @TestId("ACT-25")
    fun fullscreenTakesTheBarAwayAndLeavingFullscreenGivesItBack() {
        ActionsPreferences.seedBottomBarEnabled(true)

        act.openReader {
            BottomBar.awaitVisible()
            BottomBar.awaitChildCount(ActionsPreferences.DEFAULT_BOTTOM_BAR_SIZE)
            val labelsBefore = BottomBar.labels()

            act.enterFullscreen()
            BottomBar.awaitHidden()
            assertEquals(
                "fullscreen hides the bar without turning the user's preference off",
                true,
                ActionsPreferences.bottomBarEnabled(),
            )

            act.revealOverlayColumn()
            FullScreenOverlay.awaitColumnVisible()
            FullScreenOverlay.tap(ActionLabels.string(R.string.exit_fullscreen_button))

            act.awaitActionBarShown()
            BottomBar.awaitVisible()
            BottomBar.awaitChildCount(ActionsPreferences.DEFAULT_BOTTOM_BAR_SIZE)
            assertEquals("leaving fullscreen restores the same bar", labelsBefore, BottomBar.labels())
        }
    }

    @Test
    @TestId("ACT-26")
    @TestDuration(DurationCategory.NORMAL)
    fun oneActionPlacedInTwoSurfacesWorksFromEachOfThemIndependently() {
        ActionsPreferences.seedPrimaryAction(ConfigurableAction.SCREENSHOT)
        ActionsPreferences.seedBottomBar(selected = listOf(ConfigurableAction.SCREENSHOT))

        act.openReader {
            BottomBar.awaitVisible()
            val screenshotLabel = ActionLabels.of(ConfigurableAction.SCREENSHOT)

            ToolbarItems.awaitLabel(ToolbarItems.primaryId, screenshotLabel)
            val barLabels = BottomBar.labels()
            val toolbarLabel = ToolbarItems.labelOf(ToolbarItems.primaryId)
            assertTrue(
                "the same action must be built into both surfaces at once rather than moving between them, " +
                    "toolbar reads \"$toolbarLabel\" and the bar reads $barLabels",
                toolbarLabel == screenshotLabel && barLabels.contains(screenshotLabel),
            )

            ToolbarItems.tapPrimary()
            Snackbars.awaitText(ActionLabels.string(R.string.screenshot_saved))
            awaitScreenshotKeys(1)
            Snackbars.awaitGone()

            BottomBar.tap(screenshotLabel)
            Snackbars.awaitText(ActionLabels.string(R.string.screenshot_saved))

            val captures = awaitScreenshotKeys(2)
            assertEquals(
                "each surface writes its own capture",
                2,
                captures.distinct().size,
            )
        }
    }

    @Test
    @TestId("ACT-65")
    fun theBarIsDockedFullWidthAtTheBottomOfTheReaderBelowThePages() {
        ActionsPreferences.seedBottomBarEnabled(true)

        act.openReader {
            BottomBar.awaitVisible()
            val bar = BottomBar.barBoundsOnScreen()
            val readerArea = BottomBar.readerBoundsOnScreen()
            val pages = BottomBar.pagesBoundsOnScreen()

            assertEquals("the bar ends flush with the bottom of the reader", readerArea.bottom, bar.bottom)
            assertEquals("the bar starts at the reader's left edge", readerArea.left, bar.left)
            assertEquals("the bar spans the reader's full width", readerArea.width(), bar.width())
            assertTrue(
                "the bar must sit in the lower half of the reader, it spans $bar inside $readerArea",
                bar.top > readerArea.centerY(),
            )
            assertTrue(
                "the pages must end above the bar, they end at ${pages.bottom} and the bar begins at ${bar.top}",
                pages.bottom <= bar.top,
            )
        }
    }

    @Test
    @TestId("ACT-66")
    fun theSelectionCardSitsAboveTheBarWhichStaysVisibleThroughoutTheSelection() {
        ActionsPreferences.seedBottomBarEnabled(true)

        act.openReader {
            BottomBar.awaitVisible()
            val pagesBefore = BottomBar.pagesBoundsOnScreen()

            ActionsHighlights.startSelectionOnUnhighlightedText(selection)
            SelectionCard.awaitShown()

            BottomBar.assertStaysVisible()
            val card = SelectionCard.boundsOnScreen()
            val bar = BottomBar.barBoundsOnScreen()
            assertTrue(
                "the selection card must end above the bar, the card spans $card and the bar $bar",
                card.bottom <= bar.top,
            )
            assertEquals(
                "showing the card must not resize the pages under the selection",
                pagesBefore,
                BottomBar.pagesBoundsOnScreen(),
            )

            SelectionCard.tap(R.id.textSelectionDiscardButton)
            SelectionCard.awaitGone()

            BottomBar.assertStaysVisible()
            assertEquals(
                "the bar keeps the same buttons after the selection ends",
                ActionsPreferences.DEFAULT_BOTTOM_BAR_SIZE,
                BottomBar.childCount(),
            )
        }
    }

    private fun anyTextEntryDialogShown(): Boolean =
        Dialogs.isAnyShowing() &&
            Dialogs.hasViewOnScreen(R.id.editText)

    private fun awaitScreenshotKeys(expectedCount: Int): List<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ScreenshotOracle.awaitRowCount(screenshotPrefix(), expectedCount).map { it.id.toString() }
        } else {
            ScreenshotOracle.awaitPublicPictureCount(screenshotPrefix(), expectedCount).map { it.canonicalPath }
        }

    private fun screenshotPrefix(): String = ActionsFixtures.screenshotPrefix(ActionsFixtures.NORMAL)
}
