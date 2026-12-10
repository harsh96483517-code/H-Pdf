// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.gitlab.mudlej.MjPdfReader.R
import com.google.android.material.snackbar.Snackbar

object AppSnackbar {

    fun interface ReturningBar {
        fun bringBack()
    }

    fun make(view: View, @StringRes resId: Int, duration: Int): Snackbar {
        return make(view, view.resources.getText(resId), duration)
    }

    fun make(view: View, text: CharSequence, duration: Int): Snackbar {
        return make(view.context, view, text, duration)
    }

    fun make(view: View, text: CharSequence, duration: Int, @StyleRes themeOverlay: Int): Snackbar {
        return make(ContextThemeWrapper(view.context, themeOverlay), view, text, duration)
    }

    private fun make(context: Context, view: View, text: CharSequence, duration: Int): Snackbar {
        return Snackbar.make(context, view, text, duration).also {
            placeAboveSystemBars(it, view)
            bringBackReturningBarAfter(it, view)
        }
    }

    fun setReturningBar(anchor: View, bar: ReturningBar?) {
        anchor.rootView.setTag(R.id.app_snackbar_returning_bar, bar)
    }

    fun setBottomAnchor(root: View, bottomAnchor: View?) {
        root.setTag(R.id.app_snackbar_bottom_anchor, bottomAnchor)
    }

    private fun bottomAnchorOverlap(anchor: View): Int? {
        val bottomAnchor = findBottomAnchor(anchor)?.takeIf { it.isShown && it.height > 0 } ?: return null
        val parent = findSnackbarParent(anchor) ?: return null
        val parentLocation = IntArray(2)
        parent.getLocationInWindow(parentLocation)
        val anchorLocation = IntArray(2)
        bottomAnchor.getLocationInWindow(anchorLocation)
        return (parentLocation[1] + parent.height - anchorLocation[1]).coerceAtLeast(0)
    }

    private fun findBottomAnchor(view: View): View? {
        var current: View? = view
        while (current != null) {
            (current.getTag(R.id.app_snackbar_bottom_anchor) as? View)?.let { return it }
            current = current.parent as? View
        }
        return null
    }

    private fun bringBackReturningBarAfter(snackbar: Snackbar, anchor: View) {
        val bar = anchor.rootView.getTag(R.id.app_snackbar_returning_bar) as? ReturningBar ?: return
        snackbar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                if (event != DISMISS_EVENT_CONSECUTIVE) {
                    bar.bringBack()
                }
            }
        })
    }

    private fun placeAboveSystemBars(snackbar: Snackbar, anchor: View) {
        val view = snackbar.view
        val resources = view.resources
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets -> insets }
        (view.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
            val margin = resources.getDimensionPixelSize(R.dimen.snackbar_margin)
            val bottomOverlap = bottomAnchorOverlap(anchor) ?: systemBarOverlap(anchor)
            params.setMargins(margin, margin, margin, margin + bottomOverlap)
            view.layoutParams = params
        }
        val extraVerticalPadding = resources.getDimensionPixelSize(R.dimen.snackbar_extra_padding_vertical)
        view.setPadding(
            view.paddingLeft,
            view.paddingTop + extraVerticalPadding,
            view.paddingRight,
            view.paddingBottom + extraVerticalPadding,
        )
    }

    private fun systemBarOverlap(anchor: View): Int {
        val parent = findSnackbarParent(anchor) ?: return 0
        if (parent.height == 0) {
            return 0
        }
        val insets = ViewCompat.getRootWindowInsets(parent) ?: return 0
        val barBottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
        if (barBottom == 0) {
            return 0
        }
        val location = IntArray(2)
        parent.getLocationInWindow(location)
        val gapBelowParent = (parent.rootView.height - location[1] - parent.height).coerceAtLeast(0)
        return (barBottom - gapBelowParent).coerceAtLeast(0)
    }

    private fun findSnackbarParent(view: View): View? {
        var current: View? = view
        var fallback: View? = null
        while (current != null) {
            if (current is CoordinatorLayout) {
                return current
            }
            if (current is FrameLayout) {
                if (current.id == android.R.id.content) {
                    return current
                }
                fallback = current
            }
            current = current.parent as? View
        }
        return fallback
    }
}
