// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.content.Context
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceViewHolder
import androidx.preference.SwitchPreferenceCompat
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
    } else {
        row.updateAppearance(group.indexOf(this), group.size)
    }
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
