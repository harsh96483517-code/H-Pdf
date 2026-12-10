// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.content.Context
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView

internal class ChoicePreviewAdapter(
    context: Context,
    items: List<String>,
    private val previewOf: (Context, Int) -> Drawable,
) : ArrayAdapter<String>(context, context.singleChoiceItemLayout(), android.R.id.text1, items) {

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = super.getView(position, convertView, parent)
        val label = view.findViewById<TextView>(android.R.id.text1) ?: return view
        val rtl = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val drawables = label.compoundDrawables
        val indicator = (if (rtl) drawables[2] else drawables[0]) ?: label.compoundDrawablesRelative[0]
        val preview = previewOf(context, position)
        if (rtl) {
            label.setCompoundDrawablesWithIntrinsicBounds(preview, null, indicator, null)
        } else {
            label.setCompoundDrawablesWithIntrinsicBounds(indicator, null, preview, null)
        }
        return view
    }
}
