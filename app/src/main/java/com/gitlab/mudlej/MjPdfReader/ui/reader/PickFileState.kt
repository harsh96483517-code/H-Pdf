// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader

import androidx.core.view.isVisible
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityMainBinding

internal fun ActivityMainBinding.showPickFileState(visible: Boolean) {
    pickFileState.isVisible = visible
    pickFileButton.isVisible = visible
}
