// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.navigation

import android.view.View
import android.view.ViewGroup
import androidx.core.view.children
import com.google.android.material.snackbar.Snackbar

internal fun Snackbar.replaceContent(content: View) {
    val bar = view as ViewGroup
    bar.findViewById<View>(com.google.android.material.R.id.snackbar_text)?.id = View.NO_ID
    bar.findViewById<View>(com.google.android.material.R.id.snackbar_action)?.id = View.NO_ID
    bar.children.forEach { it.visibility = View.GONE }
    bar.addView(content)
}
