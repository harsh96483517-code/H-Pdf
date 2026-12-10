// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.gotopage

import android.view.View
import com.gitlab.mudlej.MjPdfReader.R
import com.google.android.material.card.MaterialCardView

fun markCurrentPage(cell: View, card: MaterialCardView, isCurrentPage: Boolean) {
    cell.isSelected = isCurrentPage
    card.strokeWidth = cell.resources.getDimensionPixelSize(
        if (isCurrentPage) R.dimen.page_thumbnail_current_stroke else R.dimen.stroke_width,
    )
}
