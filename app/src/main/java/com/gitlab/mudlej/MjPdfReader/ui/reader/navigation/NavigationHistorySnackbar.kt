// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.navigation

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.databinding.SnackbarNavigationHistoryBinding
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar

class NavigationHistorySnackbar(
    private val root: View,
    private val history: ReaderHistoryManager,
    private val showList: () -> Unit,
) {

    private class Shown(
        val snackbar: Snackbar,
        val back: MaterialButton,
        val forward: MaterialButton,
    )

    private var shown: Shown? = null
    private var displaced = false

    fun show() {
        dismissAndStopReturning()
        if (!history.hasTrail()) {
            return
        }
        val snackbar = AppSnackbar.make(root, "", Snackbar.LENGTH_INDEFINITE)
        val layout = snackbar.view as ViewGroup
        for (index in 0 until layout.childCount) {
            layout.getChildAt(index).visibility = View.GONE
        }
        val row = SnackbarNavigationHistoryBinding.inflate(LayoutInflater.from(layout.context), layout, false)
        val back = row.historyBackButton
        val forward = row.historyForwardButton
        back.setOnClickListener { history.goBack() }
        forward.setOnClickListener { history.goForward() }
        row.historyListButton.setOnClickListener {
            dismissAndStopReturning()
            showList()
        }
        row.historyCloseButton.setOnClickListener { dismissAndStopReturning() }
        layout.addView(row.root)
        snackbar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                if (shown?.snackbar !== transientBottomBar) {
                    return
                }
                shown = null
                if (event == DISMISS_EVENT_CONSECUTIVE) {
                    displaced = true
                } else {
                    AppSnackbar.setReturningBar(root, null)
                }
            }
        })
        shown = Shown(snackbar, back, forward)
        AppSnackbar.setReturningBar(root, ::bringBack)
        refresh()
        snackbar.show()
    }

    fun refresh() {
        if (!history.hasTrail()) {
            dismissAndStopReturning()
            return
        }
        val current = shown ?: return
        current.back.isEnabled = history.canGoBack()
        current.forward.isEnabled = history.canGoForward()
    }

    private fun dismissAndStopReturning() {
        val current = shown
        shown = null
        displaced = false
        AppSnackbar.setReturningBar(root, null)
        current?.snackbar?.dismiss()
    }

    private fun bringBack() {
        if (displaced && root.isAttachedToWindow && history.hasTrail()) {
            show()
        }
    }
}
