// Written for H PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.view.View
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * Gives a bottom sheet a Liquid Glass surface and blurs the screen behind it (Android 12+, when the
 * device allows window blur). Surface, blur strength and the on/off switch come from Settings >
 * Liquid Glass, and the sheet fades its content in unless animations are turned off.
 */
object GlassSheet {
    fun apply(dialog: BottomSheetDialog) {
        val context = dialog.context
        val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        sheet?.background = GlassStyle.surface(context, 28f, 28f, 0f, 0f)
        GlassStyle.blurWindow(dialog.window, context)
        ImmersiveBars.apply(context, dialog.window)
        if (sheet != null && GlassMotion.enabled(context)) {
            sheet.alpha = 0f
            sheet.animate()
                .alpha(1f)
                .setDuration(GlassMotion.duration(context, GlassMotion.POPUP_IN))
                .setInterpolator(GlassMotion.enter)
                .start()
        }
    }
}
