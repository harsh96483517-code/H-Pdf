// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.input

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageKeyStepTest {

    @Test
    fun pageDownGoesToTheNextPage() {
        assertEquals(1, pageKeyStep(KeyEvent.KEYCODE_PAGE_DOWN))
    }

    @Test
    fun pageUpGoesToThePreviousPage() {
        assertEquals(-1, pageKeyStep(KeyEvent.KEYCODE_PAGE_UP))
    }

    @Test
    fun otherKeysAreLeftAlone() {
        assertNull(pageKeyStep(KeyEvent.KEYCODE_SPACE))
        assertNull(pageKeyStep(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertNull(pageKeyStep(KeyEvent.KEYCODE_BACK))
    }
}
