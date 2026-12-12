// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.content.Context
import android.content.res.ColorStateList
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceViewHolder
import androidx.preference.SwitchPreferenceCompat
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.GlassPrefs
import com.gitlab.mudlej.MjPdfReader.core.ui.GlassStyle
import com.google.android.material.listitem.ListItemLayout

internal open class SettingsRowPreference(context: Context) : Preference(context) {
    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        bindListGroupPosition(holder)
    }
}

internal class SettingsSwitchPreference(context: Context) : SwitchPreferenceCompat(context) {
    private var settingInitialValue = false

    override fun onSetInitialValue(defaultValue: Any?) {
        settingInitialValue = true
        try {
            super.onSetInitialValue(defaultValue)
        } finally {
            settingInitialValue = false
        }
    }

    override fun persistBoolean(value: Boolean): Boolean {
        return !settingInitialValue && super.persistBoolean(value)
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        bindListGroupPosition(holder)
    }
}

private fun Preference.bindListGroupPosition(holder: PreferenceViewHolder) {
    val row = holder.itemView as? ListItemLayout ?: return
    val group = parent?.let { listGroupOf(it, this) }
    if (group == null) {
        row.updateAppearance(-1, -1)
        applyGlassCard(row)
    } else {
        row.updateAppearance(group.indexOf(this), group.size)
        applyGlassCard(row)
    }
}

/** What a settings card looked like before Liquid Glass touched it. */
private class PlainCard(val fill: ColorStateList?, val strokeColor: Int, val strokeWidth: Int)

/**
 * Settings rows turn into floating glass cards (translucent fill plus a thin rim) while Liquid Glass is on.
 * The card's original colours are remembered, so switching Liquid Glass off puts the plain look back.
 * The card's corner shape is left to [ListItemLayout.updateAppearance].
 */
private fun applyGlassCard(row: ListItemLayout) {
    val card = row.getChildAt(0) as? com.google.android.material.card.MaterialCardView ?: return
    if (row.getTag(R.id.glass_original_background) == null) {
        row.setTag(
            R.id.glass_original_background,
            PlainCard(card.cardBackgroundColor, card.strokeColor, card.strokeWidth),
        )
    }
    val plain = row.getTag(R.id.glass_original_background) as? PlainCard ?: return
    val context = row.context
    if (!GlassPrefs.get(context).enabled) {
        card.setCardBackgroundColor(plain.fill)
        card.strokeColor = plain.strokeColor
        card.strokeWidth = plain.strokeWidth
        return
    }
    val base = com.google.android.material.color.MaterialColors.getColor(
        row, com.google.android.material.R.attr.colorSurfaceContainer, android.graphics.Color.GRAY,
    )
    card.setCardBackgroundColor(ColorStateList.valueOf(GlassStyle.tintedFill(context, base)))
    card.strokeColor = GlassStyle.rimColor(context)
    card.strokeWidth = context.resources.displayMetrics.density.toInt().coerceAtLeast(1)
}

internal fun listGroupOf(parent: PreferenceGroup, member: Preference): List<Preference>? {
    val groups = mutableListOf(mutableListOf<Preference>())
    for (index in 0 until parent.preferenceCount) {
        val child = parent.getPreference(index)
        when {
            !child.isVisible -> Unit
            child is PreferenceGroup -> groups.add(mutableListOf())
            else -> groups.last().add(child)
        }
    }
    return groups.firstOrNull { member in it }
}
