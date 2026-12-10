// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.PermissionManager
import com.gitlab.mudlej.MjPdfReader.core.ui.destructiveDialogBuilder
import com.gitlab.mudlej.MjPdfReader.core.ui.keepBelowStatusBar
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.core.ui.updateListGroupPositions
import com.gitlab.mudlej.MjPdfReader.databinding.DialogRecordOptionsBinding
import com.gitlab.mudlej.MjPdfReader.databinding.DialogRenameRecordBinding
import com.gitlab.mudlej.MjPdfReader.data.entity.ReadingStatus
import com.gitlab.mudlej.MjPdfReader.data.HistoryCleaner
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import com.gitlab.mudlej.MjPdfReader.ui.reader.showMetaDialog
import com.gitlab.mudlej.MjPdfReader.core.io.UriCanonicalizer
import com.gitlab.mudlej.MjPdfReader.core.io.appDateFormatter
import com.gitlab.mudlej.MjPdfReader.core.io.DocumentIdentity
import com.gitlab.mudlej.MjPdfReader.core.io.DocumentRemover
import com.gitlab.mudlej.MjPdfReader.core.io.isUnderCopyDirectory
import com.gitlab.mudlej.MjPdfReader.core.io.pdfShareIntent
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.shockwave.pdfium.PdfDocument
import com.shockwave.pdfium.PdfiumCore
import java.io.File
import java.time.LocalDateTime
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RecordOptionsDialog(
    private val activity: AppCompatActivity,
    private val pdfRepository: PdfRepository,
    private val coverCache: CoverCache,
    private val libraryScanner: LibraryScanner,
    private val historyPolicy: HistoryPolicy,
    private val historyCleaner: HistoryCleaner,
    private val permissionManager: PermissionManager,
    private val scope: CoroutineScope,
    private val onOpenIncognito: (HomeItem) -> Unit,
    private val onAddToHomeScreen: (HomeItem) -> Unit,
    private val onChanged: () -> Unit,
) {

    private var renameWaitingForAccess: RenameSubject? =
        activity.savedStateRegistry.consumeRestoredStateForKey(SAVED_STATE_KEY)?.let(RenameSubject::restore)

    init {
        activity.savedStateRegistry.registerSavedStateProvider(SAVED_STATE_KEY) {
            renameWaitingForAccess?.save() ?: Bundle()
        }
        permissionManager.registerFollowUp(RENAME_FOLLOW_UP_KEY) {
            val waiting = renameWaitingForAccess
            renameWaitingForAccess = null
            if (waiting != null) {
                scope.launch { startRename(waiting, pdfRepository.findRecord(waiting.hash)) }
            }
        }
    }

    fun show(item: HomeItem) {
        scope.launch {
            val record = pdfRepository.findRecord(item.hash)
            buildAndShow(item, record)
        }
    }

    private fun buildAndShow(item: HomeItem, record: PdfRecord?) {
        val binding = DialogRecordOptionsBinding.inflate(activity.layoutInflater)
        val dialog = BottomSheetDialog(activity)
        dialog.setContentView(binding.root)
        dialog.keepBelowStatusBar(activity)
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED

        binding.optionsTitle.text = item.title
        binding.optionsInfo.text = buildInfoLine(item, item.length)
        coverCache.bind(binding.optionsCover, item.coverKey, item.uri, COVER_WIDTH_PX, scope, persist = false)

        if (item.length <= 0) {
            scope.launch {
                val meta = withContext(Dispatchers.IO) { readDocumentMeta(item.uri) }
                val pages = meta?.totalPages ?: 0
                if (pages > 0) {
                    binding.optionsInfo.text = buildInfoLine(item, pages)
                }
            }
        }

        if (item.progressPercent > 0) {
            binding.optionsProgress.isVisible = true
            binding.optionsProgress.progress = item.progressPercent
            binding.optionsPercent.isVisible = true
            binding.optionsPercent.text = activity.getString(
                R.string.home_percent_position_template,
                item.progressPercent,
                item.pageNumber + 1,
                item.length,
            )
        }

        if (item.hasBeenOpened) {
            binding.optionsLastOpened.isVisible = true
            binding.optionsLastOpened.text = activity.getString(
                R.string.home_last_opened, item.lastOpened.format(appDateFormatter)
            )
        }

        bindStatus(binding, item, record)

        if (item.hasBeenOpened && record != null) {
            binding.removeRecentItem.isVisible = true
            binding.removeRecentRow.setOnClickListener {
                dialog.dismiss()
                scope.launch {
                    pdfRepository.setLastOpened(
                        record.hash, LocalDateTime.parse(PdfRecord.UNSET_DATE)
                    )
                    onChanged()
                }
            }
        }

        binding.hideRowLabel.setText(
            if (record?.hidden == true) {
                R.string.home_show_in_library
            } else {
                R.string.home_hide_from_library
            }
        )
        binding.hideRow.setOnClickListener {
            dialog.dismiss()
            scope.launch {
                val hash = record?.hash ?: resolveContentHash(item) ?: return@launch
                if (record == null && !pdfRepository.hasRecord(hash)) {
                    if (!historyPolicy.canRecord()) {
                        toast(activity, R.string.history_action_blocked, Toast.LENGTH_SHORT)
                        return@launch
                    }
                    pdfRepository.saveRecordInBackground(newRecord(item, hash))
                }
                pdfRepository.setHidden(hash, !(record?.hidden ?: false))
                onChanged()
            }
        }

        binding.openIncognitoRow.setOnClickListener {
            dialog.dismiss()
            onOpenIncognito(item)
        }

        binding.sharePdfRow.setOnClickListener {
            dialog.dismiss()
            sharePdf(item, record)
        }

        binding.addToHomeScreenRow.setOnClickListener {
            dialog.dismiss()
            onAddToHomeScreen(item)
        }

        binding.optionsInfoButton.setOnClickListener { showFullProperties(item, record) }

        val renamable = UriCanonicalizer.isDeviceStorage(item.uri.scheme, item.uri.authority)
        if (!renamable) {
            binding.renameRow.alpha = UNAVAILABLE_ROW_ALPHA
        }
        binding.renameRow.setOnClickListener {
            dialog.dismiss()
            if (renamable) {
                startRename(RenameSubject(item.hash, item.uri, item.title), record)
            } else {
                explainRenameUnavailable()
            }
        }

        binding.deleteRow.setOnClickListener {
            dialog.dismiss()
            confirmDelete(item, record)
        }

        binding.optionsActions.updateListGroupPositions()
        binding.optionsDeleteGroup.updateListGroupPositions()
        dialog.show()
    }

    private fun buildInfoLine(item: HomeItem, length: Int): String {
        return infoLine(
            length, fileSizeBytes(item.uri),
            pages = { activity.resources.getQuantityString(R.plurals.home_pages, it, it) },
            size = { activity.getString(R.string.home_pages_size_template, length, it) },
        )
    }

    private fun bindStatus(binding: DialogRecordOptionsBinding, item: HomeItem, record: PdfRecord?) {
        val statuses = listOf(
            ReadingStatus.UNSET,
            ReadingStatus.TO_READ,
            ReadingStatus.READING,
            ReadingStatus.ON_HOLD,
            ReadingStatus.COMPLETED,
            ReadingStatus.ABANDONED,
        ).map { it to activity.getString(it.labelRes) }
        binding.statusDropdown.setSimpleItems(statuses.map { it.second }.toTypedArray())

        var currentStatus = record?.reading ?: ReadingStatus.UNSET
        binding.statusDropdown.setText(statuses.first { it.first == currentStatus }.second, false)

        var resolvedHash = record?.hash
        binding.statusDropdown.setOnItemClickListener { _, _, position, _ ->
            val status = statuses[position].first
            if (status == currentStatus) {
                return@setOnItemClickListener
            }
            currentStatus = status
            scope.launch {
                val hash = resolvedHash ?: resolveContentHash(item) ?: return@launch
                resolvedHash = hash
                if (!pdfRepository.hasRecord(hash)) {
                    if (!historyPolicy.canRecord()) {
                        toast(activity, R.string.history_action_blocked, Toast.LENGTH_SHORT)
                        return@launch
                    }
                    pdfRepository.saveRecordInBackground(newRecord(item, hash))
                }
                pdfRepository.setReading(hash, status)
                onChanged()
            }
        }
    }

    suspend fun ensureRecordHash(item: HomeItem): String? {
        if (!item.isScanOnly) {
            return item.hash
        }
        val hash = resolveContentHash(item) ?: return null
        if (!pdfRepository.hasRecord(hash)) {
            if (!historyPolicy.canRecord()) {
                return null
            }
            pdfRepository.saveRecordInBackground(newRecord(item, hash))
        }
        return hash
    }

    private suspend fun resolveContentHash(item: HomeItem): String? {
        val path = item.uri.path ?: return null
        val fingerprint = libraryScanner.fingerprintFor(path) ?: return null
        val known = libraryScanner.index.value.entries.find { it.path == path }?.hash
            ?.takeIf { !DocumentIdentity.isLegacy(it) }
        if (known != null) {
            return known
        }
        val computed = withContext(Dispatchers.IO) { DocumentIdentity.of(File(path))?.identity } ?: return null
        libraryScanner.onHashComputed(fingerprint, computed)
        return computed
    }

    private fun newRecord(item: HomeItem, hash: String): PdfRecord {
        return PdfRecord(
            hash,
            0,
            item.uri,
            item.length,
            fileNameOf(item, null),
            null,
            LocalDateTime.parse(PdfRecord.UNSET_DATE),
            ReadingStatus.UNSET,
            false,
        )
    }

    private fun showFullProperties(item: HomeItem, record: PdfRecord?) {
        scope.launch {
            val meta = withContext(Dispatchers.IO) { readDocumentMeta(item.uri) }
            val filePath = withContext(Dispatchers.IO) {
                UriCanonicalizer.canonicalize(activity, item.uri)?.absolutePath
            }
            showMetaDialog(activity, meta, fileNameOf(item, record), fileSizeBytes(item.uri), filePath = filePath)
        }
    }

    private fun fileNameOf(item: HomeItem, record: PdfRecord?): String {
        return record?.fileName
            ?: item.uri.path?.let { File(it).nameWithoutExtension }
            ?: item.title
    }

    private fun readDocumentMeta(uri: Uri): PdfDocument.Meta? {
        return runCatching {
            val core = PdfiumCore(activity)
            val fd = activity.contentResolver.openFileDescriptor(uri, "r") ?: return null
            val document = try {
                core.newDocument(fd)
            } catch (throwable: Throwable) {
                runCatching { fd.close() }
                return null
            }
            try {
                core.getDocumentMeta(document)
            } finally {
                core.closeDocument(document)
            }
        }.getOrNull()
    }

    private fun fileSizeBytes(uri: Uri): Long? {
        return when (uri.scheme) {
            "file" -> uri.path?.let { File(it).length() }
            else -> runCatching {
                activity.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
            }.getOrNull()
        }?.takeIf { it > 0 }
    }

    private fun sharePdf(item: HomeItem, record: PdfRecord?) {
        scope.launch {
            try {
                activity.startActivity(pdfShareIntent(activity, item.uri, fileNameOf(item, record)))
            } catch (e: Throwable) {
                toast(activity, R.string.home_share_failed, Toast.LENGTH_SHORT)
            }
        }
    }

    private fun startRename(item: RenameSubject, record: PdfRecord?) {
        val path = item.uri.takeIf { it.scheme == "file" }?.path
        if (path != null && isUnderCopyDirectory(path, listOf(activity.filesDir.path))) {
            showRenameDialog(item, record, File(path))
            return
        }
        if (!permissionManager.hasFullAccess()) {
            renameWaitingForAccess = item
            permissionManager.requestFullAccess(R.string.home_rename_needs_access, RENAME_FOLLOW_UP_KEY)
            return
        }
        if (path != null) {
            showRenameDialog(item, record, File(path))
            return
        }
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching { UriCanonicalizer.canonicalize(activity, item.uri) }
                    .getOrNull()
                    ?.takeIf { it.isFile }
            }
            if (file == null) {
                explainRenameUnavailable()
                return@launch
            }
            showRenameDialog(item, record, file)
        }
    }

    private fun explainRenameUnavailable() {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.home_rename)
            .setMessage(R.string.home_rename_unavailable)
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    private fun showRenameDialog(item: RenameSubject, record: PdfRecord?, file: File) {
        val binding = DialogRenameRecordBinding.inflate(activity.layoutInflater)
        binding.renameInput.setText(
            record?.fileName ?: item.uri.path?.let { File(it).nameWithoutExtension } ?: item.title
        )

        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.home_rename)
            .setView(binding.root)
            .setPositiveButton(R.string.ok) { _, _ ->
                val newName = binding.renameInput.text?.toString()?.trim().orEmpty()
                if (newName.isNotEmpty() && !newName.contains(File.separatorChar)) {
                    performRename(record, file, newName)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun performRename(record: PdfRecord?, oldFile: File, newName: String) {
        scope.launch {
            val target = when (val decision = renameTarget(oldFile.path, newName, File::exists)) {
                RenameDecision.Invalid -> return@launch
                RenameDecision.Exists -> {
                    toast(activity, R.string.home_rename_exists, Toast.LENGTH_SHORT)
                    return@launch
                }
                is RenameDecision.Target -> decision.file
            }
            val renamed = withContext(Dispatchers.IO) { oldFile.renameTo(target) }
            if (!renamed) {
                toast(activity, R.string.home_rename_failed, Toast.LENGTH_SHORT)
                return@launch
            }

            if (record != null) {
                pdfRepository.updateRecordIdentity(
                    record.hash, Uri.fromFile(target), newName, record.lastOpened
                )
                pdfRepository.setDocumentTitle(record.hash, null)
            }
            libraryScanner.onFileRenamed(oldFile.absolutePath, target.absolutePath)
            onChanged()
        }
    }

    private fun confirmDelete(item: HomeItem, record: PdfRecord?) {
        destructiveDialogBuilder(activity)
            .setTitle(R.string.delete_dialog_title)
            .setMessage(
                activity.getString(R.string.home_delete_confirm_message, fileNameOf(item, record))
            )
            .setPositiveButton(R.string.delete) { _, _ -> performDelete(item, record) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun performDelete(item: HomeItem, record: PdfRecord?) {
        scope.launch {
            val removal = withContext(Dispatchers.IO) {
                DocumentRemover.remove(activity, item.uri)
            }
            if (!removal.deleted) {
                toast(activity, R.string.home_delete_failed, Toast.LENGTH_SHORT)
                return@launch
            }

            historyCleaner.deleteDocument(record?.hash ?: item.hash)
            coverCache.invalidate(item.coverKey)
            removal.path?.let { libraryScanner.onFileRemoved(it) }
            onChanged()
        }
    }

    companion object {
        private const val COVER_WIDTH_PX = 256
        private const val UNAVAILABLE_ROW_ALPHA = 0.38f
        private const val RENAME_FOLLOW_UP_KEY = "rename"
        private const val SAVED_STATE_KEY = "RecordOptionsDialog"
    }
}

private data class RenameSubject(val hash: String, val uri: Uri, val title: String) {

    fun save(): Bundle = bundleOf(HASH_KEY to hash, URI_KEY to uri.toString(), TITLE_KEY to title)

    companion object {
        private const val HASH_KEY = "renameHash"
        private const val URI_KEY = "renameUri"
        private const val TITLE_KEY = "renameTitle"

        fun restore(bundle: Bundle): RenameSubject? {
            val hash = bundle.getString(HASH_KEY) ?: return null
            val uri = bundle.getString(URI_KEY)?.let(Uri::parse) ?: return null
            return RenameSubject(hash, uri, bundle.getString(TITLE_KEY).orEmpty())
        }
    }
}

internal sealed class RenameDecision {
    data object Invalid : RenameDecision()
    data object Exists : RenameDecision()
    data class Target(val file: File) : RenameDecision()
}

internal fun renameTarget(oldPath: String, input: String, exists: (File) -> Boolean): RenameDecision {
    val name = input.trim()
    if (name.isEmpty() || name.contains(File.separatorChar)) return RenameDecision.Invalid
    val target = File(File(oldPath).parentFile, "$name.pdf")
    return if (exists(target)) RenameDecision.Exists else RenameDecision.Target(target)
}

internal fun infoLine(
    length: Int,
    sizeBytes: Long?,
    pages: (Int) -> String,
    size: (String) -> String,
): String {
    val sizeText = sizeBytes?.let {
        String.format(Locale.US, "%.2f MB", it / (1024.0 * 1024.0))
    }
    return when {
        length > 0 && sizeText != null -> size(sizeText)
        length > 0 -> pages(length)
        else -> sizeText.orEmpty()
    }
}
