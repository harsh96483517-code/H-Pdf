// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.settings

import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import android.animation.ValueAnimator
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.PageFitPolicy
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.ReadingMode
import com.gitlab.mudlej.MjPdfReader.data.TapToTurnZones
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class ReadingModeSettingsTest : SettingsTestCase() {

    @Test
    @TestId("SET-22")
    fun choosingDualPageWritesAllThreeLayoutBooleansAtOnce() {
        launchSettingsOn(SettingsPage.READING).use {
            ReadingModeDialogRobot.open(readingModeTitle)
            assertNull(
                "the reading mode picker commits on tap, so it offers no confirm button",
                SettingsDialog.buttonLabel(SettingsDialog.POSITIVE),
            )

            ReadingModeDialogRobot.pick(ReadingMode.DUAL_PAGE)
            ReadingModeDialogRobot.awaitGone()

            SettingsPrefs.awaitBoolean(Preferences.dualPageModeKey, true)
            SettingsPrefs.assertBoolean(Preferences.horizontalScrollKey, false)
            SettingsPrefs.assertBoolean(Preferences.singlePageModeKey, false)

            val summary = SettingsScreen.awaitRow(readingModeTitle).summaryOrEmpty()
            assertEquals(
                "the row leads with the chosen mode and follows it with that mode's own summary line",
                SettingsStrings.of(R.string.reading_mode_dual_page) + "\n" +
                    SettingsStrings.of(R.string.dual_page_mode_summary),
                summary,
            )
        }
    }

    @Test
    @TestId("SET-23")
    fun singlePageModeMarksEverySettingItTakesOverAndFreesTapToTurn() {
        launchSettingsOn(SettingsPage.READING).use {
            assertFalse(
                "Tap to Turn is unusable before single page mode is chosen",
                SettingsScreen.row(tapToTurnTitle).enabled,
            )

            ReadingModeDialogRobot.open(readingModeTitle)
            ReadingModeDialogRobot.pick(ReadingMode.SINGLE_PAGE)
            ReadingModeDialogRobot.awaitGone()

            SettingsPrefs.awaitBoolean(Preferences.singlePageModeKey, true)
            SettingsPrefs.assertBoolean(Preferences.horizontalScrollKey, false)
            SettingsPrefs.assertBoolean(Preferences.dualPageModeKey, false)

            val reason = SettingsStrings.overriddenBy(R.string.single_page_mode_title)
            listOf(
                R.string.dual_page_first_page_alone_title,
                R.string.snap,
                R.string.fling,
                R.string.browser_scroll_mode_title,
                R.string.page_fit_title,
            ).forEach { titleRes -> assertOverridden(SettingsStrings.of(titleRes), reason) }

            SettingsScreen.awaitEnabled(tapToTurnTitle, true)
        }
    }

    @Test
    @TestId("SET-24")
    fun horizontalModeMarksTheRowsItTakesOverAndLeavesTapToTurnUnusable() {
        launchSettingsOn(SettingsPage.READING).use {
            ReadingModeDialogRobot.open(readingModeTitle)
            ReadingModeDialogRobot.pick(ReadingMode.HORIZONTAL)
            ReadingModeDialogRobot.awaitGone()

            SettingsPrefs.awaitBoolean(Preferences.horizontalScrollKey, true)
            SettingsPrefs.assertBoolean(Preferences.singlePageModeKey, false)
            SettingsPrefs.assertBoolean(Preferences.dualPageModeKey, false)

            val reason = SettingsStrings.overriddenBy(R.string.horizontal_scrolling_mode)
            assertOverridden(SettingsStrings.of(R.string.browser_scroll_mode_title), reason)
            assertOverridden(SettingsStrings.of(R.string.dual_page_first_page_alone_title), reason)

            assertFalse(
                "only single page mode enables Tap to Turn, so horizontal leaves it disabled",
                SettingsScreen.row(tapToTurnTitle).enabled,
            )
        }
    }

    @Test
    @TestId("SET-25")
    @TestDuration(DurationCategory.NORMAL)
    fun cancellingTheReadingModePickerChangesNothingAndResetReturnsToContinuous() {
        launchSettingsOn(SettingsPage.READING).use {
            ReadingModeDialogRobot.open(readingModeTitle)
            SettingsDialog.cancel()
            ReadingModeDialogRobot.awaitGone()

            SettingsPrefs.assertUnset(
                Preferences.singlePageModeKey,
                Preferences.horizontalScrollKey,
                Preferences.dualPageModeKey,
            )

            ReadingModeDialogRobot.open(readingModeTitle)
            ReadingModeDialogRobot.pick(ReadingMode.DUAL_PAGE)
            ReadingModeDialogRobot.awaitGone()
            SettingsPrefs.awaitBoolean(Preferences.dualPageModeKey, true)

            ReadingModeDialogRobot.open(readingModeTitle)
            SettingsDialog.reset()
            ReadingModeDialogRobot.awaitGone()

            SettingsPrefs.awaitBoolean(Preferences.dualPageModeKey, false)
            SettingsPrefs.assertBoolean(Preferences.horizontalScrollKey, false)
            SettingsPrefs.assertBoolean(Preferences.singlePageModeKey, false)
            assertTrue(
                "the row falls back to the Continuous label",
                SettingsScreen.awaitRow(readingModeTitle).summaryOrEmpty()
                    .startsWith(SettingsStrings.of(R.string.reading_mode_continuous)),
            )
        }
    }

    @Test
    @TestId("SET-99")
    fun theReadingModeDialogShowsFourPreviewTilesInATwoByTwoGridWithTheStoredModeSelected() {
        SettingsSeeder.seedReadingMode(singlePage = false, horizontalScroll = true, dualPage = false)
        launchSettingsOn(SettingsPage.READING).use {
            ReadingModeDialogRobot.open(readingModeTitle)
            val tiles = ReadingModeDialogRobot.tiles()

            assertEquals("the tiles in order", ReadingMode.entries.map { it.name }, tiles.map { it.mode })
            assertEquals(
                "each tile is labelled with its mode",
                ReadingMode.entries.map { SettingsStrings.of(it.labelRes) },
                tiles.map { it.label },
            )
            assertEquals(
                "each tile carries its short summary",
                ReadingMode.entries.map { SettingsStrings.of(it.briefRes) },
                tiles.map { it.summary },
            )
            assertEquals("only the stored mode is selected", listOf(ReadingMode.HORIZONTAL.name), ReadingModeDialogRobot.checkedModes())
            assertEquals("the tiles form two columns", 2, tiles.map { it.bounds.left }.distinct().size)
            assertEquals("the tiles form two rows", 2, tiles.map { it.bounds.top }.distinct().size)
            tiles.forEach { tile ->
                assertEquals("the ${tile.mode} label fits on one line", 1, tile.labelLines)
                assertFalse("the ${tile.mode} summary is shown in full", tile.summaryEllipsized)
            }

            SettingsDialog.cancel()
            ReadingModeDialogRobot.awaitGone()
            SettingsPrefs.awaitBoolean(Preferences.horizontalScrollKey, true)
        }
    }

    @Test
    @TestId("SET-100")
    @TestDuration(DurationCategory.NORMAL)
    fun pickingEachTileStoresThatModeShowsItsSummaryAndResetReturnsToContinuous() {
        launchSettingsOn(SettingsPage.READING).use {
            listOf(ReadingMode.DUAL_PAGE, ReadingMode.HORIZONTAL, ReadingMode.SINGLE_PAGE, ReadingMode.CONTINUOUS).forEach { mode ->
                ReadingModeDialogRobot.open(readingModeTitle)
                ReadingModeDialogRobot.pick(mode)
                ReadingModeDialogRobot.awaitGone()

                assertStoredMode(mode)
                SettingsScreen.awaitRowSummaryIs(readingModeTitle, rowSummaryOf(mode))

                ReadingModeDialogRobot.open(readingModeTitle)
                ReadingModeDialogRobot.awaitChecked(mode)
                SettingsDialog.cancel()
                ReadingModeDialogRobot.awaitGone()
            }

            ReadingModeDialogRobot.open(readingModeTitle)
            ReadingModeDialogRobot.pick(ReadingMode.SINGLE_PAGE)
            ReadingModeDialogRobot.awaitGone()
            assertStoredMode(ReadingMode.SINGLE_PAGE)

            ReadingModeDialogRobot.open(readingModeTitle)
            SettingsDialog.reset()
            ReadingModeDialogRobot.awaitGone()
            assertStoredMode(ReadingMode.CONTINUOUS)
            SettingsScreen.awaitRowSummaryIs(readingModeTitle, rowSummaryOf(ReadingMode.CONTINUOUS))
        }
    }

    @Test
    @TestId("SET-101")
    fun thePreviewsAnimateOnlyWhenAnimatorsAreOnAndStopWhenTheDialogCloses() {
        launchSettingsOn(SettingsPage.READING).use {
            ReadingModeDialogRobot.open(readingModeTitle)
            val enabled = TestEnvironment.onMainThread { ValueAnimator.areAnimatorsEnabled() }
            assertEquals(
                "with animator duration scale ${if (enabled) "on" else "at 0"} every preview " +
                    if (enabled) "animates" else "holds a still frame",
                List(ReadingMode.entries.size) { enabled },
                ReadingModeDialogRobot.tiles().map { it.animating },
            )
            val previews = ReadingModeDialogRobot.previews()

            SettingsDialog.cancel()
            ReadingModeDialogRobot.awaitGone()
            assertEquals(
                "no preview keeps animating after the dialog closes",
                List(previews.size) { false },
                TestEnvironment.onMainThread { previews.map { it.isAnimating } },
            )
        }
    }

    @Test
    @TestId("SET-26")
    fun browserLikeScrollingDisablesSnapAndFlingWithoutLeavingThePage() {
        launchSettingsOn(SettingsPage.READING).use {
            toggleSwitch(SettingsStrings.of(R.string.browser_scroll_mode_title), true)
            SettingsPrefs.awaitBoolean(Preferences.browserScrollModeKey, true)

            val reason = SettingsStrings.overriddenBy(R.string.browser_scroll_mode_title)
            SettingsScreen.awaitEnabled(SettingsStrings.of(R.string.snap), false)
            SettingsScreen.awaitEnabled(SettingsStrings.of(R.string.fling), false)
            assertOverridden(SettingsStrings.of(R.string.snap), reason)
            assertOverridden(SettingsStrings.of(R.string.fling), reason)

            assertEquals(
                "the rebuild happens in place, so the Reading page is still the one on screen",
                SettingsStrings.pageTitle(SettingsPage.READING),
                SettingsScreen.title(),
            )
            assertEquals(
                "the switch that caused the rebuild renders on",
                true,
                SettingsScreen.row(SettingsStrings.of(R.string.browser_scroll_mode_title)).checked,
            )
        }
    }

    @Test
    @TestId("SET-91")
    fun togglingBrowserLikeScrollingKeepsTheReadingPageScrolledWhereItWas() {
        val browserLike = SettingsStrings.of(R.string.browser_scroll_mode_title)
        launchSettingsOn(SettingsPage.READING).use {
            SettingsScreen.scrollRowToTop(browserLike)
            val top = SettingsScreen.rowTopOnScreen(browserLike)

            for (turnedOn in listOf(true, false)) {
                toggleSwitch(browserLike, turnedOn)
                SettingsPrefs.awaitBoolean(Preferences.browserScrollModeKey, turnedOn)
                SettingsScreen.awaitEnabled(SettingsStrings.of(R.string.snap), !turnedOn)
                waitForIdle()

                assertEquals(
                    "the rebuild after turning Browser-Like Scrolling ${if (turnedOn) "on" else "off"} must keep the row where it was",
                    top,
                    SettingsScreen.rowTopOnScreen(browserLike),
                )
            }
        }
    }

    @Test
    @TestId("SET-97")
    fun togglingBrowserLikeScrollingUpdatesTheRowsWithoutRebuildingThePage() {
        val browserLike = SettingsStrings.of(R.string.browser_scroll_mode_title)
        val snap = SettingsStrings.of(R.string.snap)
        val reason = SettingsStrings.overriddenBy(R.string.browser_scroll_mode_title)
        launchSettingsOn(SettingsPage.READING).use {
            val screen = currentPreferenceScreen()
            val snapSummary = SettingsScreen.awaitRow(snap).summaryOrEmpty()

            for (turnedOn in listOf(true, false)) {
                toggleSwitch(browserLike, turnedOn)
                SettingsPrefs.awaitBoolean(Preferences.browserScrollModeKey, turnedOn)
                SettingsScreen.awaitEnabled(snap, !turnedOn)
                waitForIdle()

                assertSame(
                    "turning Browser-Like Scrolling ${if (turnedOn) "on" else "off"} must update the rows in place, not build a new page",
                    screen,
                    currentPreferenceScreen(),
                )
                val expected = if (turnedOn) "$snapSummary\n$reason" else snapSummary
                assertEquals("the Page Snap summary", expected, SettingsScreen.row(snap).summaryOrEmpty())
            }
        }
    }

    @Test
    @TestId("SET-27")
    @TestDuration(DurationCategory.NORMAL)
    fun thePageFitChoicesPersistAsTheEnumNameTheReaderReads() {
        launchSettingsOn(SettingsPage.READING).use {
            pickPageFit(R.string.page_fit_height, PageFitPolicy.HEIGHT)
            assertCheckedChoiceOnReopen(pageFitTitle, SettingsStrings.of(R.string.page_fit_height))

            pickPageFit(R.string.page_fit_whole, PageFitPolicy.BOTH)
            assertCheckedChoiceOnReopen(pageFitTitle, SettingsStrings.of(R.string.page_fit_whole))

            openChoiceDialog(pageFitTitle)
            SettingsDialog.reset()
            SettingsDialog.awaitDismissed()
            SettingsPrefs.awaitString(Preferences.pageFitPolicyKey, PageFitPolicy.WIDTH.name)
            assertCheckedChoiceOnReopen(pageFitTitle, SettingsStrings.of(R.string.page_fit_width))
        }
    }

    @Test
    @TestId("SET-28")
    @TestDuration(DurationCategory.NORMAL)
    fun tapToTurnIsOfferedOnlyInSinglePageModeAndStoresTheChosenZones() {
        launchSettingsOn(SettingsPage.READING).use {
            assertFalse("the Tap to Turn row is disabled by default", SettingsScreen.row(tapToTurnTitle).enabled)
            SettingsScreen.tapRow(tapToTurnTitle)
            SettingsDialog.assertNoneWithin()
            SettingsPrefs.assertUnset(Preferences.tapToTurnKey)

            ReadingModeDialogRobot.open(readingModeTitle)
            ReadingModeDialogRobot.pick(ReadingMode.SINGLE_PAGE)
            ReadingModeDialogRobot.awaitGone()
            SettingsScreen.awaitEnabled(tapToTurnTitle, true)

            openChoiceDialog(tapToTurnTitle)
            SettingsDialog.pickChoice(SettingsStrings.of(R.string.tap_turn_off))
            SettingsDialog.awaitDismissed()

            SettingsPrefs.awaitString(Preferences.tapToTurnKey, TapToTurnZones.OFF.name)
            SettingsScreen.awaitRowSummaryIs(tapToTurnTitle, SettingsStrings.of(R.string.tap_turn_off))
        }
    }

    private fun pickPageFit(labelRes: Int, expected: PageFitPolicy) {
        openChoiceDialog(pageFitTitle)
        SettingsDialog.pickChoice(SettingsStrings.of(labelRes))
        SettingsDialog.awaitDismissed()
        SettingsPrefs.awaitString(Preferences.pageFitPolicyKey, expected.name)
        SettingsScreen.awaitRowSummaryIs(pageFitTitle, SettingsStrings.of(labelRes))
    }

    private fun assertCheckedChoiceOnReopen(rowTitle: String, expectedLabel: String) {
        openChoiceDialog(rowTitle)
        Await.untilValue(
            "the reopened picker checks the row matching the stored value",
            Await.DEFAULT_TIMEOUT_MS,
            read = { runCatching { SettingsDialog.checkedChoiceLabelOrNull() }.getOrNull() },
        ) { it == expectedLabel }
        SettingsDialog.cancel()
        SettingsDialog.awaitDismissed()
    }

    private fun assertOverridden(title: String, reason: String) {
        val row = SettingsScreen.awaitRow(title)
        assertFalse("the \"$title\" row must be disabled while it is overridden", row.enabled)
        assertTrue(
            "the \"$title\" row summary must end with \"$reason\", it reads \"${row.summary}\"",
            row.summaryOrEmpty().endsWith(reason),
        )
    }

    private fun assertStoredMode(mode: ReadingMode) {
        SettingsPrefs.awaitBoolean(Preferences.singlePageModeKey, mode == ReadingMode.SINGLE_PAGE)
        SettingsPrefs.awaitBoolean(Preferences.horizontalScrollKey, mode == ReadingMode.HORIZONTAL)
        SettingsPrefs.awaitBoolean(Preferences.dualPageModeKey, mode == ReadingMode.DUAL_PAGE)
    }

    private fun rowSummaryOf(mode: ReadingMode): String =
        SettingsStrings.of(mode.labelRes) + "\n" + SettingsStrings.of(mode.summaryRes)

    private fun currentPreferenceScreen(): Any? = TestEnvironment.onMainThread {
        SettingsScreen.fragmentOrNull()?.preferenceScreen
    }

    private val readingModeTitle: String get() = SettingsStrings.of(R.string.reading_mode_title)
    private val tapToTurnTitle: String get() = SettingsStrings.of(R.string.tap_to_turn_title)
    private val pageFitTitle: String get() = SettingsStrings.of(R.string.page_fit_title)
}
