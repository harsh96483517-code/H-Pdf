// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.actions

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.DualPageStep

data class ConfiguredAction(
    @StringRes val titleRes: Int,
    @DrawableRes val iconRes: Int,
    val visible: Boolean = true,
    val checked: Boolean? = null,
    val run: () -> Unit,
)

class ConfigurableActionResolver(
    private val hasFile: () -> Boolean,
    private val horizontalScrollEnabled: () -> Boolean,
    private val cropMarginsEnabled: () -> Boolean,
    private val dualPageStep: () -> DualPageStep,
    private val isPdfDarkTheme: () -> Boolean,
    private val canNavigateBack: () -> Boolean,
    private val canNavigateForward: () -> Boolean,
    private val canShowNavigationHistory: () -> Boolean,
    private val isCurrentPageBookmarked: () -> Boolean,
    private val isIncognito: () -> Boolean,
    private val horizontalSwipeLocked: () -> Boolean,
    private val handlers: Handlers,
) {

    data class Handlers(
        val toggleFullscreen: () -> Unit,
        val exitFullscreen: () -> Unit,
        val rotate: () -> Unit,
        val toggleHorizontalLock: () -> Unit,
        val readingDirection: () -> Unit,
        val toggleZoomLock: () -> Unit,
        val toggleCropMargins: () -> Unit,
        val toggleDualPage: () -> Unit,
        val screenshot: () -> Unit,
        val switchTheme: () -> Unit,
        val navigateBack: () -> Unit,
        val navigateForward: () -> Unit,
        val showNavigationHistory: () -> Unit,
        val reload: () -> Unit,
        val openLocal: () -> Unit,
        val openOnline: () -> Unit,
        val search: () -> Unit,
        val goToPage: () -> Unit,
        val extractText: () -> Unit,
        val textMode: () -> Unit,
        val share: () -> Unit,
        val saveCopy: () -> Unit,
        val settings: () -> Unit,
        val fileMetadata: () -> Unit,
        val about: () -> Unit,
        val tableOfContents: () -> Unit,
        val toggleBookmark: () -> Unit,
        val userBookmarks: () -> Unit,
        val userNotes: () -> Unit,
        val userHighlights: () -> Unit,
        val linksInFile: () -> Unit,
        val print: () -> Unit,
        val addToHomeScreen: () -> Unit,
        val addSignature: () -> Unit,
        val addNote: () -> Unit,
        val toggleIncognito: () -> Unit,
    )

    fun action(actionId: String): ConfiguredAction? {
        return action(ConfigurableAction.fromId(actionId))
    }

    fun action(action: ConfigurableAction): ConfiguredAction? {
        val fileAvailable = hasFile()
        return when (action) {
            ConfigurableAction.NONE -> null
            ConfigurableAction.FULLSCREEN -> action.configured(fileAvailable, handlers.toggleFullscreen)
            ConfigurableAction.EXIT_FULLSCREEN -> action.configured(fileAvailable, handlers.exitFullscreen)
            ConfigurableAction.ROTATE -> action.configured(fileAvailable, handlers.rotate)
            ConfigurableAction.HORIZONTAL_LOCK -> action.configured(
                fileAvailable,
                handlers.toggleHorizontalLock,
                checked = horizontalSwipeLocked(),
                iconRes = if (horizontalSwipeLocked()) R.drawable.ic_horizontal_lock else R.drawable.ic_horizontal_unlock,
            )
            ConfigurableAction.READING_DIRECTION -> action.configured(
                fileAvailable && horizontalScrollEnabled(),
                handlers.readingDirection,
            )
            ConfigurableAction.ZOOM_LOCK -> action.configured(fileAvailable, handlers.toggleZoomLock)
            ConfigurableAction.CROP_MARGINS -> action.configured(
                fileAvailable,
                handlers.toggleCropMargins,
                checked = cropMarginsEnabled(),
                titleRes = if (cropMarginsEnabled()) R.string.show_margins else R.string.crop_margins,
                iconRes = if (cropMarginsEnabled()) R.drawable.ic_show_margins else R.drawable.ic_crop_margins,
            )
            ConfigurableAction.DUAL_PAGE -> action.configured(
                fileAvailable && !horizontalScrollEnabled(),
                handlers.toggleDualPage,
                checked = dualPageStep() != DualPageStep.OFF,
                titleRes = when (dualPageStep().next()) {
                    DualPageStep.OFF -> R.string.dual_page_off_action
                    DualPageStep.DUAL -> R.string.dual_page_mode_title
                    DualPageStep.FIRST_PAGE_ALONE -> R.string.dual_page_first_page_alone_title
                },
            )
            ConfigurableAction.SCREENSHOT -> action.configured(fileAvailable, handlers.screenshot)
            ConfigurableAction.SWITCH_THEME -> action.configured(
                fileAvailable,
                handlers.switchTheme,
                checked = isPdfDarkTheme(),
                titleRes = if (isPdfDarkTheme()) R.string.switch_to_light_mode else R.string.switch_to_dark_mode,
                iconRes = if (isPdfDarkTheme()) R.drawable.ic_light_mode else R.drawable.ic_dark_mode,
            )
            ConfigurableAction.JUMP_BACK -> action.configured(fileAvailable && canNavigateBack(), handlers.navigateBack)
            ConfigurableAction.JUMP_FORWARD -> action.configured(
                fileAvailable && canNavigateForward(),
                handlers.navigateForward,
            )
            ConfigurableAction.NAVIGATION_HISTORY -> action.configured(
                fileAvailable && canShowNavigationHistory(),
                handlers.showNavigationHistory,
            )
            ConfigurableAction.RELOAD -> action.configured(fileAvailable, handlers.reload)
            ConfigurableAction.OPEN_LOCAL -> action.configured(true, handlers.openLocal)
            ConfigurableAction.OPEN_ONLINE -> action.configured(true, handlers.openOnline)
            ConfigurableAction.SEARCH -> action.configured(fileAvailable, handlers.search)
            ConfigurableAction.GO_TO_PAGE -> action.configured(fileAvailable, handlers.goToPage)
            ConfigurableAction.EXTRACT_TEXT -> action.configured(fileAvailable, handlers.extractText)
            ConfigurableAction.TEXT_MODE -> action.configured(fileAvailable, handlers.textMode)
            ConfigurableAction.SHARE -> action.configured(fileAvailable, handlers.share)
            ConfigurableAction.SAVE_COPY -> action.configured(fileAvailable, handlers.saveCopy)
            ConfigurableAction.SETTINGS -> action.configured(true, handlers.settings)
            ConfigurableAction.FILE_METADATA -> action.configured(fileAvailable, handlers.fileMetadata)
            ConfigurableAction.ABOUT -> action.configured(true, handlers.about)
            ConfigurableAction.TABLE_OF_CONTENTS -> action.configured(fileAvailable, handlers.tableOfContents)
            ConfigurableAction.BOOKMARK_PAGE -> action.configured(
                fileAvailable,
                handlers.toggleBookmark,
                checked = isCurrentPageBookmarked(),
                titleRes = if (isCurrentPageBookmarked()) R.string.remove_bookmark else R.string.add_bookmark,
                iconRes = if (isCurrentPageBookmarked()) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark_outline,
            )
            ConfigurableAction.USER_BOOKMARKS -> action.configured(fileAvailable, handlers.userBookmarks)
            ConfigurableAction.USER_NOTES -> action.configured(fileAvailable, handlers.userNotes)
            ConfigurableAction.USER_HIGHLIGHTS -> action.configured(fileAvailable, handlers.userHighlights)
            ConfigurableAction.LINKS_IN_FILE -> action.configured(fileAvailable, handlers.linksInFile)
            ConfigurableAction.PRINT -> action.configured(fileAvailable, handlers.print)
            ConfigurableAction.ADD_TO_HOME_SCREEN -> action.configured(fileAvailable, handlers.addToHomeScreen)
            ConfigurableAction.ADD_SIGNATURE -> action.configured(fileAvailable, handlers.addSignature)
            ConfigurableAction.ADD_NOTE -> action.configured(fileAvailable, handlers.addNote)
            ConfigurableAction.INCOGNITO -> action.configured(
                true,
                handlers.toggleIncognito,
                checked = isIncognito(),
                titleRes = if (isIncognito()) R.string.incognito_exit else R.string.incognito,
            )
            ConfigurableAction.BRIGHTNESS,
            ConfigurableAction.AUTO_SCROLL,
            ConfigurableAction.TOGGLE_LABELS -> null
        }
    }

    private fun ConfigurableAction.configured(
        visible: Boolean,
        run: () -> Unit,
        checked: Boolean? = null,
        @StringRes titleRes: Int = this.titleRes,
        @DrawableRes iconRes: Int = this.iconRes,
    ): ConfiguredAction = ConfiguredAction(titleRes, iconRes, visible, checked, run)

    fun perform(actionId: String): Boolean {
        val action = action(actionId) ?: return false
        if (!action.visible) {
            return false
        }
        action.run()
        return true
    }
}
