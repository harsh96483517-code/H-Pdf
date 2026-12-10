// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.load

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.preference.PreferenceManager
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.PermissionManager
import com.gitlab.mudlej.MjPdfReader.core.io.DocumentSize
import com.gitlab.mudlej.MjPdfReader.core.io.DurableCopyStore
import com.gitlab.mudlej.MjPdfReader.core.io.PersistedGrantKeeper
import com.gitlab.mudlej.MjPdfReader.core.io.UriCanonicalizer
import com.gitlab.mudlej.MjPdfReader.core.io.forLog
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.SharedCopyMode
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import com.gitlab.mudlej.MjPdfReader.ui.home.CopyCleanupMemory
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class TemporaryCopyImporter(
    private val context: Context,
    private val pdfRepository: PdfRepository,
    private val historyPolicy: HistoryPolicy,
    private val pref: Preferences,
    private val currentDocument: () -> Pair<Uri?, String>,
    private val scope: CoroutineScope,
    private val onCopySaved: (String, Int, Boolean) -> Unit,
    private val onCopyNeedsConsent: (CopyConsentRequest) -> Unit,
) : DocumentListener {
    private val originalFinder = DeviceOriginalFinder.onDevice(context)
    private val cleanupMemory = CopyCleanupMemory(PreferenceManager.getDefaultSharedPreferences(context))

    override fun onRecordAvailable(fileHash: String) {
        if (!historyPolicy.canRecord()) {
            return
        }
        val (uri, name) = currentDocument()
        if (uri == null || !isTemporaryCopyEligible(uri.scheme, uri.authority, BuildConfig.APPLICATION_ID)) {
            return
        }
        synchronized(inFlightHashes) {
            if (!inFlightHashes.add(fileHash)) {
                return
            }
        }
        scope.launch {
            try {
                importIfTemporary(fileHash, uri, name)
            } catch (throwable: Throwable) {
                Log.e(TAG, "importIfTemporary failed for ${uri.forLog()}", throwable)
            } finally {
                synchronized(inFlightHashes) { inFlightHashes.remove(fileHash) }
            }
        }
    }

    private suspend fun importIfTemporary(fileHash: String, uri: Uri, name: String) {
        if (PersistedGrantKeeper.takeReadGrant(context, uri)) {
            return
        }
        if (UriCanonicalizer.canonicalize(context, uri) != null) {
            return
        }
        val record = pdfRepository.findRecord(fileHash) ?: return
        val openShared = { context.contentResolver.openInputStream(uri) }
        val scannedFile = originalFinder.firstWithTheBytes(
            pdfRepository.findScannedPdfsByHash(fileHash).map { File(it.path) }, openShared,
        )
        if (scannedFile != null) {
            useOriginal(record, scannedFile, uri)
            return
        }
        if (record.uri != uri && isReadable(record.uri)) {
            return
        }
        val sizeBytes = DocumentSize.of(context, uri)
        val original = if (PermissionManager.hasFullAccess(context)) {
            originalFinder.find(fileHash, sizeBytes, openShared)
        } else null
        if (original != null) {
            useOriginal(record, original, uri)
            return
        }
        val freeBytes = DocumentSize.availableBytes(context)
        when (sharedCopyDecision(pref.getSharedCopyMode(), sizeBytes, freeBytes)) {
            SharedCopyDecision.SKIP -> return
            SharedCopyDecision.ASK -> onCopyNeedsConsent(
                CopyConsentRequest(
                    fileHash, uri, name, sizeBytes, temporaryCopyFits(sizeBytes, freeBytes),
                    PermissionManager.hasFullAccess(context),
                )
            )
            SharedCopyDecision.COPY -> performCopy(fileHash, uri, name)
        }
    }

    private suspend fun useOriginal(record: PdfRecord, original: File, sharedUri: Uri) {
        pdfRepository.updateRecordIdentity(record.hash, Uri.fromFile(original), record.fileName, record.lastOpened)
        pdfRepository.setRecordSourceUri(record.hash, sharedUri.toString())
    }

    suspend fun performCopy(fileHash: String, uri: Uri, name: String) {
        val record = pdfRepository.findRecord(fileHash) ?: return
        val offerAccess = !PermissionManager.hasFullAccess(context)
        val copy = DurableCopyStore.saveCopy(context, uri, name, fileHash) ?: return
        if (!offerAccess) cleanupMemory.keep(listOf(fileHash))
        pdfRepository.updateRecordIdentity(fileHash, copy.uri, record.fileName, record.lastOpened)
        pdfRepository.setRecordSourceUri(fileHash, uri.toString())
        val messageRes = when {
            offerAccess && copy.isPublic -> R.string.shared_copy_saved_public_without_access
            offerAccess -> R.string.shared_copy_saved_private_without_access
            copy.isPublic -> R.string.shared_copy_saved_public
            else -> R.string.shared_copy_saved_private
        }
        onCopySaved(fileHash, messageRes, offerAccess)
    }

    private fun isReadable(uri: Uri): Boolean {
        return if (uri.scheme == "file") {
            uri.path?.let { File(it).canRead() } == true
        } else {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { } != null
            }.getOrDefault(false)
        }
    }

    private companion object {
        const val TAG = "TemporaryCopyImporter"
        val inFlightHashes: MutableSet<String> = mutableSetOf()

    }
}

internal fun temporaryCopyNeedsConsent(sizeBytes: Long?, freeBytes: Long?): Boolean {
    if (sizeBytes == null) {
        return false
    }
    if (sizeBytes > LARGE_FILE_BYTES) {
        return true
    }
    return freeBytes != null && freeBytes - sizeBytes < FREE_SPACE_FLOOR_BYTES
}

internal fun temporaryCopyFits(sizeBytes: Long?, freeBytes: Long?): Boolean =
    sizeBytes == null || freeBytes == null || freeBytes - sizeBytes >= FREE_SPACE_FLOOR_BYTES

internal fun isTemporaryCopyEligible(scheme: String?, authority: String?, applicationId: String): Boolean =
    scheme == "content" && authority != null && authority !in EXCLUDED_AUTHORITIES &&
        !authority.startsWith(applicationId)

private const val LARGE_FILE_BYTES = 250L * 1024 * 1024
private const val FREE_SPACE_FLOOR_BYTES = 500L * 1024 * 1024
private val EXCLUDED_AUTHORITIES = setOf(
    "media",
    "com.android.externalstorage.documents",
    "com.android.providers.downloads.documents",
    "com.android.providers.media.documents",
)

internal enum class SharedCopyDecision { COPY, ASK, SKIP }

internal fun sharedCopyDecision(mode: SharedCopyMode, sizeBytes: Long?, freeBytes: Long?): SharedCopyDecision =
    when (mode) {
        SharedCopyMode.NEVER_COPY -> SharedCopyDecision.SKIP
        SharedCopyMode.ASK -> SharedCopyDecision.ASK
        SharedCopyMode.ALWAYS_COPY -> if (temporaryCopyNeedsConsent(sizeBytes, freeBytes)) {
            SharedCopyDecision.ASK
        } else {
            SharedCopyDecision.COPY
        }
    }
