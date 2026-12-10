// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.google.android.material.color.MaterialColors
import kotlin.math.roundToInt

data class TextModeSettings(
    val fontSize: Float = DEFAULT_FONT_SIZE,
    val lineSpacing: Float = DEFAULT_LINE_SPACING,
    val horizontalMargin: Int = DEFAULT_HORIZONTAL_MARGIN,
    val theme: ReaderTheme = ReaderTheme.SYSTEM,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.SANS,
    val readableLineLength: Boolean = DEFAULT_READABLE_LINE_LENGTH,
) {
    fun save(preferences: SharedPreferences) {
        preferences.edit()
            .putFloat(Preferences.textModeFontSizeKey, fontSize)
            .putFloat(Preferences.textModeLineSpacingKey, lineSpacing)
            .putInt(Preferences.textModeHorizontalMarginKey, horizontalMargin)
            .putString(Preferences.textModeThemeKey, theme.name)
            .putString(Preferences.textModeFontFamilyKey, fontFamily.name)
            .putBoolean(Preferences.textModeReadableLineLengthKey, readableLineLength)
            .apply()
    }

    companion object {
        const val DEFAULT_FONT_SIZE = 18f
        const val DEFAULT_LINE_SPACING = 1.35f
        const val DEFAULT_HORIZONTAL_MARGIN = 20
        const val DEFAULT_READABLE_LINE_LENGTH = true

        const val FONT_SIZE_MIN = 12f
        const val FONT_SIZE_MAX = 36f
        const val FONT_SIZE_STEP = 1f
        const val LINE_SPACING_MIN = 1f
        const val LINE_SPACING_MAX = 2.2f
        const val LINE_SPACING_STEP = 0.05f
        const val HORIZONTAL_MARGIN_MIN = 8f
        const val HORIZONTAL_MARGIN_MAX = 48f
        const val HORIZONTAL_MARGIN_STEP = 2f

        internal fun snap(value: Float, min: Float, max: Float, step: Float, default: Float): Float {
            if (!value.isFinite()) {
                return default
            }
            val steps = ((value.coerceIn(min, max) - min) / step).roundToInt()
            return (min + steps * step).coerceIn(min, max)
        }

        fun load(preferences: SharedPreferences): TextModeSettings {
            val defaults = TextModeSettings()
            return TextModeSettings(
                fontSize = snap(
                    runCatching { preferences.getFloat(Preferences.textModeFontSizeKey, defaults.fontSize) }
                        .getOrDefault(defaults.fontSize),
                    FONT_SIZE_MIN, FONT_SIZE_MAX, FONT_SIZE_STEP, defaults.fontSize,
                ),
                lineSpacing = snap(
                    runCatching { preferences.getFloat(Preferences.textModeLineSpacingKey, defaults.lineSpacing) }
                        .getOrDefault(defaults.lineSpacing),
                    LINE_SPACING_MIN, LINE_SPACING_MAX, LINE_SPACING_STEP, defaults.lineSpacing,
                ),
                horizontalMargin = snap(
                    runCatching { preferences.getInt(Preferences.textModeHorizontalMarginKey, defaults.horizontalMargin) }
                        .getOrDefault(defaults.horizontalMargin).toFloat(),
                    HORIZONTAL_MARGIN_MIN, HORIZONTAL_MARGIN_MAX, HORIZONTAL_MARGIN_STEP,
                    defaults.horizontalMargin.toFloat(),
                ).roundToInt(),
                theme = runCatching { preferences.getString(Preferences.textModeThemeKey, null) }.getOrNull()
                    ?.let { runCatching { ReaderTheme.valueOf(it) }.getOrNull() }
                    ?: defaults.theme,
                fontFamily = runCatching { preferences.getString(Preferences.textModeFontFamilyKey, null) }.getOrNull()
                    ?.let { runCatching { ReaderFontFamily.valueOf(it) }.getOrNull() }
                    ?: defaults.fontFamily,
                readableLineLength = runCatching { preferences.getBoolean(Preferences.textModeReadableLineLengthKey, defaults.readableLineLength) }
                    .getOrDefault(defaults.readableLineLength),
            )
        }
    }
}

enum class ReaderTheme(
    @ColorRes private val background: Int,
    @ColorRes private val text: Int,
    @ColorRes private val label: Int,
    @ColorRes private val pill: Int,
) {
    SYSTEM(0, 0, 0, 0),
    LIGHT(R.color.text_mode_light_background, R.color.text_mode_light_text, R.color.text_mode_light_label, R.color.text_mode_light_pill),
    SEPIA(R.color.text_mode_sepia_background, R.color.text_mode_sepia_text, R.color.text_mode_sepia_label, R.color.text_mode_sepia_pill),
    DARK(R.color.text_mode_dark_background, R.color.text_mode_dark_text, R.color.text_mode_dark_label, R.color.text_mode_dark_pill),
    BLACK(R.color.text_mode_black_background, R.color.text_mode_black_text, R.color.text_mode_black_label, R.color.text_mode_black_pill),
    DRACULA(R.color.text_mode_dracula_background, R.color.text_mode_dracula_text, R.color.text_mode_dracula_label, R.color.text_mode_dracula_pill);

    fun colors(context: Context): ReaderThemeColors {
        if (this == SYSTEM) {
            return ReaderThemeColors(
                background = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, TAG),
                text = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, TAG),
                label = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, TAG),
                pill = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceContainerHigh, TAG),
            )
        }
        return ReaderThemeColors(
            background = ContextCompat.getColor(context, background),
            text = ContextCompat.getColor(context, text),
            label = ContextCompat.getColor(context, label),
            pill = ContextCompat.getColor(context, pill),
        )
    }

    private companion object {
        const val TAG = "ReaderTheme"
    }
}

data class ReaderThemeColors(
    val background: Int,
    val text: Int,
    val label: Int,
    val pill: Int,
)

enum class ReaderFontFamily {
    SANS,
    SERIF,
    MONO;

    fun typeface(): Typeface {
        return when (this) {
            SANS -> Typeface.SANS_SERIF
            SERIF -> Typeface.SERIF
            MONO -> Typeface.MONOSPACE
        }
    }
}
