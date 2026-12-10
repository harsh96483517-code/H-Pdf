// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.navigation

import android.widget.TextView
import androidx.core.widget.TextViewCompat
import com.gitlab.mudlej.MjPdfReader.R
import com.google.android.material.snackbar.Snackbar

internal fun Snackbar.actionMessage(onClick: () -> Unit): TextView {
    val message = view.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)
    message.styleAsSnackbarAction(onClick)
    return message
}

internal fun TextView.styleAsSnackbarAction(onClick: () -> Unit) {
    TextViewCompat.setTextAppearance(this, R.style.TextAppearance_App_Reader_SnackbarAction)
    setBackgroundResource(R.drawable.bg_reader_snackbar_action)
    setOnClickListener { onClick() }
}
