// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.ContextThemeWrapper
import androidx.annotation.StringRes
import androidx.annotation.StyleRes
import androidx.preference.PreferenceManager
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.ColorTheme
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.google.android.material.color.DynamicColors
import java.util.WeakHashMap

object ColorThemes {

    private val applied = WeakHashMap<Activity, ColorTheme>()

    fun available(): List<ColorTheme> =
        ColorTheme.entries.filter { it != ColorTheme.DYNAMIC || DynamicColors.isDynamicColorAvailable() }

    fun current(context: Context): ColorTheme {
        val stored = Preferences(PreferenceManager.getDefaultSharedPreferences(context.applicationContext)).getColorTheme()
        return if (stored in available()) stored else ColorTheme.MJ_PDF
    }

    @StringRes
    fun labelRes(theme: ColorTheme): Int = when (theme) {
        ColorTheme.MJ_PDF -> R.string.color_theme_mj_pdf
        ColorTheme.DYNAMIC -> R.string.color_theme_dynamic
        ColorTheme.RUBY -> R.string.color_theme_ruby
        ColorTheme.SUNSET -> R.string.color_theme_sunset
        ColorTheme.SAND -> R.string.color_theme_sand
        ColorTheme.OLIVE -> R.string.color_theme_olive
        ColorTheme.FOREST -> R.string.color_theme_forest
        ColorTheme.MINT -> R.string.color_theme_mint
        ColorTheme.LAGOON -> R.string.color_theme_lagoon
        ColorTheme.OCEAN -> R.string.color_theme_ocean
        ColorTheme.INDIGO -> R.string.color_theme_indigo
        ColorTheme.LAVENDER -> R.string.color_theme_lavender
        ColorTheme.ROSE -> R.string.color_theme_rose
        ColorTheme.GRAPHITE -> R.string.color_theme_graphite
    }

    fun themed(context: Context, theme: ColorTheme): Context {
        if (theme == ColorTheme.DYNAMIC) {
            return DynamicColors.wrapContextIfAvailable(context)
        }
        return ContextThemeWrapper(context, overlayRes(theme))
    }

    fun toned(context: Context, dark: Boolean): Context {
        val tone = Configuration(context.resources.configuration).apply {
            val night = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        }
        val base = ContextThemeWrapper(context, R.style.Theme_App).apply { applyOverrideConfiguration(tone) }
        return themed(base, current(context))
    }

    fun install(application: Application) {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) = applyTo(activity)

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    applyTo(activity)
                }
            }

            override fun onActivityResumed(activity: Activity) {
                if (applied[activity] != current(activity)) {
                    activity.recreate()
                }
            }

            override fun onActivityDestroyed(activity: Activity) {
                applied.remove(activity)
            }

            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        })
    }

    private fun applyTo(activity: Activity) {
        val theme = current(activity)
        applied[activity] = theme
        if (theme == ColorTheme.DYNAMIC) {
            DynamicColors.applyToActivityIfAvailable(activity)
            return
        }
        if (theme != ColorTheme.MJ_PDF) {
            activity.theme.applyStyle(overlayRes(theme), true)
        }
    }

    @StyleRes
    private fun overlayRes(theme: ColorTheme): Int = when (theme) {
        ColorTheme.MJ_PDF, ColorTheme.DYNAMIC -> R.style.ThemeOverlay_App_Palette_MjPdf
        ColorTheme.RUBY -> R.style.ThemeOverlay_App_Palette_Ruby
        ColorTheme.SUNSET -> R.style.ThemeOverlay_App_Palette_Sunset
        ColorTheme.SAND -> R.style.ThemeOverlay_App_Palette_Sand
        ColorTheme.OLIVE -> R.style.ThemeOverlay_App_Palette_Olive
        ColorTheme.FOREST -> R.style.ThemeOverlay_App_Palette_Forest
        ColorTheme.MINT -> R.style.ThemeOverlay_App_Palette_Mint
        ColorTheme.LAGOON -> R.style.ThemeOverlay_App_Palette_Lagoon
        ColorTheme.OCEAN -> R.style.ThemeOverlay_App_Palette_Ocean
        ColorTheme.INDIGO -> R.style.ThemeOverlay_App_Palette_Indigo
        ColorTheme.LAVENDER -> R.style.ThemeOverlay_App_Palette_Lavender
        ColorTheme.ROSE -> R.style.ThemeOverlay_App_Palette_Rose
        ColorTheme.GRAPHITE -> R.style.ThemeOverlay_App_Palette_Graphite
    }
}
