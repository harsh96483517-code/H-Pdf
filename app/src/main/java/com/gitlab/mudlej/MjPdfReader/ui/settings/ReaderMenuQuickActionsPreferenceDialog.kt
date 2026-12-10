// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.content.Context
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ConfigurableAction
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.filteredReaderMenuQuickActionIds
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.orderedReaderMenuQuickActions
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.selectedReaderMenuQuickActionIds

fun showReaderMenuQuickActionsPreferenceDialog(
    context: Context,
    preferences: Preferences,
    onSaved: () -> Unit,
) {
    val rows = readerMenuQuickActionRows(preferences)
    showActionSelectionPreferenceDialog(
        context = context,
        titleRes = R.string.reader_menu_actions,
        rows = rows,
        defaultRows = defaultReaderMenuQuickActionRows(),
    ) {
        preferences.setReaderMenuQuickActions(selectedReaderMenuQuickActionIds(rows.enabledActionIds()))
        preferences.setReaderMenuQuickActionOrder(filteredReaderMenuQuickActionIds(rows.actionIds()))
        onSaved()
    }
}

private fun readerMenuQuickActionRows(preferences: Preferences): MutableList<ActionSelectionRow> {
    val selectedIds = selectedReaderMenuQuickActionIds(preferences.getReaderMenuQuickActions())
    val orderedActions = orderedReaderMenuQuickActions(preferences.getReaderMenuQuickActionOrder())
    return orderedActions.map { action ->
        ActionSelectionRow(
            action,
            enabled = selectedIds.contains(action.id),
        )
    }.toMutableList()
}

private fun defaultReaderMenuQuickActionRows(): List<ActionSelectionRow> {
    return ConfigurableAction.defaultReaderMenuQuickOrder.map { action ->
        ActionSelectionRow(
            action,
            enabled = ConfigurableAction.defaultReaderMenuQuickActionIds.contains(action.id),
        )
    }
}
