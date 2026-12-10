// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.load

import android.app.Activity
import android.content.DialogInterface
import android.text.format.Formatter
import android.view.LayoutInflater
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.SharedCopyMode
import com.gitlab.mudlej.MjPdfReader.databinding.DialogCopyConsentMessageBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

object CopyConsentDialog {

    fun show(
        activity: Activity,
        request: CopyConsentRequest,
        onGrantAccess: () -> Unit,
        onCopy: (remember: Boolean) -> Unit,
        onJustRead: (remember: Boolean) -> Unit,
    ) {
        val size = request.sizeBytes?.let { Formatter.formatShortFileSize(activity, it) }
        val message = if (request.hasFullAccess) {
            activity.getString(R.string.copy_consent_message_with_access) +
                (size?.let { " " + activity.getString(R.string.copy_consent_size, it) } ?: "")
        } else if (size != null) {
            activity.getString(R.string.copy_consent_message, size)
        } else {
            activity.getString(R.string.copy_consent_message_unknown_size)
        }
        val body = if (request.fitsOnDisk) message else {
            message + "\n\n" + activity.getString(R.string.copy_consent_no_space)
        }
        var remember = false
        val builder = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.copy_consent_title)
            .setMultiChoiceItems(arrayOf(activity.getString(R.string.copy_consent_remember)), null) { _, _, checked ->
                remember = checked
            }
            .setNegativeButton(R.string.copy_consent_just_open) { _, _ -> onJustRead(remember) }
        val copyButton = if (request.hasFullAccess) {
            builder.setPositiveButton(R.string.copy_consent_copy) { _, _ -> onCopy(remember) }
            DialogInterface.BUTTON_POSITIVE
        } else {
            builder.setPositiveButton(R.string.copy_consent_grant) { _, _ -> onGrantAccess() }
            builder.setNeutralButton(R.string.copy_consent_copy) { _, _ -> onCopy(remember) }
            DialogInterface.BUTTON_NEUTRAL
        }
        val dialog = builder.create()
        val messageView = DialogCopyConsentMessageBinding.inflate(LayoutInflater.from(builder.context)).root
        messageView.text = body
        dialog.listView.addHeaderView(messageView, null, false)
        dialog.show()
        if (!request.fitsOnDisk) {
            dialog.getButton(copyButton)?.isEnabled = false
        }
    }
}

internal enum class CopyConsentChoice { GRANT_ACCESS, COPY, JUST_READ }

internal fun rememberedMode(choice: CopyConsentChoice, remember: Boolean): SharedCopyMode? =
    if (!remember) null else when (choice) {
        CopyConsentChoice.GRANT_ACCESS -> null
        CopyConsentChoice.COPY -> SharedCopyMode.ALWAYS_COPY
        CopyConsentChoice.JUST_READ -> SharedCopyMode.NEVER_COPY
    }
