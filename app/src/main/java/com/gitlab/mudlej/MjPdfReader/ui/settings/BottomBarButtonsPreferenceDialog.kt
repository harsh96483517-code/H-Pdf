// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.content.Context
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ConfigurableAction
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.filteredBottomBarActionIds
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.orderedBottomBarActions
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.selectedBottomBarActionIds

fun showBottomBarButtonsPreferenceDialog(
    context: Context,
    preferences: Preferences,
    onSaved: () -> Unit,
) {
    val rows = bottomBarButtonRows(preferences)
    showActionSelectionPreferenceDialog(
        context = context,
        titleRes = R.string.bottom_bar_buttons,
        rows = rows,
        defaultRows = defaultBottomBarButtonRows(),
    ) {
        preferences.setBottomBarActions(selectedBottomBarActionIds(rows.enabledActionIds()))
        preferences.setBottomBarActionOrder(filteredBottomBarActionIds(rows.actionIds()))
        onSaved()
    }
}

private fun bottomBarButtonRows(preferences: Preferences): MutableList<ActionSelectionRow> {
    val selectedIds = selectedBottomBarActionIds(preferences.getBottomBarActions())
    val orderedActions = orderedBottomBarActions(preferences.getBottomBarActionOrder())
    return orderedActions.map { action ->
        ActionSelectionRow(
            action,
            enabled = selectedIds.contains(action.id),
        )
    }.toMutableList()
}

private fun defaultBottomBarButtonRows(): List<ActionSelectionRow> {
    return ConfigurableAction.defaultBottomBarOrder.map { action ->
        ActionSelectionRow(
            action,
            enabled = ConfigurableAction.defaultBottomBarActionIds.contains(action.id),
        )
    }
}
