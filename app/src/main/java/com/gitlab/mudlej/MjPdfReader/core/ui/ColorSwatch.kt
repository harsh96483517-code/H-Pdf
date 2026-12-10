// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.graphics.drawable.GradientDrawable
import android.view.View
import androidx.core.graphics.ColorUtils
import com.gitlab.mudlej.MjPdfReader.R
import com.google.android.material.color.MaterialColors

fun View.showSwatchColor(color: Int) {
    val surfaces = swatchSurfaceAttrs.map { MaterialColors.getColor(this, it) }
    background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        if (surfaces.any { swatchNeedsEdge(color, it) }) {
            setStroke(
                resources.getDimensionPixelOffset(R.dimen.stroke_width).coerceAtLeast(1),
                MaterialColors.getColor(this@showSwatchColor, com.google.android.material.R.attr.colorOutline),
            )
        }
    }
}

internal fun swatchNeedsEdge(color: Int, surface: Int): Boolean {
    val colorLab = DoubleArray(3)
    val surfaceLab = DoubleArray(3)
    ColorUtils.RGBToLAB(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF, colorLab)
    ColorUtils.RGBToLAB(surface shr 16 and 0xFF, surface shr 8 and 0xFF, surface and 0xFF, surfaceLab)
    return ColorUtils.distanceEuclidean(colorLab, surfaceLab) < SWATCH_EDGE_DISTANCE
}

private val swatchSurfaceAttrs = listOf(
    com.google.android.material.R.attr.colorSurface,
    com.google.android.material.R.attr.colorSurfaceContainer,
    com.google.android.material.R.attr.colorSurfaceContainerHigh,
    com.google.android.material.R.attr.colorSurfaceContainerHighest,
)

private const val SWATCH_EDGE_DISTANCE = 15.0
