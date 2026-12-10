// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.AdapterListUpdateCallback
import androidx.recyclerview.widget.AsyncDifferConfig
import androidx.recyclerview.widget.AsyncListDiffer
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListUpdateCallback
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.databinding.ItemHomeGridCellBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ItemHomeListRowBinding
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.entity.ReadingStatus
import com.gitlab.mudlej.MjPdfReader.core.io.formatRelativeDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ListMetaStyle { FOLDERS, LIBRARY, RECENT }

class LibraryAdapter(
    private val coverCache: CoverCache,
    private val scope: CoroutineScope,
    private val functions: HomeItemFunctions,
    private val pref: Preferences,
    private val selection: () -> Set<String> = { emptySet() },
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    var viewMode: HomeViewMode = HomeViewMode.GRID
    var coverWidthPx: Int = DEFAULT_COVER_WIDTH_PX
    var metaStyle: ListMetaStyle = ListMetaStyle.LIBRARY
    var progressStyle: HomeProgressStyle = HomeProgressStyle.RING

    private var appliedTitleSignature: String? = null
    private var host: RecyclerView? = null
    private var muted = false
    private var submissions = 0L
    private var scrolledBy = 0L
    private val scrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            scrolledBy += dy
        }
    }
    private val updates = AdapterListUpdateCallback(this)
    private val differ = AsyncListDiffer(
        object : ListUpdateCallback {
            override fun onInserted(position: Int, count: Int) {
                if (!muted) updates.onInserted(position, count)
            }

            override fun onRemoved(position: Int, count: Int) {
                if (!muted) updates.onRemoved(position, count)
            }

            override fun onMoved(fromPosition: Int, toPosition: Int) {
                if (!muted) updates.onMoved(fromPosition, toPosition)
            }

            override fun onChanged(position: Int, count: Int, payload: Any?) {
                if (!muted) updates.onChanged(position, count, payload)
            }
        },
        AsyncDifferConfig.Builder(HomeItemComparator()).build(),
    )

    fun applyTitleStyle() {
        val signature = titleSignature()
        val firstApply = appliedTitleSignature == null
        appliedTitleSignature = signature
        if (!firstApply) {
            notifyDataSetChanged()
        }
    }

    private fun titleSignature(): String {
        return "${pref.getHomeGridTitleLines()}|${pref.getHomeListTitleLines()}|${pref.getHomeTitleEllipsize().name}" +
            "|${pref.getHomeBadgePages()}|${pref.getHomeBadgeProgress()}|${pref.getHomeBadgeLastOpened()}" +
            "|${pref.getHomeBadgeFileSize()}|${pref.getHomeBadgeStatus()}"
    }

    private fun TextView.applyTitleLines(maxLines: Int) {
        this.maxLines = maxLines
        ellipsize = pref.getHomeTitleEllipsize().truncateAt
    }

    override fun getItemViewType(position: Int): Int {
        return if (viewMode == HomeViewMode.GRID) TYPE_GRID else TYPE_LIST
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_GRID) {
            GridViewHolder(ItemHomeGridCellBinding.inflate(inflater, parent, false))
        } else {
            ListViewHolder(ItemHomeListRowBinding.inflate(inflater, parent, false))
        }
    }
    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        recyclerView.itemAnimator = null
        recyclerView.addOnScrollListener(scrollListener)
        host = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        recyclerView.removeOnScrollListener(scrollListener)
        if (host === recyclerView) host = null
    }

    val currentList: List<HomeItem>
        get() = differ.currentList

    fun submitList(items: List<HomeItem>?, committed: Runnable? = null) = differ.submitList(items, committed)

    override fun getItemCount(): Int = differ.currentList.size

    private fun getItem(position: Int): HomeItem = differ.currentList[position]

    internal fun submitChange(items: List<HomeItem>, change: ListChange, committed: Runnable? = null) {
        submissions++
        val rows = differ.currentList
        if (change.replaces(rows)) {
            replace(items, change.span(rows, items))
            committed?.run()
        } else {
            differ.submitList(items, committed)
        }
    }

    internal suspend fun submitChangeInPlace(
        items: List<HomeItem>,
        change: ListChange,
        committed: Runnable? = null,
        isCurrent: () -> Boolean = { true },
    ) {
        val submission = ++submissions
        while (true) {
            val rows = differ.currentList
            if (!change.replaces(rows)) {
                differ.submitList(items, committed)
                return
            }
            val span = change.span(rows, items)
            val shown = shownRows(rows, span)
            val scrollAtCapture = scrolledBy
            val row = shown?.let { withContext(compute) { it.rowIn(items, span) } }
            if (submission != submissions || !isCurrent()) {
                committed?.run()
                return
            }
            if (differ.currentList !== rows) continue
            replace(items, span)
            if (shown != null && row != null) {
                val top = shown.tops.getValue(items[row].stableKey) - (scrolledBy - scrollAtCapture).toInt()
                shown.manager.scrollToPositionWithOffset(shown.before + row, top)
            }
            committed?.run()
            return
        }
    }

    private fun replace(items: List<HomeItem>, span: ListChange.Span) {
        muted = true
        differ.submitList(null)
        differ.submitList(items)
        muted = false
        if (span.removed > 0) notifyItemRangeRemoved(span.start, span.removed)
        if (span.inserted > 0) notifyItemRangeInserted(span.start, span.inserted)
        if (span.startChanged) notifyItemRangeChanged(0, span.start)
        if (span.endChanged) {
            val end = span.start + span.inserted
            notifyItemRangeChanged(end, items.size - end)
        }
    }

    private class ShownRows(val manager: LinearLayoutManager, val before: Int, val tops: Map<String, Int>) {
        fun rowIn(items: List<HomeItem>, span: ListChange.Span): Int? {
            val ranks = HashMap<String, Int>()
            tops.keys.forEachIndexed { rank, key -> ranks[key] = rank }
            var best = Int.MAX_VALUE
            var found: Int? = null
            for (index in span.start until span.start + span.inserted) {
                val rank = ranks[items[index].stableKey] ?: continue
                if (rank < best) {
                    best = rank
                    found = index
                    if (rank == 0) break
                }
            }
            return found
        }
    }

    private fun shownRows(rows: List<HomeItem>, span: ListChange.Span): ShownRows? {
        val view = host ?: return null
        val manager = view.layoutManager as? LinearLayoutManager ?: return null
        var before = -1
        val tops = LinkedHashMap<String, Int>()
        for (childIndex in 0 until view.childCount) {
            val child = view.getChildAt(childIndex)
            if (manager.getDecoratedBottom(child) <= view.paddingTop) continue
            val holder = view.getChildViewHolder(child)
            val index = if (holder.bindingAdapter === this) holder.bindingAdapterPosition else RecyclerView.NO_POSITION
            if (index !in rows.indices || index < span.start || index >= span.start + span.removed) {
                if (tops.isEmpty()) return null
                continue
            }
            if (before < 0) before = holder.absoluteAdapterPosition - index
            val margin = (child.layoutParams as RecyclerView.LayoutParams).topMargin
            tops.putIfAbsent(rows[index].stableKey, manager.getDecoratedTop(child) - margin - view.paddingTop)
        }
        return if (tops.isEmpty()) null else ShownRows(manager, before, tops)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = getItem(position)
        when (holder) {
            is GridViewHolder -> holder.bind(item)
            is ListViewHolder -> holder.bind(item)
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (payloads.isNotEmpty() && payloads.all { it == SELECTION_PAYLOAD }) {
            val item = getItem(position)
            when (holder) {
                is GridViewHolder -> holder.applySelection(item)
                is ListViewHolder -> holder.applySelection(item)
            }
            return
        }
        super.onBindViewHolder(holder, position, payloads)
    }

    fun notifySelectionChanged() {
        notifyItemRangeChanged(0, itemCount, SELECTION_PAYLOAD)
    }

    private fun isSelected(item: HomeItem) = item.stableKey in selection()

    inner class GridViewHolder(
        private val binding: ItemHomeGridCellBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: HomeItem) {
            binding.title.text = item.title
            val titleLines = pref.getHomeGridTitleLines()
            binding.title.applyTitleLines(titleLines)
            binding.title.minLines = titleLines

            if (item.hasBeenOpened) {
                binding.lastOpenedLabel.visibility = View.VISIBLE
                binding.lastOpenedLabel.text =
                    formatRelativeDate(binding.root.context, item.lastOpened)
            } else {
                binding.lastOpenedLabel.visibility = View.INVISIBLE
            }

            val showBar = item.progressPercent > 0 && progressStyle == HomeProgressStyle.BAR
            val showRing = item.progressPercent > 0 && progressStyle == HomeProgressStyle.RING
            binding.progress.visibility = if (showBar) View.VISIBLE else View.GONE
            binding.progressBadge.visibility = if (showRing) View.VISIBLE else View.GONE
            if (showBar) {
                binding.progress.progress = item.progressPercent
            }
            if (showRing) {
                binding.progressCircle.progress = item.progressPercent
                binding.progressPercent.text = item.progressPercent.toString()
            }

            applySelection(item)
            coverCache.bind(binding.cover, item.coverKey, item.uri, coverWidthPx, scope)

            binding.coverCard.setOnClickListener { functions.onItemClicked(item) }
            binding.coverCard.setOnLongClickListener { functions.onItemLongClicked(item) }
            binding.optionsButton.setOnClickListener { functions.onItemOptionsClicked(item) }
        }

        fun applySelection(item: HomeItem) {
            binding.root.alpha = if (item.available) 1f else UNAVAILABLE_ALPHA
            binding.coverCard.isChecked = isSelected(item)
        }
    }

    inner class ListViewHolder(
        private val binding: ItemHomeListRowBinding,
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: HomeItem) {
            binding.title.text = item.title
            binding.title.applyTitleLines(pref.getHomeListTitleLines())
            bindMetaBadges(item)

            applySelection(item)
            coverCache.bind(binding.cover, item.coverKey, item.uri, LIST_COVER_WIDTH_PX, scope)

            binding.listCard.setOnClickListener { functions.onItemClicked(item) }
            binding.listCard.setOnLongClickListener { functions.onItemLongClicked(item) }
            binding.optionsButton.setOnClickListener { functions.onItemOptionsClicked(item) }
        }

        fun applySelection(item: HomeItem) {
            binding.root.alpha = if (item.available) 1f else UNAVAILABLE_ALPHA
            binding.listCard.isChecked = isSelected(item)
        }

        private fun bindMetaBadges(item: HomeItem) {
            val container = binding.metaBadges
            container.removeAllViews()

            val parts = buildMetaParts(item)
            if (parts.isEmpty()) {
                container.visibility = View.GONE
                return
            }
            container.visibility = View.VISIBLE

            val inflater = LayoutInflater.from(container.context)
            parts.forEach { (text, accent) ->
                val layout = if (accent) R.layout.home_meta_badge_status else R.layout.home_meta_badge
                val badge = inflater.inflate(layout, container, false) as TextView
                badge.text = text
                container.addView(badge)
            }
        }

        private fun buildMetaParts(item: HomeItem): List<Badge> {
            val context = binding.root.context
            return metaBadges(
                metaStyle,
                BadgeToggles(
                    pages = pref.getHomeBadgePages(),
                    fileSize = metaStyle == ListMetaStyle.FOLDERS && pref.getHomeBadgeFileSize(),
                    progress = metaStyle != ListMetaStyle.FOLDERS && pref.getHomeBadgeProgress(),
                    lastOpened = metaStyle != ListMetaStyle.FOLDERS && pref.getHomeBadgeLastOpened(),
                    status = pref.getHomeBadgeStatus(),
                ),
                item.pageNumber, item.length, item.readingStarted, item.progressPercent,
                item.hasBeenOpened, item.sizeBytes, item.readingStatus,
                BadgeFormatters(
                    pages = { context.resources.getQuantityString(R.plurals.home_pages, it, it) },
                    size = { Formatter.formatShortFileSize(context, it) },
                    lastOpened = { formatRelativeDate(context, item.lastOpened) },
                    status = { context.getString(it.labelRes) },
                ),
            )
        }
    }

    companion object {
        private const val TYPE_GRID = 0
        private const val TYPE_LIST = 1
        private const val DEFAULT_COVER_WIDTH_PX = 320
        private const val LIST_COVER_WIDTH_PX = 192
        private const val SELECTION_PAYLOAD = "selection"
        private const val UNAVAILABLE_ALPHA = 0.45f
    }
}

class HomeItemComparator : DiffUtil.ItemCallback<HomeItem>() {

    override fun areItemsTheSame(oldItem: HomeItem, newItem: HomeItem): Boolean {
        return oldItem.stableKey == newItem.stableKey
    }

    override fun areContentsTheSame(oldItem: HomeItem, newItem: HomeItem): Boolean {
        return oldItem == newItem
    }
}

internal data class Badge(val text: String, val accent: Boolean = false)

internal data class BadgeToggles(
    val pages: Boolean,
    val fileSize: Boolean,
    val progress: Boolean,
    val lastOpened: Boolean,
    val status: Boolean,
)

internal data class BadgeFormatters(
    val pages: (Int) -> String,
    val size: (Long) -> String,
    val lastOpened: () -> String,
    val status: (ReadingStatus) -> String,
)

internal fun metaBadges(
    style: ListMetaStyle,
    toggles: BadgeToggles,
    pageNumber: Int,
    length: Int,
    readingStarted: Boolean,
    progressPercent: Int,
    hasBeenOpened: Boolean,
    sizeBytes: Long,
    status: ReadingStatus,
    formatters: BadgeFormatters,
): List<Badge> {
    val parts = mutableListOf<Badge>()
    if (toggles.pages && length > 0) {
        parts.add(Badge(if (readingStarted) "${pageNumber + 1}/$length" else formatters.pages(length)))
    }
    if (style == ListMetaStyle.FOLDERS) {
        if (toggles.fileSize && sizeBytes > 0) parts.add(Badge(formatters.size(sizeBytes)))
    } else {
        if (toggles.progress && progressPercent > 0) parts.add(Badge("$progressPercent%"))
        if (toggles.lastOpened && hasBeenOpened) parts.add(Badge(formatters.lastOpened()))
    }
    if (toggles.status && style == ListMetaStyle.RECENT && status != ReadingStatus.UNSET) {
        parts.add(Badge(formatters.status(status), true))
    }
    return parts
}
