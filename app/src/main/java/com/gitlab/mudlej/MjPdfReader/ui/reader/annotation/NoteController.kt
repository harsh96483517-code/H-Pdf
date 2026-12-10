// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.annotation

import android.app.Activity
import android.graphics.RectF
import com.github.barteksc.pdfviewer.PDFView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.io.pdfDateNow
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.data.annotation.AnnotationEdit
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityMainBinding
import com.google.android.material.snackbar.Snackbar
import java.util.UUID

class NoteController(
    private val activity: Activity,
    private val binding: ActivityMainBinding,
    private val onAnnotationEdit: (AnnotationEdit) -> Unit,
    private val canEditDocument: () -> Boolean,
    private val getNoteColor: () -> Int,
) {
    private val pdfView get() = binding.pdfView

    fun startAddNote(onAdded: (PDFView.PageNote) -> Unit) {
        if (!canEditDocument()) {
            return
        }
        showNoteDialog(
            activity,
            NoteDialogRequest(R.string.add_note, "", onSave = { text ->
                if (text.isNotBlank()) {
                    addNote(text)?.let(onAdded)
                }
            }),
        )
    }

    private fun addNote(text: String): PDFView.PageNote? {
        if (!canEditDocument()) {
            return null
        }
        val page = IntArray(1)
        val rect = pdfView.noteRectAtViewCenter(page, NOTE_PAGE_FRACTION, NOTE_MIN_SIZE, NOTE_MAX_SIZE)
        val group = UUID.randomUUID().toString()
        val date = pdfDateNow()
        val color = getNoteColor()
        if (rect == null || !pdfView.addNote(page[0], rect, color, text, group, date)) {
            showFailure()
            return null
        }
        onAnnotationEdit(AnnotationEdit.AddNote(page[0], group, RectF(rect), color, text, date))
        AppSnackbar.make(binding.root, R.string.note_placed_hint, Snackbar.LENGTH_SHORT).show()
        return PDFView.PageNote(page[0], AnnotationEdit.NO_INDEX, group, rect, null, color, text, "", date, true, true)
    }

    fun move(note: PDFView.PageNote, rect: RectF): Boolean {
        if (!note.editable || !canEditDocument()) {
            return false
        }
        if (!pdfView.setNoteRect(note, rect)) {
            showFailure()
            return false
        }
        onAnnotationEdit(AnnotationEdit.MoveNote(note.pageIndex, note.groupKey, RectF(rect), note.journalIndex()))
        return true
    }

    fun recolor(note: PDFView.PageNote, color: Int): PDFView.PageNote? {
        if (!note.editable || !canEditDocument()) {
            return null
        }
        if (!pdfView.setNoteColor(note, color)) {
            showFailure()
            return null
        }
        onAnnotationEdit(AnnotationEdit.RecolorNote(note.pageIndex, note.groupKey, color, note.journalIndex()))
        return note.withColor(color)
    }

    fun setText(note: PDFView.PageNote, text: String): PDFView.PageNote? {
        if (!note.editable || text == note.text || !canEditDocument()) {
            return null
        }
        val date = pdfDateNow()
        if (!pdfView.setNoteText(note, text, date)) {
            showFailure()
            return null
        }
        onAnnotationEdit(AnnotationEdit.SetNoteText(note.pageIndex, note.groupKey, text, date, note.journalIndex()))
        return note.withText(text, date)
    }

    fun delete(note: PDFView.PageNote): Boolean {
        if (!note.editable || !canEditDocument()) {
            return false
        }
        if (!pdfView.removeNote(note)) {
            showFailure()
            return false
        }
        onAnnotationEdit(AnnotationEdit.DeleteNote(note.pageIndex, note.groupKey, note.journalIndex()))
        return true
    }

    private fun showFailure() {
        AppSnackbar.make(binding.root, R.string.note_failed, Snackbar.LENGTH_SHORT).show()
    }

    private companion object {
        const val NOTE_PAGE_FRACTION = 0.06f
        const val NOTE_MIN_SIZE = 20f
        const val NOTE_MAX_SIZE = 40f
    }
}

internal fun PDFView.PageNote.journalIndex(): Int =
    if (groupKey.isEmpty()) annotationIndex else AnnotationEdit.NO_INDEX
