// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.load

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.gitlab.mudlej.MjPdfReader.core.io.DocumentIdentities
import com.gitlab.mudlej.MjPdfReader.core.io.DocumentIdentity
import com.gitlab.mudlej.MjPdfReader.core.io.DurableCopyStore
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import java.io.File
import java.io.InputStream

internal class DeviceOriginalFinder(
    private val pdfPathsOfSize: (Long) -> List<String>,
    private val isCopy: (File) -> Boolean,
    private val identityOf: (File) -> DocumentIdentities?,
) {
    fun find(hash: String, sizeBytes: Long?, openShared: () -> InputStream?): File? {
        if (sizeBytes == null || sizeBytes <= 0L) return null
        return pdfPathsOfSize(sizeBytes).asSequence()
            .map(::File)
            .filter { it.canRead() && it.length() == sizeBytes && !isCopy(it) }
            .filter { identityOf(it)?.matches(hash) == true }
            .firstOrNull { holdsTheBytesOf(it, openShared) }
    }

    fun firstWithTheBytes(candidates: List<File>, openShared: () -> InputStream?): File? =
        candidates.firstOrNull { it.canRead() && holdsTheBytesOf(it, openShared) }

    private fun holdsTheBytesOf(file: File, openShared: () -> InputStream?): Boolean = runCatching {
        openShared()?.use { shared -> file.inputStream().use { sameBytes(shared, it) } }
    }.getOrNull() == true

    companion object {
        private const val EXTERNAL_VOLUME = "external"
        private const val PDF_SUFFIX = "%.pdf"
        private const val COMPARE_CHUNK_BYTES = 64 * 1024

        internal fun sameBytes(first: InputStream, second: InputStream): Boolean {
            val a = ByteArray(COMPARE_CHUNK_BYTES)
            val b = ByteArray(COMPARE_CHUNK_BYTES)
            while (true) {
                val count = readChunk(first, a)
                if (count != readChunk(second, b)) return false
                for (index in 0 until count) if (a[index] != b[index]) return false
                if (count < COMPARE_CHUNK_BYTES) return true
            }
        }

        private fun readChunk(stream: InputStream, buffer: ByteArray): Int {
            var total = 0
            while (total < buffer.size) {
                val read = stream.read(buffer, total, buffer.size - total)
                if (read < 0) break
                total += read
            }
            return total
        }

        fun onDevice(context: Context) = DeviceOriginalFinder(
            pdfPathsOfSize = { size -> indexedPdfPathsOfSize(context, size) },
            isCopy = { DurableCopyStore.isCopyLocation(context, Uri.fromFile(it)) },
            identityOf = DocumentIdentity::of,
        )

        private fun indexedPdfPathsOfSize(context: Context, sizeBytes: Long): List<String> = runCatching {
            context.contentResolver.query(
                MediaStore.Files.getContentUri(EXTERNAL_VOLUME),
                arrayOf(MediaStore.MediaColumns.DATA),
                "${MediaStore.MediaColumns.SIZE} = ? AND " +
                    "(${MediaStore.MediaColumns.MIME_TYPE} = ? OR ${MediaStore.MediaColumns.DATA} LIKE ?)",
                arrayOf(sizeBytes.toString(), PDF.FILE_TYPE, PDF_SUFFIX),
                null,
            )?.use { cursor ->
                val paths = mutableListOf<String>()
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.let(paths::add)
                }
                paths
            }
        }.getOrNull().orEmpty()
    }
}
