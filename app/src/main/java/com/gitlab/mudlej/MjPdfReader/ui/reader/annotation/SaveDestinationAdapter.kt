// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.annotation

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.gitlab.mudlej.MjPdfReader.R

internal class SaveDestinationOption(val label: String, @DrawableRes val iconRes: Int) {
    override fun toString(): String = label
}

internal class SaveDestinationAdapter(
    context: Context,
    options: List<SaveDestinationOption>,
) : ArrayAdapter<SaveDestinationOption>(context, R.layout.item_save_destination, R.id.saveDestinationLabel, options) {

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = super.getView(position, convertView, parent) as TextView
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(getItem(position)?.iconRes ?: 0, 0, 0, 0)
        return row
    }
}
