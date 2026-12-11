// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.actions

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.core.ui.WindowChrome
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityMainBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ItemReaderBottomBarButtonBinding
import com.gitlab.mudlej.MjPdfReader.ui.reader.controls.PdfThemeController

class BottomBarController(
    private val activity: Activity,
    private val binding: ActivityMainBinding,
    private val preferences: Preferences,
    private val actionResolver: ConfigurableActionResolver,
    private val isFullScreen: () -> Boolean,
) {

    init {
        AppSnackbar.setBottomAnchor(binding.root, binding.bottomBar)
        binding.bottomBar.background = ContextCompat.getDrawable(activity, R.drawable.bg_glass_pill)
        androidx.core.view.ViewCompat.setBackgroundTintList(binding.bottomBar, null)
    }

    fun configure() {
        binding.bottomBarLayout.removeAllViews()
        orderedSelectedBottomBarActions(
            selectedIds = preferences.getBottomBarActions(),
            actionOrder = preferences.getBottomBarActionOrder(),
        )
            .forEach { action ->
                val configuredAction = actionResolver.action(action) ?: return@forEach
                if (configuredAction.visible) {
                    addButton(action, configuredAction)
                }
            }
        updateVisibility()
    }

    fun updateVisibility() {
        val enabled = preferences.getBottomBarEnabled() && !isFullScreen() && binding.bottomBarLayout.childCount > 0
        applyVisibility(if (enabled) View.VISIBLE else View.GONE)
    }

    fun hide() {
        applyVisibility(View.GONE)
    }

    private fun applyVisibility(visibility: Int) {
        binding.bottomBar.visibility = visibility
        if (isFullScreen()) {
            return
        }
        val barColor = if (visibility == View.VISIBLE) {
            ContextCompat.getColorStateList(activity, R.color.top_bar_reader_pill)?.defaultColor
        } else {
            null
        }
        WindowChrome.overrideNavigationBarColor(
            activity.window,
            barColor,
            PdfThemeController.pageBackgroundColor(activity, preferences),
        )
    }

    private fun addButton(action: ConfigurableAction, configuredAction: ConfiguredAction) {
        val button = ItemReaderBottomBarButtonBinding.inflate(
            LayoutInflater.from(activity), binding.bottomBarLayout, true,
        ).bottomBarButton
        button.setIconResource(configuredAction.iconRes)
        button.contentDescription = activity.getString(configuredAction.titleRes)
        button.setOnClickListener { actionResolver.perform(action.id) }
        button.setOnLongClickListener {
            toast(activity, configuredAction.titleRes, Toast.LENGTH_SHORT)
            true
        }
    }
}
