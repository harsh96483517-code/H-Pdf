// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.ColorThemes
import com.gitlab.mudlej.MjPdfReader.data.ColorTheme
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class ColorThemeDialogFragment : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val themes = ColorThemes.available()
        val selected = ColorThemes.current(context)
        val grid = LayoutInflater.from(context).inflate(R.layout.dialog_color_theme, null) as RecyclerView
        grid.layoutManager = GridLayoutManager(context, resources.getInteger(R.integer.color_theme_columns))
        grid.adapter = ThemeAdapter(themes, selected, ::choose)
        grid.scrollToPosition(themes.indexOf(selected))
        return MaterialAlertDialogBuilder(context)
            .setTitle(R.string.color_theme_title)
            .setView(grid)
            .setPositiveButton(R.string.close, null)
            .create()
    }

    private fun choose(theme: ColorTheme) {
        val activity = requireActivity()
        if (theme == ColorThemes.current(activity)) {
            return
        }
        Preferences(PreferenceManager.getDefaultSharedPreferences(activity.applicationContext)).setColorTheme(theme)
        activity.recreate()
    }

    private class ThemeAdapter(
        private val themes: List<ColorTheme>,
        private val selected: ColorTheme,
        private val onChosen: (ColorTheme) -> Unit,
    ) : RecyclerView.Adapter<ThemeAdapter.ThemeViewHolder>() {

        class ThemeViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ring: ViewGroup = view.findViewById(R.id.colorThemeRing)
            val check: View = view.findViewById(R.id.colorThemeCheck)
            val label: TextView = view.findViewById(R.id.colorThemeLabel)
        }

        override fun getItemCount(): Int = themes.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ThemeViewHolder =
            ThemeViewHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_color_theme, parent, false))

        override fun onBindViewHolder(holder: ThemeViewHolder, position: Int) {
            val theme = themes[position]
            val context = holder.itemView.context
            val name = context.getString(ColorThemes.labelRes(theme))
            holder.ring.removeAllViews()
            LayoutInflater.from(ColorThemes.themed(context, theme))
                .inflate(R.layout.view_color_theme_tile, holder.ring, true)
            holder.label.text = name
            holder.check.visibility = if (theme == selected) View.VISIBLE else View.GONE
            holder.itemView.tag = theme.name
            holder.itemView.contentDescription = name
            holder.itemView.isSelected = theme == selected
            holder.itemView.setOnClickListener { onChosen(theme) }
        }
    }

    companion object {
        const val TAG = "colorThemeDialog"
    }
}
