// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data.annotation

class EditedPages {

    private val lastEditByPage = mutableMapOf<Int, Long>()
    private var sequence = 0L
    private var unknownSince = NONE

    @Synchronized
    fun record(edit: AnnotationEdit) {
        sequence++
        when (edit) {
            is AnnotationEdit.SetFieldText,
            is AnnotationEdit.SetFieldChecked -> unknownSince = sequence
            else -> lastEditByPage[edit.page] = sequence
        }
    }

    @Synchronized
    fun markUnknown() {
        sequence++
        unknownSince = sequence
    }

    @Synchronized
    fun mark(): Long = sequence

    @Synchronized
    fun takeSaved(mark: Long): Set<Int>? {
        val pages = if (unknownSince == NONE) lastEditByPage.keys.toSet() else null
        lastEditByPage.entries.removeAll { it.value <= mark }
        if (unknownSince <= mark) {
            unknownSince = NONE
        }
        return pages
    }

    @Synchronized
    fun reset() {
        sequence++
        lastEditByPage.clear()
        unknownSince = NONE
    }

    private companion object {
        const val NONE = Long.MAX_VALUE
    }
}
