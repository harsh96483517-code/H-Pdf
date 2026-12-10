// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data

import android.content.ContextWrapper
import com.gitlab.mudlej.MjPdfReader.support.FakeFilesContext
import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OnlineDocumentStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()
    private lateinit var context: FakeFilesContext

    @Before
    fun createContext() {
        context = FakeFilesContext(temporaryFolder.newFolder("files"), temporaryFolder.newFolder("cache"))
    }

    @Test
    fun exactlyTheSizeLimitIsStoredWithAllBytes() {
        val bytes = pdfBytes(1024)
        val progress = mutableListOf<Long>()
        val result = OnlineDocumentStore.write(context, "https://example.com/exact.pdf", false,
            bytes.inputStream(), 1024, progress::add) as OnlineDocumentStore.WriteResult.Stored

        assertArrayEquals(bytes, result.file.readBytes())
        assertEquals(listOf(1024L), progress)
        assertEquals(result.file, OnlineDocumentStore.fileFor(context, "https://example.com/exact.pdf"))
        assertNoPartialFiles()
    }

    @Test
    fun oneByteBeyondTheLimitIsRejectedAndRemovesThePartialFile() {
        val result = OnlineDocumentStore.write(context, "https://example.com/large.pdf", false,
            pdfBytes(8193).inputStream(), 8192)

        assertSame(OnlineDocumentStore.WriteResult.TooLarge, result)
        assertNull(OnlineDocumentStore.fileFor(context, "https://example.com/large.pdf"))
        assertNoPartialFiles()
    }

    @Test
    fun anEmptyStreamIsRejectedAsNotPdf() {
        val result = OnlineDocumentStore.write(context, "empty", false, byteArrayOf().inputStream(), 1024)

        assertSame(OnlineDocumentStore.WriteResult.NotPdf, result)
        assertNull(OnlineDocumentStore.fileFor(context, "empty"))
        assertNoPartialFiles()
    }

    @Test
    fun aPdfHeaderAfterFiveHundredJunkBytesIsAccepted() {
        val bytes = pdfBytes(1500, 500)
        val result = OnlineDocumentStore.write(context, "prefixed", false, bytes.inputStream(), 1500)
            as OnlineDocumentStore.WriteResult.Stored

        assertArrayEquals(bytes, result.file.readBytes())
        assertNoPartialFiles()
    }

    @Test
    fun aPdfHeaderEndingAtTheHeadWindowBoundaryIsAccepted() {
        val bytes = pdfBytes(1100, 1019)
        val result = OnlineDocumentStore.write(context, "boundary", false, bytes.inputStream(), 1100)
            as OnlineDocumentStore.WriteResult.Stored

        assertArrayEquals(bytes, result.file.readBytes())
    }

    @Test
    fun aPdfHeaderStraddlingTheHeadWindowBoundaryIsRejected() {
        val result = OnlineDocumentStore.write(context, "straddling", false,
            pdfBytes(1100, 1020).inputStream(), 1100)

        assertSame(OnlineDocumentStore.WriteResult.NotPdf, result)
        assertNull(OnlineDocumentStore.fileFor(context, "straddling"))
        assertNoPartialFiles()
    }

    @Test
    fun aLimitBelowTheHeadWindowRejectsJunkBeforeReadingAgain() {
        val input = object : ByteArrayInputStream(ByteArray(33) { 'x'.code.toByte() }) {
            var reads = 0
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                reads++
                return super.read(buffer, offset, minOf(length, 32))
            }
        }
        val progress = mutableListOf<Long>()
        val result = OnlineDocumentStore.write(context, "small-junk", false, input, 32, progress::add)

        assertSame(OnlineDocumentStore.WriteResult.NotPdf, result)
        assertEquals(1, input.reads)
        assertEquals(emptyList<Long>(), progress)
        assertNoPartialFiles()
    }

    @Test
    fun aPdfSmallerThanTheHeadWindowIsStoredAtTheSizeLimit() {
        val bytes = pdfBytes(32)
        val result = OnlineDocumentStore.write(context, "small-pdf", false, bytes.inputStream(), 32)
            as OnlineDocumentStore.WriteResult.Stored

        assertArrayEquals(bytes, result.file.readBytes())
        assertNoPartialFiles()
    }

    @Test
    fun twoOverlappingWritesOfTheSameAddressBothStoreTheWholeFile() {
        val bytes = pdfBytes(4096)
        var inner: OnlineDocumentStore.WriteResult? = null
        val outerInput = object : ByteArrayInputStream(bytes) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (inner == null) {
                    inner = OnlineDocumentStore.write(context, "shared", false, bytes.inputStream(), 4096)
                }
                return super.read(buffer, offset, minOf(length, 1024))
            }
        }
        val outer = OnlineDocumentStore.write(context, "shared", false, outerInput, 4096)

        assertTrue(inner is OnlineDocumentStore.WriteResult.Stored)
        assertTrue(outer is OnlineDocumentStore.WriteResult.Stored)
        assertArrayEquals(bytes, OnlineDocumentStore.fileFor(context, "shared")!!.readBytes())
        assertNoPartialFiles()
    }

    @Test
    fun theNextWritePrunesAnOldFileAndKeepsARecentFile() {
        val directory = File(context.cacheDir, "online-pdf").apply { mkdirs() }
        val old = File(directory, "old.pdf").apply { writeText("%PDF-old") }
        val recent = File(directory, "recent.pdf").apply { writeText("%PDF-recent") }
        assertTrue(old.setLastModified(1L))
        assertTrue(recent.setLastModified(4102444800000L))

        val result = OnlineDocumentStore.write(context, "next", false, pdfBytes(32).inputStream(), 32)
            as OnlineDocumentStore.WriteResult.Stored

        assertFalse(old.exists())
        assertEquals("%PDF-recent", recent.readText())
        assertEquals(32L, result.file.length())
    }

    @Test
    fun lookupFindsAFileWrittenInIncognito() {
        val bytes = pdfBytes(32)
        val result = OnlineDocumentStore.write(context, "private", true, bytes.inputStream(), 32)
            as OnlineDocumentStore.WriteResult.Stored

        assertEquals("online-pdf-incognito", result.file.parentFile!!.name)
        assertEquals(result.file, OnlineDocumentStore.fileFor(context, "private"))
        assertArrayEquals(bytes, OnlineDocumentStore.fileFor(context, "private")!!.readBytes())
    }

    @Test
    fun aSweepDeletesTheIncognitoCopyWrittenSinceTheLastSweep() {
        OnlineDocumentStore.sweepIncognito(context)
        val stored = OnlineDocumentStore.write(context, "private", true, pdfBytes(32).inputStream(), 32)
            as OnlineDocumentStore.WriteResult.Stored

        OnlineDocumentStore.sweepIncognito(context)

        assertFalse(stored.file.exists())
        assertNull(OnlineDocumentStore.fileFor(context, "private"))
    }

    @Test
    fun aSweepWithNoIncognitoWriteSinceTheLastSweepDoesNotTouchStorage() {
        OnlineDocumentStore.write(context, "private", true, pdfBytes(32).inputStream(), 32)
        OnlineDocumentStore.sweepIncognito(context)
        val probe = StorageProbeContext()

        OnlineDocumentStore.sweepIncognito(probe)

        assertEquals(0, probe.cacheDirReads)
    }

    @Test
    fun aKeptIncognitoCopySurvivesItsSweepAndGoesInTheNextOne() {
        val kept = OnlineDocumentStore.write(context, "kept", true, pdfBytes(32).inputStream(), 32)
            as OnlineDocumentStore.WriteResult.Stored
        val other = OnlineDocumentStore.write(context, "other", true, pdfBytes(32).inputStream(), 32)
            as OnlineDocumentStore.WriteResult.Stored

        OnlineDocumentStore.sweepIncognito(context, kept.file)

        assertTrue(kept.file.exists())
        assertFalse(other.file.exists())

        OnlineDocumentStore.sweepIncognito(context)

        assertFalse(kept.file.exists())
    }

    @Test
    fun anIncognitoCopyStoredAfterASweepRanMidWriteGoesInTheNextSweep() {
        val stored = OnlineDocumentStore.write(SweepOnFirstStorageReadContext(), "racing", true, pdfBytes(32).inputStream(), 32)
            as OnlineDocumentStore.WriteResult.Stored

        OnlineDocumentStore.sweepIncognito(context)

        assertFalse(stored.file.exists())
    }

    @Test
    fun aSweepThatCannotListTheIncognitoDirectoryRetriesOnTheNextSweep() {
        val stored = OnlineDocumentStore.write(context, "private", true, pdfBytes(32).inputStream(), 32)
            as OnlineDocumentStore.WriteResult.Stored
        val directory = stored.file.parentFile!!
        assertTrue(directory.deleteRecursively())
        assertTrue(directory.createNewFile())

        OnlineDocumentStore.sweepIncognito(context)

        assertTrue(directory.delete())
        assertTrue(directory.mkdirs())
        val leftover = File(directory, "leftover.pdf").apply { writeBytes(pdfBytes(32)) }

        OnlineDocumentStore.sweepIncognito(context)

        assertFalse(leftover.exists())
    }

    @Test
    fun aPartFileLeftByAFailedIncognitoWriteGoesInTheNextSweep() {
        OnlineDocumentStore.write(context, "earlier", true, pdfBytes(32).inputStream(), 32)
        val failing = SweepOnFirstStorageReadContext()

        assertThrows(IllegalStateException::class.java) {
            OnlineDocumentStore.write(failing, "failing", true, pdfBytes(4096).inputStream(), 4096) {
                throw IllegalStateException("progress failed")
            }
        }
        val directory = File(context.cacheDir, "online-pdf-incognito")
        assertEquals(1, directory.listFiles()!!.count { it.extension == "part" })

        OnlineDocumentStore.sweepIncognito(context)

        assertEquals(emptyList<File>(), directory.listFiles()!!.toList())
    }

    @Test
    fun aSweepThatFindsNoIncognitoDirectoryStopsTouchingStorage() {
        val stored = OnlineDocumentStore.write(context, "private", true, pdfBytes(32).inputStream(), 32)
            as OnlineDocumentStore.WriteResult.Stored
        assertTrue(stored.file.parentFile!!.deleteRecursively())
        OnlineDocumentStore.sweepIncognito(context)
        val probe = StorageProbeContext()

        OnlineDocumentStore.sweepIncognito(probe)

        assertEquals(0, probe.cacheDirReads)
    }

    @Test
    fun aSweepThatCannotTellWhetherTheIncognitoDirectoryExistsRetriesOnTheNextSweep() {
        val stored = OnlineDocumentStore.write(context, "private", true, pdfBytes(32).inputStream(), 32)
            as OnlineDocumentStore.WriteResult.Stored
        val directory = stored.file.parentFile!!
        assertTrue(directory.deleteRecursively())
        assertTrue(context.cacheDir.setReadable(false))
        try {
            OnlineDocumentStore.sweepIncognito(context)
        } finally {
            assertTrue(context.cacheDir.setReadable(true))
        }
        assertTrue(directory.mkdirs())
        val leftover = File(directory, "leftover.pdf").apply { writeBytes(pdfBytes(32)) }

        OnlineDocumentStore.sweepIncognito(context)

        assertFalse(leftover.exists())
    }

    private inner class SweepOnFirstStorageReadContext : ContextWrapper(null) {
        private var swept = false

        override fun getCacheDir(): File {
            if (!swept) {
                swept = true
                OnlineDocumentStore.sweepIncognito(context)
            }
            return context.cacheDir
        }
    }

    private inner class StorageProbeContext : ContextWrapper(null) {
        var cacheDirReads = 0

        override fun getCacheDir(): File {
            cacheDirReads++
            return context.cacheDir
        }
    }

    private fun pdfBytes(size: Int, headerOffset: Int = 0): ByteArray =
        ByteArray(size) { 'x'.code.toByte() }.apply { "%PDF-".toByteArray().copyInto(this, headerOffset) }

    private fun assertNoPartialFiles() {
        assertEquals(emptyList<File>(), context.cacheDir.walkTopDown().filter { it.extension == "part" }.toList())
    }
}
