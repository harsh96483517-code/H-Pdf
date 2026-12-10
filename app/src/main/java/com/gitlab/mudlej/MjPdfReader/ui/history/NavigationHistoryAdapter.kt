// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.history

import android.graphics.Typeface
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.ListGroupAdapter
import com.gitlab.mudlej.MjPdfReader.core.ui.ListGroupPlace
import com.gitlab.mudlej.MjPdfReader.databinding.RowNavigationHistoryBinding
import com.gitlab.mudlej.MjPdfReader.ui.tableofcontents.setTableOfContentsPath
import com.google.android.material.listitem.ListItemViewHolder

class NavigationHistoryAdapter(
    private val onClick: (NavigationHistoryRow) -> Unit,
) : ListGroupAdapter<NavigationHistoryRow, NavigationHistoryAdapter.NavigationHistoryViewHolder>(diffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NavigationHistoryViewHolder {
        val binding = RowNavigationHistoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return NavigationHistoryViewHolder(binding)
    }

    override fun bindRow(holder: NavigationHistoryViewHolder, item: NavigationHistoryRow) {
        holder.bind(item)
    }

    override fun groupPlace(position: Int): ListGroupPlace {
        val kind = getItem(position).kind
        var start = position
        while (start > 0 && getItem(start - 1).kind == kind) start--
        var end = position
        while (end < itemCount - 1 && getItem(end + 1).kind == kind) end++
        return ListGroupPlace(position - start, end - start + 1)
    }

    fun startsGroup(position: Int): Boolean =
        position > 0 && position < itemCount && getItem(position - 1).kind != getItem(position).kind

    inner class NavigationHistoryViewHolder(
        private val binding: RowNavigationHistoryBinding,
    ) : ListItemViewHolder(binding.root) {

        fun bind(entry: NavigationHistoryRow) {
            val context = binding.root.context
            binding.navigationHistoryTitle.text = context.getString(R.string.bookmark_page_label, entry.pageIndex + 1)
            binding.navigationHistoryTocPath.setTableOfContentsPath(entry.tableOfContentsPath)
            binding.navigationHistoryTocPath.isVisible = !entry.tableOfContentsPath.isNullOrBlank()
            binding.root.isActivated = entry.kind == NavigationHistoryRow.Kind.CURRENT
            val titleStyle = if (entry.kind == NavigationHistoryRow.Kind.CURRENT) Typeface.BOLD else Typeface.NORMAL
            binding.navigationHistoryTitle.typeface = Typeface.create(binding.navigationHistoryTitle.typeface, titleStyle)

            when (entry.kind) {
                NavigationHistoryRow.Kind.CURRENT -> {
                    binding.navigationHistoryIcon.setImageResource(R.drawable.ic_locate_me)
                    binding.navigationHistorySubtitle.text = context.getString(R.string.history_current_page)
                    binding.navigationHistoryCard.setOnClickListener(null)
                    binding.navigationHistoryCard.isClickable = false
                }
                else -> {
                    val icon = if (entry.kind == NavigationHistoryRow.Kind.FORWARD) R.drawable.ic_jump_forward else R.drawable.ic_history
                    binding.navigationHistoryIcon.setImageResource(icon)
                    binding.navigationHistorySubtitle.text = context.getString(
                        R.string.history_entry_subtitle_format,
                        context.getString(entry.origin.labelRes),
                        DateUtils.getRelativeTimeSpanString(
                            entry.timestamp,
                            System.currentTimeMillis(),
                            DateUtils.MINUTE_IN_MILLIS,
                        ),
                    )
                    binding.navigationHistoryCard.setOnClickListener { onClick(entry) }
                }
            }
        }
    }

    companion object {
        private val diffCallback = object : DiffUtil.ItemCallback<NavigationHistoryRow>() {
            override fun areItemsTheSame(oldItem: NavigationHistoryRow, newItem: NavigationHistoryRow): Boolean {
                return oldItem.kind == newItem.kind && oldItem.stackIndex == newItem.stackIndex
            }

            override fun areContentsTheSame(oldItem: NavigationHistoryRow, newItem: NavigationHistoryRow): Boolean {
                return oldItem == newItem
            }
        }
    }
}
