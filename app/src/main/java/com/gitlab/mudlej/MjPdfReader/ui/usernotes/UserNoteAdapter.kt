// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.usernotes

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Paint
import android.graphics.PorterDuff
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.recyclerview.widget.DiffUtil
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.io.convertDateString
import com.gitlab.mudlej.MjPdfReader.core.io.localizeDate
import com.gitlab.mudlej.MjPdfReader.core.ui.ListGroupAdapter
import com.gitlab.mudlej.MjPdfReader.databinding.RowUserNoteBinding
import com.gitlab.mudlej.MjPdfReader.pdf.SweptHighlight
import com.gitlab.mudlej.MjPdfReader.ui.tableofcontents.TableOfContentsPathResolver
import com.gitlab.mudlej.MjPdfReader.ui.tableofcontents.setTableOfContentsPath
import com.google.android.material.listitem.ListItemViewHolder

class UserNoteAdapter(
    private val onClick: (SweptHighlight) -> Unit,
    private val notesMode: Boolean,
) : ListGroupAdapter<SweptHighlight, UserNoteAdapter.UserNoteViewHolder>(SweptHighlightComparator) {

    private val expandedKeys = mutableSetOf<String>()

    @SuppressLint("NotifyDataSetChanged")
    var tableOfContentsPathResolver: TableOfContentsPathResolver = TableOfContentsPathResolver.EMPTY
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): UserNoteViewHolder {
        val binding = RowUserNoteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return UserNoteViewHolder(binding)
    }

    override fun bindRow(holder: UserNoteViewHolder, item: SweptHighlight) {
        holder.bind(item)
    }

    private fun keyOf(item: SweptHighlight): String {
        val idPart = if (item.groupKey.isNotEmpty()) item.groupKey else "i${item.annotationIndex}"
        return "${item.pageIndex}:$idPart"
    }

    inner class UserNoteViewHolder(
        private val binding: RowUserNoteBinding,
    ) : ListItemViewHolder(binding.root) {

        fun bind(item: SweptHighlight) {
            val context = binding.root.context
            binding.colorStrip.backgroundTintList = ColorStateList.valueOf(item.color)

            val quoted = reflowQuote(item.quotedText).let { if (it.isEmpty()) "" else "“$it”" }
            val note = item.note.trim()
            val primary = if (notesMode) note else quoted
            val secondary = if (notesMode) quoted else note

            val expanded = keyOf(item) in expandedKeys

            val quoteView = if (notesMode) binding.secondaryText else binding.primaryText
            val noteView = if (notesMode) binding.primaryText else binding.secondaryText
            TextViewCompat.setTextAppearance(
                binding.primaryText,
                if (notesMode) R.style.TextAppearance_App_ListScreen_Note else R.style.TextAppearance_App_ListScreen_Quote,
            )
            TextViewCompat.setTextAppearance(
                binding.secondaryText,
                if (notesMode) R.style.TextAppearance_App_ListScreen_Quote_Supporting else R.style.TextAppearance_App_ListScreen_Note_Supporting,
            )
            quoteView.paintFlags = underlineFlags(quoteView.paintFlags, item.underline)
            noteView.paintFlags = underlineFlags(noteView.paintFlags, false)
            showAsQuoteBlock(quoteView, if (quoted.isEmpty()) null else item.color)
            showAsQuoteBlock(noteView, null)

            binding.primaryText.text = primary
            binding.primaryText.maxLines = if (expanded) Int.MAX_VALUE else COLLAPSED_LINES
            binding.primaryText.setTextIsSelectable(false)

            val hasSecondary = secondary.isNotBlank()
            binding.secondaryText.isVisible = hasSecondary && (expanded || notesMode)
            binding.secondaryText.maxLines = if (expanded) Int.MAX_VALUE else PREVIEW_LINES
            binding.secondaryText.ellipsize = TextUtils.TruncateAt.END
            binding.secondaryText.text = secondary

            binding.notePagePill.text = context.getString(R.string.bookmark_page_label, item.pageIndex + 1)

            val tocPath = tableOfContentsPathResolver.resolve(item.pageIndex)
            binding.noteLocationPill.isVisible = expanded && tocPath != null
            binding.noteLocationPill.setTableOfContentsPath(tocPath)

            val date = convertDateString(item.creationDate)?.let { localizeDate(it, context.resources.configuration) }
            binding.noteDate.isVisible = expanded && date != null
            binding.noteDate.text = date

            val canExpand = hasSecondary || tocPath != null || date != null
            binding.expandArrow.visibility = if (canExpand) View.VISIBLE else View.INVISIBLE
            binding.expandArrow.setIconResource(
                if (expanded) R.drawable.ic_small_arrow_up else R.drawable.ic_small_arrow_down
            )
            binding.expandArrow.contentDescription =
                context.getString(if (expanded) R.string.collapse else R.string.expand)
            binding.expandArrow.setOnClickListener {
                val key = keyOf(item)
                if (key in expandedKeys) expandedKeys.remove(key) else expandedKeys.add(key)
                notifyItemChanged(bindingAdapterPosition)
            }

            binding.userNoteCard.setOnClickListener { onClick(item) }
        }
    }

    private fun showAsQuoteBlock(view: TextView, color: Int?) {
        if (color == null) {
            view.background = null
            view.setPaddingRelative(0, 0, 0, 0)
            return
        }
        val resources = view.resources
        val padding = resources.getDimensionPixelSize(R.dimen.list_screen_quote_padding)
        view.background = AppCompatResources.getDrawable(view.context, R.drawable.bg_list_quote_block)?.mutate()
        ViewCompat.setBackgroundTintList(view, ColorStateList.valueOf(color))
        ViewCompat.setBackgroundTintMode(view, PorterDuff.Mode.MULTIPLY)
        view.setPaddingRelative(
            resources.getDimensionPixelSize(R.dimen.list_screen_quote_padding_start),
            padding,
            padding,
            padding,
        )
    }

    private fun underlineFlags(flags: Int, underline: Boolean): Int =
        if (underline) flags or Paint.UNDERLINE_TEXT_FLAG else flags and Paint.UNDERLINE_TEXT_FLAG.inv()

    private object SweptHighlightComparator : DiffUtil.ItemCallback<SweptHighlight>() {
        override fun areItemsTheSame(oldItem: SweptHighlight, newItem: SweptHighlight): Boolean {
            if (oldItem.pageIndex != newItem.pageIndex) {
                return false
            }
            return if (oldItem.groupKey.isEmpty() && newItem.groupKey.isEmpty()) {
                oldItem.annotationIndex == newItem.annotationIndex
            } else {
                oldItem.groupKey == newItem.groupKey
            }
        }

        override fun areContentsTheSame(oldItem: SweptHighlight, newItem: SweptHighlight): Boolean {
            return oldItem == newItem
        }
    }

    private companion object {
        const val COLLAPSED_LINES = 3
        const val PREVIEW_LINES = 1
    }
}
