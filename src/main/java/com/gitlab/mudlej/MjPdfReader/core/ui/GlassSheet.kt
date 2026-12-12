// Written for H PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.os.Build
import android.view.View
import androidx.appcompat.content.res.AppCompatResources
import com.gitlab.mudlej.MjPdfReader.R
import com.google.android.material.bottomsheet.BottomSheetDialog

/** Gives a bottom sheet a translucent glass surface and blurs the screen behind it (Android 12+). */
object GlassSheet {
    fun apply(dialog: BottomSheetDialog) {
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.background =
            AppCompatResources.getDrawable(dialog.context, R.drawable.bg_glass_sheet)
        // Lighter dim so the screen behind the sheet stays visible through the glass.
        dialog.window?.setDimAmount(0.12f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            dialog.window?.setBackgroundBlurRadius(100)
        }
    }
}
