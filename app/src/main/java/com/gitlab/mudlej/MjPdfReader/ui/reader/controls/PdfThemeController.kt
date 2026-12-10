// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.controls

import android.content.Context
import android.content.res.Configuration
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.ColorThemes
import com.gitlab.mudlej.MjPdfReader.data.ColorTheme
import com.gitlab.mudlej.MjPdfReader.data.PageBackgroundMode
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityMainBinding
import com.gitlab.mudlej.MjPdfReader.core.ui.WindowChrome
import com.gitlab.mudlej.MjPdfReader.ui.settings.ThemeChoiceStrip
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class PdfThemeController(
    private val activity: AppCompatActivity,
    private val binding: ActivityMainBinding,
    private val pref: Preferences,
    private val isFullscreen: () -> Boolean,
) {

    fun configureTheme() {
        colorizeUnlessFullscreen()

        applyPdfThemeToView(effectivePdfDarkTheme(), reloadPages = false)

        val appNightMode = interfaceNightMode(pref)
        if (AppCompatDelegate.getDefaultNightMode() != appNightMode) {
            AppCompatDelegate.setDefaultNightMode(appNightMode)
        }
    }

    fun effectivePdfDarkTheme(): Boolean = effectivePdfDarkTheme(activity, pref)

    fun switchPdfTheme(hasFile: () -> Boolean, onThemeChanged: () -> Unit) {
        if (pref.getPdfPagesTheme() == Preferences.themeSystem) {
            showFollowsSystemDialog(onThemeChanged)
        }
        else if (hasFile()) {
            val mode = if (pref.getPdfDarkTheme()) Preferences.themeLight else Preferences.themeDark
            setPdfThemeMode(mode)
            onThemeChanged()
        }
    }

    private fun showFollowsSystemDialog(onThemeChanged: () -> Unit) {
        val view = activity.layoutInflater.inflate(R.layout.dialog_pdf_theme_mode, null)
        val group = view.findViewById<MaterialButtonToggleGroup>(R.id.theme_choice_group)
        ThemeChoiceStrip.bind(group, pref.getPdfPagesTheme()) { mode ->
            setPdfThemeMode(mode)
            onThemeChanged()
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.dark_theme_for_pdf)
            .setMessage(R.string.pdf_theme_follows_system_dialog)
            .setView(view)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun colorizeUnlessFullscreen() {
        if (isFullscreen() || activity.supportActionBar?.isShowing == false) {
            return
        }
        WindowChrome.show(activity, activity.window, activity.supportActionBar, pageBackgroundColor(activity, pref))
    }

    fun applyPageFrame() {
        val framed = !pref.getRemovePageBorders() && !isFullscreen()
        val radius = if (framed && pref.getRoundedPageCorners()) activity.resources.getDimension(R.dimen.corner_small) else 0f
        binding.pdfView.setPageCornerRadius(radius)
        applyDeskMargin(if (framed) activity.resources.getDimensionPixelSize(R.dimen.reader_desk_margin) else 0)
    }

    private fun applyDeskMargin(margin: Int) {
        val params = binding.pdfView.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (params.leftMargin == margin && params.rightMargin == margin) {
            return
        }
        params.leftMargin = margin
        params.rightMargin = margin
        binding.pdfView.layoutParams = params
    }

    private fun applyPageToneColors(darkPages: Boolean) {
        val colors = PageToneColors.of(activity, darkPages)
        binding.pdfView.setEditHandleColors(colors.accent, colors.onAccent)
        binding.pdfView.setTextSelectionColor(colors.accent)
    }

    private fun setPdfThemeMode(mode: String) {
        if (pref.getPdfPagesTheme() == mode) {
            return
        }
        pref.setPdfPagesTheme(mode)
        applyPdfThemeToView(effectivePdfDarkTheme(), reloadPages = true)
    }

    private fun applyPdfThemeToView(darkTheme: Boolean, reloadPages: Boolean) {
        binding.pdfView.setKeepImageColorsInNightMode(pref.getKeepImageColorsInDarkTheme())
        binding.pdfView.setNightMode(darkTheme)
        val desk = pageBackgroundColor(activity, pref)
        binding.pdfView.setBackgroundColor(desk)
        binding.root.setBackgroundColor(desk)
        applyPageFrame()
        applyPageToneColors(darkTheme)
        colorizeUnlessFullscreen()
        if (reloadPages) {
            binding.pdfView.invalidate()
        }
    }

    companion object {
        fun effectivePdfDarkTheme(context: Context, pref: Preferences): Boolean {
            return when (pref.getPdfPagesTheme()) {
                Preferences.themeSystem -> isSystemDarkTheme(context)
                Preferences.themeDark -> true
                else -> false
            }
        }

        fun pageBackgroundColor(context: Context, pref: Preferences): Int {
            val darkPages = effectivePdfDarkTheme(context, pref)
            return when (pref.getPageBackgroundMode()) {
                PageBackgroundMode.CUSTOM -> pref.getPageBackgroundColor()
                PageBackgroundMode.APP_THEME ->
                    themeBackgroundColor(context, effectiveInterfaceDarkTheme(context, pref), darkPages)
                PageBackgroundMode.PDF_THEME -> themeBackgroundColor(context, darkPages, darkPages)
            }
        }

        fun pageThemesDiffer(context: Context, pref: Preferences): Boolean {
            return effectiveInterfaceDarkTheme(context, pref) != effectivePdfDarkTheme(context, pref)
        }

        private fun themeBackgroundColor(context: Context, darkTheme: Boolean, darkPages: Boolean): Int {
            val besideDarkPages = darkTheme && darkPages
            if (ColorThemes.current(context) == ColorTheme.MJ_PDF && !besideDarkPages) {
                return if (darkTheme) Preferences.pdfLightBackgroundColor else Preferences.pdfDarkBackgroundColor
            }
            val role = when {
                besideDarkPages -> com.google.android.material.R.attr.colorSurfaceContainerHigh
                darkTheme -> com.google.android.material.R.attr.colorSurfaceContainerLowest
                else -> com.google.android.material.R.attr.colorSurfaceContainerHighest
            }
            return MaterialColors.getColor(ColorThemes.toned(context, darkTheme), role, 0)
        }

        private fun effectiveInterfaceDarkTheme(context: Context, pref: Preferences): Boolean {
            return when (pref.getInterfaceTheme()) {
                Preferences.themeSystem -> isSystemDarkTheme(context)
                Preferences.themeDark -> true
                else -> false
            }
        }

        fun interfaceNightMode(pref: Preferences): Int {
            return when (pref.getInterfaceTheme()) {
                Preferences.themeSystem -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                Preferences.themeDark -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_NO
            }
        }

        private fun isSystemDarkTheme(context: Context): Boolean {
            return when (context.applicationContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
                Configuration.UI_MODE_NIGHT_YES -> true
                else -> false
            }
        }
    }
}
