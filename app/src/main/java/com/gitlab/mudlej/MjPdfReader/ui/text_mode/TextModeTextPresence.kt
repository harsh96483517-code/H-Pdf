// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

object TextModeTextPresence {

    suspend fun hasText(pageCount: Int, charCount: suspend (pageNumber: Int) -> Int?): Boolean? {
        if (pageCount <= 0) return null
        val sampled = DocumentTextProfileBuilder.samplePageIndexes(pageCount)
        val sampledSet = sampled.toSet()
        val order = sampled.asSequence() + (0 until pageCount).asSequence().filterNot(sampledSet::contains)
        var unknown = false
        for (pageIndex in order) {
            val count = charCount(pageIndex + 1)
            if (count == null) {
                unknown = true
            } else if (count > 0) {
                return true
            }
        }
        return if (unknown) null else false
    }
}
