package com.gitlab.mudlej.MjPdfReader.suite.settings

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.translation.TranslationLanguages
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.ui.settings.SettingsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class SettingsDefaultsTest : SettingsTestCase() {

    @Test
    @TestId("SET-13")
    fun aCleanInstallShowsTheDocumentedDefaultsWithoutWritingAnyOfThem() {
        launchSettings().use {
            SettingsScreen.awaitRootList()

            openPageAndAssert(SettingsPage.HOME) {
                assertSwitch(R.string.disable_home_library_title, false)
                assertSwitch(R.string.home_show_pdf_title_title, true)
                assertSummary(R.string.home_progress_style_title, SettingsStrings.of(R.string.home_progress_style_ring))
                assertSummary(R.string.home_grid_title_lines_title, SettingsStrings.titleLinesLabel(2))
                assertSummary(R.string.home_list_title_lines_title, SettingsStrings.titleLinesLabel(2))
                assertSummary(R.string.home_title_ellipsize_title, SettingsStrings.of(R.string.home_title_ellipsize_end))
            }

            openPageAndAssert(SettingsPage.APPEARANCE) {
                assertSwitch(R.string.quality, false)
                assertSwitch(R.string.anti_aliasing, true)
                assertSwitch(R.string.space_between_pages, true)
                assertSwitch(R.string.always_hide_margins, false)
                assertSwitch(R.string.show_scroll_handle_page_count_title, false)
                assertSwitch(R.string.show_app_bar_page_count_title, false)
            }

            openPageAndAssert(SettingsPage.READING) {
                assertSwitch(R.string.dual_page_first_page_alone_title, false)
                assertSwitch(R.string.snap, false)
                assertSwitch(R.string.fling, false)
                assertSwitch(R.string.scroll_handle_page_steps_title, false)
                assertSwitch(R.string.keep_screen_on, false)
                assertSwitch(R.string.always_open_first_page_title, false)
                assertSwitch(R.string.always_horizontal, false)
                assertSwitch(R.string.browser_scroll_mode_title, false)
                assertSummaryStartsWith(
                    R.string.reading_mode_title,
                    SettingsStrings.of(R.string.reading_mode_continuous),
                )
                assertSummary(R.string.page_fit_title, SettingsStrings.of(R.string.page_fit_width))
                assertSummary(R.string.tap_to_turn_title, SettingsStrings.of(R.string.tap_turn_left_right))
            }

            openPageAndAssert(SettingsPage.CUSTOMIZE_CONTROLS) {
                assertSwitch(R.string.open_full_menu, false)
                assertSwitch(R.string.turn_page_by_volume_buttons_title, false)
                assertSwitch(R.string.turn_page_by_mouse_buttons_title, true)
                assertSwitch(R.string.auto_full_screen, false)
                assertSummary(R.string.hide_delay_title, SettingsStrings.hideDelayLabel(Preferences.hideDelayDefault))
            }

            openPageAndAssert(SettingsPage.TEXT) {
                assertSwitch(R.string.default_text_mode, false)
                assertSwitch(R.string.inline_text_selection_title, true)
                assertSwitch(R.string.search_ignore_accents_title, false)
                assertSwitch(R.string.search_zoom_to_result_title, false)
            }

            openPageAndAssert(SettingsPage.HIGHLIGHTING) {
                assertSummary(R.string.highlight_author_title, "MJ PDF")
                assertSwitch(R.string.detect_existing_highlights_title, true)
            }

            openPageAndAssert(SettingsPage.TRANSLATION) {
                assertSummary(
                    R.string.translate_with_title,
                    SettingsStrings.of(R.string.translation_mode_installed_apps),
                )
                assertSummary(
                    R.string.translation_target_language_title,
                    SettingsStrings.of(
                        R.string.translation_device_language,
                        TranslationLanguages.displayName(TranslationLanguages.deviceLanguage()),
                    ),
                )
                assertSwitch(R.string.dictionary_define_words_title, true)
            }

            openPageAndAssert(SettingsPage.HISTORY_PRIVACY) {
                assertSwitch(R.string.history_enabled_title, true)
                assertSummaryStartsWith(
                    R.string.keep_shared_copies_title,
                    SettingsStrings.of(R.string.shared_copy_mode_ask),
                )
            }

            openPageAndAssert(SettingsPage.BACKUP) {
                assertSwitch(R.string.auto_backup_title, false)
                assertSummary(
                    R.string.backup_folder_title,
                    SettingsStrings.of(R.string.backup_folder_summary_unset),
                )
            }

            openPageAndAssert(SettingsPage.ADVANCED) {
                assertSwitch(R.string.double_tap_to_exit, false)
                assertSwitch(R.string.three_step_double_tap_zoom, false)
                assertSwitch(R.string.separate_windows_title, true)
                assertSummaryEndsWith(
                    R.string.part_size,
                    SettingsStrings.currentValue(Preferences.partSizeDefault.toInt()),
                )
                assertSummaryEndsWith(
                    R.string.max_zoom,
                    SettingsStrings.currentValue(Preferences.maxZoomDefault.toInt()),
                )
            }
        }

        UNTOUCHED_KEYS.forEach { key ->
            assertFalse(
                "$key must not be written by rendering its row, setDefaultValue never persists here, it holds " +
                    "${SettingsPrefs.raw(key)}",
                SettingsPrefs.contains(key),
            )
        }
    }

    private fun openPageAndAssert(page: SettingsPage, assertions: () -> Unit) {
        SettingsScreen.openPage(page)
        assertions()
        backToRoot()
    }

    private fun assertSwitch(titleRes: Int, expected: Boolean) {
        val title = SettingsStrings.of(titleRes)
        val row = SettingsScreen.awaitRow(title)
        assertEquals("the \"$title\" switch renders ${if (expected) "on" else "off"}", expected, row.checked)
    }

    private fun assertSummary(titleRes: Int, expected: String) {
        val title = SettingsStrings.of(titleRes)
        assertEquals("the \"$title\" row summary", expected, SettingsScreen.awaitRow(title).summary)
    }

    private fun assertSummaryStartsWith(titleRes: Int, expected: String) {
        val title = SettingsStrings.of(titleRes)
        val summary = SettingsScreen.awaitRow(title).summaryOrEmpty()
        assertTrue("the \"$title\" row summary must lead with \"$expected\", it reads \"$summary\"", summary.startsWith(expected))
    }

    private fun assertSummaryEndsWith(titleRes: Int, expected: String) {
        val title = SettingsStrings.of(titleRes)
        val summary = SettingsScreen.awaitRow(title).summaryOrEmpty()
        assertTrue("the \"$title\" row summary must end with \"$expected\", it reads \"$summary\"", summary.endsWith(expected))
    }

    private companion object {
        val UNTOUCHED_KEYS = listOf(
            Preferences.highQualityKey,
            Preferences.antiAliasingKey,
            Preferences.spaceBetweenPagesKey,
            Preferences.alwaysHideMarginsKey,
            Preferences.showScrollHandlePageCountKey,
            Preferences.showAppBarPageCountKey,
            Preferences.dualPageFirstPageAloneKey,
            Preferences.browserScrollModeKey,
            Preferences.pageSnapKey,
            Preferences.pageFlingKey,
            Preferences.scrollHandlePageStepsKey,
            Preferences.screenOnKey,
            Preferences.alwaysOpenAtFirstPageKey,
            Preferences.alwaysHorizontalKey,
            Preferences.turnPageByVolumeButtonsKey,
            Preferences.turnPageByMouseButtonsKey,
            Preferences.autoFullScreenKey,
            Preferences.defaultTextModeKey,
            Preferences.inlineTextSelectionKey,
            Preferences.searchIgnoreAccentsKey,
            Preferences.searchZoomToResultKey,
            Preferences.detectExistingHighlightsKey,
            Preferences.highlightAuthorKey,
            Preferences.homeDisabledKey,
            Preferences.homeShowPdfTitleKey,
            Preferences.historyEnabledKey,
            Preferences.dictionaryDefineWordsKey,
            Preferences.doubleTapToExitEnabledKey,
            Preferences.doubleTapThreeStepZoomKey,
            Preferences.openPdfsInSeparateWindowsKey,
            Preferences.openFullMenuKey,
            Preferences.autoBackupEnabledKey,
            Preferences.hideDelayKey,
            Preferences.pageFitPolicyKey,
            Preferences.tapToTurnKey,
            Preferences.maxZoomKey,
            Preferences.partSizeKey,
            Preferences.homeProgressStyleKey,
            Preferences.homeGridTitleLinesKey,
            Preferences.homeListTitleLinesKey,
            Preferences.homeTitleEllipsizeKey,
            Preferences.sharedCopyModeKey,
            Preferences.translationModeKey,
            Preferences.translationTargetLanguageKey,
            Preferences.translationAppKey,
        )
    }
}
