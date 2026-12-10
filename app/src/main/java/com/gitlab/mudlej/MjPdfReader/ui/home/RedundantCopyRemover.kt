// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.net.Uri
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import com.gitlab.mudlej.MjPdfReader.data.entity.SourceFingerprint
import java.io.File
import java.io.InputStream

internal enum class CopyRemoval {
    REMOVED,
    SKIPPED,
    DIFFERENT,
    FAILED,
}

internal class RedundantCopyRemover(
    private val repair: suspend (previous: PdfRecord, uri: Uri, fileName: String, canRepair: () -> Boolean) -> Boolean,
    private val openCopy: (Uri) -> InputStream?,
    private val deleteCopy: (Uri) -> Boolean,
) {
    suspend fun remove(candidate: RedundantCopy): CopyRemoval {
        val original = File(candidate.originalPath)
        val copyUri = candidate.record.uri
        if (!isUnchanged(original, candidate.fingerprint)) return CopyRemoval.SKIPPED
        val same = openCopy(copyUri)?.use { copy ->
            original.inputStream().use { sameContent(copy, it) }
        } ?: return CopyRemoval.SKIPPED
        if (!same) {
            return if (isUnchanged(original, candidate.fingerprint)) CopyRemoval.DIFFERENT else CopyRemoval.SKIPPED
        }
        val originalUri = Uri.fromFile(original)
        val repaired = repair(candidate.record, originalUri, original.nameWithoutExtension) {
            isUnchanged(original, candidate.fingerprint)
        }
        if (!repaired) return CopyRemoval.SKIPPED
        if (deleteCopy(copyUri)) return CopyRemoval.REMOVED
        repair(candidate.record.copy(uri = originalUri), copyUri, candidate.record.fileName) { true }
        return CopyRemoval.FAILED
    }

    internal companion object {
        private const val BUFFER_SIZE = 64 * 1024

        fun isUnchanged(file: File, fingerprint: SourceFingerprint): Boolean =
            file.canRead() &&
                SourceFingerprint.normalized(file.path, file.length(), file.lastModified()) == fingerprint

        fun sameContent(first: InputStream, second: InputStream): Boolean {
            val left = ByteArray(BUFFER_SIZE)
            val right = ByteArray(BUFFER_SIZE)
            while (true) {
                val count = readUpTo(first, left)
                if (count != readUpTo(second, right)) return false
                if (count == 0) return true
                if (count == BUFFER_SIZE) {
                    if (!left.contentEquals(right)) return false
                } else {
                    for (index in 0 until count) {
                        if (left[index] != right[index]) return false
                    }
                }
            }
        }

        private fun readUpTo(stream: InputStream, buffer: ByteArray): Int {
            var total = 0
            while (total < buffer.size) {
                val read = stream.read(buffer, total, buffer.size - total)
                if (read < 0) break
                total += read
            }
            return total
        }
    }
}
