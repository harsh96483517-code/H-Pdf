// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.annotation

import android.app.Activity
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.databinding.DialogNoteBinding
import com.gitlab.mudlej.MjPdfReader.databinding.DialogNoteTitleBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

internal class NoteDialogRequest(
    @StringRes val titleRes: Int,
    val text: String,
    val details: String = "",
    val onSave: ((String) -> Unit)? = null,
    val onEdit: (() -> Unit)? = null,
    val onDelete: (() -> Unit)? = null,
)

internal fun showNoteDialog(activity: Activity, request: NoteDialogRequest) {
    val builder = if (request.onDelete != null) {
        MaterialAlertDialogBuilder(activity, R.style.ThemeOverlay_App_MaterialAlertDialog_DestructiveNeutral)
    } else {
        MaterialAlertDialogBuilder(activity)
    }
    val inflater = activity.layoutInflater.cloneInContext(builder.context)
    val title = DialogNoteTitleBinding.inflate(inflater)
    val body = DialogNoteBinding.inflate(inflater)

    title.noteDialogTitle.setText(request.titleRes)
    body.noteDialogDetails.text = request.details
    if (request.details.isNotBlank()) {
        title.noteDialogDetailsButton.isVisible = true
        title.noteDialogDetailsButton.setOnClickListener {
            body.noteDialogDetails.isVisible = !body.noteDialogDetails.isVisible
        }
    }

    val editing = request.onSave != null
    body.noteEditorLayout.isVisible = editing
    body.noteDialogText.isVisible = !editing
    if (editing) {
        body.noteEditor.setText(request.text)
        body.noteEditor.setSelection(request.text.length)
    } else {
        body.noteDialogText.text = request.text
    }

    builder
        .setCustomTitle(title.root)
        .setView(body.root)
        .setNegativeButton(R.string.close, null)
    if (request.onSave != null) {
        builder.setPositiveButton(R.string.save) { _, _ ->
            request.onSave.invoke(body.noteEditor.text?.toString().orEmpty().trim())
        }
    } else if (request.onEdit != null) {
        builder.setPositiveButton(R.string.edit) { _, _ -> request.onEdit.invoke() }
    }
    request.onDelete?.let { onDelete -> builder.setNeutralButton(R.string.delete) { _, _ -> onDelete() } }
    builder.show()
}
