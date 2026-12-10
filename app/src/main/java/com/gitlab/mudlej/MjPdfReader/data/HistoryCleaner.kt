// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data

import android.content.Context
import com.gitlab.mudlej.MjPdfReader.core.io.PersistedGrantKeeper
import com.gitlab.mudlej.MjPdfReader.data.annotation.AnnotationJournal
import com.gitlab.mudlej.MjPdfReader.data.annotation.SourceKey
import com.gitlab.mudlej.MjPdfReader.data.signature.SignatureStore
import com.gitlab.mudlej.MjPdfReader.ui.home.CoverCache

class HistoryCleaner(
    private val context: Context,
    private val pdfRepository: PdfRepository,
    private val annotationJournal: AnnotationJournal,
    private val signatureStore: SignatureStore,
    private val coverCache: CoverCache,
) {

    suspend fun clearReadingHistory(): Int {
        pdfRepository.clearNotesProbes()
        val forgottenUris = pdfRepository.findAllRecords().flatMap { listOf(it.uri.toString(), it.sourceUri) } +
            pdfRepository.findAllAnnotationSaveDestinations().map { it.destinationUri }
        pdfRepository.removeAllAnnotationSaveDestinations()
        coverCache.clearAll()
        val removed = pdfRepository.removeAllRecords()
        PersistedGrantKeeper.releaseUnused(context, pdfRepository, forgottenUris)
        return removed
    }

    suspend fun clearSavedPasswords(): Int {
        return pdfRepository.clearAllPasswords()
    }

    suspend fun clearBookmarks(): Int {
        return pdfRepository.removeAllUserBookmarks()
    }

    fun clearAnnotationJournalsAndSignature() {
        annotationJournal.deleteAll()
        signatureStore.delete()
    }

    suspend fun deleteDocument(fileHash: String) {
        val record = pdfRepository.findRecord(fileHash)
        val forgottenUris = pdfRepository.findAllAnnotationSaveDestinations()
            .filter { it.lastSavedHash == fileHash || (record != null && it.sourceKey == SourceKey.of(record.uri)) }
            .map { it.destinationUri } + listOfNotNull(record?.uri?.toString(), record?.sourceUri)
        pdfRepository.removeUserBookmarksByFileHash(fileHash)
        pdfRepository.removeAnnotationSaveDestinationByLastSavedHash(fileHash)
        if (record != null) {
            annotationJournal.delete(record.uri)
            pdfRepository.removeAnnotationSaveDestinationBySourceKey(SourceKey.of(record.uri))
            pdfRepository.removeRecords(listOf(fileHash))
            pdfRepository.deleteNotesProbes(listOf(record.uri.normalizeScheme().toString()))
        }
        coverCache.invalidate(fileHash)
        PersistedGrantKeeper.releaseUnused(context, pdfRepository, forgottenUris)
    }

    suspend fun deleteDocuments(fileHashes: List<String>) {
        fileHashes.forEach { deleteDocument(it) }
    }
}
