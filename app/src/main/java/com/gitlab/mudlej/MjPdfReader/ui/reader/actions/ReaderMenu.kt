// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.actions

import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.doOnPreDraw
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import com.gitlab.mudlej.MjPdfReader.ui.reader.navigation.NavigationHistorySnackbar

private const val PREWARM_ICON_BATCH = 6

class ReaderMenu(
    private val activity: MainActivity,
    private val actionResolver: ConfigurableActionResolver,
    private val hasFile: () -> Boolean,
    private val pref: Preferences,
    private val navigationHistorySnackbar: NavigationHistorySnackbar,
    private val toggleBottomBar: () -> Unit,
    private val currentUri: () -> android.net.Uri?,
) {

    private var iconsPrewarmed = false

    fun show() {
        val startMs = if (BuildConfig.DEBUG) SystemClock.uptimeMillis() else 0L
        val dialog = ReaderActionsSheet(activity, menuContent()).show()
        if (BuildConfig.DEBUG) {
            dialog.window!!.decorView.doOnPreDraw {
                Log.d("MjPdfPerf", "menu open: ${SystemClock.uptimeMillis() - startMs}ms")
            }
        }
    }

    fun prewarmIcons() {
        if (iconsPrewarmed) {
            return
        }
        iconsPrewarmed = true
        val icons = menuContent().sections.flatMap { it.actions }.map { it.iconRes }.distinct()
        if (icons.isEmpty()) {
            return
        }
        var index = 0
        Looper.getMainLooper().queue.addIdleHandler {
            val end = minOf(index + PREWARM_ICON_BATCH, icons.size)
            while (index < end) {
                AppCompatResources.getDrawable(activity, icons[index])
                index++
            }
            index < icons.size
        }
    }

    private fun menuContent(): ReaderMenuContent {
        return ReaderMenuContent(
            sections = listOf(
                ReaderMenuSection(R.string.menu_section_read, readSection()),
                ReaderMenuSection(R.string.menu_section_view, viewSection()),
                ReaderMenuSection(R.string.menu_section_tools, toolsSection()),
                ReaderMenuSection(R.string.menu_section_edit, editSection()),
                ReaderMenuSection(R.string.menu_section_file, fileSection()),
                ReaderMenuSection(R.string.menu_section_app, appSection()),
            ),
            quickActions = if (pref.getOpenFullMenu() || !hasFile()) emptyList() else quickSection(),
            alwaysOpenFull = pref.getOpenFullMenu(),
            setAlwaysOpenFull = pref::setOpenFullMenu,
        )
    }

    private fun quickSection(): List<ReaderAction> {
        return orderedSelectedReaderMenuQuickActions(
            selectedIds = pref.getReaderMenuQuickActions(),
            actionOrder = pref.getReaderMenuQuickActionOrder(),
        ).mapNotNull(::action)
    }

    private fun readSection(): List<ReaderAction> {
        return listOfNotNull(
            action(ConfigurableAction.SEARCH),
            action(ConfigurableAction.GO_TO_PAGE),
            action(ConfigurableAction.TABLE_OF_CONTENTS),
            historyAction(),
            action(ConfigurableAction.BOOKMARK_PAGE),
            action(ConfigurableAction.USER_BOOKMARKS),
            action(ConfigurableAction.USER_HIGHLIGHTS),
            action(ConfigurableAction.USER_NOTES),
        )
    }

    private fun viewSection(): List<ReaderAction> {
        return listOfNotNull(
            action(ConfigurableAction.SWITCH_THEME),
            action(ConfigurableAction.CROP_MARGINS),
            action(ConfigurableAction.TEXT_MODE),
            action(ConfigurableAction.FULLSCREEN),
            action(ConfigurableAction.READING_DIRECTION),
        )
    }

    private fun toolsSection(): List<ReaderAction> {
        return listOfNotNull(
            action(ConfigurableAction.SCREENSHOT),
            action(ConfigurableAction.EXTRACT_TEXT),
            action(ConfigurableAction.LINKS_IN_FILE),
        )
    }

    private fun editSection(): List<ReaderAction> {
        return listOfNotNull(
            action(ConfigurableAction.ADD_SIGNATURE),
            action(ConfigurableAction.ADD_NOTE),
            ReaderAction(R.string.pdf_tools, R.drawable.ic_pdf_tools, visible = hasFile()) {
                activity.pdfTools.showToolsFor(currentUri())
            },
        )
    }

    private fun fileSection(): List<ReaderAction> {
        return listOfNotNull(
            action(ConfigurableAction.OPEN_LOCAL),
            action(ConfigurableAction.OPEN_ONLINE),
            action(ConfigurableAction.RELOAD),
            action(ConfigurableAction.FILE_METADATA),
            action(ConfigurableAction.SHARE),
            action(ConfigurableAction.SAVE_COPY),
            action(ConfigurableAction.PRINT),
            action(ConfigurableAction.ADD_TO_HOME_SCREEN),
        )
    }

    private fun appSection(): List<ReaderAction> {
        return listOfNotNull(
            action(ConfigurableAction.INCOGNITO),
            ReaderAction(
                R.string.toggle_bottom_bar,
                R.drawable.ic_awesome,
                visible = hasFile(),
                checked = pref.getBottomBarEnabled(),
            ) {
                toggleBottomBar()
            },
            action(ConfigurableAction.SETTINGS),
            action(ConfigurableAction.ABOUT),
        )
    }

    private fun historyAction(): ReaderAction {
        return ReaderAction(
            R.string.navigation_history,
            R.drawable.ic_history,
            visible = hasFile(),
            enabled = actionResolver.action(ConfigurableAction.NAVIGATION_HISTORY)?.visible == true,
        ) {
            navigationHistorySnackbar.show()
        }
    }

    private fun action(action: ConfigurableAction): ReaderAction? {
        val configuredAction = actionResolver.action(action) ?: return null
        return ReaderAction(
            configuredAction.titleRes,
            configuredAction.iconRes,
            visible = configuredAction.visible,
            checked = configuredAction.checked == true,
        ) {
            configuredAction.run()
        }
    }
}
