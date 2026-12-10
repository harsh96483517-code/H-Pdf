// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.load

import com.gitlab.mudlej.MjPdfReader.core.io.DocumentIdentities
import java.io.File
import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DeviceOriginalFinderTest {
    @get:Rule val folder = TemporaryFolder()

    private val identities = mutableMapOf<String, String>()
    private val copies = mutableSetOf<String>()
    private val asked = mutableListOf<Long>()
    private var indexed = listOf<String>()

    private val finder = DeviceOriginalFinder(
        pdfPathsOfSize = { size -> asked += size; indexed },
        isCopy = { it.path in copies },
        identityOf = { file -> identities[file.path]?.let { DocumentIdentities(it, "legacy-$it") } },
    )

    @Test
    fun findsTheIndexedFileWithTheSameSizeAndContent() {
        val original = file("book.pdf", 40, hash = "h2-book")
        indexed = listOf(original.path)

        assertEquals(original, finder.find("h2-book", 40, shared(40)))
        assertEquals(listOf(40L), asked)
    }

    @Test
    fun matchesTheLegacyIdentityToo() {
        val original = file("book.pdf", 40, hash = "h2-book")
        indexed = listOf(original.path)

        assertEquals(original, finder.find("legacy-h2-book", 40, shared(40)))
    }

    @Test
    fun skipsAFileOfTheSameSizeWithOtherContent() {
        val other = file("other.pdf", 40, hash = "h2-other")
        val original = file("book.pdf", 40, hash = "h2-book")
        indexed = listOf(other.path, original.path)

        assertEquals(original, finder.find("h2-book", 40, shared(40)))
    }

    @Test
    fun findsNothingWhenOnlyOtherContentHasThatSize() {
        indexed = listOf(file("other.pdf", 40, hash = "h2-other").path)

        assertNull(finder.find("h2-book", 40, shared(40)))
    }

    @Test
    fun skipsTheAppsOwnCopies() {
        val copy = file("copy.pdf", 40, hash = "h2-book")
        copies += copy.path
        indexed = listOf(copy.path)

        assertNull(finder.find("h2-book", 40, shared(40)))
    }

    @Test
    fun skipsAnIndexedFileThatIsGoneOrChangedSize() {
        val grown = file("grown.pdf", 55, hash = "h2-book")
        indexed = listOf(File(folder.root, "gone.pdf").path, grown.path)

        assertNull(finder.find("h2-book", 40, shared(40)))
    }

    @Test
    fun doesNotSearchWithoutAKnownSize() {
        indexed = listOf(file("book.pdf", 40, hash = "h2-book").path)

        assertNull(finder.find("h2-book", null, shared(40)))
        assertNull(finder.find("h2-book", 0, shared(40)))
        assertEquals(emptyList<Long>(), asked)
    }

    @Test
    fun skipsAFileThatOnlyLooksTheSameInTheSampledParts() {
        val otherVersion = file("other-version.pdf", 40, hash = "h2-book")
        otherVersion.writeBytes(ByteArray(40).also { it[20] = 1 })
        val original = file("book.pdf", 40, hash = "h2-book")
        indexed = listOf(otherVersion.path, original.path)

        assertEquals(original, finder.find("h2-book", 40, shared(40)))
    }

    @Test
    fun findsNothingWhenTheOnlyLookalikeDiffersInside() {
        val otherVersion = file("other-version.pdf", 40, hash = "h2-book")
        otherVersion.writeBytes(ByteArray(40).also { it[20] = 1 })
        indexed = listOf(otherVersion.path)

        assertNull(finder.find("h2-book", 40, shared(40)))
    }

    @Test
    fun findsNothingWhenTheSharedFileCannotBeRead() {
        indexed = listOf(file("book.pdf", 40, hash = "h2-book").path)

        assertNull(finder.find("h2-book", 40) { null })
        assertNull(finder.find("h2-book", 40) { throw SecurityException("no longer granted") })
    }

    @Test
    fun picksTheFirstGivenFileThatHoldsTheSharedBytes() {
        val changed = file("changed-since-the-scan.pdf", 40, hash = "h2-book")
        changed.writeBytes(ByteArray(40).also { it[7] = 1 })
        val same = file("book.pdf", 40, hash = "h2-book")
        val gone = File(folder.root, "gone.pdf")

        assertEquals(same, finder.firstWithTheBytes(listOf(gone, changed, same), shared(40)))
        assertNull(finder.firstWithTheBytes(listOf(gone, changed), shared(40)))
        assertNull(finder.firstWithTheBytes(listOf(same), { null }))
        assertEquals(emptyList<Long>(), asked)
    }

    @Test
    fun comparesStreamsToTheLastByte() {
        val long = ByteArray(200_000) { (it % 251).toByte() }
        val changedLate = long.copyOf().also { it[199_999] = 0 }
        val shorter = long.copyOf(199_999)

        assertTrue(DeviceOriginalFinder.sameBytes(drip(long), ByteArrayInputStream(long)))
        assertFalse(DeviceOriginalFinder.sameBytes(drip(long), ByteArrayInputStream(changedLate)))
        assertFalse(DeviceOriginalFinder.sameBytes(drip(long), ByteArrayInputStream(shorter)))
        assertFalse(DeviceOriginalFinder.sameBytes(drip(shorter), ByteArrayInputStream(long)))
        assertTrue(DeviceOriginalFinder.sameBytes(drip(ByteArray(0)), ByteArrayInputStream(ByteArray(0))))
    }

    private fun shared(size: Int): () -> InputStream? = { ByteArrayInputStream(ByteArray(size)) }

    private fun drip(bytes: ByteArray): InputStream = object : InputStream() {
        private val source = ByteArrayInputStream(bytes)
        override fun read(): Int = source.read()
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            source.read(buffer, offset, minOf(length, 7_001))
    }

    private fun file(name: String, size: Int, hash: String): File =
        folder.newFile(name).also {
            it.writeBytes(ByteArray(size))
            identities[it.path] = hash
        }
}
