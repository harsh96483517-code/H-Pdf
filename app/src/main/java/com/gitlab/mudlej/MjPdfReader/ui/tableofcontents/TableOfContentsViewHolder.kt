// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.tableofcontents

import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.TextViewCompat
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.databinding.TableOfContentsRowItemBinding
import com.google.android.material.color.MaterialColors
import com.google.android.material.listitem.ListItemViewHolder

class TableOfContentsViewHolder(
    private val binding: TableOfContentsRowItemBinding,
    private val tableOfContentsAdapter: TableOfContentsAdapter,
) : ListItemViewHolder(binding.root) {

    private val context = binding.root.context
    private val matchFillColor = color(com.google.android.material.R.attr.colorPrimaryContainer)
    private val matchContentColor = color(com.google.android.material.R.attr.colorOnPrimaryContainer)

    fun bind(row: TableOfContentsRow) {
        val entry = row.entry
        val place = tableOfContentsAdapter.placeOf(row)

        indent(entry.level)
        binding.root.isActivated = place == TableOfContentsPlace.CURRENT
        binding.bookmarkCard.setCardBackgroundColor(
            ContextCompat.getColorStateList(
                context,
                if (tableOfContentsAdapter.showBorders) R.color.list_group_row_background else R.color.list_row_background_plain,
            )
        )

        val resolvable = entry.pageIdx >= 0
        val untitled = entry.title.isNullOrBlank() && resolvable
        val title = binding.bookmarkText
        TextViewCompat.setTextAppearance(title, appearanceFor(entry.level))
        if (place == TableOfContentsPlace.ANCESTOR) {
            title.setTextColor(ContextCompat.getColorStateList(context, R.color.list_row_title_chain))
        }
        title.text = if (untitled) {
            context.getString(R.string.page) + " " + (entry.pageIdx + 1)
        } else {
            marked(entry.title, row.query)
        }
        if (untitled) title.setTypeface(title.typeface, Typeface.ITALIC)
        title.alpha = if (resolvable) 1f else UNRESOLVED_ENTRY_ALPHA

        binding.bookmarkPageNumber.text = if (resolvable) marked((entry.pageIdx + 1).toString(), row.query) else ""
        binding.bookmarkPageNumber.isVisible = resolvable

        val onClick = if (resolvable) {
            View.OnClickListener { tableOfContentsAdapter.bookmarkFunctions.onEntryClicked(entry) }
        } else {
            null
        }
        bindEntryClickTarget(binding.bookmarkCard, onClick)
        bindEntryClickTarget(binding.bookmarkText, onClick)
        bindEntryClickTarget(binding.bookmarkPageNumber, onClick)

        bindToggle(row)
    }

    private fun appearanceFor(level: Int): Int = when (level) {
        0 -> R.style.TextAppearance_App_ListScreen_TableOfContents_Chapter
        1 -> R.style.TextAppearance_App_ListScreen_TableOfContents_Section
        else -> R.style.TextAppearance_App_ListScreen_TableOfContents_Subsection
    }

    private fun marked(text: String?, query: String?): CharSequence? {
        val range = matchRange(text, query) ?: return text
        return SpannableString(text).apply {
            setSpan(BackgroundColorSpan(matchFillColor), range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(matchContentColor), range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun bindEntryClickTarget(target: View, listener: View.OnClickListener?) {
        target.setOnClickListener(listener)
        val actionable = listener != null
        target.isClickable = actionable
        target.isFocusable = actionable
    }

    private fun bindToggle(row: TableOfContentsRow) {
        val toggle = binding.toggleButton
        if (!row.expandable) {
            toggle.visibility = if (tableOfContentsAdapter.hasNestedEntries) View.VISIBLE else View.GONE
            toggle.setImageDrawable(null)
            toggle.setOnClickListener(null)
            toggle.isClickable = false
            toggle.isFocusable = false
            toggle.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            return
        }

        toggle.visibility = View.VISIBLE
        toggle.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        toggle.setImageResource(
            if (row.expanded) R.drawable.ic_small_arrow_down else R.drawable.ic_chevron_right
        )

        if (tableOfContentsAdapter.isFiltering()) {
            toggle.setOnClickListener(null)
            toggle.isClickable = false
            toggle.isFocusable = false
        } else {
            toggle.setOnClickListener { tableOfContentsAdapter.onToggleClicked(row.entry) }
            toggle.isFocusable = true
        }
    }

    private fun indent(level: Int) {
        val resources = itemView.resources
        val flatStart = if (tableOfContentsAdapter.hasNestedEntries) 0 else resources.getDimensionPixelSize(R.dimen.spacing_medium)
        binding.bookmarkIndent.updateLayoutParams {
            width = flatStart + level * resources.getDimensionPixelSize(R.dimen.bookmark_indent_step)
        }
    }

    private fun color(attr: Int): Int = MaterialColors.getColor(binding.root, attr)

    private companion object {
        const val UNRESOLVED_ENTRY_ALPHA = 0.5f
    }
}
