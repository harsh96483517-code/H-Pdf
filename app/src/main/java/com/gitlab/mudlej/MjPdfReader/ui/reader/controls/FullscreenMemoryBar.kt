// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.controls

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.updatePadding
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.databinding.SnackbarFullscreenMemoryBinding
import com.gitlab.mudlej.MjPdfReader.ui.reader.navigation.replaceContent
import com.google.android.material.snackbar.Snackbar

internal class FullscreenMemoryBar(private val root: View) {

    private var active: Snackbar? = null

    fun show(
        settings: List<FullscreenSetting>,
        onRestore: () -> Unit,
        onStartFresh: () -> Unit,
        onHideForSession: () -> Unit,
        onGone: () -> Unit,
    ) {
        active?.dismiss()
        val message = promptFor(settings)
        val snackbar = AppSnackbar.make(
            root,
            message,
            Snackbar.LENGTH_INDEFINITE,
            R.style.ThemeOverlay_App_Snackbar_Stacked,
        )
        active = snackbar
        snackbar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                if (active === transientBottomBar) {
                    active = null
                }
                onGone()
            }
        })
        val bar = snackbar.view as ViewGroup
        val content = SnackbarFullscreenMemoryBinding.inflate(LayoutInflater.from(bar.context), bar, false)
        content.snackbarText.text = message
        alignFirstLineWithIcon(content)
        fun answer(action: () -> Unit) = View.OnClickListener {
            snackbar.dismiss()
            action()
        }
        content.fullscreenMemoryHideForSession.setOnClickListener(answer(onHideForSession))
        content.fullscreenMemoryStartFresh.setOnClickListener(answer(onStartFresh))
        content.fullscreenMemoryRestore.setOnClickListener(answer(onRestore))
        snackbar.replaceContent(content.root)
        snackbar.show()
    }

    fun dismiss() {
        val snackbar = active ?: return
        active = null
        snackbar.dismiss()
    }

    private fun promptFor(settings: List<FullscreenSetting>): String {
        val context = root.context
        return restorePrompt(
            template = context.getString(R.string.fullscreen_memory_restore_prompt),
            names = settings.map { context.getString(nameOf(it)) },
            separator = context.getString(R.string.fullscreen_memory_item_separator),
            rtl = root.layoutDirection == View.LAYOUT_DIRECTION_RTL,
        )
    }

    private fun alignFirstLineWithIcon(content: SnackbarFullscreenMemoryBinding) {
        val iconRow = content.root.resources.getDimensionPixelSize(R.dimen.touch_target)
        val inset = ((iconRow - content.snackbarText.lineHeight) / 2).coerceAtLeast(0)
        content.snackbarText.updatePadding(top = inset, bottom = inset)
    }

    private fun nameOf(setting: FullscreenSetting): Int = when (setting) {
        FullscreenSetting.ZOOM_LOCK -> R.string.zoom_lock
        FullscreenSetting.HORIZONTAL_LOCK -> R.string.horizontal_lock_action
        FullscreenSetting.ROTATION_LOCK -> R.string.fullscreen_memory_rotation_lock
        FullscreenSetting.HIDE_MARGINS -> R.string.crop_margins
        FullscreenSetting.AUTO_SCROLL -> R.string.auto_scroll
    }
}

internal fun restorePrompt(template: String, names: List<String>, separator: String, rtl: Boolean): String =
    String.format(template, names.joinToString(separator) { embedded(it, rtl) })

private fun embedded(name: String, rtl: Boolean): String {
    val nameIsRtl = name.firstNotNullOfOrNull(::strongRtl) ?: return name
    return when {
        rtl && !nameIsRtl -> "\u202A$name\u202C\u200F"
        !rtl && nameIsRtl -> "\u202B$name\u202C\u200E"
        else -> name
    }
}

private fun strongRtl(char: Char): Boolean? = when (Character.getDirectionality(char)) {
    Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> true
    Character.DIRECTIONALITY_LEFT_TO_RIGHT -> false
    else -> null
}
