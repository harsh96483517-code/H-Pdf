// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.actions

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.gitlab.mudlej.MjPdfReader.R

enum class ConfigurableAction(
    val id: String,
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
    @StringRes val availabilityNoteRes: Int? = null,
) {
    NONE("none", R.string.none, 0),
    FULLSCREEN("fullscreen", R.string.full_screen, R.drawable.ic_fullscreen_grey),
    EXIT_FULLSCREEN("exit_fullscreen", R.string.exit, R.drawable.close_icon),
    ROTATE("rotate", R.string.rotate, R.drawable.ic_screen_rotate),
    BRIGHTNESS("brightness", R.string.brightness, R.drawable.ic_brightness),
    AUTO_SCROLL("auto_scroll", R.string.auto_scroll, R.drawable.ic_auto_scroll),
    HORIZONTAL_LOCK("horizontal_lock", R.string.horizontal_lock_action, R.drawable.ic_horizontal_lock),
    READING_DIRECTION(
        "reading_direction",
        R.string.reading_direction,
        R.drawable.ic_reading_direction,
        R.string.reading_direction_availability_note,
    ),
    ZOOM_LOCK("zoom_lock", R.string.zoom_lock, R.drawable.ic_zoom_out),
    CROP_MARGINS("crop_margins", R.string.crop_margins, R.drawable.ic_crop_margins),
    DUAL_PAGE(
        "dual_page",
        R.string.dual_page_mode_title,
        R.drawable.ic_dual_page,
        R.string.dual_page_availability_note,
    ),
    SCREENSHOT("screenshot", R.string.screenshot, R.drawable.ic_screenshot),
    TOGGLE_LABELS("toggle_labels", R.string.hide_labels, R.drawable.ic_double_arrow_left),
    SWITCH_THEME("switch_theme", R.string.switch_theme, R.drawable.ic_toggle_theme),
    JUMP_BACK("nav_back", R.string.jump_back, R.drawable.ic_jump_back),
    JUMP_FORWARD("nav_forward", R.string.jump_forward, R.drawable.ic_jump_forward),
    NAVIGATION_HISTORY("nav_history", R.string.navigation_history, R.drawable.ic_history),
    RELOAD("reload", R.string.reload_pdf, R.drawable.ic_refresh),
    OPEN_LOCAL("open_local", R.string.open_another_pdf, R.drawable.ic_folder),
    OPEN_ONLINE("open_online", R.string.open_online_pdf, R.drawable.ic_link),
    SEARCH("search", R.string.search, R.drawable.search_icon),
    GO_TO_PAGE("go_to_page", R.string.go_to_page, R.drawable.ic_shortcut),
    EXTRACT_TEXT("extract_text", R.string.copy_page_text, R.drawable.ic_copy),
    TEXT_MODE("text_mode", R.string.text_mode, R.drawable.ic_text),
    SHARE("share", R.string.share_file, R.drawable.ic_share),
    SAVE_COPY("save_copy", R.string.save_copy, R.drawable.ic_save),
    SETTINGS("settings", R.string.settings, R.drawable.ic_settings),
    FILE_METADATA("file_metadata", R.string.file_metadata, R.drawable.meta_info),
    ABOUT("about", R.string.action_about, R.drawable.info_icon),
    TABLE_OF_CONTENTS("table_of_contents", R.string.table_of_contents, R.drawable.ic_book_bookmark),
    BOOKMARK_PAGE("bookmark_page", R.string.add_bookmark, R.drawable.ic_bookmark_outline),
    USER_BOOKMARKS("user_bookmarks", R.string.bookmarks, R.drawable.ic_bookmarks),
    USER_NOTES("user_notes", R.string.user_notes_title, R.drawable.ic_comment),
    USER_HIGHLIGHTS("user_highlights", R.string.user_highlights_title, R.drawable.ic_highlight),
    LINKS_IN_FILE("links_in_file", R.string.links_in_file, R.drawable.ic_links_in_file),
    PRINT("print", R.string.print_file, R.drawable.ic_print),
    ADD_TO_HOME_SCREEN("add_to_home_screen", R.string.add_to_home_screen, R.drawable.ic_add_to_home_screen),
    ADD_SIGNATURE("add_signature", R.string.add_signature, R.drawable.ic_signature),
    ADD_NOTE("add_note", R.string.add_note, R.drawable.ic_comment_add),
    INCOGNITO("incognito", R.string.incognito, R.drawable.ic_incognito);

    companion object {
        val toolbarActions = listOf(
            NONE,
            FULLSCREEN,
            SWITCH_THEME,
            ROTATE,
            CROP_MARGINS,
            DUAL_PAGE,
            ZOOM_LOCK,
            HORIZONTAL_LOCK,
            READING_DIRECTION,
            JUMP_BACK,
            JUMP_FORWARD,
            NAVIGATION_HISTORY,
            GO_TO_PAGE,
            TABLE_OF_CONTENTS,
            SEARCH,
            TEXT_MODE,
            BOOKMARK_PAGE,
            USER_BOOKMARKS,
            USER_NOTES,
            USER_HIGHLIGHTS,
            ADD_SIGNATURE,
            ADD_NOTE,
            LINKS_IN_FILE,
            OPEN_LOCAL,
            OPEN_ONLINE,
            RELOAD,
            SHARE,
            SAVE_COPY,
            PRINT,
            ADD_TO_HOME_SCREEN,
            SCREENSHOT,
            FILE_METADATA,
            INCOGNITO,
            SETTINGS,
            ABOUT,
        )

        val fullScreenOverlayActions = listOf(
            BRIGHTNESS,
            SWITCH_THEME,
            ROTATE,
            CROP_MARGINS,
            DUAL_PAGE,
            ZOOM_LOCK,
            HORIZONTAL_LOCK,
            READING_DIRECTION,
            AUTO_SCROLL,
            JUMP_BACK,
            JUMP_FORWARD,
            NAVIGATION_HISTORY,
            GO_TO_PAGE,
            TABLE_OF_CONTENTS,
            SEARCH,
            TEXT_MODE,
            BOOKMARK_PAGE,
            USER_BOOKMARKS,
            RELOAD,
            SHARE,
            PRINT,
            SCREENSHOT,
            INCOGNITO,
            TOGGLE_LABELS,
        )

        val bottomBarActions = listOf(
            FULLSCREEN,
            SWITCH_THEME,
            ROTATE,
            CROP_MARGINS,
            DUAL_PAGE,
            ZOOM_LOCK,
            HORIZONTAL_LOCK,
            READING_DIRECTION,
            JUMP_BACK,
            JUMP_FORWARD,
            NAVIGATION_HISTORY,
            GO_TO_PAGE,
            TABLE_OF_CONTENTS,
            SEARCH,
            TEXT_MODE,
            EXTRACT_TEXT,
            BOOKMARK_PAGE,
            USER_BOOKMARKS,
            USER_NOTES,
            USER_HIGHLIGHTS,
            ADD_SIGNATURE,
            ADD_NOTE,
            LINKS_IN_FILE,
            OPEN_LOCAL,
            OPEN_ONLINE,
            RELOAD,
            SHARE,
            SAVE_COPY,
            PRINT,
            ADD_TO_HOME_SCREEN,
            SCREENSHOT,
            FILE_METADATA,
            INCOGNITO,
            SETTINGS,
            ABOUT,
        )

        val defaultBottomBarSelectedActions = listOf(
            SWITCH_THEME,
            TABLE_OF_CONTENTS,
            SEARCH,
            TEXT_MODE,
            GO_TO_PAGE,
            BOOKMARK_PAGE,
            SETTINGS,
        )

        val defaultBottomBarOrder = defaultBottomBarSelectedActions + bottomBarActions.filterNot {
            defaultBottomBarSelectedActions.contains(it)
        }

        val defaultBottomBarActionIds = defaultBottomBarSelectedActions.map { it.id }.toSet()

        val readerMenuQuickActions = listOf(
            SEARCH,
            GO_TO_PAGE,
            TABLE_OF_CONTENTS,
            BOOKMARK_PAGE,
            USER_BOOKMARKS,
            USER_HIGHLIGHTS,
            USER_NOTES,
            SWITCH_THEME,
            CROP_MARGINS,
            TEXT_MODE,
            FULLSCREEN,
            READING_DIRECTION,
            SCREENSHOT,
            EXTRACT_TEXT,
            LINKS_IN_FILE,
            ADD_SIGNATURE,
            ADD_NOTE,
            OPEN_LOCAL,
            OPEN_ONLINE,
            RELOAD,
            FILE_METADATA,
            SHARE,
            SAVE_COPY,
            PRINT,
            ADD_TO_HOME_SCREEN,
            INCOGNITO,
            SETTINGS,
            ABOUT,
        )

        val defaultReaderMenuQuickSelectedActions = listOf(
            SEARCH,
            GO_TO_PAGE,
            TABLE_OF_CONTENTS,
            SWITCH_THEME,
            BOOKMARK_PAGE,
            USER_BOOKMARKS,
            USER_HIGHLIGHTS,
            USER_NOTES,
            ADD_SIGNATURE,
            TEXT_MODE,
            SHARE,
            SETTINGS,
        )

        val defaultReaderMenuQuickOrder = defaultReaderMenuQuickSelectedActions + readerMenuQuickActions.filterNot {
            defaultReaderMenuQuickSelectedActions.contains(it)
        }

        val defaultReaderMenuQuickActionIds = defaultReaderMenuQuickSelectedActions.map { it.id }.toSet()

        val requiredFullScreenOverlayActionIds = setOf(EXIT_FULLSCREEN.id)

        val defaultFullScreenOverlayOrder = listOf(EXIT_FULLSCREEN) + fullScreenOverlayActions

        val defaultFullScreenOverlayActionIds = setOf(
            ROTATE.id,
            BRIGHTNESS.id,
            AUTO_SCROLL.id,
            HORIZONTAL_LOCK.id,
            ZOOM_LOCK.id,
            CROP_MARGINS.id,
            TABLE_OF_CONTENTS.id,
            SCREENSHOT.id,
            TOGGLE_LABELS.id,
        ) + requiredFullScreenOverlayActionIds

        val dynamicFullScreenOverlayActions = listOf(
            SWITCH_THEME,
            JUMP_BACK,
            JUMP_FORWARD,
            NAVIGATION_HISTORY,
            RELOAD,
            CROP_MARGINS,
            DUAL_PAGE,
            READING_DIRECTION,
            SEARCH,
            GO_TO_PAGE,
            TEXT_MODE,
            TABLE_OF_CONTENTS,
            BOOKMARK_PAGE,
            USER_BOOKMARKS,
            SHARE,
            PRINT,
            INCOGNITO,
        )

        fun fromId(id: String?): ConfigurableAction {
            return values().firstOrNull { it.id == id } ?: NONE
        }
    }
}
