// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NotesPrefilterTest {
    @get:Rule val files = TemporaryFolder()

    private fun rulesOut(text: String): Boolean {
        val data = text.toByteArray(Charsets.ISO_8859_1)
        return NotesPrefilter.rulesOutNotes(data, data.size)
    }

    private val page = "%PDF-1.4\n3 0 obj\n<< /Type /Page /Parent 2 0 R /Contents 4 0 R >>\nendobj\n"

    @Test fun aFileWithNoAnnotationListAndNoObjectStreamIsRuledOut() {
        assertTrue(rulesOut(page))
        assertTrue(rulesOut("$page 9 0 obj << /Type /Annot /Subtype /Highlight >> endobj"))
        assertTrue(rulesOut(""))
    }

    @Test fun anAnnotationListIsNeverRuledOut() {
        assertFalse(rulesOut("$page<< /Type /Page /Annots [5 0 R] >>"))
        assertFalse(rulesOut("$page<</Type/Page/Annots[5 0 R]>>"))
        assertFalse(rulesOut("$page<< /Annots 6 0 R >>"))
        assertFalse(rulesOut("/Annots"))
    }

    @Test fun anObjectStreamIsNeverRuledOut() {
        assertFalse(rulesOut("$page 7 0 obj << /Type /ObjStm /N 3 /First 20 /Length 90 >> stream"))
        assertFalse(rulesOut("$page<</Type/ObjStm/N 3>>"))
    }

    @Test fun namesWrittenWithHexEscapesAreRecognised() {
        assertFalse(rulesOut("$page<< /A#6Enots [5 0 R] >>"))
        assertFalse(rulesOut("$page<< /#41#6e#6E#6f#74#73 [5 0 R] >>"))
        assertFalse(rulesOut("$page<< /Type /#4FbjStm >>"))
        assertFalse(rulesOut("$page<< /Annot#73 [5 0 R] >>"))
    }

    @Test fun otherNamesAreNotMistakenForThem() {
        assertTrue(rulesOut("$page<< /Annot 1 /Anno#74 2 /Objstm 3 /annots 4 /A#6Fnots 5 >>"))
        assertTrue(rulesOut("$page<< /Annot#7"))
    }

    @Test fun anEscapeAtTheVeryEndOfTheFileIsStillRead() {
        assertFalse(rulesOut("$page<< /Annot#73"))
        assertFalse(rulesOut("$page<< /ObjSt#6D"))
        assertFalse(rulesOut("/#41nnots"))
    }

    @Test fun everySpellingOfTheTwoNamesIsRecognisedAnywhere() {
        val random = java.util.Random(23)
        val filler = "abc xyz 019 <<>> [] () \n".toCharArray()
        fun noise(length: Int) = String(CharArray(length) { filler[random.nextInt(filler.size)] })
        fun spelled(name: String) = name.map { char ->
            if (random.nextBoolean()) char.toString() else {
                val hex = Integer.toHexString(char.code)
                "#" + if (random.nextBoolean()) hex.uppercase() else hex
            }
        }.joinToString("")
        repeat(400) {
            for (name in listOf("Annots", "ObjStm")) {
                val before = noise(random.nextInt(40))
                val after = if (random.nextInt(3) == 0) "" else noise(random.nextInt(40))
                val text = "$before/${spelled(name)}$after"
                assertFalse(text, rulesOut(text))
            }
            assertTrue(rulesOut(noise(random.nextInt(200))))
        }
    }

    @Test fun aNameOneLetterOffIsRuledOut() {
        for (name in listOf("Annots", "ObjStm")) {
            for (index in name.indices) {
                val changed = name.replaceRange(index, index + 1, "~")
                assertTrue(changed, rulesOut("<< /$changed 1 0 R >>"))
            }
        }
    }

    @Test fun onlySmallFilesAreRead() {
        val small = files.newFile("small.pdf").apply { writeText(page) }
        val listed = files.newFile("listed.pdf").apply { writeText("$page<< /Annots [5 0 R] >>") }
        val large = files.newFile("large.pdf").apply { writeBytes(ByteArray(NotesPrefilter.MAX_BYTES + 1) { 'x'.code.toByte() }) }
        val atLimit = files.newFile("limit.pdf").apply { writeBytes(ByteArray(NotesPrefilter.MAX_BYTES) { 'x'.code.toByte() }) }
        val empty = files.newFile("empty.pdf")

        assertTrue(NotesPrefilter.rulesOutNotes(small))
        assertFalse(NotesPrefilter.rulesOutNotes(listed))
        assertFalse(NotesPrefilter.rulesOutNotes(large))
        assertTrue(NotesPrefilter.rulesOutNotes(atLimit))
        assertFalse(NotesPrefilter.rulesOutNotes(empty))
        assertFalse(NotesPrefilter.rulesOutNotes(java.io.File(files.root, "absent.pdf")))
    }
}
