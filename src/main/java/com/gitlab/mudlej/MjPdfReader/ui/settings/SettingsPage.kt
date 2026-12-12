// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.gitlab.mudlej.MjPdfReader.R

enum class SettingsPage(
    @StringRes val titleRes: Int,
    @StringRes val summaryRes: Int,
    @DrawableRes val iconRes: Int,
    val group: SettingsPageGroup,
) {
    APPEARANCE(
        R.string.settings_appearance,
        R.string.settings_appearance_summary,
        R.drawable.ic_color_palate,
        SettingsPageGroup.READING,
    ),
    LIQUID_GLASS(
        R.string.settings_liquid_glass,
        R.string.settings_liquid_glass_summary,
        R.drawable.ic_liquid_glass,
        SettingsPageGroup.READING,
    ),
    READING(
        R.string.settings_reading,
        R.string.settings_reading_summary,
        R.drawable.ic_book_bookmark,
        SettingsPageGroup.READING,
    ),
    HOME(
        R.string.settings_home,
        R.string.settings_home_summary,
        R.drawable.ic_grid_view,
        SettingsPageGroup.READING,
    ),
    CUSTOMIZE_CONTROLS(
        R.string.customize_controls,
        R.string.customize_controls_summary,
        R.drawable.ic_display_settings,
        SettingsPageGroup.READING,
    ),
    TEXT(
        R.string.settings_text,
        R.string.settings_text_summary,
        R.drawable.ic_text,
        SettingsPageGroup.TEXT,
    ),
    HIGHLIGHTING(
        R.string.settings_highlighting,
        R.string.settings_highlighting_summary,
        R.drawable.ic_highlight,
        SettingsPageGroup.TEXT,
    ),
    TRANSLATION(
        R.string.settings_translation,
        R.string.settings_translation_summary,
        R.drawable.ic_translate,
        SettingsPageGroup.TEXT,
    ),
    HISTORY_PRIVACY(
        R.string.settings_history_privacy,
        R.string.settings_history_privacy_summary,
        R.drawable.privacy_icon,
        SettingsPageGroup.DATA,
    ),
    BACKUP(
        R.string.settings_backup,
        R.string.settings_backup_summary,
        R.drawable.ic_save,
        SettingsPageGroup.DATA,
    ),
    ADVANCED(
        R.string.advanced,
        R.string.advanced_summary,
        R.drawable.ic_settings,
        SettingsPageGroup.DATA,
    ),
}

enum class SettingsPageGroup {
    READING,
    TEXT,
    DATA,
}
