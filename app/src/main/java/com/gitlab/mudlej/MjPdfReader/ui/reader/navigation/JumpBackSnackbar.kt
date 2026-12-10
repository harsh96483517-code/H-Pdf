// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.navigation

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.databinding.SnackbarJumpBackHideButtonBinding
import com.google.android.material.snackbar.Snackbar

class JumpBackSnackbar(private val root: View) {

    private var active: Snackbar? = null
    private var lastShow: (() -> Unit)? = null
    private var setAsideShow: (() -> Unit)? = null

    val isShowing: Boolean
        get() = active != null

    fun show(
        message: String,
        onDone: (() -> Unit)? = null,
        dismissOnTap: Boolean = true,
        onHideForSession: (() -> Unit)? = null,
        onTap: () -> Unit,
    ) {
        active?.dismiss()
        val snackbar = AppSnackbar.make(root, message, Snackbar.LENGTH_INDEFINITE)
        active = snackbar
        snackbar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                if (active === transientBottomBar) {
                    active = null
                }
            }
        })
        snackbar.setAction(root.context.getString(R.string.cleared_done)) {
            onDone?.invoke()
            snackbar.dismiss()
        }
        val messageView = snackbar.actionMessage {
            if (dismissOnTap) {
                snackbar.dismiss()
            }
            onTap()
        }
        if (onHideForSession != null) {
            val content = messageView.parent as ViewGroup
            val hide = SnackbarJumpBackHideButtonBinding.inflate(LayoutInflater.from(content.context), content, false).root
            hide.setOnClickListener {
                snackbar.dismiss()
                onHideForSession()
            }
            content.addView(hide)
        }
        setAsideShow = null
        lastShow = { show(message, onDone, dismissOnTap, onHideForSession, onTap) }
        snackbar.show()
    }

    fun setAside() {
        val snackbar = active ?: return
        setAsideShow = lastShow
        active = null
        snackbar.dismiss()
    }

    fun bringBack() {
        val again = setAsideShow ?: return
        setAsideShow = null
        if (root.isAttachedToWindow) {
            again()
        }
    }

    fun dismiss() {
        setAsideShow = null
        active?.dismiss()
        active = null
    }
}
