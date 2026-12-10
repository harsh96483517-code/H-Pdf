// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.tableofcontents

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.google.android.material.color.MaterialColors

class TableOfContentsSectionDecoration(
    recyclerView: RecyclerView,
    private val tableOfContentsAdapter: TableOfContentsAdapter,
) : RecyclerView.ItemDecoration() {

    val showBorders: Boolean
        get() = tableOfContentsAdapter.showBorders

    private val resources = recyclerView.resources
    private val sectionGap = resources.getDimensionPixelSize(R.dimen.list_screen_group_gap)
    private val rowGap = resources.getDimensionPixelSize(R.dimen.list_group_gap)
    private val indentStep = resources.getDimensionPixelSize(R.dimen.bookmark_indent_step)
    private val guideStart = resources.getDimensionPixelSize(R.dimen.list_screen_guide_start)
    private val groupCorner = resources.getDimensionPixelSize(R.dimen.corner_medium)
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.getDimension(R.dimen.stroke_width)
        color = MaterialColors.getColor(recyclerView, com.google.android.material.R.attr.colorOutlineVariant)
    }

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildAdapterPosition(view)
        if (position == RecyclerView.NO_POSITION || position == 0 || !showBorders) return
        if (tableOfContentsAdapter.sections.starts(position)) outRect.top = sectionGap
    }

    override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val rows = tableOfContentsAdapter.currentList
        val sections = tableOfContentsAdapter.sections
        val rtl = parent.layoutDirection == View.LAYOUT_DIRECTION_RTL
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index)
            val position = parent.getChildAdapterPosition(child)
            val level = rows.getOrNull(position)?.entry?.level ?: continue
            if (level == 0) continue
            val top = child.top + child.translationY
            val bottom = child.bottom + child.translationY + if (sections.ends(position)) -groupCorner else rowGap
            for (depth in 0 until level) {
                val fromStart = guideStart + depth * indentStep
                val x = if (rtl) child.right - fromStart.toFloat() else child.left + fromStart.toFloat()
                canvas.drawLine(x, top, x, bottom, guidePaint)
            }
        }
    }
}
