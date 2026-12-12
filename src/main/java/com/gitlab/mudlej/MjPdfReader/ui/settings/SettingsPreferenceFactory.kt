// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.content.DialogInterface
import android.graphics.drawable.Drawable
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.InputFilter
import android.text.InputType
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceViewHolder
import androidx.preference.SwitchPreferenceCompat
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.ColorThemes
import com.gitlab.mudlej.MjPdfReader.core.ui.GlassPrefs
import com.gitlab.mudlej.MjPdfReader.data.BackupFolder
import com.gitlab.mudlej.MjPdfReader.data.PageBackgroundMode
import com.gitlab.mudlej.MjPdfReader.data.PageFitPolicy
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.SharedCopyMode
import com.gitlab.mudlej.MjPdfReader.data.TapToTurnZones
import com.gitlab.mudlej.MjPdfReader.data.WebSearchEngine
import com.gitlab.mudlej.MjPdfReader.data.getReadingMode
import com.gitlab.mudlej.MjPdfReader.data.readingModePreferenceKey
import com.gitlab.mudlej.MjPdfReader.data.translation.DictionaryInstaller
import com.gitlab.mudlej.MjPdfReader.data.translation.DictionaryStore
import com.gitlab.mudlej.MjPdfReader.data.translation.TranslationApps
import com.gitlab.mudlej.MjPdfReader.data.translation.TranslationEngine
import com.gitlab.mudlej.MjPdfReader.data.translation.TranslationLanguages
import com.gitlab.mudlej.MjPdfReader.databinding.SettingsDialogSliderBinding
import com.gitlab.mudlej.MjPdfReader.databinding.SettingsDialogTextFieldBinding
import com.gitlab.mudlej.MjPdfReader.ui.history.ReadingHistoryActivity
import com.gitlab.mudlej.MjPdfReader.ui.home.HomeProgressStyle
import com.gitlab.mudlej.MjPdfReader.ui.home.HomeTitleEllipsize
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ConfigurableAction
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.PdfThemeController
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

internal class SettingsPreferenceFactory(
    private val fragment: PreferenceFragmentCompat,
    private val appPreferences: Preferences,
) {
    private val context get() = fragment.requireContext()
    private val allEntries by lazy {
        SettingsEntryProvider(appPreferences).entries()
    }

    private var shownTranslationApps: List<String>? = null

    fun entries(): List<SettingEntry> = allEntries

    fun translationAppsChanged(): Boolean {
        val shown = shownTranslationApps ?: return false
        if (shown == TranslationApps.installed(context).map { it.component }) {
            return false
        }
        shownTranslationApps = null
        return true
    }

    fun entriesFor(page: SettingsPage): List<SettingEntry> {
        return allEntries.filter { it.page == page }
    }

    fun navigationPreference(page: SettingsPage, onSelected: (SettingsPage) -> Unit): Preference {
        return SettingsRowPreference(context).apply {
            title = getString(page.titleRes)
            summary = getString(page.summaryRes)
            setIcon(page.iconRes)
            widgetLayoutResource = R.layout.preference_widget_chevron
            isIconSpaceReserved = true
            setOnPreferenceClickListener {
                onSelected(page)
                true
            }
        }
    }

    fun noSearchResultsPreference(): Preference {
        return Preference(context).apply {
            layoutResource = R.layout.preference_empty_state
            title = getString(R.string.settings_search_no_results)
            isSelectable = false
            isIconSpaceReserved = false
        }
    }

    fun interfaceThemePreference(breadcrumb: String?): Preference {
        return ThemeChoicePreference(
            context = context,
            titleText = formatSummary(breadcrumb, getString(R.string.dark_theme_for_app)) ?: getString(R.string.dark_theme_for_app),
            initialSelectedMode = appPreferences.getInterfaceTheme(),
        ) { mode ->
            appPreferences.setInterfaceTheme(mode)
            setDefaultNightMode(PdfThemeController.interfaceNightMode(appPreferences))
        }
    }

    fun colorThemePreference(breadcrumb: String?): Preference {
        return SettingsRowPreference(context).apply {
            title = getString(R.string.color_theme_title)
            key = Preferences.colorThemeKey
            summary = formatSummary(breadcrumb, getString(ColorThemes.labelRes(ColorThemes.current(context))))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                ColorThemeDialogFragment().show(this@SettingsPreferenceFactory.fragment.parentFragmentManager, ColorThemeDialogFragment.TAG)
                true
            }
        }
    }

    fun pdfPagesThemePreference(breadcrumb: String?): Preference {
        return ThemeChoicePreference(
            context = context,
            titleText = formatSummary(breadcrumb, getString(R.string.dark_theme_for_pdf)) ?: getString(R.string.dark_theme_for_pdf),
            initialSelectedMode = appPreferences.getPdfPagesTheme(),
        ) { mode ->
            appPreferences.setPdfPagesTheme(mode)
        }
    }

    private val titleLineOptions = listOf(1, 2, 3, 4, 5)
    private val hideDelayOptions = listOf(2000, 3000, 5000, 10000)

    private fun progressStyleLabel(style: HomeProgressStyle): String {
        return when (style) {
            HomeProgressStyle.RING -> getString(R.string.home_progress_style_ring)
            HomeProgressStyle.BAR -> getString(R.string.home_progress_style_bar)
        }
    }

    fun homeProgressStylePreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val styles = HomeProgressStyle.entries
        return SettingsRowPreference(context).apply {
            title = getString(R.string.home_progress_style_title)
            key = Preferences.homeProgressStyleKey
            summary = formatSummary(breadcrumb, progressStyleLabel(appPreferences.getHomeProgressStyle()))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showSingleChoiceDialog(
                    title = getString(R.string.home_progress_style_title),
                    items = styles.map { progressStyleLabel(it) },
                    checkedIndex = styles.indexOf(appPreferences.getHomeProgressStyle()),
                    onReset = {
                        appPreferences.setHomeProgressStyle(HomeProgressStyle.valueOf(Preferences.homeProgressStyleDefault))
                        host?.refreshPreferences()
                    },
                ) { index ->
                    appPreferences.setHomeProgressStyle(styles[index])
                    host?.refreshPreferences()
                }
                true
            }
        }
    }

    fun homeTitleEllipsizePreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val options = HomeTitleEllipsize.entries
        return SettingsRowPreference(context).apply {
            title = getString(R.string.home_title_ellipsize_title)
            key = Preferences.homeTitleEllipsizeKey
            summary = formatSummary(breadcrumb, getString(appPreferences.getHomeTitleEllipsize().labelRes))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showSingleChoiceDialog(
                    title = getString(R.string.home_title_ellipsize_title),
                    items = options.map { getString(it.labelRes) },
                    checkedIndex = options.indexOf(appPreferences.getHomeTitleEllipsize()),
                    onReset = {
                        appPreferences.setHomeTitleEllipsize(HomeTitleEllipsize.valueOf(Preferences.homeTitleEllipsizeDefault))
                        host?.refreshPreferences()
                    },
                ) { index ->
                    appPreferences.setHomeTitleEllipsize(options[index])
                    host?.refreshPreferences()
                }
                true
            }
        }
    }

    fun homeGridTitleLinesPreference(breadcrumb: String?): Preference {
        return titleLinesPreference(
            titleRes = R.string.home_grid_title_lines_title,
            key = Preferences.homeGridTitleLinesKey,
            currentValue = appPreferences.getHomeGridTitleLines(),
            defaultValue = Preferences.homeGridTitleLinesDefault,
            breadcrumb = breadcrumb,
            grid = true,
            onSelected = appPreferences::setHomeGridTitleLines,
        )
    }

    fun homeListTitleLinesPreference(breadcrumb: String?): Preference {
        return titleLinesPreference(
            titleRes = R.string.home_list_title_lines_title,
            key = Preferences.homeListTitleLinesKey,
            currentValue = appPreferences.getHomeListTitleLines(),
            defaultValue = Preferences.homeListTitleLinesDefault,
            breadcrumb = breadcrumb,
            grid = false,
            onSelected = appPreferences::setHomeListTitleLines,
        )
    }

    fun hideDelayPreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val labels = hideDelayOptions.map {
            context.resources.getQuantityString(R.plurals.hide_delay_seconds, it / 1000, it / 1000)
        }
        val currentValue = appPreferences.getHideDelay()
        return SettingsRowPreference(context).apply {
            title = getString(R.string.hide_delay_title)
            this.key = Preferences.hideDelayKey
            summary = formatSummary(breadcrumb, optionLabel(hideDelayOptions, labels, currentValue).second)
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showSingleChoiceDialog(
                    title = getString(R.string.hide_delay_title),
                    items = labels,
                    checkedIndex = optionLabel(hideDelayOptions, labels, currentValue).first,
                    onReset = {
                        appPreferences.setHideDelay(Preferences.hideDelayDefault)
                        host?.refreshPreferences()
                    },
                ) { index ->
                    appPreferences.setHideDelay(hideDelayOptions[index])
                    host?.refreshPreferences()
                }
                true
            }
        }
    }

    private fun titleLinesPreference(
        @StringRes titleRes: Int,
        key: String,
        currentValue: Int,
        defaultValue: Int,
        breadcrumb: String?,
        grid: Boolean,
        onSelected: (Int) -> Unit,
    ): Preference {
        val host = fragment as? SettingsFragment
        val labels = titleLineOptions.map {
            context.resources.getQuantityString(R.plurals.home_title_lines, it, it)
        }
        return SettingsRowPreference(context).apply {
            title = getString(titleRes)
            this.key = key
            summary = formatSummary(breadcrumb, optionLabel(titleLineOptions, labels, currentValue).second)
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showSingleChoiceDialog(
                    title = getString(titleRes),
                    items = labels,
                    checkedIndex = optionLabel(titleLineOptions, labels, currentValue).first,
                    onReset = {
                        onSelected(defaultValue)
                        host?.refreshPreferences()
                    },
                    previewOf = { themed, index -> TitleLinesPreviewDrawable(themed, titleLineOptions[index], grid) },
                ) { index ->
                    onSelected(titleLineOptions[index])
                    host?.refreshPreferences()
                }
                true
            }
        }
    }

    fun readingModePreference(breadcrumb: String?): Preference {
        return SettingsRowPreference(context).apply {
            title = getString(R.string.reading_mode_title)
            key = readingModePreferenceKey
            summary = formatSummary(breadcrumb, appPreferences.getReadingMode().let {
                "${getString(it.labelRes)}\n${getString(it.summaryRes)}"
            })
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                val manager = this@SettingsPreferenceFactory.fragment.childFragmentManager
                if (manager.findFragmentByTag(ReadingModeDialogFragment.TAG) == null) {
                    ReadingModeDialogFragment().show(manager, ReadingModeDialogFragment.TAG)
                }
                true
            }
        }
    }

    fun pageFitPreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val options = PageFitPolicy.entries
        return SettingsRowPreference(context).apply {
            title = getString(R.string.page_fit_title)
            key = Preferences.pageFitPolicyKey
            summary = formatSummary(breadcrumb, getString(appPreferences.getPageFitPolicy().labelRes))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showSingleChoiceDialog(
                    title = getString(R.string.page_fit_title),
                    items = options.map { getString(it.labelRes) },
                    checkedIndex = options.indexOf(appPreferences.getPageFitPolicy()),
                    onReset = {
                        appPreferences.setPageFitPolicy(PageFitPolicy.valueOf(Preferences.pageFitPolicyDefault))
                        host?.refreshPreferences()
                    },
                ) { index ->
                    appPreferences.setPageFitPolicy(options[index])
                    host?.refreshPreferences()
                }
                true
            }
        }
    }

    fun tapToTurnPreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val options = TapToTurnZones.entries
        return SettingsRowPreference(context).apply {
            title = getString(R.string.tap_to_turn_title)
            key = Preferences.tapToTurnKey
            summary = formatSummary(breadcrumb, getString(appPreferences.getTapToTurnZones().labelRes))
            isEnabled = appPreferences.getSinglePageMode()
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showSingleChoiceDialog(
                    title = getString(R.string.tap_to_turn_title),
                    items = options.map { getString(it.labelRes) },
                    checkedIndex = options.indexOf(appPreferences.getTapToTurnZones()),
                    onReset = {
                        appPreferences.setTapToTurnZones(TapToTurnZones.valueOf(Preferences.tapToTurnDefault))
                        host?.refreshPreferences()
                    },
                ) { index ->
                    appPreferences.setTapToTurnZones(options[index])
                    host?.refreshPreferences()
                }
                true
            }
        }
    }

    fun switchPreference(
        @StringRes titleRes: Int,
        key: String,
        defaultValue: Boolean,
        @StringRes summaryRes: Int?,
        breadcrumb: String?,
    ): SwitchPreferenceCompat {
        return SettingsSwitchPreference(context).apply {
            title = getString(titleRes)
            this.key = key
            setDefaultValue(defaultValue)
            summary = formatSummary(breadcrumb, summaryRes?.let(::getString))
            isIconSpaceReserved = false
        }
    }

    fun refreshingSwitchPreference(
        @StringRes titleRes: Int,
        key: String,
        defaultValue: Boolean,
        @StringRes summaryRes: Int?,
        breadcrumb: String?,
    ): SwitchPreferenceCompat {
        val host = fragment as? SettingsFragment
        return switchPreference(
            titleRes = titleRes,
            key = key,
            defaultValue = defaultValue,
            summaryRes = summaryRes,
            breadcrumb = breadcrumb,
        ).apply {
            setOnPreferenceChangeListener { _, _ ->
                host?.refreshPreferencesAfterChange()
                true
            }
        }
    }

    fun actionPreference(
        @StringRes titleRes: Int,
        key: String,
        defaultValue: String,
        currentValue: String,
        actions: List<ConfigurableAction>,
        breadcrumb: String?,
        onActionSelected: (String) -> Unit,
    ): Preference {
        val (resetActionId, initialActionId) = resolveActionIds(defaultValue, currentValue, actions.map { it.id })
        var selectedActionId = initialActionId

        return SettingsRowPreference(context).apply {
            title = getString(titleRes)
            this.key = key
            updateActionSummary(selectedActionId, breadcrumb)
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showActionPreferenceDialog(
                    title = getString(titleRes),
                    actions = actions,
                    currentValue = selectedActionId,
                    resetValue = resetActionId,
                ) { actionId ->
                    selectedActionId = actionId
                    onActionSelected(actionId)
                    updateActionSummary(actionId, breadcrumb)
                }
                true
            }
        }
    }

    fun fullScreenButtonsPreference(breadcrumb: String?): Preference {
        return SettingsRowPreference(context).apply {
            title = getString(R.string.fullscreen_buttons)
            key = Preferences.fullScreenOverlayActionsKey
            summary = formatSummary(breadcrumb, getString(R.string.fullscreen_buttons_summary))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showFullScreenButtonsPreferenceDialog(context, appPreferences) {}
                true
            }
        }
    }

    fun listCardBadgesPreference(breadcrumb: String?): Preference {
        return SettingsRowPreference(context).apply {
            title = getString(R.string.home_list_badges_title)
            key = Preferences.homeBadgePagesKey
            summary = formatSummary(breadcrumb, getString(R.string.home_list_badges_summary))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showListCardBadgesPreferenceDialog(context, appPreferences)
                true
            }
        }
    }

    fun scrollingInfoCardPreference(breadcrumb: String?): Preference {
        return SettingsRowPreference(context).apply {
            title = getString(R.string.scrolling_info_card)
            key = Preferences.fullScreenInfoShowPageNumberKey
            summary = formatSummary(breadcrumb, getString(R.string.scrolling_info_card_summary))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showScrollingInfoCardPreferenceDialog(context, appPreferences)
                true
            }
        }
    }

    fun shortMenuActionsPreference(breadcrumb: String?): Preference {
        return SettingsRowPreference(context).apply {
            title = getString(R.string.reader_menu_actions)
            key = Preferences.readerMenuQuickActionsKey
            summary = formatSummary(breadcrumb, getString(R.string.reader_menu_actions_summary))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showReaderMenuQuickActionsPreferenceDialog(context, appPreferences) {}
                true
            }
        }
    }

    fun bottomBarButtonsPreference(breadcrumb: String?): Preference {
        return SettingsRowPreference(context).apply {
            title = getString(R.string.bottom_bar_buttons)
            key = Preferences.bottomBarActionsKey
            summary = formatSummary(breadcrumb, getString(R.string.bottom_bar_buttons_summary))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showBottomBarButtonsPreferenceDialog(context, appPreferences) {}
                true
            }
        }
    }

    fun sharedCopyModePreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val options = SharedCopyMode.entries
        return SettingsRowPreference(context).apply {
            title = getString(R.string.keep_shared_copies_title)
            key = Preferences.sharedCopyModeKey
            summary = formatSummary(breadcrumb, appPreferences.getSharedCopyMode().let {
                "${getString(it.labelRes)}\n${getString(it.summaryRes)}"
            })
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showSingleChoiceDialog(
                    title = getString(R.string.keep_shared_copies_title),
                    items = options.map { getString(it.labelRes) },
                    checkedIndex = options.indexOf(appPreferences.getSharedCopyMode()),
                    onReset = {
                        appPreferences.setSharedCopyMode(SharedCopyMode.ASK)
                        host?.refreshPreferences()
                    },
                ) { index ->
                    appPreferences.setSharedCopyMode(options[index])
                    host?.refreshPreferences()
                }
                true
            }
        }
    }

    fun readingHistoryPreference(breadcrumb: String?): Preference {
        return SettingsRowPreference(context).apply {
            title = getString(R.string.reading_history)
            key = "readingHistory"
            summary = formatSummary(breadcrumb, getString(R.string.reading_history_row_summary))
            widgetLayoutResource = R.layout.preference_widget_chevron
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                context.startActivity(Intent(context, ReadingHistoryActivity::class.java))
                true
            }
        }
    }

    fun clearReadingHistoryPreference(breadcrumb: String?): Preference {
        return clearActionPreference(
            "clearReadingHistory",
            R.string.clear_reading_history_title,
            R.string.clear_reading_history_summary,
            breadcrumb,
        ) { it.startClearReadingHistory() }
    }

    fun clearSavedPasswordsPreference(breadcrumb: String?): Preference {
        return clearActionPreference(
            "clearSavedPasswords",
            R.string.clear_saved_passwords_title,
            R.string.clear_saved_passwords_summary,
            breadcrumb,
        ) { it.startClearSavedPasswords() }
    }

    fun clearBookmarksPreference(breadcrumb: String?): Preference {
        return clearActionPreference(
            "clearBookmarks",
            R.string.clear_bookmarks_title,
            R.string.clear_bookmarks_summary,
            breadcrumb,
        ) { it.startClearBookmarks() }
    }

    fun clearAnnotationJournalsPreference(breadcrumb: String?): Preference {
        return clearActionPreference(
            "clearAnnotationJournals",
            R.string.clear_annotation_journals_title,
            R.string.clear_annotation_journals_summary,
            breadcrumb,
        ) { it.startClearAnnotationJournals() }
    }

    private fun clearActionPreference(
        preferenceKey: String,
        @StringRes titleRes: Int,
        @StringRes summaryRes: Int,
        breadcrumb: String?,
        onClicked: (SettingsFragment) -> Unit,
    ): Preference {
        val host = fragment as? SettingsFragment
        return SettingsRowPreference(context).apply {
            title = getString(titleRes)
            key = preferenceKey
            summary = formatSummary(breadcrumb, getString(summaryRes))
            layoutResource = R.layout.preference_row_destructive
            setIcon(R.drawable.ic_delete)
            setOnPreferenceClickListener {
                host?.let(onClicked)
                true
            }
        }
    }

    fun backupFolderPreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val detail = BackupFolder.describe(appPreferences.getBackupFolderTreeUri())
            ?.let { fragment.getString(R.string.backup_folder_summary_set, it) }
            ?: getString(R.string.backup_folder_summary_unset)
        return SettingsRowPreference(context).apply {
            title = getString(R.string.backup_folder_title)
            key = "backupFolder"
            summary = formatSummary(breadcrumb, detail)
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                host?.startPickBackupFolder()
                true
            }
        }
    }

    fun autoBackupSwitchPreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        return SettingsSwitchPreference(context).apply {
            title = getString(R.string.auto_backup_title)
            key = Preferences.autoBackupEnabledKey
            setDefaultValue(Preferences.autoBackupEnabledDefault)
            summary = formatSummary(breadcrumb, getString(R.string.auto_backup_summary))
            isIconSpaceReserved = false
            setOnPreferenceChangeListener { _, newValue ->
                host?.onAutoBackupToggled(newValue == true) ?: true
            }
        }
    }

    fun autoBackupTimePreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val time = LocalTime.of(appPreferences.getAutoBackupHour(), appPreferences.getAutoBackupMinute())
            .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
        val detail = buildList {
            add(fragment.getString(R.string.auto_backup_time_summary, time))
            val lastRun = appPreferences.getAutoBackupLastRun()
            if (lastRun > 0L) {
                val lastRunText = Instant.ofEpochMilli(lastRun)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
                val error = appPreferences.getAutoBackupLastError()
                add(
                    if (error == null) {
                        fragment.getString(R.string.auto_backup_last_success, lastRunText)
                    } else {
                        fragment.getString(R.string.auto_backup_last_failed, error)
                    }
                )
            }
        }.joinToString("\n")
        return SettingsRowPreference(context).apply {
            title = getString(R.string.auto_backup_time_title)
            key = "autoBackupTime"
            summary = formatSummary(breadcrumb, detail)
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                host?.startPickAutoBackupTime()
                true
            }
        }
    }

    fun backupExportPreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        return SettingsRowPreference(context).apply {
            title = getString(R.string.backup_export_title)
            key = "backupExport"
            summary = formatSummary(breadcrumb, getString(R.string.backup_export_summary))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                host?.startBackupExport()
                true
            }
        }
    }

    fun backupImportPreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        return SettingsRowPreference(context).apply {
            title = getString(R.string.backup_import_title)
            key = "backupImport"
            summary = formatSummary(breadcrumb, getString(R.string.backup_import_summary))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                host?.startBackupImport()
                true
            }
        }
    }

    fun backupRestoreSnapshotPreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val newest = BackupFolder.listSafetySnapshots(context).firstOrNull()
        val detail = newest?.let { snapshot ->
            fragment.getString(
                R.string.backup_restore_snapshot_summary,
                Instant.ofEpochMilli(snapshot.lastModified())
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)),
            )
        }
        return SettingsRowPreference(context).apply {
            title = getString(R.string.backup_restore_snapshot_title)
            key = "backupRestoreSnapshot"
            summary = formatSummary(breadcrumb, detail)
            isVisible = newest != null
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                host?.startSafetyRestore()
                true
            }
        }
    }

    fun pageBackgroundPreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val detail = when (appPreferences.getPageBackgroundMode()) {
            PageBackgroundMode.APP_THEME -> getString(R.string.page_background_follow_app)
            PageBackgroundMode.PDF_THEME -> getString(R.string.page_background_follow_pdf)
            PageBackgroundMode.CUSTOM -> fragment.getString(
                R.string.page_background_custom_summary,
                formatHexColor(appPreferences.getPageBackgroundColor()),
            )
        }
        return SettingsRowPreference(context).apply {
            title = getString(R.string.page_background_title)
            key = Preferences.pageBackgroundModeKey
            summary = formatSummary(breadcrumb, detail)
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                val manager = host?.childFragmentManager
                if (manager != null && manager.findFragmentByTag(PageBackgroundPreferenceDialog.TAG) == null) {
                    PageBackgroundPreferenceDialog().showNow(manager, PageBackgroundPreferenceDialog.TAG)
                }
                true
            }
        }
    }

    fun highlightColorsPreference(breadcrumb: String?): Preference {
        return SettingsRowPreference(context).apply {
            title = getString(R.string.highlight_colors)
            key = Preferences.highlightColorsKey
            summary = formatSummary(breadcrumb, getString(R.string.highlight_colors_summary))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showHighlightColorsPreferenceDialog(context, appPreferences) {}
                true
            }
        }
    }

    fun highlightAuthorPreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        return SettingsRowPreference(context).apply {
            title = getString(R.string.highlight_author_title)
            key = Preferences.highlightAuthorKey
            summary = formatSummary(breadcrumb, appPreferences.getHighlightAuthor())
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showHighlightAuthorDialog(host)
                true
            }
        }
    }

    fun translationModePreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val modes = listOf(
            Preferences.translationModeApps to R.string.translation_mode_installed_apps,
            Preferences.translationModeWeb to R.string.translation_mode_web_translator,
        )
        val currentMode = appPreferences.getTranslationMode()
        val detailRes = modes.firstOrNull { it.first == currentMode }?.second
            ?: R.string.translation_mode_installed_apps
        return SettingsRowPreference(context).apply {
            title = getString(R.string.translate_with_title)
            key = Preferences.translationModeKey
            summary = formatSummary(breadcrumb, getString(detailRes))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showSingleChoiceDialog(
                    title = getString(R.string.translate_with_title),
                    items = modes.map { getString(it.second) },
                    checkedIndex = modes.indexOfFirst { it.first == appPreferences.getTranslationMode() },
                    onReset = {
                        appPreferences.setTranslationMode(Preferences.translationModeDefault)
                        host?.refreshPreferences()
                    },
                ) { index ->
                    appPreferences.setTranslationMode(modes[index].first)
                    host?.refreshPreferences()
                }
                true
            }
        }
    }

    fun translationAppPreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val apps = TranslationApps.installed(context)
        shownTranslationApps = apps.map { it.component }
        val askLabel = getString(R.string.translation_app_ask)
        val chosen = TranslationApps.chosen(appPreferences.getTranslationApp(), apps)
        val detail = when {
            apps.isEmpty() -> getString(R.string.no_translate_app_found)
            chosen != null -> chosen.label
            else -> askLabel
        }
        return SettingsRowPreference(context).apply {
            title = getString(R.string.translation_app_title)
            key = Preferences.translationAppKey
            summary = formatSummary(breadcrumb, detail)
            isEnabled = appPreferences.getTranslationMode() == Preferences.translationModeApps && apps.isNotEmpty()
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                val choices = TranslationApps.installed(context)
                val current = TranslationApps.chosen(appPreferences.getTranslationApp(), choices)
                showSingleChoiceDialog(
                    title = getString(R.string.translation_app_title),
                    items = listOf(askLabel) + choices.map { it.label },
                    checkedIndex = if (current == null) 0 else choices.indexOf(current) + 1,
                    onReset = {
                        appPreferences.setTranslationApp(Preferences.translationAppDefault)
                        host?.refreshPreferences()
                    },
                ) { index ->
                    appPreferences.setTranslationApp(
                        if (index == 0) Preferences.translationAppDefault else choices[index - 1].component,
                    )
                    host?.refreshPreferences()
                }
                true
            }
        }
    }

    private fun engineLabel(engine: TranslationEngine): String {
        return if (engine.unstable) {
            fragment.getString(R.string.translation_engine_unstable, getString(engine.titleRes))
        } else {
            getString(engine.titleRes)
        }
    }

    fun translationEnginePreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val engines = TranslationEngine.entries
        val currentEngine = TranslationEngine.fromId(appPreferences.getTranslationEngine())
        val detail = buildString {
            append(engineLabel(currentEngine))
            if (currentEngine == TranslationEngine.CUSTOM) {
                val templateHost = Uri.parse(appPreferences.getTranslationCustomUrl()).host
                if (!templateHost.isNullOrBlank()) {
                    append(" (").append(templateHost).append(")")
                }
            }
        }
        return SettingsRowPreference(context).apply {
            title = getString(R.string.translation_engine_title)
            key = Preferences.translationEngineKey
            summary = formatSummary(breadcrumb, detail)
            isEnabled = appPreferences.getTranslationMode() == Preferences.translationModeWeb
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showSingleChoiceDialog(
                    title = getString(R.string.translation_engine_title),
                    items = engines.map { engineLabel(it) },
                    checkedIndex = engines.indexOf(TranslationEngine.fromId(appPreferences.getTranslationEngine())),
                    onReset = {
                        appPreferences.setTranslationEngine(Preferences.translationEngineDefault)
                        host?.refreshPreferences()
                    },
                ) { index ->
                    val engine = engines[index]
                    if (engine == TranslationEngine.CUSTOM) {
                        showCustomTranslationUrlDialog(host)
                    } else {
                        appPreferences.setTranslationEngine(engine.id)
                        host?.refreshPreferences()
                    }
                }
                true
            }
        }
    }

    fun webSearchEnginePreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val engines = WebSearchEngine.entries
        val currentEngine = WebSearchEngine.fromId(appPreferences.getWebSearchEngine())
        val detail = buildString {
            append(getString(currentEngine.titleRes))
            if (currentEngine == WebSearchEngine.CUSTOM) {
                val templateHost = Uri.parse(appPreferences.getWebSearchCustomUrl()).host
                if (!templateHost.isNullOrBlank()) {
                    append(" (").append(templateHost).append(")")
                }
            }
        }
        return Preference(context).apply {
            title = getString(R.string.web_search_engine_title)
            key = Preferences.webSearchEngineKey
            summary = formatSummary(breadcrumb, detail)
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showSingleChoiceDialog(
                    title = getString(R.string.web_search_engine_title),
                    items = engines.map { getString(it.titleRes) },
                    checkedIndex = engines.indexOf(WebSearchEngine.fromId(appPreferences.getWebSearchEngine())),
                    onReset = {
                        appPreferences.setWebSearchEngine(Preferences.webSearchEngineDefault)
                        host?.refreshPreferences()
                    },
                ) { index ->
                    val engine = engines[index]
                    if (engine == WebSearchEngine.CUSTOM) {
                        showCustomWebSearchUrlDialog(host)
                    } else {
                        appPreferences.setWebSearchEngine(engine.id)
                        host?.refreshPreferences()
                    }
                }
                true
            }
        }
    }

    private fun showCustomWebSearchUrlDialog(host: SettingsFragment?) {
        val binding = SettingsDialogTextFieldBinding.inflate(fragment.layoutInflater)
        val inputLayout = binding.settingsTextFieldLayout
        inputLayout.hint = getString(R.string.web_search_custom_url_hint)
        inputLayout.setStartIconDrawable(R.drawable.ic_link)
        binding.editText.apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(appPreferences.getWebSearchCustomUrl())
            setSelection(text?.length ?: 0)
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.translation_engine_custom)
            .setView(binding.root)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val value = binding.editText.text?.toString()?.trim().orEmpty()
                if (!isValidCustomTranslationUrl(value)) {
                    inputLayout.error = getString(R.string.translation_custom_url_invalid)
                    return@setOnClickListener
                }
                appPreferences.setWebSearchCustomEngine(value)
                dialog.dismiss()
                host?.refreshPreferences()
            }
        }
        dialog.show()
    }

    fun translationTargetLanguagePreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val codes = TranslationLanguages.codes.sortedBy { TranslationLanguages.displayName(it) }
        val stored = appPreferences.getTranslationTargetLanguage()
        val deviceLabel = fragment.getString(
            R.string.translation_device_language,
            TranslationLanguages.displayName(TranslationLanguages.deviceLanguage()),
        )
        val detail = if (stored.isBlank()) deviceLabel else TranslationLanguages.displayName(stored)
        return SettingsRowPreference(context).apply {
            title = getString(R.string.translation_target_language_title)
            key = Preferences.translationTargetLanguageKey
            summary = formatSummary(breadcrumb, detail)
            isEnabled = appPreferences.getTranslationMode() == Preferences.translationModeWeb
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                val current = appPreferences.getTranslationTargetLanguage()
                showSingleChoiceDialog(
                    title = getString(R.string.translation_target_language_title),
                    items = listOf(deviceLabel) + codes.map { TranslationLanguages.displayName(it) },
                    checkedIndex = targetLanguageCheckedIndex(current, codes),
                    onReset = {
                        appPreferences.setTranslationTargetLanguage(Preferences.translationTargetLanguageDefault)
                        host?.refreshPreferences()
                    },
                ) { index ->
                    appPreferences.setTranslationTargetLanguage(if (index == 0) "" else codes[index - 1])
                    host?.refreshPreferences()
                }
                true
            }
        }
    }

    fun dictionaryPreference(breadcrumb: String?): Preference {
        val host = fragment as? SettingsFragment
        val installed = DictionaryStore.isInstalled(context)
        val detail = if (installed) {
            fragment.getString(
                R.string.dictionary_summary_installed,
                Formatter.formatShortFileSize(context, DictionaryStore.installedSize(context)),
            )
        } else {
            fragment.getString(
                R.string.dictionary_summary_not_installed,
                Formatter.formatShortFileSize(context, DictionaryInstaller.downloadSizeBytes),
            )
        }
        return SettingsRowPreference(context).apply {
            title = getString(R.string.dictionary_title)
            key = "offlineDictionary"
            summary = formatSummary(breadcrumb, detail)
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                if (DictionaryStore.isInstalled(context)) {
                    host?.startDictionaryDelete()
                } else {
                    host?.startDictionaryInstall()
                }
                true
            }
        }
    }

    fun dictionaryDefineWordsPreference(breadcrumb: String?): Preference {
        return SettingsSwitchPreference(context).apply {
            title = getString(R.string.dictionary_define_words_title)
            key = Preferences.dictionaryDefineWordsKey
            setDefaultValue(Preferences.dictionaryDefineWordsDefault)
            summary = formatSummary(breadcrumb, getString(R.string.dictionary_define_words_summary))
            isEnabled = DictionaryStore.isInstalled(context)
            isIconSpaceReserved = false
        }
    }

    private fun showSingleChoiceDialog(
        title: String,
        items: List<String>,
        checkedIndex: Int,
        onReset: () -> Unit,
        previewOf: ((Context, Int) -> Drawable)? = null,
        onSelected: (Int) -> Unit,
    ) {
        val builder = MaterialAlertDialogBuilder(context).setTitle(title)
        val onChosen = DialogInterface.OnClickListener { dialog, which ->
            onSelected(which)
            dialog.dismiss()
        }
        if (previewOf == null) {
            builder.setSingleChoiceItems(items.toTypedArray(), checkedIndex, onChosen)
        } else {
            builder.setSingleChoiceItems(ChoicePreviewAdapter(builder.context, items, previewOf), checkedIndex, onChosen)
        }
        val dialog = builder
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.reset, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                onReset()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showHighlightAuthorDialog(host: SettingsFragment?) {
        val binding = SettingsDialogTextFieldBinding.inflate(fragment.layoutInflater)
        binding.settingsTextFieldLayout.apply {
            hint = getString(R.string.highlight_author_title)
            helperText = getString(R.string.highlight_author_summary)
            setStartIconDrawable(R.drawable.ic_edit)
        }
        binding.editText.apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            filters = arrayOf(InputFilter.LengthFilter(Preferences.highlightAuthorMaxLength))
            setText(appPreferences.getHighlightAuthor())
            setSelection(text?.length ?: 0)
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.highlight_author_title)
            .setView(binding.root)
            .setPositiveButton(R.string.save) { _, _ ->
                appPreferences.setHighlightAuthor(binding.editText.text?.toString().orEmpty())
                host?.refreshPreferences()
            }
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.reset) { _, _ ->
                appPreferences.setHighlightAuthor("")
                host?.refreshPreferences()
            }
            .create()
        dialog.show()
    }

    private fun showCustomTranslationUrlDialog(host: SettingsFragment?) {
        val binding = SettingsDialogTextFieldBinding.inflate(fragment.layoutInflater)
        val inputLayout = binding.settingsTextFieldLayout
        inputLayout.hint = getString(R.string.translation_custom_url_hint)
        inputLayout.setStartIconDrawable(R.drawable.ic_link)
        binding.editText.apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(appPreferences.getTranslationCustomUrl())
            setSelection(text?.length ?: 0)
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.translation_engine_custom)
            .setView(binding.root)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val value = binding.editText.text?.toString()?.trim().orEmpty()
                if (!isValidCustomTranslationUrl(value)) {
                    inputLayout.error = getString(R.string.translation_custom_url_invalid)
                    return@setOnClickListener
                }
                appPreferences.setTranslationCustomUrl(value)
                appPreferences.setTranslationEngine(TranslationEngine.CUSTOM.id)
                dialog.dismiss()
                host?.refreshPreferences()
            }
        }
        dialog.show()
    }

    /** A Liquid Glass setting with a 0..100 style slider. The value is saved at once and the page restyles. */
    fun glassSliderPreference(
        @StringRes titleRes: Int,
        @StringRes summaryRes: Int,
        key: String,
        defaultValue: Int,
        minValue: Int,
        maxValue: Int,
        breadcrumb: String?,
    ): Preference {
        val prefs = androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)
        fun current(): Int = prefs.getInt(key, defaultValue).coerceIn(minValue, maxValue)
        return SettingsRowPreference(context).apply {
            title = getString(titleRes)
            this.key = key
            isIconSpaceReserved = false
            fun updateSummary() {
                val detail = "${getString(summaryRes)}\n${context.getString(R.string.settings_current_value, current())}"
                summary = formatSummary(breadcrumb = breadcrumb, detail = detail)
            }
            updateSummary()
            setOnPreferenceClickListener {
                showFloatPreferenceDialog(
                    titleRes = titleRes,
                    currentValue = current().toFloat(),
                    defaultValue = defaultValue.toFloat(),
                    minValue = minValue.toFloat(),
                    maxValue = maxValue.toFloat(),
                ) { value ->
                    GlassPrefs.putInt(context, key, value.roundToInt())
                    updateSummary()
                    restyleSettingsPage()
                }
                true
            }
        }
    }

    fun glassResetPreference(breadcrumb: String?): Preference {
        return SettingsRowPreference(context).apply {
            title = getString(R.string.glass_reset_title)
            summary = formatSummary(breadcrumb, getString(R.string.glass_reset_summary))
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                GlassPrefs.resetToDefaults(context)
                (fragment as? SettingsFragment)?.refreshPreferences()
                restyleSettingsPage()
                true
            }
        }
    }

    /** Rebinds the visible setting cards so a new Liquid Glass value shows straight away. */
    private fun restyleSettingsPage() {
        fragment.listView?.post { fragment.listView?.adapter?.notifyDataSetChanged() }
    }

    fun floatPreference(
        @StringRes titleRes: Int,
        @StringRes summaryRes: Int,
        key: String,
        currentValue: Float,
        defaultValue: Float,
        minValue: Float,
        maxValue: Float,
        breadcrumb: String?,
        onValueSelected: (Float) -> Unit,
    ): Preference {
        return SettingsRowPreference(context).apply {
            title = getString(titleRes)
            this.key = key
            updateFloatPreferenceSummary(
                breadcrumb = breadcrumb,
                summaryRes = summaryRes,
                value = currentValue,
            )
            isIconSpaceReserved = false
            setOnPreferenceClickListener {
                showFloatPreferenceDialog(
                    titleRes = titleRes,
                    currentValue = currentValue,
                    defaultValue = defaultValue,
                    minValue = minValue,
                    maxValue = maxValue,
                ) { value ->
                    onValueSelected(value)
                    updateFloatPreferenceSummary(
                        breadcrumb = breadcrumb,
                        summaryRes = summaryRes,
                        value = value,
                    )
                }
                true
            }
        }
    }

    private fun showActionPreferenceDialog(
        title: String,
        actions: List<ConfigurableAction>,
        currentValue: String,
        resetValue: String,
        onActionSelected: (String) -> Unit,
    ) {
        val checkedIndex = actions.indexOfFirst { it.id == currentValue }
        val builder = MaterialAlertDialogBuilder(context)
        val adapter = ActionPickerAdapter(builder.context, actions, actions.toEntryTitles())
        val dialog = builder
            .setTitle(title)
            .setSingleChoiceItems(adapter, checkedIndex) { dialog, which ->
                onActionSelected(actions[which].id)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.reset, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                onActionSelected(resetValue)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showFloatPreferenceDialog(
        @StringRes titleRes: Int,
        currentValue: Float,
        defaultValue: Float,
        minValue: Float,
        maxValue: Float,
        onValueSelected: (Float) -> Unit,
    ) {
        val binding = SettingsDialogSliderBinding.inflate(fragment.layoutInflater)
        val (range, position) = sliderRange(minValue, maxValue, currentValue)
        val min = minValue.roundToInt()
        binding.settingsSlider.apply {
            valueFrom = min.toFloat()
            valueTo = (min + range).toFloat()
            value = (min + position).toFloat()
            addOnChangeListener { _, value, _ -> binding.settingsSliderValue.text = value.roundToInt().toString() }
        }
        binding.settingsSliderValue.text = (min + position).toString()

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(titleRes)
            .setView(binding.root)
            .setPositiveButton(R.string.apply, null)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.reset, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                onValueSelected(binding.settingsSlider.value.roundToInt().toFloat())
                dialog.dismiss()
            }
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener {
                onValueSelected(defaultValue)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun getString(@StringRes stringRes: Int): String {
        return fragment.getString(stringRes)
    }

    private fun List<ConfigurableAction>.toEntryTitles(): Array<String> {
        return map { getString(it.titleRes) }.toTypedArray()
    }

    private fun Preference.updateActionSummary(actionId: String, breadcrumb: String?) {
        summary = formatSummary(
            breadcrumb = breadcrumb,
            detail = getString(ConfigurableAction.fromId(actionId).titleRes),
        )
    }

    private fun Preference.updateFloatPreferenceSummary(
        breadcrumb: String?,
        @StringRes summaryRes: Int,
        value: Float,
    ) {
        val currentValue = context.getString(
            R.string.settings_current_value,
            value.roundToInt(),
        )
        val detail = "${getString(summaryRes)}\n$currentValue"
        summary = formatSummary(breadcrumb = breadcrumb, detail = detail)
    }

    private class ThemeChoicePreference(
        context: android.content.Context,
        titleText: String,
        initialSelectedMode: String,
        private val onModeSelected: (String) -> Unit,
    ) : SettingsRowPreference(context) {
        private var selectedMode = initialSelectedMode

        init {
            layoutResource = R.layout.preference_theme_choice
            title = titleText
            isSelectable = false
            isIconSpaceReserved = false
        }

        override fun onBindViewHolder(holder: PreferenceViewHolder) {
            super.onBindViewHolder(holder)
            val group = holder.findViewById(R.id.theme_choice_group) as MaterialButtonToggleGroup
            ThemeChoiceStrip.bind(group, selectedMode) { mode ->
                selectedMode = mode
                onModeSelected(mode)
            }
        }
    }
}
