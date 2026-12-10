// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.databinding.ItemHomeActiveFilterBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ItemHomeEmptyStateBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ItemHomeHeroSectionBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ItemHomePermissionCardBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ItemHomeScanProgressBinding
import kotlinx.coroutines.CoroutineScope

class HomeSectionsAdapter(
    private val coverCache: CoverCache,
    private val scope: CoroutineScope,
    private val functions: HomeItemFunctions,
    private val onGrantAccessClicked: () -> Unit = {},
    private val onActiveFilterClicked: () -> Unit = {},
    private val onActiveFilterCleared: () -> Unit = {},
    private val selection: () -> Set<String> = { emptySet() },
) : ListAdapter<HomeSection, RecyclerView.ViewHolder>(SectionComparator()) {

    private var coverEpoch = 0

    fun rebindCovers() {
        coverEpoch++
        notifyDataSetChanged()
    }

    fun heroItems(): List<HomeItem> = currentList.filterIsInstance<HomeSection.Hero>().flatMap { it.items }

    fun notifySelectionChanged() {
        notifyItemRangeChanged(0, itemCount, SELECTION_PAYLOAD)
    }

    override fun getItemViewType(position: Int): Int {
        return when (getItem(position)) {
            is HomeSection.PermissionCard -> TYPE_PERMISSION_CARD
            is HomeSection.Hero -> TYPE_HERO
            is HomeSection.ActiveFilter -> TYPE_ACTIVE_FILTER
            is HomeSection.EmptyState -> TYPE_EMPTY_STATE
            is HomeSection.ScanProgressRow -> TYPE_SCAN_PROGRESS
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_PERMISSION_CARD -> PermissionCardViewHolder(
                ItemHomePermissionCardBinding.inflate(inflater, parent, false)
            )
            TYPE_HERO -> HeroSectionViewHolder(
                ItemHomeHeroSectionBinding.inflate(inflater, parent, false)
            )
            TYPE_ACTIVE_FILTER -> ActiveFilterViewHolder(
                ItemHomeActiveFilterBinding.inflate(inflater, parent, false)
            )
            TYPE_SCAN_PROGRESS -> ScanProgressViewHolder(
                ItemHomeScanProgressBinding.inflate(inflater, parent, false)
            )
            else -> EmptyStateViewHolder(
                ItemHomeEmptyStateBinding.inflate(inflater, parent, false)
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it == SELECTION_PAYLOAD }) {
            (holder as? HeroSectionViewHolder)?.applySelection()
            return
        }
        super.onBindViewHolder(holder, position, payloads)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val section = getItem(position)) {
            is HomeSection.PermissionCard -> (holder as PermissionCardViewHolder).bind(section)
            is HomeSection.Hero -> (holder as HeroSectionViewHolder).bind(section)
            is HomeSection.ActiveFilter -> (holder as ActiveFilterViewHolder).bind(section)
            is HomeSection.ScanProgressRow -> (holder as ScanProgressViewHolder).bind(section)
            is HomeSection.EmptyState -> (holder as EmptyStateViewHolder).bind(section)
        }
    }

    inner class PermissionCardViewHolder(
        private val binding: ItemHomePermissionCardBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(section: HomeSection.PermissionCard) {
            binding.permissionMessage.setText(section.messageRes)
            binding.grantAccessButton.setOnClickListener { onGrantAccessClicked() }
        }
    }

    inner class HeroSectionViewHolder(
        binding: ItemHomeHeroSectionBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        private val heroAdapter = HeroCarouselAdapter(coverCache, scope, functions, selection)
        private val heroRecyclerView = binding.heroRecyclerView
        private var boundCoverEpoch = -1

        init {
            heroRecyclerView.layoutManager = LinearLayoutManager(
                binding.root.context, LinearLayoutManager.HORIZONTAL, false
            )
            heroRecyclerView.adapter = heroAdapter
            PagerSnapHelper().attachToRecyclerView(heroRecyclerView)
        }

        fun bind(section: HomeSection.Hero) {
            val previousFirstHash = heroAdapter.currentItems.firstOrNull()?.hash
            heroAdapter.replaceItems(section.items)
            if (section.items.firstOrNull()?.hash != previousFirstHash) {
                heroRecyclerView.scrollToPosition(0)
            }
            if (boundCoverEpoch != coverEpoch) {
                boundCoverEpoch = coverEpoch
                heroAdapter.notifyDataSetChanged()
            }
        }

        fun applySelection() = heroAdapter.notifySelectionChanged()
    }

    inner class ActiveFilterViewHolder(
        private val binding: ItemHomeActiveFilterBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(section: HomeSection.ActiveFilter) {
            val context = binding.root.context
            binding.activeFilterLabel.text =
                context.getString(R.string.home_filter_active, context.getString(section.filter.labelRes))
            binding.activeFilterRow.setOnClickListener { onActiveFilterClicked() }
            binding.activeFilterClear.setOnClickListener { onActiveFilterCleared() }
        }
    }

    class ScanProgressViewHolder(
        private val binding: ItemHomeScanProgressBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(section: HomeSection.ScanProgressRow) {
            val context = binding.root.context
            when (val progress = section.progress) {
                is ScanProgress.Finding -> {
                    binding.scanIndicator.visibility = View.VISIBLE
                    binding.scanIndicator.isIndeterminate = true
                    binding.scanLabel.text = context.getString(R.string.home_scan_finding, progress.found)
                }
                is ScanProgress.ReadingDetails -> {
                    binding.scanIndicator.visibility = View.VISIBLE
                    binding.scanIndicator.isIndeterminate = false
                    binding.scanIndicator.max = progress.total.coerceAtLeast(1)
                    binding.scanIndicator.setProgressCompat(progress.completed, true)
                    binding.scanLabel.text = context.getString(
                        R.string.home_scan_reading_details, progress.completed, progress.total
                    )
                }
                is ScanProgress.Incomplete -> {
                    binding.scanIndicator.visibility = View.GONE
                    binding.scanLabel.text = context.getString(
                        R.string.home_scan_incomplete, progress.found
                    )
                }
                is ScanProgress.FindingNotes -> {
                    binding.scanIndicator.visibility = View.VISIBLE
                    binding.scanIndicator.isIndeterminate = false
                    binding.scanIndicator.max = progress.total.coerceAtLeast(1)
                    binding.scanIndicator.setProgressCompat(progress.checked, true)
                    binding.scanLabel.text = context.getString(
                        R.string.home_notes_finding, progress.checked, progress.total
                    )
                }
            }
        }
    }

    class EmptyStateViewHolder(
        private val binding: ItemHomeEmptyStateBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(section: HomeSection.EmptyState) {
            binding.emptyIcon.setImageResource(emptyStateIcon(section.messageRes))
            binding.emptyTitle.setText(section.titleRes)
            binding.emptyMessage.setText(section.messageRes)
        }

        @DrawableRes
        private fun emptyStateIcon(@StringRes messageRes: Int): Int = when (messageRes) {
            R.string.home_empty_recent_message -> R.drawable.ic_history
            R.string.home_empty_bookmarked_message -> R.drawable.ic_bookmarks
            R.string.home_empty_notes_message -> R.drawable.ic_comment
            R.string.home_empty_all_message -> R.drawable.ic_folder
            else -> R.drawable.ic_book_bookmark
        }
    }

    class SectionComparator : DiffUtil.ItemCallback<HomeSection>() {

        override fun areItemsTheSame(oldItem: HomeSection, newItem: HomeSection): Boolean {
            return oldItem::class == newItem::class
        }

        override fun areContentsTheSame(oldItem: HomeSection, newItem: HomeSection): Boolean {
            return oldItem == newItem
        }
    }

    companion object {
        private const val TYPE_PERMISSION_CARD = 0
        private const val TYPE_HERO = 1
        private const val TYPE_EMPTY_STATE = 3
        private const val TYPE_SCAN_PROGRESS = 4
        private const val TYPE_ACTIVE_FILTER = 6
        private const val SELECTION_PAYLOAD = "selection"
    }
}
