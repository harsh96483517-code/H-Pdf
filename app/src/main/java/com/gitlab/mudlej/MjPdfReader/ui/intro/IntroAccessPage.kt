// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.intro

import com.gitlab.mudlej.MjPdfReader.R

internal object IntroAccessPage {
    const val INDEX = 1

    data class State(val buttonVisible: Boolean, val stateVisible: Boolean)

    fun state(hasAccess: Boolean): State = State(buttonVisible = !hasAccess, stateVisible = hasAccess)

    fun leavingNeedsConfirmation(position: Int, hasAccess: Boolean): Boolean = position == INDEX && !hasAccess

    fun skipVisible(position: Int, lastIndex: Int, hasAccess: Boolean): Boolean = when {
        position == lastIndex -> false
        position <= INDEX -> hasAccess
        else -> true
    }
}

internal fun introPages(): List<IntroPage> = listOf(
    IntroPage(
        R.drawable.ic_logo, R.string.intro_welcome_title, listOf(
            IntroFeature(R.drawable.ic_elevated_pdf, R.string.intro_welcome_tagline),
            IntroFeature(R.drawable.ic_lock, R.string.intro_welcome_privacy),
            IntroFeature(R.drawable.ic_hide, R.string.intro_welcome_clean),
            IntroFeature(R.drawable.code_icon, R.string.intro_welcome_foss),
        ),
        isLogo = true,
        footerHtmlRes = R.string.intro_made_by,
    ),
    IntroPage(
        R.drawable.ic_folder, R.string.intro_access_title, listOf(
            IntroFeature(R.drawable.ic_elevated_pdf, R.string.intro_access_find),
            IntroFeature(R.drawable.ic_history, R.string.intro_access_recent),
            IntroFeature(R.drawable.ic_folder, R.string.intro_access_without),
            IntroFeature(R.drawable.ic_lock, R.string.intro_access_privacy),
        ),
        action = IntroPageAction(
            IntroActionKind.FILE_ACCESS, R.drawable.ic_folder, R.string.intro_access_allow, R.string.intro_access_allowed,
        ),
    ),
    IntroPage(
        R.drawable.ic_night_light, R.string.intro_reading_title, listOf(
            IntroFeature(R.drawable.ic_dark_mode, R.string.intro_reading_dark),
            IntroFeature(R.drawable.ic_crop_margins, R.string.intro_reading_crop),
            IntroFeature(R.drawable.ic_auto_scroll, R.string.intro_reading_scroll),
            IntroFeature(R.drawable.ic_text, R.string.intro_reading_text_mode),
        )
    ),
    IntroPage(
        R.drawable.ic_edit, R.string.intro_annotate_title, listOf(
            IntroFeature(R.drawable.ic_highlight, R.string.intro_annotate_highlight),
            IntroFeature(R.drawable.ic_signature, R.string.intro_annotate_sign),
            IntroFeature(R.drawable.ic_bookmarks, R.string.intro_annotate_navigate),
        )
    ),
    IntroPage(
        R.drawable.ic_display_settings, R.string.intro_custom_title, listOf(
            IntroFeature(R.drawable.ic_shortcut, R.string.intro_custom_actions),
            IntroFeature(R.drawable.ic_reverse_direction, R.string.intro_custom_direction),
            IntroFeature(R.drawable.ic_brightness, R.string.intro_custom_controls),
            IntroFeature(R.drawable.ic_color_palate, R.string.intro_custom_colors),
        ),
        action = IntroPageAction(IntroActionKind.COLOR_THEME, R.drawable.ic_color_palate, R.string.intro_custom_pick_theme),
    ),
)
