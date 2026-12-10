// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Test

class NotesProbeCleanupTest {
    @Test fun aNotesCleanupThatFailsIsReportedToItsCaller() {
        val repository = PdfRepository(AppDatabase_Impl())

        assertThrows(Exception::class.java) { runBlocking { repository.clearNotesProbes() } }
    }
}
