// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.annotation

import android.app.Activity
import android.text.InputType
import android.view.MotionEvent
import android.view.WindowManager
import com.github.barteksc.pdfviewer.PDFView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.annotation.AnnotationEdit
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityMainBinding
import com.gitlab.mudlej.MjPdfReader.databinding.DialogFormFieldBinding
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.shockwave.pdfium.PdfDocument

class FormFieldController(
    private val activity: Activity,
    private val binding: ActivityMainBinding,
    private val onAnnotationEdit: (AnnotationEdit) -> Unit,
    private val canEditDocument: () -> Boolean,
) {

    fun handlePdfTap(event: MotionEvent): Boolean {
        val field = binding.pdfView.findFormFieldAt(event.x, event.y) ?: return false
        if (field.readOnly) {
            return false
        }
        return when (field.type) {
            PdfDocument.FormField.TYPE_TEXT_FIELD -> {
                if (canEditDocument()) {
                    showTextFieldDialog(field)
                }
                true
            }
            PdfDocument.FormField.TYPE_CHECKBOX -> setChecked(field, !field.checked)
            PdfDocument.FormField.TYPE_RADIO_BUTTON -> setChecked(field, true)
            else -> false
        }
    }

    private fun showTextFieldDialog(field: PDFView.FormField) {
        val builder = MaterialAlertDialogBuilder(activity)
        val dialogBinding = DialogFormFieldBinding.inflate(activity.layoutInflater.cloneInContext(builder.context))
        val input = dialogBinding.formFieldInput
        if (field.multiline) {
            input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            input.minLines = MULTILINE_MIN_LINES
        }
        input.setText(field.value)
        input.setSelection(field.value.length)
        val dialog = builder
            .setTitle(fieldTitle(field))
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.ok) { _, _ -> applyText(field, input.text.toString()) }
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
        input.requestFocus()
    }

    private fun fieldTitle(field: PDFView.FormField): String {
        field.alternateName.trim().takeIf { it.isNotEmpty() }?.let { return it }
        val leaf = field.name.substringAfterLast('.').replace(FIELD_INDEX_REGEX, "").trim()
        return leaf.ifBlank { activity.getString(R.string.form_field) }
    }

    private fun applyText(field: PDFView.FormField, text: String) {
        if (text == field.value) {
            return
        }
        if (!canEditDocument()) {
            return
        }
        if (!binding.pdfView.setFormFieldText(field.pageIndex, field.annotationIndex, text)) {
            showUpdateFailed()
            return
        }
        onAnnotationEdit(AnnotationEdit.SetFieldText(field.pageIndex, field.annotationIndex, field.name, text))
    }

    private fun setChecked(field: PDFView.FormField, checked: Boolean): Boolean {
        if (field.checked == checked) {
            return true
        }
        if (!canEditDocument()) {
            return true
        }
        if (!binding.pdfView.setFormFieldChecked(field.pageIndex, field.annotationIndex, checked)) {
            showUpdateFailed()
            return true
        }
        onAnnotationEdit(AnnotationEdit.SetFieldChecked(field.pageIndex, field.annotationIndex, field.name, checked))
        return true
    }

    private fun showUpdateFailed() {
        AppSnackbar.make(binding.root, R.string.form_field_update_failed, Snackbar.LENGTH_SHORT).show()
    }

    private companion object {
        const val MULTILINE_MIN_LINES = 3
        val FIELD_INDEX_REGEX = Regex("\\[[^]]*]")
    }
}
