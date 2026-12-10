// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.pdf

import android.content.Context
import android.net.Uri
import android.os.Build
import android.system.Os
import com.github.barteksc.pdfviewer.source.UriSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

data class DocumentStamp(
    val uri: String,
    val device: Long,
    val inode: Long,
    val size: Long,
    val modifiedSeconds: Long,
    val modifiedNanos: Long,
)

fun documentStamp(context: Context, uri: Uri): DocumentStamp? {
    return runCatching {
        UriSource.openReadDescriptor(context, uri).use { descriptor ->
            val stat = Os.fstat(descriptor.fileDescriptor)
            val precise = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1
            if (!precise && stat.st_mtime >= System.currentTimeMillis() / MILLIS_PER_SECOND) {
                return@use null
            }
            val nanos = if (precise) stat.st_mtim.tv_nsec else 0L
            DocumentStamp(uri.toString(), stat.st_dev, stat.st_ino, stat.st_size, stat.st_mtime, nanos)
        }
    }.getOrNull()
}

object AnnotationIndex {

    private class Entry(
        val stamp: DocumentStamp,
        val pageCount: Int,
        val pages: Map<Int, List<SweptHighlight>>,
    )

    class Lookup internal constructor(
        internal val generation: Long,
        val pages: Map<Int, List<SweptHighlight>>,
    )

    private var entry: Entry? = null
    private var generation = 0L

    @Synchronized
    fun isIndexed(stamp: DocumentStamp?): Boolean {
        return stamp != null && entry?.stamp == stamp
    }

    @Synchronized
    fun lookup(stamp: DocumentStamp?, pageCount: Int): Lookup {
        val pages = entry
            ?.takeIf { stamp != null && it.stamp == stamp && it.pageCount == pageCount }
            ?.pages
        return Lookup(generation, pages ?: mapOf())
    }

    @Synchronized
    internal fun store(stamp: DocumentStamp, pageCount: Int, lookup: Lookup, pages: Map<Int, List<SweptHighlight>>) {
        if (lookup.generation == generation) {
            entry = Entry(stamp, pageCount, pages)
        }
    }

    @Synchronized
    fun advance(base: DocumentStamp, saved: DocumentStamp, editedPages: Set<Int>) {
        generation++
        val current = entry
        entry = if (current != null && current.stamp == base && saved != base) {
            Entry(saved, current.pageCount, current.pages - editedPages)
        } else {
            null
        }
    }

    @Synchronized
    fun drop() {
        generation++
        entry = null
    }
}

class DocumentAnnotationScan(private val context: Context, private val uri: Uri?) {
    private var stamp: DocumentStamp? = null

    val isIndexed: Boolean get() = AnnotationIndex.isIndexed(stamp)

    suspend fun readStamp() {
        stamp = withContext(Dispatchers.IO) { currentStamp() }
    }

    suspend fun run(
        extractor: PdfExtractor,
        onPageScanned: (scannedPages: Int) -> Unit,
        onBatch: suspend (List<SweptHighlight>) -> Unit,
    ): List<SweptHighlight> = scanDocumentAnnotations(extractor, stamp, ::currentStamp, onPageScanned, onBatch)

    private fun currentStamp(): DocumentStamp? = uri?.let { documentStamp(context, it) }
}

private suspend fun scanDocumentAnnotations(
    extractor: PdfExtractor,
    stamp: DocumentStamp?,
    currentStamp: () -> DocumentStamp?,
    onPageScanned: (scannedPages: Int) -> Unit,
    onBatch: suspend (List<SweptHighlight>) -> Unit,
): List<SweptHighlight> = withContext(Dispatchers.Default) {
    val pageCount = extractor.getPageCount()
    val lookup = AnnotationIndex.lookup(stamp, pageCount)
    val progressive = lookup.pages.isEmpty()
    val pages = HashMap(lookup.pages)
    val collected = mutableListOf<SweptHighlight>()
    var lastSubmittedCount = 0
    var readPages = 0
    for (pageIndex in 0 until pageCount) {
        val page = lookup.pages[pageIndex] ?: run {
            yield()
            readPages++
            sweepPageAnnotations(extractor, pageIndex)?.also { pages[pageIndex] = it }
        }
        page?.let(collected::addAll)
        if (progressive) {
            onPageScanned(pageIndex + 1)
            val isBatchBoundary = pageIndex % SCAN_BATCH_PAGES == 0 || pageIndex == pageCount - 1
            if (isBatchBoundary && collected.size > lastSubmittedCount) {
                lastSubmittedCount = collected.size
                onBatch(collected.toList())
            }
        }
    }
    if (stamp != null && readPages > 0) {
        val unchanged = withContext(Dispatchers.IO) { currentStamp() } == stamp
        if (unchanged) {
            AnnotationIndex.store(stamp, pageCount, lookup, pages.toMap())
        }
    }
    collected.toList()
}

private const val SCAN_BATCH_PAGES = 50
private const val MILLIS_PER_SECOND = 1000L
