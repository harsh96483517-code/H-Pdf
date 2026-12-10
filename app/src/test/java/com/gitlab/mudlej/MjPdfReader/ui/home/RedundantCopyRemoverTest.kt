// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.net.Uri
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import com.gitlab.mudlej.MjPdfReader.data.entity.ReadingStatus
import com.gitlab.mudlej.MjPdfReader.data.entity.SourceFingerprint
import java.io.ByteArrayInputStream
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RedundantCopyRemoverTest {
    @get:Rule val folder = TemporaryFolder()

    private class Repair(val previous: PdfRecord, val uri: Uri, val fileName: String)

    private val repairs = mutableListOf<Repair>()
    private val deleted = mutableListOf<Uri>()
    private var repairAccepts = true
    private var deleteSucceeds = true
    private var copyReadable = true

    private val remover = RedundantCopyRemover(
        repair = { previous, uri, fileName, canRepair ->
            (repairAccepts && canRepair()).also { if (it) repairs += Repair(previous, uri, fileName) }
        },
        openCopy = { uri -> if (copyReadable) File(uri.path!!).inputStream() else null },
        deleteCopy = { uri -> deleteSucceeds.also { if (it) deleted += uri } },
    )

    @Test fun anIdenticalCopyIsRelinkedThenDeleted() {
        val candidate = candidate(content(), content())
        assertEquals("identical files allow the removal", CopyRemoval.REMOVED, remove(candidate))
        assertEquals("the record is repaired exactly once", 1, repairs.size)
        assertEquals("the record moves to the original", Uri.fromFile(File(candidate.originalPath)), repairs[0].uri)
        assertEquals("the record takes the original's name", "original", repairs[0].fileName)
        assertEquals("the copy is the only deleted file", listOf(candidate.record.uri), deleted)
    }

    @Test fun anOriginalThatGrewAfterTheScanIsSkipped() {
        val candidate = candidate(content(), content())
        File(candidate.originalPath).appendBytes(byteArrayOf(1))
        assertEquals("a changed size means the scan no longer describes the file", CopyRemoval.SKIPPED, remove(candidate))
        assertUntouched()
    }

    @Test fun anOriginalRewrittenAfterTheScanIsSkipped() {
        val candidate = candidate(content(), content())
        val original = File(candidate.originalPath)
        original.writeBytes(content(changedAt = 10))
        assertTrue("the fixture must move the modified time", original.setLastModified(candidate.fingerprint.lastModified + 5_000))
        assertEquals("a changed modified time means the scan is stale", CopyRemoval.SKIPPED, remove(candidate))
        assertUntouched()
    }

    @Test fun aMissingOriginalIsSkipped() {
        val candidate = candidate(content(), content())
        assertTrue(File(candidate.originalPath).delete())
        assertEquals("an unreadable original cannot replace the copy", CopyRemoval.SKIPPED, remove(candidate))
        assertUntouched()
    }

    @Test fun differentBytesBehindAnUnchangedFingerprintAreReportedAsDifferent() {
        val candidate = candidate(content(), content(changedAt = SIZE / 2))
        assertEquals(
            "equal size and time with different bytes must never delete the copy",
            CopyRemoval.DIFFERENT, remove(candidate),
        )
        assertUntouched()
    }

    @Test fun aShorterCopyIsReportedAsDifferent() {
        val candidate = candidate(content(), content().copyOf(SIZE - 1))
        assertEquals("a length mismatch is a content mismatch", CopyRemoval.DIFFERENT, remove(candidate))
        assertUntouched()
    }

    @Test fun anUnreadableCopyIsSkipped() {
        copyReadable = false
        assertEquals("a copy that cannot be compared is left alone", CopyRemoval.SKIPPED, remove(candidate(content(), content())))
        assertUntouched()
    }

    @Test fun aRefusedRepairLeavesTheCopyInPlace() {
        repairAccepts = false
        assertEquals("the copy survives when the record did not move", CopyRemoval.SKIPPED, remove(candidate(content(), content())))
        assertUntouched()
    }

    @Test fun aFailedDeleteRestoresTheLinkToTheCopy() {
        deleteSucceeds = false
        val candidate = candidate(content(), content())
        val originalUri = Uri.fromFile(File(candidate.originalPath))
        assertEquals("a copy that stays on disk is reported as failed", CopyRemoval.FAILED, remove(candidate))
        assertEquals("the record is repaired and then restored", 2, repairs.size)
        assertEquals("the restore starts from the relinked record", originalUri, repairs[1].previous.uri)
        assertEquals("the restore points back to the copy", candidate.record.uri, repairs[1].uri)
        assertEquals("the restore brings back the copy's name", candidate.record.fileName, repairs[1].fileName)
        assertTrue("the copy still exists for a later offer", File(candidate.record.uri.path!!).isFile)
    }

    @Test fun contentComparisonCoversBufferBoundaries() {
        val size = 64 * 1024
        listOf(0, 1, size - 1, size, size + 1, 2 * size + 7).forEach { length ->
            val bytes = ByteArray(length) { (it % 251).toByte() }
            assertTrue("equal streams of $length bytes match", same(bytes, bytes.copyOf()))
            if (length > 0) {
                val last = bytes.copyOf().also { it[length - 1] = (it[length - 1] + 1).toByte() }
                assertFalse("a different last byte at $length bytes is found", same(bytes, last))
                assertFalse("a missing last byte at $length bytes is found", same(bytes, bytes.copyOf(length - 1)))
                assertFalse("an extra byte at $length bytes is found", same(bytes, bytes + 0))
            }
        }
    }

    private fun same(first: ByteArray, second: ByteArray): Boolean =
        RedundantCopyRemover.sameContent(ByteArrayInputStream(first), ByteArrayInputStream(second))

    private fun remove(candidate: RedundantCopy): CopyRemoval = runBlocking { remover.remove(candidate) }

    private fun assertUntouched() {
        assertEquals("the record must not be repaired", 0, repairs.size)
        assertEquals("no file may be deleted", emptyList<Uri>(), deleted)
    }

    private fun content(changedAt: Int? = null): ByteArray =
        ByteArray(SIZE) { (it % 127).toByte() }.also { bytes ->
            changedAt?.let { bytes[it] = (bytes[it] + 1).toByte() }
        }

    private fun candidate(originalBytes: ByteArray, copyBytes: ByteArray): RedundantCopy {
        val original = File(folder.newFolder(), "original.pdf").apply { writeBytes(originalBytes) }
        val copy = File(folder.newFolder(), "copy.pdf").apply { writeBytes(copyBytes) }
        val record = PdfRecord(
            hash = "hash",
            pageNumber = 3,
            uri = Uri.fromFile(copy),
            length = 10,
            fileName = "copy",
            password = null,
            lastOpened = LocalDateTime.of(2026, 1, 1, 0, 0),
            reading = ReadingStatus.READING,
            favorite = true,
            sourceUri = "content://shared/hash",
        )
        return RedundantCopy(
            record, original.path,
            SourceFingerprint.normalized(original.path, original.length(), original.lastModified()),
        )
    }

    private companion object {
        const val SIZE = 200_000
    }
}
