// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.content.Context
import android.content.DialogInterface
import android.view.LayoutInflater
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.BackupExportOptions
import com.gitlab.mudlej.MjPdfReader.databinding.SettingsDialogBackupExportBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

fun showBackupExportOptionsDialog(
    context: Context,
    onExport: (BackupExportOptions) -> Unit,
) {
    val binding = SettingsDialogBackupExportBinding.inflate(LayoutInflater.from(context))
    val selection = BackupExportSelection()

    val dialog = MaterialAlertDialogBuilder(context)
        .setTitle(R.string.backup_export_title)
        .setView(binding.root)
        .setPositiveButton(R.string.backup_export_action) { _, _ ->
            onExport(selection.result())
        }
        .setNegativeButton(R.string.cancel, null)
        .create()
    dialog.show()

    val exportButton = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
    fun refresh() {
        binding.backupExportSettings.isChecked = selection.settings
        binding.backupExportHistory.isChecked = selection.history
        binding.backupExportPasswords.isChecked = selection.passwords
        binding.backupExportPasswords.isEnabled = selection.passwordsEnabled
        binding.backupExportSettingsRow.isActivated = selection.settings
        binding.backupExportHistoryRow.isActivated = selection.history
        binding.backupExportPasswordsRow.isActivated = selection.passwords
        binding.backupExportPasswordsRow.alpha = if (selection.passwordsEnabled) 1f else DISABLED_ROW_ALPHA
        exportButton.isEnabled = selection.canExport
    }
    refresh()

    binding.backupExportSettingsRow.setOnClickListener {
        selection.toggleSettings()
        refresh()
    }
    binding.backupExportHistoryRow.setOnClickListener {
        selection.toggleHistory()
        refresh()
    }
    binding.backupExportPasswordsRow.setOnClickListener {
        selection.togglePasswords()
        refresh()
    }
}

private const val DISABLED_ROW_ALPHA = 0.5f
