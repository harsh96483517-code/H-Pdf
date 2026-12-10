// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.net.Uri
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.launchPicker
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.ui.reader.DocumentState
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import com.gitlab.mudlej.MjPdfReader.core.io.PersistedGrantKeeper
import com.gitlab.mudlej.MjPdfReader.ui.reader.load.DocumentRelocator
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class RelocateController(
    private val activity: AppCompatActivity,
    private val pdfRepository: PdfRepository,
    private val libraryScanner: LibraryScanner,
    private val relocator: DocumentRelocator,
    private val vm: HomeViewModel,
    private val scope: CoroutineScope,
    private val onOpen: (Uri, String?) -> Unit,
    private val onHealed: () -> Unit,
) {

    private val relocatePicker =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val pendingHash = vm.pendingRelocateHash
            vm.pendingRelocateHash = null
            if (uri != null) {
                scope.launch {
                    val record = pendingHash?.let { pdfRepository.findRecord(it) }
                    if (record != null) {
                        onFilePicked(record, uri)
                    } else {
                        PersistedGrantKeeper.takeReadGrant(activity, uri)
                        onOpen(uri, null)
                    }
                }
            }
        }

    fun handleMissingFile(hash: String) {
        scope.launch {
            val record = pdfRepository.findRecord(hash) ?: return@launch

            val healedPath = libraryScanner.findPathByHash(hash)
            if (healedPath != null) {
                val healed = relocator.relocateToScanned(record, File(healedPath))
                if (healed.recorded) {
                    toast(activity, R.string.home_relocate_found, Toast.LENGTH_SHORT)
                    onHealed()
                } else {
                    onOpen(healed.uri, healed.hash)
                }
                return@launch
            }

            showRelocateDialog(record)
        }
    }

    private fun showRelocateDialog(record: PdfRecord) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.home_relocate_title)
            .setMessage(activity.getString(R.string.home_relocate_message, record.fileName))
            .setPositiveButton(R.string.home_relocate_action) { _, _ ->
                vm.pendingRelocateHash = record.hash
                relocatePicker.launchPicker(arrayOf(PDF.FILE_TYPE)) {
                    vm.pendingRelocateHash = null
                    toast(activity, R.string.toast_pick_file_error, Toast.LENGTH_LONG)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun onFilePicked(record: PdfRecord, uri: Uri) {
        scope.launch {
            val relocated = relocator.relocateToPicked(record, uri, keepGrant = true)
            if (relocated != null) {
                onHealed()
                onOpen(relocated.uri, relocated.hash)
            } else {
                showMismatchDialog(uri)
            }
        }
    }

    private fun showMismatchDialog(uri: Uri) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.home_relocate_mismatch_title)
            .setMessage(R.string.home_relocate_mismatch_message)
            .setPositiveButton(R.string.home_open_anyway) { _, _ ->
                PersistedGrantKeeper.takeReadGrant(activity, uri)
                onOpen(uri, null)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
