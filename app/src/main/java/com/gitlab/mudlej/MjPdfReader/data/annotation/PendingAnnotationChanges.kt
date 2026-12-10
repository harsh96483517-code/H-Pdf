// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data.annotation

class PendingAnnotationChanges {

    private data class Created(val page: Int, val group: String, val note: Boolean)

    private val created = mutableSetOf<Created>()
    private var otherChanges = 0

    val isEmpty: Boolean
        get() = created.isEmpty() && otherChanges == 0

    fun record(edit: AnnotationEdit) {
        when (edit) {
            is AnnotationEdit.Add -> create(edit.page, edit.group, note = false)
            is AnnotationEdit.AddNote -> create(edit.page, edit.group, note = true)
            is AnnotationEdit.Delete -> remove(edit.page, edit.group, edit.annotationIndex, note = false)
            is AnnotationEdit.DeleteNote -> remove(edit.page, edit.group, edit.annotationIndex, note = true)
            is AnnotationEdit.Recolor -> change(edit.page, edit.group, edit.annotationIndex, note = false)
            is AnnotationEdit.SetNote -> change(edit.page, edit.group, edit.annotationIndex, note = false)
            is AnnotationEdit.SetStyle -> change(edit.page, edit.group, AnnotationEdit.NO_INDEX, note = false)
            is AnnotationEdit.MoveNote -> change(edit.page, edit.group, edit.annotationIndex, note = true)
            is AnnotationEdit.RecolorNote -> change(edit.page, edit.group, edit.annotationIndex, note = true)
            is AnnotationEdit.SetNoteText -> change(edit.page, edit.group, edit.annotationIndex, note = true)
            is AnnotationEdit.SetFieldText,
            is AnnotationEdit.SetFieldChecked,
            is AnnotationEdit.AddSignature -> otherChanges++
        }
    }

    fun markUnknown() {
        otherChanges++
    }

    fun reset() {
        created.clear()
        otherChanges = 0
    }

    private fun create(page: Int, group: String, note: Boolean) {
        if (group.isEmpty() || !created.add(Created(page, group, note))) {
            otherChanges++
        }
    }

    private fun remove(page: Int, group: String, annotationIndex: Int, note: Boolean) {
        if (!isCreatedHere(page, group, annotationIndex, note) || !created.remove(Created(page, group, note))) {
            otherChanges++
        }
    }

    private fun change(page: Int, group: String, annotationIndex: Int, note: Boolean) {
        if (!isCreatedHere(page, group, annotationIndex, note)) {
            otherChanges++
        }
    }

    private fun isCreatedHere(page: Int, group: String, annotationIndex: Int, note: Boolean): Boolean =
        annotationIndex == AnnotationEdit.NO_INDEX && Created(page, group, note) in created
}
