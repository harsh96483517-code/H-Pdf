// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.controls

import android.content.Context
import com.gitlab.mudlej.MjPdfReader.core.ui.ColorThemes
import com.google.android.material.color.MaterialColors

internal class PageToneColors private constructor(val accent: Int, val onAccent: Int) {

    companion object {
        fun of(context: Context, darkPages: Boolean): PageToneColors {
            val themed = ColorThemes.toned(context, darkPages)
            return PageToneColors(
                MaterialColors.getColor(themed, androidx.appcompat.R.attr.colorPrimary, 0),
                MaterialColors.getColor(themed, com.google.android.material.R.attr.colorOnPrimary, 0),
            )
        }
    }
}
