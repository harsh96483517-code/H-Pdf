// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.content.ActivityNotFoundException
import androidx.activity.result.ActivityResultLauncher

fun <I> ActivityResultLauncher<I>.launchPicker(input: I, onMissing: () -> Unit): Boolean {
    return try {
        launch(input)
        true
    } catch (e: ActivityNotFoundException) {
        onMissing()
        false
    }
}
