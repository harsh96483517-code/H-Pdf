// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.io.DurableCopyStore
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.ScanRefreshReason
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class CopyCleanupController(
    private val activity: AppCompatActivity,
    private val pdfRepository: PdfRepository,
    private val libraryScanner: LibraryScanner,
    private val memory: CopyCleanupMemory,
    private val scope: CoroutineScope,
    private val onChanged: () -> Unit,
) {
    private var showing = false
    private var removing = false
    private val remover = RedundantCopyRemover(
        repair = pdfRepository::repairRecordIdentity,
        openCopy = { activity.contentResolver.openInputStream(it) },
        deleteCopy = { DurableCopyStore.deleteCopy(activity, it) },
    )

    fun offer(candidates: List<RedundantCopy>) {
        if (showing || removing || activity.isFinishing || activity.isDestroyed) return
        val kept = memory.keptHashes()
        val offered = candidates.filterNot { it.record.hash in kept }
        if (offered.isEmpty()) return
        val names = offered.take(3).map { File(it.originalPath).name }.toMutableList()
        if (offered.size > 3) names += activity.getString(R.string.copy_cleanup_more, offered.size - 3)
        val message = activity.resources.getQuantityString(R.plurals.copy_cleanup_message, offered.size, offered.size) +
            "\n\n" + names.joinToString("\n")
        showing = true
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.copy_cleanup_title)
            .setMessage(message)
            .setPositiveButton(R.string.copy_cleanup_remove) { _, _ -> remove(offered) }
            .setNegativeButton(R.string.copy_cleanup_keep) { _, _ -> memory.keep(offered.map { it.record.hash }) }
            .setOnDismissListener { showing = false }
            .show()
    }

    private fun remove(candidates: List<RedundantCopy>) {
        removing = true
        scope.launch {
            try {
                val outcomes = withContext(NonCancellable + Dispatchers.IO) {
                    val results = candidates.map { candidate -> candidate to removeOne(candidate) }
                    val different = results.filter { it.second == CopyRemoval.DIFFERENT }.map { it.first.record.hash }
                    if (different.isNotEmpty()) memory.keep(different)
                    libraryScanner.refresh(ScanRefreshReason.MANUAL)
                    results.map { it.second }
                }
                if (activity.isFinishing || activity.isDestroyed) return@launch
                onChanged()
                val removed = outcomes.count { it == CopyRemoval.REMOVED }
                val kept = outcomes.size - removed
                if (kept == 0) {
                    toast(
                        activity,
                        activity.resources.getQuantityString(R.plurals.copy_cleanup_removed, removed, removed),
                        Toast.LENGTH_SHORT,
                    )
                } else {
                    toast(activity, activity.getString(R.string.copy_cleanup_partial, removed, kept), Toast.LENGTH_LONG)
                }
            } finally {
                removing = false
            }
        }
    }

    private suspend fun removeOne(candidate: RedundantCopy): CopyRemoval {
        return try {
            val outcome = remover.remove(candidate)
            val copyUri = candidate.record.uri
            if (outcome == CopyRemoval.REMOVED && copyUri.scheme == "file") {
                copyUri.path?.let { libraryScanner.onFileRemoved(it) }
            }
            outcome
        } catch (error: Exception) {
            Log.w("CopyCleanup", "Could not relink a copy", error)
            CopyRemoval.SKIPPED
        }
    }
}
