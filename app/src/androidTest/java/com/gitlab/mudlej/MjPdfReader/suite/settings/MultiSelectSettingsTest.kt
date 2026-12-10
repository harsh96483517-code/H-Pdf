// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.settings

import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.Dialogs
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.core.Toasts
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.HighlightPalette
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class MultiSelectSettingsTest : SettingsTestCase() {

    @Test
    @TestId("SET-45")
    fun eachListCardBadgeKeepsItsOwnKey() {
        launchSettingsOn(SettingsPage.HOME).use {
            openMultiChoice(SettingsStrings.of(R.string.home_list_badges_title))

            SettingsDialog.setChoiceChecked(SettingsStrings.of(R.string.home_badge_pages), false)
            SettingsDialog.setChoiceChecked(SettingsStrings.of(R.string.home_badge_file_size), false)
            SettingsDialog.setChoiceChecked(SettingsStrings.of(R.string.home_badge_status), false)
            SettingsDialog.apply()
            SettingsDialog.awaitDismissed()

            SettingsPrefs.awaitBoolean(Preferences.homeBadgePagesKey, false)
            SettingsPrefs.assertBoolean(Preferences.homeBadgeFileSizeKey, false)
            SettingsPrefs.assertBoolean(Preferences.homeBadgeStatusKey, false)
            SettingsPrefs.assertBoolean(Preferences.homeBadgeProgressKey, true)
            SettingsPrefs.assertBoolean(Preferences.homeBadgeLastOpenedKey, true)

            openMultiChoice(SettingsStrings.of(R.string.home_list_badges_title))
            assertEquals(
                "the reopened dialog renders the five stored states",
                setOf(
                    SettingsStrings.of(R.string.home_badge_progress),
                    SettingsStrings.of(R.string.home_badge_last_opened),
                ),
                SettingsDialog.checkedChoiceLabels(),
            )
            SettingsDialog.cancel()
            SettingsDialog.awaitDismissed()
        }
    }

    @Test
    @TestId("SET-46")
    fun theScrollingInfoCardContentsAreIndividuallyControllable() {
        launchSettingsOn(SettingsPage.APPEARANCE).use {
            openMultiChoice(SettingsStrings.of(R.string.scrolling_info_card))

            SettingsDialog.setChoiceChecked(SettingsStrings.of(R.string.scrolling_info_time), true)
            SettingsDialog.setChoiceChecked(SettingsStrings.of(R.string.scrolling_info_pdf_name), true)
            SettingsDialog.setChoiceChecked(SettingsStrings.of(R.string.scrolling_info_page_number), false)
            SettingsDialog.setChoiceChecked(SettingsStrings.of(R.string.scrolling_info_reading_percentage), false)
            SettingsDialog.apply()
            SettingsDialog.awaitDismissed()

            SettingsPrefs.awaitBoolean(Preferences.fullScreenInfoShowTimeKey, true)
            SettingsPrefs.assertBoolean(Preferences.fullScreenInfoShowPdfNameKey, true)
            SettingsPrefs.assertBoolean(Preferences.fullScreenInfoShowPageNumberKey, false)
            SettingsPrefs.assertBoolean(Preferences.fullScreenInfoShowReadingPercentageKey, false)
        }
    }

    @Test
    @TestId("SET-47")
    @TestDuration(DurationCategory.LONG)
    fun cancelMeansCancelInEveryMultiSelectDialog() {
        launchSettingsOn(SettingsPage.HOME).use {
            openMultiChoice(SettingsStrings.of(R.string.home_list_badges_title))
            SettingsDialog.setChoiceChecked(SettingsStrings.of(R.string.home_badge_pages), false)
            SettingsDialog.setChoiceChecked(SettingsStrings.of(R.string.home_badge_progress), false)
            SettingsDialog.cancel()
            SettingsDialog.awaitDismissed()
            backToRoot()

            SettingsScreen.openPage(SettingsPage.APPEARANCE)
            openMultiChoice(SettingsStrings.of(R.string.scrolling_info_card))
            SettingsDialog.setChoiceChecked(SettingsStrings.of(R.string.scrolling_info_time), true)
            SettingsDialog.cancel()
            SettingsDialog.awaitDismissed()
            backToRoot()

            SettingsScreen.openPage(SettingsPage.CUSTOMIZE_CONTROLS)
            openRowDialog(SettingsStrings.of(R.string.bottom_bar_buttons))
            val bottomBarRows = SettingsDialog.allRowLabelsInOrder()
            SettingsDialog.setRecyclerRowChecked(bottomBarRows[0], !SettingsDialog.isRecyclerRowChecked(bottomBarRows[0]))
            SettingsDialog.setRecyclerRowChecked(bottomBarRows[1], !SettingsDialog.isRecyclerRowChecked(bottomBarRows[1]))
            SettingsDialog.cancel()
            SettingsDialog.awaitDismissed()
            backToRoot()

            SettingsScreen.openPage(SettingsPage.HIGHLIGHTING)
            openRowDialog(SettingsStrings.of(R.string.highlight_colors))
            SettingsDialog.setRecyclerRowChecked(colorLabel(HighlightPalette.PURPLE), false)
            SettingsDialog.setRecyclerRowChecked(colorLabel(HighlightPalette.TEAL), true)
            SettingsDialog.cancel()
            SettingsDialog.awaitDismissed()

            SettingsPrefs.assertUnset(
                Preferences.homeBadgePagesKey,
                Preferences.homeBadgeProgressKey,
                Preferences.homeBadgeLastOpenedKey,
                Preferences.homeBadgeFileSizeKey,
                Preferences.homeBadgeStatusKey,
                Preferences.fullScreenInfoShowTimeKey,
                Preferences.fullScreenInfoShowPdfNameKey,
                Preferences.fullScreenInfoShowPageNumberKey,
                Preferences.fullScreenInfoShowReadingPercentageKey,
                Preferences.bottomBarActionsKey,
                Preferences.bottomBarActionOrderKey,
                Preferences.highlightColorsKey,
            )
        }
    }

    @Test
    @TestId("SET-48")
    fun theHighlightStripApplyIsGatedOnExactlySixColours() {
        launchSettingsOn(SettingsPage.HIGHLIGHTING).use {
            openRowDialog(SettingsStrings.of(R.string.highlight_colors))

            HighlightPalette.defaultSelection.forEach { colour ->
                assertTrue(
                    "the dialog opens with ${colour.name} ticked",
                    SettingsDialog.isRecyclerRowChecked(colorLabel(colour)),
                )
            }
            assertTrue("Apply is enabled at six colours", SettingsDialog.isButtonEnabled(SettingsDialog.POSITIVE))

            SettingsDialog.setRecyclerRowChecked(colorLabel(HighlightPalette.PURPLE), false)
            SettingsDialog.awaitButtonEnabled(SettingsDialog.POSITIVE, false)

            SettingsDialog.setRecyclerRowChecked(colorLabel(HighlightPalette.TEAL), true)
            SettingsDialog.awaitButtonEnabled(SettingsDialog.POSITIVE, true)

            SettingsDialog.apply()
            SettingsDialog.awaitDismissed()

            SettingsPrefs.awaitString(
                Preferences.highlightColorsKey,
                "YELLOW,ORANGE,PINK_RED,BLUE,GREEN,TEAL",
            )
        }
    }

    @Test
    @TestId("SET-49")
    @TestDuration(DurationCategory.SHORT)
    fun aSeventhHighlightColourIsRefusedWithTheLimitToast() {
        launchSettingsOn(SettingsPage.HIGHLIGHTING).use {
            openRowDialog(SettingsStrings.of(R.string.highlight_colors))

            val cyan = colorLabel(HighlightPalette.CYAN)
            assertFalse("Cyan starts unticked", SettingsDialog.isRecyclerRowChecked(cyan))

            SettingsDialog.tapRecyclerRow(cyan)

            Toasts.awaitText(
                SettingsStrings.of(R.string.highlight_colors_max_toast, Preferences.highlightColorsCount)
            )
            assertFalse("the seventh colour stays unticked", SettingsDialog.isRecyclerRowChecked(cyan))
            assertTrue("Apply stays enabled at six colours", SettingsDialog.isButtonEnabled(SettingsDialog.POSITIVE))
            SettingsPrefs.assertUnset(Preferences.highlightColorsKey)
        }
    }

    @Test
    @TestId("SET-50")
    fun resetRestoresTheSixShippedColoursInTheRowOrderApplyWrites() {
        launchSettingsOn(SettingsPage.HIGHLIGHTING).use {
            openRowDialog(SettingsStrings.of(R.string.highlight_colors))
            SettingsDialog.setRecyclerRowChecked(colorLabel(HighlightPalette.PURPLE), false)
            SettingsDialog.setRecyclerRowChecked(colorLabel(HighlightPalette.TEAL), true)
            SettingsDialog.apply()
            SettingsDialog.awaitDismissed()
            SettingsPrefs.awaitString(Preferences.highlightColorsKey, "YELLOW,ORANGE,PINK_RED,BLUE,GREEN,TEAL")

            openRowDialog(SettingsStrings.of(R.string.highlight_colors))
            SettingsDialog.reset()
            SettingsDialog.awaitRecyclerRowChecked(colorLabel(HighlightPalette.PURPLE), true)
            SettingsDialog.apply()
            SettingsDialog.awaitDismissed()

            SettingsPrefs.awaitString(
                Preferences.highlightColorsKey,
                "YELLOW,ORANGE,PINK_RED,BLUE,GREEN,PURPLE",
            )
            assertFalse(
                "GRAY is excluded from the selectable rows, so it can never be stored",
                SettingsPrefs.string(Preferences.highlightColorsKey).orEmpty().contains(HighlightPalette.GRAY.name),
            )
        }
    }

    @Test
    @TestId("SET-92")
    fun aCustomHexColourIsAddedUnselectedThenAppliedToTheStrip() {
        launchSettingsOn(SettingsPage.HIGHLIGHTING).use {
            openRowDialog(SettingsStrings.of(R.string.highlight_colors))
            openAddCustomColour()
            assertFalse("Add starts disabled with an empty field", SettingsDialog.isButtonEnabled(SettingsDialog.POSITIVE))

            SettingsDialog.setInputText("00ffff")
            SettingsDialog.awaitButtonEnabled(SettingsDialog.POSITIVE, true)
            SettingsDialog.tap(SettingsDialog.POSITIVE)

            Toasts.awaitText(SettingsStrings.of(R.string.highlight_custom_color_added_unselected))
            awaitDialogTitle(SettingsStrings.of(R.string.highlight_colors))
            SettingsDialog.awaitRecyclerRowChecked(CUSTOM_CYAN, false)
            assertTrue("Apply stays enabled at six colours", SettingsDialog.isButtonEnabled(SettingsDialog.POSITIVE))

            SettingsDialog.setRecyclerRowChecked(colorLabel(HighlightPalette.PURPLE), false)
            SettingsDialog.setRecyclerRowChecked(CUSTOM_CYAN, true)
            SettingsDialog.apply()
            SettingsDialog.awaitDismissed()

            SettingsPrefs.awaitString(Preferences.highlightColorsKey, "YELLOW,ORANGE,PINK_RED,BLUE,GREEN,$CUSTOM_CYAN")
            SettingsPrefs.assertString(Preferences.customHighlightColorsKey, CUSTOM_CYAN)
        }
    }

    @Test
    @TestId("SET-93")
    @TestDuration(DurationCategory.SHORT)
    fun aDuplicateOrMalformedHexCodeIsRefusedWithAnError() {
        launchSettingsOn(SettingsPage.HIGHLIGHTING).use {
            openRowDialog(SettingsStrings.of(R.string.highlight_colors))
            openAddCustomColour()

            SettingsDialog.setInputText("#4DB6AC")
            SettingsDialog.awaitInputError(SettingsStrings.of(R.string.highlight_custom_color_duplicate))
            assertFalse("a preset colour cannot be added again", SettingsDialog.isButtonEnabled(SettingsDialog.POSITIVE))

            SettingsDialog.setInputText("12345G")
            SettingsDialog.awaitInputError(SettingsStrings.of(R.string.highlight_custom_color_invalid))
            assertFalse("a malformed code cannot be added", SettingsDialog.isButtonEnabled(SettingsDialog.POSITIVE))

            SettingsDialog.setInputText("#FF00FF00")
            SettingsDialog.awaitInputError(SettingsStrings.of(R.string.highlight_custom_color_invalid))
            assertFalse("a longer code is refused, not cut down to a valid one", SettingsDialog.isButtonEnabled(SettingsDialog.POSITIVE))

            SettingsDialog.cancel()
            awaitDialogTitle(SettingsStrings.of(R.string.highlight_colors))
            SettingsDialog.cancel()
            SettingsDialog.awaitDismissed()
            SettingsPrefs.assertUnset(Preferences.highlightColorsKey, Preferences.customHighlightColorsKey)
        }
    }

    @Test
    @TestId("SET-94")
    fun removingASelectedCustomColourDropsItFromBothKeys() {
        SettingsSeeder.seed(Preferences.customHighlightColorsKey, CUSTOM_CYAN)
        SettingsSeeder.seed(Preferences.highlightColorsKey, "YELLOW,ORANGE,PINK_RED,BLUE,GREEN,$CUSTOM_CYAN")

        launchSettingsOn(SettingsPage.HIGHLIGHTING).use {
            openRowDialog(SettingsStrings.of(R.string.highlight_colors))
            assertTrue("the seeded custom colour opens ticked", SettingsDialog.isRecyclerRowChecked(CUSTOM_CYAN))

            scrollDialogListToEnd()
            onView(withContentDescription(SettingsStrings.of(R.string.highlight_colors_remove_custom, CUSTOM_CYAN)))
                .inRoot(isDialog())
                .perform(click())
            TestEnvironment.waitForIdleSync()
            SettingsDialog.awaitButtonEnabled(SettingsDialog.POSITIVE, false)
            assertFalse(
                "the removed colour no longer has a row",
                SettingsDialog.allRowLabelsInOrder().contains(CUSTOM_CYAN),
            )

            SettingsDialog.setRecyclerRowChecked(colorLabel(HighlightPalette.PURPLE), true)
            SettingsDialog.apply()
            SettingsDialog.awaitDismissed()

            SettingsPrefs.awaitString(Preferences.highlightColorsKey, "YELLOW,ORANGE,PINK_RED,BLUE,GREEN,PURPLE")
            SettingsPrefs.assertString(Preferences.customHighlightColorsKey, "")
        }
    }

    private fun openAddCustomColour() {
        SettingsDialog.tapRecyclerRow(SettingsStrings.of(R.string.highlight_colors_add_custom))
        awaitDialogTitle(SettingsStrings.of(R.string.highlight_custom_color_title))
    }

    private fun scrollDialogListToEnd() {
        SettingsDialog.readRoot { root ->
            val list = Dialogs.firstDescendant(root, RecyclerView::class.java)
                ?: throw AssertionError("The dialog carries no list")
            list.scrollToPosition((list.adapter?.itemCount ?: 1) - 1)
        }
        TestEnvironment.waitForIdleSync()
    }

    private fun awaitDialogTitle(expected: String) {
        Await.untilValue(
            "the dialog on top is titled \"$expected\"",
            Await.DEFAULT_TIMEOUT_MS,
            read = { runCatching { SettingsDialog.title() }.getOrNull() },
        ) { it == expected }
    }

    private fun openMultiChoice(rowTitle: String) {
        SettingsScreen.tapRow(rowTitle)
        SettingsDialog.awaitChoiceList()
    }

    private fun openRowDialog(rowTitle: String) {
        SettingsScreen.tapRow(rowTitle)
        SettingsDialog.awaitShown()
        SettingsDialog.awaitRowList()
    }

    private fun colorLabel(colour: HighlightPalette): String = SettingsStrings.of(colour.nameRes)

    private companion object {
        const val CUSTOM_CYAN = "#00FFFF"
    }
}
