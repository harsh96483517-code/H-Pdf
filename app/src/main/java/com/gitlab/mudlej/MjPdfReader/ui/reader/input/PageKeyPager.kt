// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.input

import android.view.KeyEvent
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityMainBinding
import com.gitlab.mudlej.MjPdfReader.ui.reader.DocumentState

class PageKeyPager(
    private val binding: ActivityMainBinding,
    private val pdf: DocumentState,
) {

    fun handleKeyDown(keyCode: Int): Boolean {
        val delta = pageKeyStep(keyCode) ?: return false
        binding.pdfView.jumpTo(binding.pdfView.getPageAfterRowStep(pdf.pageNumber, delta))
        return true
    }
}

internal fun pageKeyStep(keyCode: Int): Int? = when (keyCode) {
    KeyEvent.KEYCODE_PAGE_DOWN -> 1
    KeyEvent.KEYCODE_PAGE_UP -> -1
    else -> null
}
