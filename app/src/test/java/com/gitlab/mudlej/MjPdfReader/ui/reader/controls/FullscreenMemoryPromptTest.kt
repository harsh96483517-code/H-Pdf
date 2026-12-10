// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.controls

import org.junit.Assert.assertEquals
import org.junit.Test

class FullscreenMemoryPromptTest {

    @Test
    fun englishNamesAreJoinedWithoutDirectionMarks() {
        assertEquals(
            "Restore Zoom Lock, Hide Margins?",
            restorePrompt("Restore %1\$s?", listOf("Zoom Lock", "Hide Margins"), ", ", rtl = false),
        )
    }

    @Test
    fun arabicNamesInAnArabicPromptNeedNoMarks() {
        assertEquals(
            "استعادة قفل التكبير، التمرير التلقائي؟",
            restorePrompt("استعادة %1\$s؟", listOf("قفل التكبير", "التمرير التلقائي"), "، ", rtl = true),
        )
    }

    @Test
    fun aLatinNameInsideAnArabicPromptIsIsolatedSoTheQuestionMarkStaysAtTheEnd() {
        assertEquals(
            "استعادة ‪Zoom Lock‬‏؟",
            restorePrompt("استعادة %1\$s؟", listOf("Zoom Lock"), "، ", rtl = true),
        )
    }

    @Test
    fun anArabicNameInsideAnEnglishPromptIsEmbeddedRightToLeft() {
        assertEquals(
            "Restore \u202Bالتمرير التلقائي\u202C\u200E?",
            restorePrompt("Restore %1\$s?", listOf("التمرير التلقائي"), ", ", rtl = false),
        )
    }
}
