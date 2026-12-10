// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader


import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.net.Uri
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.preference.PreferenceManager
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.io.convertDateString
import com.gitlab.mudlej.MjPdfReader.core.ui.copyToClipboard
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.databinding.DialogPageTextBinding
import com.gitlab.mudlej.MjPdfReader.databinding.DialogReaderSearchBinding
import com.gitlab.mudlej.MjPdfReader.databinding.PasswordDialogBinding
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.shockwave.pdfium.PdfDocument
import java.util.Locale

private const val TAG = "ReaderDialogs"

fun showMetaDialog(
    context: Context,
    meta: PdfDocument.Meta?,
    fileName: String?,
    fileSizeBytes: Long?,
    pageSize: String? = null,
    fonts: String? = null,
    filePath: String? = null,
) {
    if (meta == null) {
        toast(context, "Cannot read PDF's meta data!", Toast.LENGTH_SHORT)
        return
    }
    try {
        showFilePropertiesSheet(context, filePropertySections(context, meta, fileName, fileSizeBytes, pageSize, fonts, filePath))
    }
    catch (throwable: Throwable) {
        Log.e(TAG, "showMetaDialog: Failed to show File Properties Dialog", throwable)
        toast(context, "Failed to show file properties", Toast.LENGTH_SHORT)
    }
}

private fun filePropertySections(
    context: Context,
    meta: PdfDocument.Meta,
    fileName: String?,
    fileSizeBytes: Long?,
    pageSize: String?,
    fonts: String?,
    filePath: String?,
): List<FilePropertySection> {
    fun row(labelRes: Int, value: String?) = FileProperty(context.getString(labelRes), value)
    return listOf(
        FilePropertySection(
            R.string.menu_section_file, R.drawable.ic_open_pdf,
            listOf(
                row(R.string.pdf_file_name, fileName),
                row(R.string.pdf_file_path, filePath),
                row(R.string.pdf_file_size, fileSizeBytes?.let { String.format(Locale.US, "%.2f MB", it / (1024.0 * 1024.0)) } ?: "--"),
            ),
        ),
        FilePropertySection(
            R.string.file_properties_section_document, R.drawable.ic_book_bookmark,
            listOf(
                row(R.string.pdf_title, meta.title),
                row(R.string.pdf_author, meta.author),
                row(R.string.pdf_subject, meta.subject),
                row(R.string.pdf_keywords, meta.keywords),
                row(R.string.pdf_pages, String.format(Locale.getDefault(), "%d", meta.totalPages)),
                row(R.string.pdf_page_size, pageSize),
            ),
        ),
        FilePropertySection(
            R.string.file_properties_section_dates, R.drawable.ic_history,
            listOf(
                row(R.string.pdf_created, convertDateString(meta.creationDate) ?: meta.creationDate),
                row(R.string.pdf_modified, convertDateString(meta.modDate) ?: meta.modDate),
            ),
        ),
        FilePropertySection(
            R.string.file_properties_section_technical, R.drawable.ic_settings,
            listOf(
                row(R.string.pdf_created_by, meta.creator),
                row(R.string.pdf_produced_by, meta.producer),
                row(R.string.pdf_fonts, fonts),
            ),
        ),
    )
}

fun showHowToExitFullscreenDialog(context: Context, pref: Preferences, onDismiss: () -> Unit = {}) {
    MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_App_MaterialAlertDialog_NegativeMain)
        .setTitle(context.getString(R.string.exit_fullscreen_title))
        .setMessage(context.getString(R.string.exit_fullscreen_message))
        .setPositiveButton(context.getString(R.string.exit_fullscreen_positive)) { _, _ ->
            pref.setShowExitFullscreenTip(false)
        }
        .setNegativeButton(context.getString(R.string.ok)) { dialog: DialogInterface, _ -> dialog.dismiss() }
        .setOnDismissListener { onDismiss() }
        .create()
        .show()
}

fun showAskForPasswordDialog(
    context: Context,
    pdf: DocumentState,
    dialogBinding: PasswordDialogBinding,
    displayFunc: (Uri?, Boolean) -> Unit
) {
    val alert = MaterialAlertDialogBuilder(context)
        .setTitle(R.string.protected_pdf)
        .setView(dialogBinding.root)
        .setIcon(R.drawable.lock_icon)
        .setPositiveButton(R.string.ok) { _, _ ->
            pdf.password = dialogBinding.passwordInput.text.toString()
            displayFunc(pdf.uri, dialogBinding.savePassword.isChecked)
        }
        .create()

    alert.setCanceledOnTouchOutside(false)
    alert.show()
}

fun showCopyPageTextDialog(
    activity: MainActivity,
    pageNumber: Int,
    pageText: String,
) {
    val view = DialogPageTextBinding.inflate(activity.layoutInflater)
    view.pageText.text = pageText
    MaterialAlertDialogBuilder(activity)
        .setView(view.root)
        .setTitle("${activity.getString(R.string.selectable_text)} #${pageNumber + 1}")
        .setNegativeButton(activity.getString(R.string.close)) { dialog, _ -> dialog.dismiss() }
        .setPositiveButton(activity.getString(R.string.copy_all)) { dialog, _ ->
            val copyLabel = "${activity.getString(R.string.page)} #${pageNumber} Text"
            copyToClipboard(activity, copyLabel, pageText)
            dialog.dismiss()
        }
        .show()
}

fun showSearchDialog(activity: Activity, pdf: DocumentState, onQueryConfirmed: (query: String, ignoreAccents: Boolean) -> Unit) {
    val pref = Preferences(PreferenceManager.getDefaultSharedPreferences(activity))
    val content = DialogReaderSearchBinding.inflate(LayoutInflater.from(activity))
    val ignoreAccentsCheckBox = content.searchIgnoreAccents
    ignoreAccentsCheckBox.isChecked = pref.getSearchIgnoreAccents()
    ignoreAccentsCheckBox.setOnCheckedChangeListener { _, isChecked -> pref.setSearchIgnoreAccents(isChecked) }
    MaterialAlertDialogBuilder(activity)
        .setTitle(activity.getString(R.string.search))
        .setMessage(activity.getString(R.string.search_dialog_message))
        .setView(content.root)
        .setPositiveButton(activity.getText(R.string.search)) { searchDialog, _ ->
            val query = content.editText.text ?: return@setPositiveButton
            val queryText = query.toString().trim()
            fun confirmSearch() {
                pdf.lastQuery = queryText
                onQueryConfirmed(queryText, ignoreAccentsCheckBox.isChecked)
            }
            if (queryText.isBlank() || queryText.length < PDF.MIN_SEARCH_QUERY) {
                MaterialAlertDialogBuilder(activity)
                    .setTitle(activity.getString(R.string.too_short_query))
                    .setMessage(activity.getString(R.string.too_short_query_message).format(queryText))
                    .setNeutralButton(activity.getString(R.string.proceed_anyway)) { _, _ ->
                        confirmSearch()
                    }
                    .setPositiveButton(activity.getText(R.string.ok)) { badQueryDialog, _ ->
                        searchDialog.dismiss()
                        badQueryDialog.dismiss()
                        showSearchDialog(activity, pdf, onQueryConfirmed)
                    }
                    .show()
            }
            else {
                confirmSearch()
            }
        }
        .setNegativeButton(activity.getText(R.string.cancel)) { dialog, _ ->
            dialog.dismiss()
        }
        .show()
}
