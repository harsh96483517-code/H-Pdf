// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.content.Context
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ConfigurableAction

internal fun Context.actionAvailabilityNote(action: ConfigurableAction): String? {
    val noteRes = action.availabilityNoteRes ?: return null
    return getString(
        noteRes,
        getString(R.string.reading_mode_horizontal),
        getString(R.string.reading_mode_single_page),
    )
}
