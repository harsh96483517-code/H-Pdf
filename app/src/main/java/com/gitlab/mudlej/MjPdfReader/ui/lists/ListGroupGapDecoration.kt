// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.lists

import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R

class ListGroupGapDecoration(
    recyclerView: RecyclerView,
    private val startsGroup: (Int) -> Boolean,
) : RecyclerView.ItemDecoration() {

    private val gap = recyclerView.resources.getDimensionPixelSize(R.dimen.list_screen_group_gap)

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildAdapterPosition(view)
        if (position != RecyclerView.NO_POSITION && startsGroup(position)) outRect.top = gap
    }
}
