// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.about

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.io.linkIntent
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.core.ui.setupScreenChrome
import com.gitlab.mudlej.MjPdfReader.core.ui.updateListGroupPositions
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityWhatsNewBinding
import com.gitlab.mudlej.MjPdfReader.databinding.WhatsNewRowItemBinding
import com.gitlab.mudlej.MjPdfReader.databinding.WhatsNewSectionBinding
import com.gitlab.mudlej.MjPdfReader.ui.settings.ColorThemeDialogFragment
import com.google.android.material.snackbar.Snackbar

class WhatsNewActivity : AppCompatActivity() {

    private data class Change(
        @DrawableRes val iconRes: Int,
        @StringRes val titleRes: Int,
        @StringRes val bodyRes: Int,
    )

    private data class Section(
        @StringRes val titleRes: Int,
        val changes: List<Change>,
    )

    private lateinit var binding: ActivityWhatsNewBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityWhatsNewBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupScreenChrome()
        title = getString(R.string.whats_new_title)

        val release = requestedRelease()
        val showReleaseActions = release != WhatsNewRelease.CURRENT
        binding.pickThemeButton.isVisible = showReleaseActions
        binding.releasePageButton.isVisible = showReleaseActions
        binding.versionChip.text = when (release) {
            WhatsNewRelease.VERSION_3 -> "Version 3.0.0"
            WhatsNewRelease.VERSION_3_2 -> "Version 3.2.0"
            WhatsNewRelease.CURRENT -> "Version ${BuildConfig.VERSION_NAME}"
        }
        bindSections(release)
        binding.pickThemeButton.setOnClickListener { showColorThemes() }
        binding.releasePageButton.setOnClickListener { openReleasePage(release) }
    }

    private fun openReleasePage(release: WhatsNewRelease) {
        val url = when (release) {
            WhatsNewRelease.VERSION_3 -> VERSION_3_RELEASE_URL
            WhatsNewRelease.VERSION_3_2, WhatsNewRelease.CURRENT -> CURRENT_RELEASE_URL
        }
        try {
            startActivity(linkIntent(url))
        } catch (e: ActivityNotFoundException) {
            AppSnackbar.make(binding.root, url, Snackbar.LENGTH_SHORT).show()
        }
    }

    private fun showColorThemes() {
        if (supportFragmentManager.findFragmentByTag(ColorThemeDialogFragment.TAG) == null) {
            ColorThemeDialogFragment().show(supportFragmentManager, ColorThemeDialogFragment.TAG)
        }
    }

    private fun bindSections(release: WhatsNewRelease) {
        val sections = when (release) {
            WhatsNewRelease.VERSION_3 -> version3Sections()
            WhatsNewRelease.VERSION_3_2 -> version32Sections()
            WhatsNewRelease.CURRENT -> currentSections()
        }
        for (section in sections) {
            val sectionBinding =
                WhatsNewSectionBinding.inflate(layoutInflater, binding.sectionsContainer, true)
            sectionBinding.sectionTitle.setText(section.titleRes)
            for (change in section.changes) {
                val rowBinding =
                    WhatsNewRowItemBinding.inflate(layoutInflater, sectionBinding.sectionRows, true)
                rowBinding.rowIcon.setImageResource(change.iconRes)
                rowBinding.rowTitle.setText(change.titleRes)
                rowBinding.rowBody.setText(change.bodyRes)
            }
            sectionBinding.sectionRows.updateListGroupPositions()
        }
    }

    private fun currentSections(): List<Section> = listOf(
        Section(
            R.string.whats_new_section_update,
            listOf(
                Change(R.drawable.ic_highlight, R.string.whats_new_fast_lists_title, R.string.whats_new_fast_lists_body),
                Change(R.drawable.ic_text, R.string.whats_new_smooth_selection_title, R.string.whats_new_smooth_selection_body),
                Change(R.drawable.ic_display_settings, R.string.whats_new_page_borders_title, R.string.whats_new_page_borders_body),
                Change(R.drawable.ic_translate, R.string.whats_new_korean_icon_title, R.string.whats_new_korean_icon_body),
                Change(R.drawable.info_icon, R.string.whats_new_update_fixes_title, R.string.whats_new_update_fixes_body),
            ),
        ),
    )

    private fun version32Sections(): List<Section> = listOf(
        Section(
            R.string.whats_new_section_look,
            listOf(
                Change(R.drawable.ic_awesome, R.string.whats_new_redesign_title, R.string.whats_new_redesign_body),
                Change(R.drawable.ic_color_palate, R.string.whats_new_color_themes_title, R.string.whats_new_color_themes_body),
                Change(R.drawable.ic_view_list, R.string.whats_new_bottom_bar_title, R.string.whats_new_bottom_bar_body),
            ),
        ),
        Section(
            R.string.whats_new_section_reading,
            listOf(
                Change(R.drawable.ic_text, R.string.whats_new_text_mode_title, R.string.whats_new_text_mode_body),
                Change(R.drawable.ic_display_settings, R.string.whats_new_sharp_text_title, R.string.whats_new_sharp_text_body),
                Change(R.drawable.ic_dark_mode, R.string.whats_new_dark_images_title, R.string.whats_new_dark_images_body),
                Change(R.drawable.ic_link, R.string.whats_new_exact_links_title, R.string.whats_new_exact_links_body),
            ),
        ),
        Section(
            R.string.whats_new_section_notes,
            listOf(
                Change(R.drawable.ic_comment_add, R.string.whats_new_sticky_notes_title, R.string.whats_new_sticky_notes_body),
                Change(R.drawable.ic_style_underline, R.string.whats_new_underline_title, R.string.whats_new_underline_body),
                Change(R.drawable.ic_highlight, R.string.whats_new_custom_colors_title, R.string.whats_new_custom_colors_body),
            ),
        ),
        Section(
            R.string.whats_new_section_library,
            listOf(
                Change(R.drawable.ic_sort, R.string.whats_new_sort_filter_title, R.string.whats_new_sort_filter_body),
                Change(R.drawable.ic_add_to_home_screen, R.string.whats_new_save_copy_title, R.string.whats_new_save_copy_body),
                Change(R.drawable.ic_more_vert, R.string.whats_new_reader_menu_title, R.string.whats_new_reader_menu_body),
                Change(R.drawable.ic_web, R.string.whats_new_your_apps_title, R.string.whats_new_your_apps_body),
            ),
        ),
        Section(
            R.string.whats_new_section_performance,
            listOf(
                Change(R.drawable.info_icon, R.string.whats_new_fixes_title, R.string.whats_new_fixes_body),
                Change(R.drawable.ic_translate, R.string.whats_new_translations_title, R.string.whats_new_translations_body),
            ),
        ),
    )

    private fun version3Sections(): List<Section> = listOf(
        Section(
            R.string.features_topic_home,
            listOf(
                Change(R.drawable.ic_home, R.string.features_home_tabs_title, R.string.features_home_tabs_body),
                Change(R.drawable.ic_folder, R.string.features_home_folders_title, R.string.features_home_folders_body),
                Change(R.drawable.search_icon, R.string.features_home_search_title, R.string.features_home_search_body),
                Change(R.drawable.ic_refresh, R.string.features_home_scan_title, R.string.features_home_scan_body),
                Change(R.drawable.ic_stats, R.string.features_home_stats_title, R.string.features_home_stats_body),
            ),
        ),
        Section(
            R.string.features_topic_reading,
            listOf(
                Change(R.drawable.ic_dual_page, R.string.features_reading_dual_page_title, R.string.features_reading_dual_page_body),
                Change(R.drawable.ic_auto_scroll, R.string.features_reading_auto_scroll_title, R.string.features_reading_auto_scroll_body),
                Change(R.drawable.ic_text, R.string.features_reading_text_mode_title, R.string.features_reading_text_mode_body),
                Change(R.drawable.ic_crop_margins, R.string.features_reading_margins_title, R.string.features_reading_margins_body),
            ),
        ),
        Section(
            R.string.features_topic_annotation,
            listOf(
                Change(R.drawable.ic_text, R.string.features_annotation_select_title, R.string.features_annotation_select_body),
                Change(R.drawable.ic_highlight, R.string.features_annotation_highlight_title, R.string.features_annotation_highlight_body),
                Change(R.drawable.ic_signature, R.string.features_annotation_signature_title, R.string.features_annotation_signature_body),
                Change(R.drawable.ic_edit, R.string.features_annotation_forms_title, R.string.features_annotation_forms_body),
                Change(R.drawable.ic_save, R.string.features_annotation_saving_title, R.string.features_annotation_saving_body),
            ),
        ),
        Section(
            R.string.features_topic_navigation,
            listOf(
                Change(R.drawable.ic_history, R.string.features_navigation_history_title, R.string.features_navigation_history_body),
                Change(R.drawable.ic_bookmarks, R.string.features_navigation_bookmarks_title, R.string.features_navigation_bookmarks_body),
                Change(R.drawable.ic_locate_me, R.string.features_navigation_toc_title, R.string.features_navigation_toc_body),
                Change(R.drawable.search_icon, R.string.features_navigation_search_title, R.string.features_navigation_search_body),
            ),
        ),
        Section(
            R.string.features_topic_privacy,
            listOf(
                Change(R.drawable.ic_incognito, R.string.features_privacy_incognito_title, R.string.features_privacy_incognito_body),
                Change(R.drawable.privacy_icon, R.string.features_privacy_history_switch_title, R.string.features_privacy_history_switch_body),
                Change(R.drawable.ic_copy, R.string.features_privacy_backup_title, R.string.features_privacy_backup_body),
            ),
        ),
        Section(
            R.string.features_topic_custom,
            listOf(
                Change(R.drawable.ic_color_palate, R.string.features_custom_colors_title, R.string.features_custom_colors_body),
                Change(R.drawable.ic_settings, R.string.features_bottom_bar_title, R.string.features_bottom_bar_body),
                Change(R.drawable.ic_translate, R.string.features_custom_languages_title, R.string.features_custom_languages_body),
            ),
        ),
    )

    private fun requestedRelease(): WhatsNewRelease {
        val requestedName = intent.getStringExtra(EXTRA_RELEASE)
        return WhatsNewRelease.entries.firstOrNull { it.name == requestedName }
            ?: WhatsNewRelease.CURRENT
    }

    companion object {
        private const val EXTRA_RELEASE = "whats_new_release"
        private const val VERSION_3_RELEASE_URL = "https://mudlej.com/projects/mj-pdf/supplements/v3.0.0-release/"
        private const val CURRENT_RELEASE_URL = "https://mudlej.com/projects/mj-pdf/supplements/v3.2.0-release/"

        internal fun createIntent(context: Context, release: WhatsNewRelease): Intent {
            return Intent(context, WhatsNewActivity::class.java)
                .putExtra(EXTRA_RELEASE, release.name)
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
