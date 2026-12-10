// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.app.Activity
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.gitlab.mudlej.MjPdfReader.R
import com.google.android.material.bottomsheet.BottomSheetDialog

fun BottomSheetDialog.keepBelowStatusBar(activity: Activity, onHostResized: () -> Unit = {}) {
    val hostDecor = activity.window.decorView
    val topGap = activity.resources.getDimensionPixelSize(R.dimen.sheet_top_gap)

    fun applyMaxHeight() {
        val insets = ViewCompat.getRootWindowInsets(hostDecor)
        val statusBarHeight = maxOf(
            insets?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())?.top ?: 0,
            insets?.getInsets(WindowInsetsCompat.Type.displayCutout())?.top ?: 0,
        )
        behavior.maxHeight = hostDecor.height - statusBarHeight - topGap
    }

    val resizeListener = View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
        if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
            applyMaxHeight()
            onHostResized()
        }
    }

    applyMaxHeight()
    hostDecor.addOnLayoutChangeListener(resizeListener)
    window?.decorView?.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) = Unit

        override fun onViewDetachedFromWindow(view: View) {
            hostDecor.removeOnLayoutChangeListener(resizeListener)
        }
    })
}
