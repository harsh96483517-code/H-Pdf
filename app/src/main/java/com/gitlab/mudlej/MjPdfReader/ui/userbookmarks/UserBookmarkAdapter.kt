// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.userbookmarks

import android.annotation.SuppressLint
import android.text.format.DateUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.PopupMenu
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.ListGroupPlace
import com.gitlab.mudlej.MjPdfReader.data.entity.UserBookmark
import com.gitlab.mudlej.MjPdfReader.databinding.RowUserBookmarkBinding
import com.gitlab.mudlej.MjPdfReader.ui.tableofcontents.TableOfContentsPathResolver
import com.gitlab.mudlej.MjPdfReader.ui.tableofcontents.setTableOfContentsPath
import com.google.android.material.listitem.ListItemViewHolder
import java.time.ZoneId
import java.util.Locale

class UserBookmarkAdapter(
    private val onClick: (UserBookmark) -> Unit,
    private val onDelete: (UserBookmark) -> Unit,
    private val onRename: (UserBookmark) -> Unit,
) : RecyclerView.Adapter<UserBookmarkAdapter.UserBookmarkViewHolder>() {

    private val bookmarks = mutableListOf<UserBookmark>()
    var onDragRequested: ((RecyclerView.ViewHolder) -> Unit)? = null

    @SuppressLint("NotifyDataSetChanged")
    var tableOfContentsPathResolver: TableOfContentsPathResolver = TableOfContentsPathResolver.EMPTY
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): UserBookmarkViewHolder {
        val binding = RowUserBookmarkBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return UserBookmarkViewHolder(binding)
    }

    override fun onBindViewHolder(holder: UserBookmarkViewHolder, position: Int) {
        holder.bind(bookmarks[position])
        holder.bind(position, itemCount)
    }

    override fun onBindViewHolder(holder: UserBookmarkViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it === ListGroupPlace.Changed }) {
            holder.bind(position, itemCount)
        } else {
            super.onBindViewHolder(holder, position, payloads)
        }
    }

    fun refreshGroupPlaces() {
        notifyItemRangeChanged(0, itemCount, ListGroupPlace.Changed)
    }

    override fun getItemCount() = bookmarks.size

    fun submitList(items: List<UserBookmark>) {
        bookmarks.clear()
        bookmarks.addAll(items)
        notifyDataSetChanged()
    }

    fun move(from: Int, to: Int): Boolean {
        if (from !in bookmarks.indices || to !in bookmarks.indices || from == to) {
            return false
        }
        bookmarks.add(to, bookmarks.removeAt(from))
        notifyItemMoved(from, to)
        return true
    }

    fun currentBookmarks(): List<UserBookmark> = bookmarks.toList()

    inner class UserBookmarkViewHolder(
        private val binding: RowUserBookmarkBinding,
    ) : ListItemViewHolder(binding.root) {

        @SuppressLint("ClickableViewAccessibility")
        fun bind(bookmark: UserBookmark) {
            val context = binding.root.context
            val pageNumber = bookmark.pageIndex + 1
            val pageLabel = context.getString(R.string.bookmark_page_label, pageNumber)
            val customLabel = bookmark.label?.takeIf { it.isNotBlank() }
            val tableOfContentsPath = tableOfContentsPathResolver.resolve(bookmark.pageIndex)
            binding.userBookmarkPage.text = String.format(Locale.getDefault(), "%d", pageNumber)
            binding.userBookmarkPage.contentDescription = pageLabel
            binding.userBookmarkTime.text = DateUtils.getRelativeTimeSpanString(
                bookmark.createdAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
            )
            binding.userBookmarkSubtitle.visibility = View.GONE
            when {
                customLabel != null -> {
                    binding.userBookmarkTitle.text = customLabel
                    if (tableOfContentsPath != null) {
                        binding.userBookmarkSubtitle.visibility = View.VISIBLE
                        binding.userBookmarkSubtitle.setTableOfContentsPath(tableOfContentsPath)
                    }
                }
                tableOfContentsPath != null -> binding.userBookmarkTitle.setTableOfContentsPath(tableOfContentsPath)
                else -> binding.userBookmarkTitle.text = pageLabel
            }
            binding.userBookmarkCard.setOnClickListener { onClick(bookmark) }
            binding.userBookmarkCard.setOnLongClickListener {
                onRename(bookmark)
                true
            }
            binding.userBookmarkMore.setOnClickListener { showRowMenu(it, bookmark) }
            binding.userBookmarkDragHandle.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    onDragRequested?.invoke(this)
                }
                true
            }
        }

        private fun showRowMenu(anchor: View, bookmark: UserBookmark) {
            PopupMenu(anchor.context, anchor, Gravity.END).apply {
                menu.add(Menu.NONE, R.id.userBookmarkRename, Menu.NONE, R.string.home_rename)
                menu.add(Menu.NONE, R.id.userBookmarkDelete, Menu.NONE, R.string.delete)
                setOnMenuItemClickListener { item ->
                    when (item.itemId) {
                        R.id.userBookmarkRename -> onRename(bookmark)
                        R.id.userBookmarkDelete -> onDelete(bookmark)
                    }
                    true
                }
                show()
            }
        }
    }
}
