// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data.annotation

import android.graphics.RectF
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingAnnotationChangesTest {
    private val changes = PendingAnnotationChanges()

    @Test
    fun nothingIsPendingBeforeAnyEdit() {
        assertTrue(changes.isEmpty)
    }

    @Test
    fun aHighlightAddedAndDeletedLeavesNothingPending() {
        changes.record(highlight(3, "a"))
        assertFalse(changes.isEmpty)

        changes.record(AnnotationEdit.Delete(3, "a"))

        assertTrue(changes.isEmpty)
    }

    @Test
    fun editsToAHighlightAddedHereGoWithItsDeletion() {
        changes.record(highlight(3, "a"))
        changes.record(AnnotationEdit.Recolor(3, "a", 7))
        changes.record(AnnotationEdit.SetNote(3, "a", "a note"))
        changes.record(AnnotationEdit.SetStyle(3, "a", underline = true))
        changes.record(AnnotationEdit.Delete(3, "a"))

        assertTrue(changes.isEmpty)
    }

    @Test
    fun aNoteAddedMovedRecoloredEditedAndDeletedLeavesNothingPending() {
        changes.record(AnnotationEdit.AddNote(1, "n", RectF(), 5, "text"))
        changes.record(AnnotationEdit.MoveNote(1, "n", RectF()))
        changes.record(AnnotationEdit.RecolorNote(1, "n", 9))
        changes.record(AnnotationEdit.SetNoteText(1, "n", "other"))
        assertFalse(changes.isEmpty)

        changes.record(AnnotationEdit.DeleteNote(1, "n"))

        assertTrue(changes.isEmpty)
    }

    @Test
    fun deletingOneOfTwoAddedHighlightsKeepsTheOtherPending() {
        changes.record(highlight(3, "a"))
        changes.record(highlight(3, "b"))
        changes.record(AnnotationEdit.Delete(3, "a"))

        assertFalse(changes.isEmpty)
    }

    @Test
    fun deletingAHighlightThatWasInTheFileStaysPending() {
        changes.record(AnnotationEdit.Delete(3, "from-file"))

        assertFalse(changes.isEmpty)
    }

    @Test
    fun changingAHighlightThatWasInTheFileStaysPendingAfterALaterAddAndDelete() {
        changes.record(AnnotationEdit.Recolor(3, "from-file", 7))
        changes.record(highlight(3, "a"))
        changes.record(AnnotationEdit.Delete(3, "a"))

        assertFalse(changes.isEmpty)
    }

    @Test
    fun aDeleteByIndexNeverCancelsAnAddedHighlight() {
        changes.record(highlight(3, "a"))
        changes.record(AnnotationEdit.Delete(3, "a", annotationIndex = 2))

        assertFalse(changes.isEmpty)
    }

    @Test
    fun aNoteDeletionDoesNotCancelAHighlightOfTheSameGroup() {
        changes.record(highlight(3, "a"))
        changes.record(AnnotationEdit.DeleteNote(3, "a"))
        changes.record(AnnotationEdit.Delete(3, "a"))

        assertFalse(changes.isEmpty)
    }

    @Test
    fun aSignatureOrAFormFieldStaysPending() {
        changes.record(AnnotationEdit.SetFieldChecked(0, 1, "agree", true))
        assertFalse(changes.isEmpty)

        changes.reset()
        changes.record(AnnotationEdit.AddSignature(0, RectF(), emptyList(), 1, 2f))
        assertFalse(changes.isEmpty)
    }

    @Test
    fun unknownEarlierChangesStayPendingUntilReset() {
        changes.markUnknown()
        changes.record(highlight(3, "a"))
        changes.record(AnnotationEdit.Delete(3, "a"))
        assertFalse(changes.isEmpty)

        changes.reset()

        assertTrue(changes.isEmpty)
    }

    private fun highlight(page: Int, group: String) =
        AnnotationEdit.Add(page, group, emptyList(), 1, "text")
}
