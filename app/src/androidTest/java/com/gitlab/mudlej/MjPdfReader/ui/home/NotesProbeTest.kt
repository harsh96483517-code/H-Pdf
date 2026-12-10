// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.Fixtures
import com.shockwave.pdfium.PdfDocument
import com.shockwave.pdfium.PdfiumCore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotesProbeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val pdfium = PdfiumCore(context)
    private val probe = NotesProbe(context)

    private fun probe(name: String, password: String? = null) =
        probe.probe(Uri.fromFile(Fixtures.requireSeededFixture(name)), password)

    private fun firstNotedPageByListing(file: File, password: String?): Int {
        val document = pdfium.newDocument(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), password)
        try {
            for (page in 0 until pdfium.getPageCount(document)) {
                if (pageListsANote(document, page)) return page
            }
            return -1
        } finally {
            pdfium.closeDocument(document)
        }
    }

    private fun pageListsANote(document: PdfDocument, page: Int): Boolean {
        if (runCatching { pdfium.openPage(document, page) }.isFailure) return false
        return try {
            val groups = mutableSetOf<String>()
            val listed = pdfium.getHighlightAnnotations(document, page)
                .filter { it.groupKey.isEmpty() || groups.add(it.groupKey) }
            listed.any { it.note.isNotBlank() } || pdfium.getPageNotes(document, page).any { it.text.isNotBlank() }
        } finally {
            runCatching { pdfium.closePage(document, page) }
        }
    }

    @Test
    fun filesWithANoteAreFoundAtTheirFirstNotedPage() {
        assertEquals(NotesProbe.Result(true, 1), probe("highlights_mj_authored.pdf"))
        assertEquals(NotesProbe.Result(true, 1), probe("highlights-scanned.pdf"))
        assertEquals(true, probe("highlights.pdf")?.hasNotes)
        assertEquals(true, probe("many-highlights.pdf")?.hasNotes)
        assertEquals(true, probe("notes-foreign.pdf")?.hasNotes)
    }

    @Test
    fun filesWithoutANoteAreReadToTheirLastPage() {
        assertEquals(NotesProbe.Result(false, 3), probe("highlights-plain.pdf"))
        assertEquals(NotesProbe.Result(false, 3), probe("highlights-none.pdf"))
        assertEquals(NotesProbe.Result(false, 500), probe("perf-500p.pdf"))
    }

    @Test
    fun aLockedFileNeedsItsPassword() {
        assertNull(probe("highlights-locked.pdf"))
        assertEquals(true, probe("highlights-locked.pdf", "letmein")?.hasNotes)
    }

    @Test
    fun aBrokenFileHasNoResult() {
        assertNull(probe("empty.pdf"))
    }

    @Test
    fun thePrefilterNeverRulesOutAFileThatListsANote() {
        Fixtures.ensureAllFilesAccess()
        val seeded = Fixtures.seededRoot.walkTopDown().filter { it.isFile && it.name.endsWith(".pdf") }.toList()
        val ruledOut = seeded.filter { NotesPrefilter.rulesOutNotes(it) }
        val wronglyRuledOut = ruledOut.filter { file ->
            listOf(null, "letmein").any { password ->
                runCatching { firstNotedPageByListing(file, password) }.getOrDefault(-1) >= 0
            }
        }

        assertEquals(emptyList<File>(), wronglyRuledOut)
        assertTrue("the prefilter rules out some of the ${seeded.size} seeded PDFs", ruledOut.size >= 3)
        assertTrue(NotesPrefilter.rulesOutNotes(Fixtures.requireSeededFixture("alpha.pdf")))
        assertFalse(NotesPrefilter.rulesOutNotes(Fixtures.requireSeededFixture("highlights-scanned.pdf")))
        assertEquals(NotesProbe.Result(false, 0, ruledOut = true), probe("alpha.pdf"))
    }

    @Test
    fun notesHiddenFromAPlainByteSearchAreStillFound() {
        for (name in listOf("notes-object-stream.pdf", "notes-escaped-key.pdf")) {
            val file = Fixtures.requireSeededFixture(name)
            assertFalse("$name holds the literal annotation list key", String(file.readBytes(), Charsets.ISO_8859_1).contains("/Annots"))
            assertFalse(name, NotesPrefilter.rulesOutNotes(file))
            assertEquals(name, 0, firstNotedPageByListing(file, null))
            assertEquals(name, NotesProbe.Result(true, 1), probe(name))
        }
    }

    @Test
    fun aSmallLockedFileIsNotRuledOutAndNeedsItsPassword() {
        val file = Fixtures.requireSeededFixture("notes-locked-small.pdf")
        assertTrue(file.length() <= NotesPrefilter.MAX_BYTES)
        assertFalse(NotesPrefilter.rulesOutNotes(file))
        assertNull(probe("notes-locked-small.pdf"))
        assertEquals(NotesProbe.Result(true, 1), probe("notes-locked-small.pdf", "letmein"))
    }

    @Test
    fun aNoteOfOnlyWhiteSpaceOrOnALaterLineOfAGroupDoesNotCount() {
        for (name in listOf("notes-blank.pdf", "notes-second-line.pdf")) {
            val file = Fixtures.requireSeededFixture(name)
            assertEquals(name, -1, firstNotedPageByListing(file, null))
            assertEquals(name, NotesProbe.Result(false, 1), probe(name))
        }
        val second = Fixtures.requireSeededFixture("notes-second-line.pdf")
        val document = pdfium.newDocument(ParcelFileDescriptor.open(second, ParcelFileDescriptor.MODE_READ_ONLY), null)
        try {
            pdfium.openPage(document, 0)
            assertEquals(listOf(false, true), pdfium.getHighlightAnnotations(document, 0).map { it.note.isNotBlank() })
        } finally {
            pdfium.closeDocument(document)
        }
    }

    @Test
    fun thePagesAreReadWithoutTheirContent() {
        assertTrue("libmodpdfium.so lacks FPDF_LoadPageWithoutContent", probe.readsNotesWithoutPageContent())
    }

    @Test
    fun theFirstNotedPageMatchesTheNotesEachPageLists() {
        val fixtures = listOf(
            "highlights.pdf", "highlights_mj_authored.pdf", "highlights-scanned.pdf", "highlights-plain.pdf",
            "highlights-none.pdf", "highlights-arabic.pdf", "highlights-huge.pdf", "highlights-long-quote.pdf",
            "highlights-mixed-quote.pdf", "many-highlights.pdf", "notes-foreign.pdf", "forms.pdf", "TLCL-25.12A.pdf",
            "notes-object-stream.pdf", "notes-escaped-key.pdf", "notes-blank.pdf", "notes-second-line.pdf",
        )
        for (name in fixtures) {
            val file = Fixtures.requireSeededFixture(name)
            val listed = firstNotedPageByListing(file, null)
            val probed = probe(name)
            assertEquals(name, listed >= 0, probed?.hasNotes)
            if (listed >= 0) assertEquals(name, listed + 1, probed?.pagesRead)
        }
        assertEquals(
            firstNotedPageByListing(Fixtures.requireSeededFixture("highlights-locked.pdf"), "letmein") + 1,
            probe("highlights-locked.pdf", "letmein")?.pagesRead,
        )
    }
}
