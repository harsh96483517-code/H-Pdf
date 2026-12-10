// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.SharedPreferences
import android.net.Uri
import com.gitlab.mudlej.MjPdfReader.data.AppDatabase_Impl
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import com.gitlab.mudlej.MjPdfReader.data.entity.ReadingStatus
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfEntry
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfMetadataState
import com.gitlab.mudlej.MjPdfReader.data.entity.SourceFingerprint
import com.gitlab.mudlej.MjPdfReader.support.InMemorySharedPreferences
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.LibraryIndex
import java.io.File
import java.time.LocalDateTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Test

class RedundantCopiesTest {
    private val preferences = InMemorySharedPreferences()
    private val pref = Preferences(preferences)
    private val controller = HomeLibraryController(PdfRepository(AppDatabase_Impl()), pref, HistoryPolicy(pref))
    private val memory = CopyCleanupMemory(preferences)

    @Test fun aCopyWithACompleteOriginalInsideScopeIsReturned() {
        val record = record()
        assertEquals(
            "the matching original becomes the cleanup destination",
            listOf(RedundantCopy(record, "/books/original.pdf", SourceFingerprint("/books/original.pdf", 100, 1_000))),
            candidates(listOf(record), listOf(entry())),
        )
    }

    @Test fun aRecordWithoutASourceUriIsSkipped() {
        assertEquals(
            "a file without a remembered source is not a shared copy",
            emptyList<RedundantCopy>(), candidates(listOf(record().copy(sourceUri = null)), listOf(entry())),
        )
    }

    @Test fun aRecordOutsideTheCopyLocationIsSkipped() {
        assertEquals(
            "an original record must never be removed as a copy",
            emptyList<RedundantCopy>(),
            candidates(listOf(record().copy(uri = Uri.fromFile(File("/books/record.pdf")))), listOf(entry())),
        )
    }

    @Test fun anOriginalOutsideTheScopeIsSkipped() {
        assertEquals(
            "an entry outside the selected roots cannot be a cleanup destination",
            emptyList<RedundantCopy>(), candidates(listOf(record()), listOf(entry("/books-other/original.pdf"))),
        )
    }

    @Test fun anOriginalThatIsAnotherCopyIsSkipped() {
        assertEquals(
            "cleanup must retain a noncopy original",
            emptyList<RedundantCopy>(), candidates(listOf(record()), listOf(entry("/books/copies/other.pdf"))),
        )
    }

    @Test fun anOriginalWithoutCompleteMetadataIsSkipped() {
        ScannedPdfMetadataState.entries.filterNot { it == ScannedPdfMetadataState.COMPLETE }.forEach { state ->
            assertEquals(
                "metadata state $state does not prove a usable original",
                emptyList<RedundantCopy>(),
                candidates(listOf(record()), listOf(entry().copy(metadataState = state))),
            )
        }
    }

    @Test fun theFirstOriginalInIndexOrderWins() {
        val record = record()
        assertEquals(
            "index order decides between matching originals without sorting their paths",
            listOf(RedundantCopy(record, "/books/z.pdf", SourceFingerprint("/books/z.pdf", 100, 1_000))),
            candidates(listOf(record), listOf(entry("/books/z.pdf"), entry("/books/a.pdf"))),
        )
    }

    @Test fun twoCopiesAreReturnedInRecordOrder() {
        val first = record("second")
        val second = record("first")
        assertEquals(
            "each record keeps its own matching destination and input order",
            listOf(RedundantCopy(first, "/books/second.pdf", SourceFingerprint("/books/second.pdf", 100, 1_000)), RedundantCopy(second, "/books/first.pdf", SourceFingerprint("/books/first.pdf", 100, 1_000))),
            candidates(
                listOf(first, second),
                listOf(entry("/books/first.pdf", "first"), entry("/books/second.pdf", "second")),
            ),
        )
    }

    @Test fun keepChoicesMadeAtTheSameTimeAreBothKept() {
        val firstHasRead = CountDownLatch(1)
        val secondIsDone = CountDownLatch(1)
        val reads = AtomicInteger()
        val slowFirstRead = object : SharedPreferences by preferences {
            override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? {
                val value = preferences.getStringSet(key, defValues)
                if (reads.getAndIncrement() == 0) {
                    firstHasRead.countDown()
                    secondIsDone.await(300, TimeUnit.MILLISECONDS)
                }
                return value
            }
        }
        val first = thread { CopyCleanupMemory(slowFirstRead).keep(listOf("one")) }
        firstHasRead.await()
        val second = thread {
            CopyCleanupMemory(preferences).keep(listOf("two"))
            secondIsDone.countDown()
        }
        first.join()
        second.join()

        assertEquals("neither choice replaces the other", setOf("one", "two"), memory.keptHashes())
    }

    @Test fun noHashesAreDeclinedByDefault() {
        assertEquals("a first offer has no remembered refusals", emptySet<String>(), memory.keptHashes())
    }

    @Test fun decliningCopiesStoresTheirHashes() {
        memory.keep(listOf("one", "two"))
        assertEquals(
            "the choice survives a new memory instance",
            setOf("one", "two"), CopyCleanupMemory(preferences).keptHashes(),
        )
        assertEquals(
            "the choice uses its dedicated string set preference",
            setOf("one", "two"), preferences.getStringSet("copyCleanupDeclinedHashes", mutableSetOf()),
        )
    }

    @Test fun decliningAgainMergesWithEarlierChoices() {
        memory.keep(listOf("one", "two"))
        memory.keep(listOf("two", "three"))
        assertEquals(
            "later choices retain earlier hashes and collapse duplicates",
            setOf("one", "two", "three"), memory.keptHashes(),
        )
    }

    private fun candidates(records: List<PdfRecord>, entries: List<ScannedPdfEntry>): List<RedundantCopy> =
        controller.redundantCopies(LibraryIndex(entries = entries, scopeRoots = listOf("/books")), records) {
            it.path.orEmpty().startsWith("/books/copies/")
        }

    private fun entry(path: String = "/books/original.pdf", hash: String = "hash") = ScannedPdfEntry(
        path, 100, 1_000, hash, 10, ScannedPdfMetadataState.COMPLETE,
    )

    private fun record(hash: String = "hash") = PdfRecord(
        hash = hash,
        pageNumber = 3,
        uri = Uri.fromFile(File("/books/copies/$hash.pdf")),
        length = 10,
        fileName = hash,
        password = null,
        lastOpened = LocalDateTime.of(2026, 1, 1, 0, 0),
        reading = ReadingStatus.READING,
        favorite = true,
        sourceUri = "content://shared/$hash",
    )
}
