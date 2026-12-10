// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data.annotation

import android.graphics.RectF
import com.github.barteksc.pdfviewer.PDFView
import com.gitlab.mudlej.MjPdfReader.ui.reader.annotation.journalIndex
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class AnnotationEditJournalLineTest {
    @Test
    fun addingAnAnnotationPreservesEveryJournalField() {
        val edit = AnnotationEdit.Add(7, "group-a", listOf(rect(1f, 2f, 30f, 40f), rect(-2f, 5f, 8f, 9f)),
            -16711936, "selected text", "D:20261103091500Z", "Ada Lovelace")
        val decoded = roundTrip(edit, "add") as AnnotationEdit.Add

        assertEquals(7, decoded.page)
        assertEquals("group-a", decoded.group)
        assertEquals(-16711936, decoded.color)
        assertEquals("selected text", decoded.contents)
        assertEquals("D:20261103091500Z", decoded.createdDate)
        assertEquals("Ada Lovelace", decoded.author)
        assertEquals(2, decoded.rects.size)
        edit.rects.zip(decoded.rects).forEach { (expected, actual) -> assertRect(expected, actual) }
    }

    @Test
    fun addingAnUnderlineKeepsItsStyleThroughTheJournal() {
        val edit = AnnotationEdit.Add(2, "group-u", listOf(rect(1f, 2f, 30f, 40f)), 42, "text", underline = true)
        val decoded = roundTrip(edit, "add") as AnnotationEdit.Add

        assertTrue(decoded.underline)
        assertEquals("group-u", decoded.group)
        assertEquals(42, decoded.color)
        assertRect(edit.rects.single(), decoded.rects.single())
    }

    @Test
    fun aHighlightLineCarriesNoUnderlineKey() {
        val line = AnnotationEdit.Add(2, "group-h", listOf(rect(1f, 2f, 30f, 40f)), 42, "text").toJsonLine()

        assertFalse(JsonParser.parseString(line).asJsonObject.has("underline"))
        assertFalse((AnnotationEdit.fromJsonLine(line) as AnnotationEdit.Add).underline)
    }

    @Test
    fun addLinesWrittenBeforeUnderlinesDecodeAsHighlights() {
        val line = """{"op":"add","page":1,"group":"g","color":42,"contents":"c","rects":[[1,2,3,4]]}"""

        assertFalse((AnnotationEdit.fromJsonLine(line) as AnnotationEdit.Add).underline)
    }

    @Test
    fun settingTheStylePreservesTheGroupAndBothDirections() {
        val toUnderline = roundTrip(AnnotationEdit.SetStyle(4, "group-s", true), "setStyle") as AnnotationEdit.SetStyle
        val toHighlight = roundTrip(AnnotationEdit.SetStyle(4, "group-s", false), "setStyle") as AnnotationEdit.SetStyle

        assertEquals(4, toUnderline.page)
        assertEquals("group-s", toUnderline.group)
        assertTrue(toUnderline.underline)
        assertFalse(toHighlight.underline)
    }

    @Test
    fun aStyleLineWithoutItsStyleIsDiscarded() {
        assertNull(AnnotationEdit.fromJsonLine("""{"op":"setStyle","page":4,"group":"g"}"""))
    }

    @Test
    fun addLinesWrittenBeforeHighlightAuthorsDecodeWithNoAuthor() {
        val line = """{"op":"add","page":2,"group":"g","color":42,"contents":"text","rects":[[1,2,3,4]]}"""

        val edit = AnnotationEdit.fromJsonLine(line) as AnnotationEdit.Add

        assertNull(edit.author)
        assertFalse(AnnotationEdit.Add(2, "g", edit.rects, 42, "text").toJsonLine().contains("author"))
    }

    @Test
    fun recoloringPreservesTheTargetAndColor() {
        val decoded = roundTrip(AnnotationEdit.Recolor(8, "group-b", -65536), "recolor") as AnnotationEdit.Recolor

        assertEquals(8, decoded.page)
        assertEquals("group-b", decoded.group)
        assertEquals(-65536, decoded.color)
    }

    @Test
    fun settingANotePreservesItsModificationDateAndTarget() {
        val decoded = roundTrip(AnnotationEdit.SetNote(9, "group-c", "note text", "D:20261103100000Z"),
            "setNote") as AnnotationEdit.SetNote

        assertEquals(9, decoded.page)
        assertEquals("group-c", decoded.group)
        assertEquals("note text", decoded.note)
        assertEquals("D:20261103100000Z", decoded.modifiedDate)
    }

    @Test
    fun deletingPreservesThePageAndGroup() {
        val decoded = roundTrip(AnnotationEdit.Delete(10, "group-d"), "delete") as AnnotationEdit.Delete

        assertEquals(10, decoded.page)
        assertEquals("group-d", decoded.group)
    }

    @Test
    fun editsOnAHighlightFromAnotherAppKeepItsAnnotationIndexThroughTheJournal() {
        val foreign = PDFView.HighlightAnnotation(3, 6, "", null, "")
        val edits = listOf(
            AnnotationEdit.Recolor(3, foreign.groupKey, 42, foreign.journalIndex()),
            AnnotationEdit.SetNote(3, foreign.groupKey, "note", "D:20261115100000Z", foreign.journalIndex()),
            AnnotationEdit.Delete(3, foreign.groupKey, foreign.journalIndex()),
        )

        for (edit in edits) {
            assertEquals(edit, AnnotationEdit.fromJsonLine(edit.toJsonLine()))
        }
        assertEquals(6, (edits.first() as AnnotationEdit.Recolor).annotationIndex)
    }

    @Test
    fun journalLinesWrittenBeforeAnnotationIndexesStillDecode() {
        val lines = listOf(
            """{"op":"recolor","page":3,"group":"g","color":42}""",
            """{"op":"setNote","page":3,"group":"g","note":"text"}""",
            """{"op":"delete","page":3,"group":"g"}""",
        )

        val indexes = lines.map { line ->
            when (val edit = AnnotationEdit.fromJsonLine(line)) {
                is AnnotationEdit.Recolor -> edit.annotationIndex
                is AnnotationEdit.SetNote -> edit.annotationIndex
                is AnnotationEdit.Delete -> edit.annotationIndex
                else -> fail("not decoded: $line")
            }
        }
        assertEquals(List(3) { AnnotationEdit.NO_INDEX }, indexes)
    }

    @Test
    fun settingFieldTextPreservesItsIndexNameAndText() {
        val decoded = roundTrip(AnnotationEdit.SetFieldText(11, 4, "full name", "Reader"),
            "setFieldText") as AnnotationEdit.SetFieldText

        assertEquals(11, decoded.page)
        assertEquals(4, decoded.fieldIndex)
        assertEquals("full name", decoded.fieldName)
        assertEquals("Reader", decoded.text)
    }

    @Test
    fun settingFieldCheckedPreservesBothBooleanStates() {
        for (checked in listOf(true, false)) {
            val decoded = roundTrip(AnnotationEdit.SetFieldChecked(12, 5, "consent", checked),
                "setFieldChecked") as AnnotationEdit.SetFieldChecked

            assertEquals(12, decoded.page)
            assertEquals(5, decoded.fieldIndex)
            assertEquals("consent", decoded.fieldName)
            assertEquals(checked, decoded.checked)
        }
    }

    @Test
    fun addingASignaturePreservesItsRectangleAndSeparateStrokes() {
        val edit = AnnotationEdit.AddSignature(13, rect(2f, 3f, 80f, 90f),
            listOf(floatArrayOf(0.1f, 0.2f, 0.3f, 0.4f), floatArrayOf(0.7f, 0.8f)), -16777216, 2.5f)
        val decoded = roundTrip(edit, "addSignature") as AnnotationEdit.AddSignature

        assertEquals(13, decoded.page)
        assertRect(edit.rect, decoded.rect)
        assertEquals(2, decoded.strokes.size)
        edit.strokes.zip(decoded.strokes).forEach { (expected, actual) -> assertArrayEquals(expected, actual, 0f) }
        assertEquals(-16777216, decoded.color)
        assertEquals(2.5f, decoded.strokeWidth, 0f)
    }

    @Test
    fun noteLineSeparatorsStayInsideOneJournalLine() {
        val note = "first\nsecond\rthird\u2028fourth"
        val line = AnnotationEdit.SetNote(2, "group", note).toJsonLine()

        assertFalse(line.contains('\n'))
        assertFalse(line.contains('\r'))
        assertFalse(line.contains('\u2028'))
        assertEquals(note, (AnnotationEdit.fromJsonLine(line) as AnnotationEdit.SetNote).note)
    }

    @Test
    fun aTruncatedJournalLineIsDiscarded() {
        val complete = AnnotationEdit.Add(2, "group", listOf(rect(1f, 2f, 3f, 4f)), 42, "text").toJsonLine()

        assertNull(AnnotationEdit.fromJsonLine(complete.dropLast(3)))
    }

    @Test
    fun anUnknownOperationIsDiscarded() {
        assertNull(AnnotationEdit.fromJsonLine("""{"op":"futureOperation","page":4}"""))
    }

    @Test
    fun aMissingOrExplicitlyNullCreatedDateDecodesAsNull() {
        val fields = """"op":"add","page":2,"group":"g","color":42,"contents":"text","rects":[]"""
        for (line in listOf("{$fields}", "{$fields,\"created\":null}")) {
            val decoded = AnnotationEdit.fromJsonLine(line) as AnnotationEdit.Add
            assertNull(decoded.createdDate)
            assertEquals(2, decoded.page)
        }
    }

    @Test
    fun nanCoordinatesSurviveBothRectangleDecodersAndSignatureStrokes() {
        val add = AnnotationEdit.Add(3, "group", listOf(rect(Float.NaN, 2f, 3f, 4f)), 42, "text")
        val decodedAdd = roundTrip(add, "add") as AnnotationEdit.Add
        assertTrue(decodedAdd.rects.single().left.isNaN())
        assertRect(add.rects.single(), decodedAdd.rects.single())

        val signature = AnnotationEdit.AddSignature(4, rect(1f, Float.NaN, 3f, 4f),
            listOf(floatArrayOf(Float.NaN, 0.5f)), 43, 1f)
        val decodedSignature = roundTrip(signature, "addSignature") as AnnotationEdit.AddSignature
        assertTrue(decodedSignature.rect.top.isNaN())
        assertRect(signature.rect, decodedSignature.rect)
        assertTrue(decodedSignature.strokes.single()[0].isNaN())
        assertEquals(0.5f, decodedSignature.strokes.single()[1], 0f)
    }

    @Test
    fun addingAPageNotePreservesItsRectColorTextAndDate() {
        val edit = AnnotationEdit.AddNote(2, "note-a", rect(100f, 250f, 136f, 214f), -3722, "check this",
            "D:20261120075426")
        val decoded = roundTrip(edit, "addPageNote") as AnnotationEdit.AddNote

        assertEquals(2, decoded.page)
        assertEquals("note-a", decoded.group)
        assertRect(edit.rect, decoded.rect)
        assertEquals(-3722, decoded.color)
        assertEquals("check this", decoded.text)
        assertEquals("D:20261120075426", decoded.createdDate)
    }

    @Test
    fun pageNoteEditsKeepTheirTargetAndValues() {
        val edits = listOf(
            AnnotationEdit.MoveNote(4, "note-b", rect(10f, 60f, 50f, 20f)),
            AnnotationEdit.RecolorNote(4, "note-b", -10177034),
            AnnotationEdit.SetNoteText(4, "note-b", "new text", "D:20261120080000"),
            AnnotationEdit.DeleteNote(4, "note-b"),
        )
        val operations = listOf("movePageNote", "recolorPageNote", "setPageNoteText", "deletePageNote")

        edits.zip(operations).forEach { (edit, operation) ->
            val decoded = roundTrip(edit, operation)
            if (edit is AnnotationEdit.MoveNote) {
                val moved = decoded as AnnotationEdit.MoveNote
                assertEquals(edit.group, moved.group)
                assertRect(edit.rect, moved.rect)
            } else {
                assertEquals(edit, decoded)
            }
        }
    }

    @Test
    fun editsToAStickyNoteFromAnotherAppKeepItsAnnotationIndex() {
        val foreign = PDFView.PageNote(5, 3, "", rect(0f, 20f, 20f, 0f), null, -1, "text", "Reviewer", "", true)
        val edits = listOf(
            AnnotationEdit.RecolorNote(5, foreign.groupKey, 42, foreign.journalIndex()),
            AnnotationEdit.SetNoteText(5, foreign.groupKey, "edited", null, foreign.journalIndex()),
            AnnotationEdit.DeleteNote(5, foreign.groupKey, foreign.journalIndex()),
        )

        for (edit in edits) {
            assertEquals(edit, AnnotationEdit.fromJsonLine(edit.toJsonLine()))
        }
        val move = AnnotationEdit.MoveNote(5, foreign.groupKey, rect(1f, 2f, 3f, 4f), foreign.journalIndex())
        assertEquals(3, (AnnotationEdit.fromJsonLine(move.toJsonLine()) as AnnotationEdit.MoveNote).annotationIndex)
        assertEquals(3, (edits.first() as AnnotationEdit.RecolorNote).annotationIndex)
    }

    @Test
    fun editsToAStickyNoteAddedByTheAppTargetItsGroupNotAnIndex() {
        val own = PDFView.PageNote(5, 7, "note-c", null, null, -1, "", "", "", true)
        assertEquals(AnnotationEdit.NO_INDEX, own.journalIndex())
    }

    private fun roundTrip(edit: AnnotationEdit, operation: String): AnnotationEdit {
        val line = edit.toJsonLine()
        assertEquals(operation, JsonParser.parseString(line).asJsonObject.get("op").asString)
        return requireNotNull(AnnotationEdit.fromJsonLine(line))
    }

    private fun rect(left: Float, top: Float, right: Float, bottom: Float) = RectF().apply {
        this.left = left
        this.top = top
        this.right = right
        this.bottom = bottom
    }

    private fun assertRect(expected: RectF, actual: RectF) {
        assertEquals(expected.left, actual.left, 0f)
        assertEquals(expected.top, actual.top, 0f)
        assertEquals(expected.right, actual.right, 0f)
        assertEquals(expected.bottom, actual.bottom, 0f)
    }
}
