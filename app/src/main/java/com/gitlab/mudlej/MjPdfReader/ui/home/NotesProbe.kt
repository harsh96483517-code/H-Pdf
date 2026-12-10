// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.Os
import com.shockwave.pdfium.PdfDocument
import com.shockwave.pdfium.PdfiumCore
import java.io.File

internal class ProbeRequest(
    val item: HomeItem,
    val stamp: FileStamp,
    val password: String?,
    val keepGoing: () -> Boolean,
)

internal class NotesProbe(context: Context) {
    data class Result(val hasNotes: Boolean, val pagesRead: Int, val ruledOut: Boolean = false)

    private val context = context.applicationContext
    private val pdfium = PdfiumCore(context)

    fun probe(request: ProbeRequest): Result? =
        probe(request.item.uri, request.password, request.stamp.size, request.keepGoing)

    fun probe(uri: Uri, password: String?, size: Long = -1L, keepGoing: () -> Boolean = { true }): Result? {
        val file = fileOf(uri)
        if (file != null && NotesPrefilter.rulesOutNotes(file, if (size >= 0L) size else file.length())) {
            return Result(false, 0, ruledOut = true)
        }
        val descriptor = runCatching { open(uri) }.getOrNull() ?: return null
        var document: PdfDocument? = null
        return try {
            document = pdfium.newDocument(descriptor, password)
            val pageCount = pdfium.getPageCount(document)
            val deadline = SystemClock.elapsedRealtime() + MAX_PROBE_MS
            var from = 0
            while (from < pageCount) {
                if (!keepGoing() || SystemClock.elapsedRealtime() > deadline) return null
                val to = minOf(pageCount.toLong(), from.toLong() + PAGES_PER_CALL).toInt()
                val noted = pdfium.firstPageWithNote(document, from, to)
                if (noted >= 0) return Result(true, noted + 1)
                from = to
            }
            Result(false, pageCount)
        } catch (_: Exception) {
            null
        } finally {
            if (document != null) {
                runCatching { pdfium.closeDocument(document) }
            } else {
                runCatching { descriptor.close() }
            }
        }
    }

    fun readsNotesWithoutPageContent(): Boolean = pdfium.readsNotesWithoutPageContent()

    fun stampOf(item: HomeItem): FileStamp {
        val file = fileOf(item.uri) ?: return FileStamp.ofHash(item.sizeBytes, item.hash)
        return try {
            val stat = Os.stat(file.path)
            val modified = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                stat.st_mtim.tv_sec * 1_000L + stat.st_mtim.tv_nsec / 1_000_000L
            } else {
                stat.st_mtime * 1_000L
            }
            FileStamp(stat.st_size, modified)
        } catch (_: Exception) {
            FileStamp(0L, 0L)
        }
    }

    private fun fileOf(uri: Uri): File? = if (uri.scheme == "file") uri.path?.let { File(it) } else null

    private fun open(uri: Uri): ParcelFileDescriptor? {
        val file = fileOf(uri) ?: return context.contentResolver.openFileDescriptor(uri, "r")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    companion object {
        const val RULES_VERSION = 1
        private const val PAGES_PER_CALL = 64
        private const val MAX_PROBE_MS = 5_000L
    }
}
