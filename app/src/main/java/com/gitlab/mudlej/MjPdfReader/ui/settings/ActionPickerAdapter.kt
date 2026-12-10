// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.settings

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.TextAppearanceSpan
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.ui.reader.actions.ConfigurableAction

internal class ActionPickerAdapter(
    context: Context,
    private val actions: List<ConfigurableAction>,
    titles: Array<String>,
) : ArrayAdapter<String>(context, context.singleChoiceItemLayout(), android.R.id.text1, titles) {

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = super.getView(position, convertView, parent)
        val note = context.actionAvailabilityNote(actions[position]) ?: return view
        val label = SpannableStringBuilder(getItem(position).orEmpty()).append('\n')
        val noteStart = label.length
        label.append(note)
        label.setSpan(
            TextAppearanceSpan(context, R.style.TextAppearance_App_Settings_ActionNote),
            noteStart,
            label.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        view.findViewById<TextView>(android.R.id.text1)?.text = label
        return view
    }
}

internal fun Context.singleChoiceItemLayout(): Int {
    val attributes = obtainStyledAttributes(
        null,
        androidx.appcompat.R.styleable.AlertDialog,
        androidx.appcompat.R.attr.alertDialogStyle,
        0,
    )
    try {
        val layout = attributes.getResourceId(androidx.appcompat.R.styleable.AlertDialog_singleChoiceItemLayout, 0)
        return if (layout != 0) layout else android.R.layout.simple_list_item_single_choice
    }
    finally {
        attributes.recycle()
    }
}
