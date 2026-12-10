// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.view.ViewGroup
import androidx.core.view.children
import androidx.core.view.isVisible
import com.google.android.material.listitem.ListItemLayout

fun ViewGroup.updateListGroupPositions() {
    val rows = children.filterIsInstance<ListItemLayout>().filter { it.isVisible }.toList()
    rows.forEachIndexed { index, row -> row.updateAppearance(index, rows.size) }
}
