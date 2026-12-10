// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.gitlab.mudlej.MjPdfReader.databinding.PageHomeFoldersBinding
import com.gitlab.mudlej.MjPdfReader.databinding.PageHomeLibraryBinding
import com.gitlab.mudlej.MjPdfReader.databinding.PageHomeRecentBinding

class HomeTabsAdapter(
    private val onPageAttached: (HomeTab, PageViewHolder) -> Unit,
) : RecyclerView.Adapter<HomeTabsAdapter.PageViewHolder>() {

    class PageViewHolder(
        root: View,
        val swipeRefresh: SwipeRefreshLayout,
        val recyclerView: RecyclerView,
    ) : RecyclerView.ViewHolder(root)

    override fun getItemCount() = HomeTab.entries.size

    override fun getItemViewType(position: Int) = position

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (HomeTab.entries[viewType]) {
            HomeTab.RECENT -> PageHomeRecentBinding.inflate(inflater, parent, false).let {
                PageViewHolder(it.root, it.pageSwipeRefresh, it.pageRecyclerView)
            }
            HomeTab.LIBRARY -> PageHomeLibraryBinding.inflate(inflater, parent, false).let {
                PageViewHolder(it.root, it.pageSwipeRefresh, it.pageRecyclerView)
            }
            HomeTab.FOLDERS -> PageHomeFoldersBinding.inflate(inflater, parent, false).let {
                PageViewHolder(it.root, it.pageSwipeRefresh, it.pageRecyclerView)
            }
        }
    }

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        onPageAttached(HomeTab.entries[position], holder)
    }
}
