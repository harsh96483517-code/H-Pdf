// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gitlab.mudlej.MjPdfReader.data.AppDatabase
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.entity.NotesProbeEntry
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.Fixtures
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotesResultStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var database: AppDatabase
    private lateinit var store: NotesResultStore
    private lateinit var directory: File

    @Before fun setUp() {
        Fixtures.ensureAllFilesAccess()
        directory = Fixtures.createDirectoryForTest(DIRECTORY)
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val storage = context.getSharedPreferences("notes-result-store-test", Context.MODE_PRIVATE)
        storage.edit().clear().commit()
        val pref = Preferences(storage)
        store = HomeLibraryController(PdfRepository(database), pref, HistoryPolicy(pref)).notesResults
    }

    @After fun tearDown() {
        scope.cancel()
        try {
            if (::database.isInitialized) database.close()
        } finally {
            Fixtures.deleteDirectoryForTest(DIRECTORY)
        }
    }

    private fun keyOf(file: File) = Uri.fromFile(file).normalizeScheme().toString()

    private fun row(file: File, hasNotes: Boolean = false) =
        NotesProbeEntry(keyOf(file), 10, 9_000, hasNotes, rulesVersion = NotesProbe.RULES_VERSION)

    @Test
    fun rowsOfDeletedFilesAreForgottenAndOddNamesAreKept() = runBlocking {
        val kept = listOf("plain.pdf", "a b#c%d.pdf", "كتاب ١.pdf").map { name ->
            File(directory, name).apply { writeBytes(ByteArray(10)) }
        }
        val gone = (1..620).map { File(directory, "deleted $it #.pdf") }
        kept.forEach { assertTrue(it.name, store.exists(keyOf(it))) }
        assertFalse(store.exists(keyOf(gone.first())))
        assertTrue("a content URI is never treated as gone", store.exists("content://provider/doc/7"))
        store.save(kept.map { row(it, hasNotes = true) } + gone.map { row(it) })
        assertEquals(623, store.load().size)

        val finder = LibraryNotesFinder(
            scope = scope, probe = { null }, passwordFor = { null }, onProgress = {}, store = store,
        )
        finder.restore()

        Await.until("only the rows of files that still exist are left") {
            runBlocking { store.load().toSet() } == kept.map { row(it, hasNotes = true) }.toSet()
        }
    }

    @Test
    fun rowsWrittenUnderOtherRulesAreDroppedOnLoad() = runBlocking {
        val file = File(directory, "book.pdf").apply { writeBytes(ByteArray(10)) }
        database.notesProbeEntryDao().upsertAll(
            listOf(row(file).copy(uri = keyOf(file) + "-old", rulesVersion = NotesProbe.RULES_VERSION - 1))
        )
        store.save(listOf(row(file).copy(rulesVersion = 0)))

        assertEquals(listOf(row(file)), store.load())
        assertEquals(listOf(row(file)), database.notesProbeEntryDao().findAll())
    }

    private companion object {
        const val DIRECTORY = "NOTES-STORE"
    }
}
