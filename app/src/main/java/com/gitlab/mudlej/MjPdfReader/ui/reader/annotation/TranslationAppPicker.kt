// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.annotation

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.translation.TranslationApp
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder

internal fun showTranslationAppPicker(
    activity: Activity,
    apps: List<TranslationApp>,
    onPicked: (app: TranslationApp, always: Boolean) -> Unit,
) {
    val alwaysView = activity.layoutInflater.inflate(R.layout.translation_app_always, null)
    val always = alwaysView.findViewById<MaterialCheckBox>(R.id.translationAppAlways)
    MaterialAlertDialogBuilder(activity)
        .setTitle(R.string.translate_with_title)
        .setAdapter(TranslationAppAdapter(activity, apps)) { _, which ->
            onPicked(apps[which], always.isChecked)
        }
        .setView(alwaysView)
        .setNegativeButton(R.string.cancel, null)
        .show()
}

private class TranslationAppAdapter(
    private val activity: Activity,
    private val apps: List<TranslationApp>,
) : BaseAdapter() {

    override fun getCount(): Int = apps.size

    override fun getItem(position: Int): TranslationApp = apps[position]

    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: activity.layoutInflater.inflate(R.layout.translation_app_row, parent, false)
        val app = apps[position]
        view.findViewById<TextView>(R.id.translationAppLabel).text = app.label
        view.findViewById<ImageView>(R.id.translationAppIcon)
            .setImageDrawable(app.activityInfo?.loadIcon(activity.packageManager))
        return view
    }
}
