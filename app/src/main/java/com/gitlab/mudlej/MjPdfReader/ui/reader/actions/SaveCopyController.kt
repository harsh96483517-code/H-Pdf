// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.actions

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.view.View
import androidx.activity.result.ActivityResultLauncher
import com.github.barteksc.pdfviewer.PDFView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.io.DurableCopyStore
import com.gitlab.mudlej.MjPdfReader.core.io.ensurePdfFileName
import com.gitlab.mudlej.MjPdfReader.core.io.getFileName
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.core.ui.launchPicker
import com.gitlab.mudlej.MjPdfReader.data.OnlineDocumentStore
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityMainBinding
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.gitlab.mudlej.MjPdfReader.ui.reader.DocumentState
import com.gitlab.mudlej.MjPdfReader.ui.reader.ReaderViewModel
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.openForRewrite
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.resolvesToSameDocument
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SaveCopyController(
    private val activity: Activity,
    private val binding: ActivityMainBinding,
    private val pdf: DocumentState,
    private val vm: ReaderViewModel,
    private val workScope: CoroutineScope,
    private val createDocumentLauncher: ActivityResultLauncher<Intent>,
    private val hasUnsavedChanges: () -> Boolean,
    private val commitPendingSignature: () -> Boolean,
    private val clearSearchHighlight: () -> Unit,
) {

    private val appContext = activity.applicationContext
    private val handoff = vm.saveCopyHandoff
    private val receiver: (SaveCopyResult) -> Unit = { result ->
        binding.progressBar.visibility = View.GONE
        showResult(result)
    }

    init {
        if (handoff.running) {
            showProgress()
        }
        handoff.attach(receiver)
    }

    fun onActivityDestroyed() {
        handoff.detach(receiver)
    }

    fun pickDestination() {
        val sourceUri = pdf.uri
        if (handoff.running || sourceUri == null) {
            return
        }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(PDF.FILE_TYPE)
            .putExtra(Intent.EXTRA_TITLE, ensurePdfFileName(pdf.name))
        vm.saveCopySourceUri = sourceUri
        vm.saveCopyLoadToken = vm.currentLoadToken
        createDocumentLauncher.launchPicker(intent) {
            vm.saveCopySourceUri = null
            vm.saveCopyLoadToken = null
            AppSnackbar.make(binding.root, R.string.toast_pick_file_error, Snackbar.LENGTH_LONG).show()
        }
    }

    fun handleDestination(destinationUri: Uri?) {
        val sourceUri = pdf.uri
        val requestedSource = vm.saveCopySourceUri
        val requestedLoadToken = vm.saveCopyLoadToken
        vm.saveCopySourceUri = null
        vm.saveCopyLoadToken = null
        if (destinationUri == null || sourceUri == null || handoff.running) {
            return
        }
        val loadToken = vm.currentLoadToken
        if (!saveCopyStillApplies(requestedSource?.toString(), requestedLoadToken, sourceUri.toString(), loadToken)) {
            discardUnusedDestination(destinationUri)
            return
        }
        if (resolvesToSameDocument(activity, destinationUri, sourceUri)) {
            AppSnackbar.make(binding.root, R.string.annotation_save_same_file_message, Snackbar.LENGTH_LONG).show()
            return
        }
        if (!commitPendingSignature()) {
            return
        }
        clearSearchHighlight()
        val includeChanges = hasUnsavedChanges()
        val pdfView = binding.pdfView
        runInBackground { copyTo(destinationUri, sourceUri, includeChanges, loadToken, pdfView) }
    }

    private fun discardUnusedDestination(destinationUri: Uri) {
        runInBackground {
            if (shouldRemoveFailedCopy(destinationSize(destinationUri))) {
                runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, destinationUri) }
            }
            SaveCopyResult.Failed
        }
    }

    private fun runInBackground(work: () -> SaveCopyResult) {
        handoff.start()
        showProgress()
        workScope.launch(Dispatchers.IO) {
            var result: SaveCopyResult = SaveCopyResult.Failed
            try {
                result = work()
            } finally {
                withContext(NonCancellable + Dispatchers.Main) { handoff.finish(result) }
            }
        }
    }

    private fun showProgress() {
        binding.progressBar.isIndeterminate = true
        binding.progressBar.visibility = View.VISIBLE
    }

    private fun copyTo(
        destinationUri: Uri,
        sourceUri: Uri,
        includeChanges: Boolean,
        loadToken: Long,
        pdfView: PDFView,
    ): SaveCopyResult {
        val sizeBefore = destinationSize(destinationUri)
        val destinationName = runCatching { getFileName(appContext, destinationUri) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: FALLBACK_FILE_NAME
        val result = runCatching {
            writeCopy(sourceUri, destinationUri, destinationName, includeChanges, sizeBefore, loadToken, pdfView)
        }.getOrDefault(SaveCopyResult.Failed)
        if (result == SaveCopyResult.Failed && shouldRemoveFailedCopy(sizeBefore)) {
            runCatching { DocumentsContract.deleteDocument(appContext.contentResolver, destinationUri) }
        }
        return result
    }

    private fun writeCopy(
        sourceUri: Uri,
        destinationUri: Uri,
        destinationName: String,
        includeChanges: Boolean,
        sizeBefore: Long?,
        loadToken: Long,
        pdfView: PDFView,
    ): SaveCopyResult {
        val stamp = System.currentTimeMillis()
        val staged = File(appContext.cacheDir, "save-copy-$stamp.pdf")
        val previous = File(appContext.cacheDir, "save-copy-$stamp-previous.pdf")
        var keepPrevious = false
        try {
            val stagedFromFile = !includeChanges && stageOriginalFile(sourceUri, staged)
            if (!stagedFromFile && !stagesDocumentStillOpen(pdfView, staged, loadToken)) {
                return SaveCopyResult.Failed
            }
            val keepsPreviousContents = sizeBefore != 0L
            if (keepsPreviousContents && !backsUpCompletely(destinationUri, previous, sizeBefore)) {
                return SaveCopyResult.Failed
            }
            val outcome = rewriteRestoringOnFailure(
                content = staged,
                previous = previous.takeIf { keepsPreviousContents },
                openOutput = {
                    openForRewrite { mode ->
                        appContext.contentResolver.openFileDescriptor(destinationUri, mode)
                            ?.let { ParcelFileDescriptor.AutoCloseOutputStream(it) }
                    }
                },
                writtenSize = { destinationSize(destinationUri) },
            )
            return when (outcome) {
                RewriteOutcome.WRITTEN -> SaveCopyResult.Saved(destinationName)
                RewriteOutcome.FAILED, RewriteOutcome.PREVIOUS_RESTORED -> SaveCopyResult.Failed
                RewriteOutcome.PREVIOUS_NOT_RESTORED -> {
                    val kept = runCatching {
                        DurableCopyStore.saveCopy(appContext, Uri.fromFile(previous), destinationName, null)
                    }.getOrNull()
                    keepPrevious = kept == null
                    SaveCopyResult.PreviousNotRestored(
                        kept?.let { runCatching { getFileName(appContext, it.uri) }.getOrNull() ?: destinationName },
                        kept?.isPublic == true,
                    )
                }
            }
        } finally {
            staged.delete()
            if (!keepPrevious) {
                previous.delete()
            }
        }
    }

    private fun showResult(result: SaveCopyResult) {
        when (result) {
            is SaveCopyResult.Saved -> AppSnackbar.make(
                binding.root,
                activity.getString(R.string.copy_saved_as, result.name),
                Snackbar.LENGTH_LONG,
            ).show()
            SaveCopyResult.Failed -> AppSnackbar.make(binding.root, R.string.copy_save_failed, Snackbar.LENGTH_LONG).show()
            is SaveCopyResult.PreviousNotRestored -> {
                val message = when {
                    result.keptName == null -> activity.getString(R.string.copy_save_failed_previous_not_kept)
                    result.keptPublicly -> activity.getString(R.string.copy_save_failed_previous_kept_public, result.keptName)
                    else -> activity.getString(R.string.copy_save_failed_previous_kept_private, result.keptName)
                }
                MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.copy_save_failed)
                    .setMessage(message)
                    .setPositiveButton(R.string.ok, null)
                    .show()
            }
        }
    }

    private fun backsUpCompletely(destinationUri: Uri, target: File, sizeBefore: Long?): Boolean {
        return runCatching {
            val input = appContext.contentResolver.openInputStream(destinationUri) ?: return@runCatching false
            input.use { source ->
                FileOutputStream(target).use { output -> source.copyTo(output) }
            }
            sizeBefore != null && isCompleteCopy(sizeBefore, target.length())
        }.getOrDefault(false)
    }

    private fun destinationSize(destinationUri: Uri): Long? {
        val reportedSize = runCatching {
            appContext.contentResolver.openFileDescriptor(destinationUri, "r")?.use { it.statSize }
        }.getOrNull()
        if (reportedSize != null && reportedSize >= 0) {
            return reportedSize
        }
        return runCatching {
            appContext.contentResolver.openInputStream(destinationUri)?.use(::countBytes)
        }.getOrNull()
    }

    private fun stageOriginalFile(sourceUri: Uri, target: File): Boolean {
        return runCatching {
            val heldFile = OnlineDocumentStore.fileFor(appContext, sourceUri.toString())
            val input = heldFile?.inputStream()
                ?: appContext.contentResolver.openInputStream(sourceUri)
                ?: return@runCatching false
            input.use { source ->
                FileOutputStream(target).use { output -> source.copyTo(output) }
            }
            target.length() > 0
        }.getOrDefault(false)
    }

    private fun stagesDocumentStillOpen(pdfView: PDFView, target: File, loadToken: Long): Boolean {
        val staged = runCatching { pdfView.saveAsCopy(target) }.getOrDefault(false) && target.length() > 0
        return staged && vm.currentLoadToken == loadToken
    }

    private companion object {
        const val FALLBACK_FILE_NAME = "document.pdf"
    }
}

internal enum class RewriteOutcome { WRITTEN, FAILED, PREVIOUS_RESTORED, PREVIOUS_NOT_RESTORED }

internal fun rewriteRestoringOnFailure(
    content: File,
    previous: File?,
    openOutput: () -> FileOutputStream?,
    writtenSize: () -> Long?,
): RewriteOutcome {
    if (rewritesCompletely(content, openOutput, writtenSize)) {
        return RewriteOutcome.WRITTEN
    }
    if (previous == null) {
        return RewriteOutcome.FAILED
    }
    return if (rewritesCompletely(previous, openOutput, writtenSize)) {
        RewriteOutcome.PREVIOUS_RESTORED
    } else {
        RewriteOutcome.PREVIOUS_NOT_RESTORED
    }
}

private fun rewritesCompletely(source: File, openOutput: () -> FileOutputStream?, writtenSize: () -> Long?): Boolean {
    val expectedSize = source.length()
    return runCatching { rewrite(source, openOutput) }.getOrDefault(false) && isCompleteCopy(expectedSize, writtenSize())
}

private fun rewrite(source: File, openOutput: () -> FileOutputStream?): Boolean {
    val output = openOutput() ?: return false
    output.use { stream ->
        source.inputStream().use { input -> input.copyTo(stream) }
        stream.fd.sync()
    }
    return true
}

internal fun shouldRemoveFailedCopy(sizeBefore: Long?): Boolean = sizeBefore == 0L

internal fun isCompleteCopy(expectedSize: Long, writtenSize: Long?): Boolean = writtenSize == expectedSize

internal fun countBytes(input: InputStream): Long {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) {
            return total
        }
        total += read
    }
}
