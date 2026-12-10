// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.load

import android.content.Context
import android.net.Uri
import com.gitlab.mudlej.MjPdfReader.core.io.DocumentIdentity
import com.gitlab.mudlej.MjPdfReader.core.io.PersistedGrantKeeper
import com.gitlab.mudlej.MjPdfReader.core.io.UriCanonicalizer
import com.gitlab.mudlej.MjPdfReader.core.io.getFileName
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DocumentRelocator(
    private val context: Context,
    private val pdfRepository: PdfRepository,
    private val historyPolicy: HistoryPolicy,
) {

    class Relocated(val uri: Uri, val hash: String, val recorded: Boolean)

    suspend fun relocateToPicked(record: PdfRecord, pickedUri: Uri, keepGrant: Boolean): Relocated? {
        val identities = DocumentIdentity.of(context, pickedUri)
        if (identities == null || !identities.matches(record.hash)) {
            return null
        }
        val pickedHash = if (historyPolicy.canRecord()) pdfRepository.resolveIdentity(identities) else record.hash
        if (keepGrant) {
            PersistedGrantKeeper.takeReadGrant(context, pickedUri)
        }
        val (durableUri, fileName) = withContext(Dispatchers.IO) {
            val durableUri = UriCanonicalizer.canonicalize(context, pickedUri)?.let(Uri::fromFile) ?: pickedUri
            durableUri to recordFileName(getFileName(context, durableUri))
        }
        val recorded = updateRecord(record, pickedHash, durableUri, fileName, record.uri != pickedUri)
        return Relocated(durableUri, pickedHash, recorded)
    }

    suspend fun relocateToScanned(record: PdfRecord, file: File): Relocated {
        val uri = Uri.fromFile(file)
        val recorded = updateRecord(record, record.hash, uri, file.nameWithoutExtension, true)
        return Relocated(uri, record.hash, recorded)
    }

    private suspend fun updateRecord(
        record: PdfRecord,
        hash: String,
        uri: Uri,
        fileName: String,
        releaseOldGrant: Boolean,
    ): Boolean {
        if (!historyPolicy.canRecord()) {
            return false
        }
        pdfRepository.updateRecordIdentity(hash, uri, fileName, record.lastOpened)
        if (releaseOldGrant) {
            PersistedGrantKeeper.releaseUnused(context, pdfRepository, listOf(record.uri.toString()))
        }
        return true
    }
}
