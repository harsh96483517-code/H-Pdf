// Written for H PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.gitlab.mudlej.MjPdfReader.core.stats.ReadingTimeTracker
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The PDF tools, backup and reading-time dialogs of the home menu. Create it while the activity is being created. */
class HomeToolsController(private val activity: AppCompatActivity) {

    private enum class Tool { EXTRACT, DELETE, REVERSE, PASSWORD, PNG, JPEG }

    private var pendingTool: Tool? = null
    private var mergeBase: Uri? = null

    private val pdfPicker =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val tool = pendingTool
            if (uri != null && tool != null) onPdfChosen(tool, uri)
        }

    private val mergePicker =
        activity.registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            val all = listOfNotNull(mergeBase) + uris
            mergeBase = null
            when {
                all.size >= 2 -> askText("Merged PDF name", "Name", "Merged_" + stamp()) { name -> merge(all, name) }
                all.isNotEmpty() -> toast("Pick at least two PDFs")
            }
        }

    private val backupCreator =
        activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri != null) runBackup(uri)
        }

    private val restorePicker =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) confirmRestore(uri)
        }

    // ---- PDF tools ----

    private fun begin(tool: Tool) {
        pendingTool = tool
        pdfPicker.launch(arrayOf("application/pdf"))
    }

    fun extractPages() = begin(Tool.EXTRACT)
    fun deletePages() = begin(Tool.DELETE)
    fun reverseOrder() = begin(Tool.REVERSE)
    fun protectPdf() = begin(Tool.PASSWORD)
    fun exportPng() = begin(Tool.PNG)
    fun exportJpeg() = begin(Tool.JPEG)
    fun mergePdfs() {
        mergeBase = null
        mergePicker.launch(arrayOf("application/pdf"))
    }

    /** The same tools, working on the PDF that is open in the reader. */
    fun showToolsFor(uri: Uri?) {
        if (uri == null) {
            toast("No PDF is open")
            return
        }
        val items = arrayOf(
            "Extract pages",
            "Delete pages",
            "Reverse page order",
            "Merge with other PDFs",
            "Protect with password",
            "Export pages as PNG",
            "Export pages as JPEG",
        )
        MaterialAlertDialogBuilder(activity)
            .setTitle("PDF tools")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> onPdfChosen(Tool.EXTRACT, uri)
                    1 -> onPdfChosen(Tool.DELETE, uri)
                    2 -> onPdfChosen(Tool.REVERSE, uri)
                    3 -> {
                        mergeBase = uri
                        mergePicker.launch(arrayOf("application/pdf"))
                    }
                    4 -> onPdfChosen(Tool.PASSWORD, uri)
                    5 -> onPdfChosen(Tool.PNG, uri)
                    else -> onPdfChosen(Tool.JPEG, uri)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun showTools() {
        val items = arrayOf(
            "Extract pages",
            "Delete pages",
            "Reverse page order",
            "Merge PDFs",
            "Protect with password",
            "Export pages as PNG",
            "Export pages as JPEG",
        )
        MaterialAlertDialogBuilder(activity)
            .setTitle("PDF tools")
            .setItems(items) { _, which ->
                when (which) {
                    3 -> mergePicker.launch(arrayOf("application/pdf"))
                    else -> {
                        pendingTool = when (which) {
                            0 -> Tool.EXTRACT
                            1 -> Tool.DELETE
                            2 -> Tool.REVERSE
                            4 -> Tool.PASSWORD
                            5 -> Tool.PNG
                            else -> Tool.JPEG
                        }
                        pdfPicker.launch(arrayOf("application/pdf"))
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun onPdfChosen(tool: Tool, uri: Uri) {
        val base = PdfTools.displayName(activity, uri)
        when (tool) {
            Tool.REVERSE -> runTool("Reversing pages") { PdfTools.reverse(activity, uri, base) }
            Tool.PASSWORD -> askText("Password for the new copy", "Password", "") { password ->
                if (password.isBlank()) toast("Password is empty")
                else runTool("Protecting PDF") { PdfTools.protect(activity, uri, password, base) }
            }
            else -> activity.lifecycleScope.launch {
                val count = try {
                    withContext(Dispatchers.IO) { PdfTools.pageCount(activity, uri) }
                } catch (e: Exception) {
                    toast("Cannot read this PDF (is it password-protected?)")
                    return@launch
                }
                val hint = if (tool == Tool.DELETE) "Pages to delete" else "Pages (of $count)"
                askText("$hint, example: 1-3,5,8-", "Pages", "1-$count") { text ->
                    val pages = PdfTools.parseRanges(text, count)
                    if (pages == null) {
                        toast("Invalid page range")
                        return@askText
                    }
                    when (tool) {
                        Tool.EXTRACT -> runTool("Extracting pages") { PdfTools.extract(activity, uri, pages, base) }
                        Tool.DELETE -> runTool("Deleting pages") { PdfTools.deletePages(activity, uri, pages, base) }
                        else -> exportImages(uri, pages, tool == Tool.PNG, base)
                    }
                }
            }
        }
    }

    private fun runTool(title: String, work: () -> Uri?) {
        val progress = progress(title)
        activity.lifecycleScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { work() }
            } catch (e: Throwable) {
                progress.dismiss()
                toast("Failed: " + (e.message ?: e.javaClass.simpleName))
                return@launch
            }
            progress.dismiss()
            if (result == null) {
                toast("Could not save the file")
            } else {
                Snackbar.make(activity.findViewById<View>(android.R.id.content), "Saved in Downloads", Snackbar.LENGTH_LONG)
                    .setAction("Open") { openPdf(result) }
                    .show()
            }
        }
    }

    private fun merge(uris: List<Uri>, name: String) =
        runTool("Merging PDFs") { PdfTools.merge(activity, uris, name.trim().ifBlank { "Merged" }) }

    private fun exportImages(uri: Uri, pages: List<Int>, png: Boolean, base: String) {
        val progress = progress("Exporting images")
        activity.lifecycleScope.launch {
            val saved = try {
                withContext(Dispatchers.IO) { PdfTools.exportImages(activity, uri, pages, png, base) }
            } catch (e: Throwable) {
                progress.dismiss()
                toast("Failed: " + (e.message ?: e.javaClass.simpleName))
                return@launch
            }
            progress.dismiss()
            toast("$saved image(s) saved in Downloads/$base")
        }
    }

    private fun openPdf(uri: Uri) {
        activity.startActivity(
            Intent(activity, MainActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/pdf")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }

    // ---- Backup and restore ----

    fun showBackup() {
        MaterialAlertDialogBuilder(activity)
            .setTitle("Backup and restore")
            .setMessage("Saves bookmarks, highlights, notes, history and settings. Your PDF files are not included.")
            .setPositiveButton("Create backup") { _, _ ->
                backupCreator.launch("HPDF_backup_" + stamp() + ".zip")
            }
            .setNegativeButton("Restore backup") { _, _ ->
                restorePicker.launch(arrayOf("application/zip", "application/octet-stream"))
            }
            .setNeutralButton(android.R.string.cancel, null)
            .show()
    }

    private fun runBackup(uri: Uri) {
        activity.lifecycleScope.launch {
            try {
                val files = withContext(Dispatchers.IO) { BackupManager.backup(activity, uri) }
                toast("Backup saved ($files files)")
            } catch (e: Throwable) {
                toast("Backup failed: " + (e.message ?: e.javaClass.simpleName))
            }
        }
    }

    private fun confirmRestore(uri: Uri) {
        MaterialAlertDialogBuilder(activity)
            .setTitle("Restore backup?")
            .setMessage("This replaces your current bookmarks, highlights, notes, history and settings. The app will close.")
            .setPositiveButton("Restore") { _, _ -> runRestore(uri) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun runRestore(uri: Uri) {
        activity.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { BackupManager.restore(activity, uri) }
            } catch (e: Throwable) {
                toast("Restore failed: " + (e.message ?: e.javaClass.simpleName))
                return@launch
            }
            MaterialAlertDialogBuilder(activity)
                .setTitle("Restore finished")
                .setMessage("The app will close now. Open it again to see the restored data.")
                .setCancelable(false)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    activity.finishAffinity()
                    Handler(Looper.getMainLooper()).postDelayed({ Runtime.getRuntime().exit(0) }, 300)
                }
                .show()
        }
    }

    // ---- Reading time ----

    fun showReadingTime() {
        val s = ReadingTimeTracker.summary(activity)
        val text = "Today: ${ReadingTimeTracker.format(s.todaySeconds)}\n" +
            "Last 7 days: ${ReadingTimeTracker.format(s.weekSeconds)}\n" +
            "Total: ${ReadingTimeTracker.format(s.totalSeconds)}\n" +
            "Days you read: ${s.daysRead}"
        MaterialAlertDialogBuilder(activity)
            .setTitle("Reading time")
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    // ---- helpers ----

    private fun stamp() = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    private fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()

    private fun progress(text: String): AlertDialog =
        MaterialAlertDialogBuilder(activity).setMessage("$text…").setCancelable(false).show()

    private fun askText(title: String, hint: String, initial: String, onOk: (String) -> Unit) {
        val input = EditText(activity).apply {
            setSingleLine()
            this.hint = hint
            setText(initial)
            selectAll()
        }
        val pad = (20 * activity.resources.displayMetrics.density).toInt()
        val holder = FrameLayout(activity).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(title)
            .setView(holder)
            .setPositiveButton(android.R.string.ok) { _, _ -> onOk(input.text.toString()) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
