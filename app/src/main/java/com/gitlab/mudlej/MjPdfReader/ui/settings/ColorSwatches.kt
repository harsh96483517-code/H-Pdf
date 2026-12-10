// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import com.gitlab.mudlej.MjPdfReader.core.ui.showSwatchColor
import com.gitlab.mudlej.MjPdfReader.databinding.SettingsColorSwatchCellBinding
import com.google.android.material.card.MaterialCardView

internal fun LinearLayout.addColorSwatch(color: Int, onClick: () -> Unit): View {
    val swatch = SettingsColorSwatchCellBinding.inflate(LayoutInflater.from(context), this, true).colorSwatchCell
    swatch.swatchColor.showSwatchColor(color)
    swatch.root.contentDescription = formatHexColor(color)
    swatch.root.setOnClickListener { onClick() }
    return swatch.root
}

internal fun MaterialCardView.showColorPreview(color: Int?) {
    setCardBackgroundColor(color ?: Color.TRANSPARENT)
}
