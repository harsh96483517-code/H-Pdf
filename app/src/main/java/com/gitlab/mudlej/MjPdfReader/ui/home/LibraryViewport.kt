// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.Context
import android.view.MotionEvent
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

internal class LibraryViewport(
    private val context: Context,
    private val pref: Preferences,
    private val libraryAdapter: LibraryAdapter,
    private val sectionsAdapter: HomeSectionsAdapter,
    private val chipRow: LibraryChipRow,
    private val onInteractionChanged: (Boolean) -> Unit,
    private val onPresentationInvalidated: () -> Unit,
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) {
    private var spanCount = 2
    private var gridLayoutManager: GridLayoutManager? = null
    private var recyclerView: RecyclerView? = null
    private var attachmentRevision = 0L
    private var hostStopped = false
    private var cancelCanonicalSubmission: (() -> Unit)? = null
    private var scrolledBy = 0L
    private var touching = false
    private var scrolling = false

    private val scrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrollStateChanged(view: RecyclerView, newState: Int) {
            updateInteraction(scrolling = newState != RecyclerView.SCROLL_STATE_IDLE)
        }

        override fun onScrolled(view: RecyclerView, dx: Int, dy: Int) {
            scrolledBy += dy
        }
    }

    private val touchListener = object : RecyclerView.OnItemTouchListener {
        override fun onInterceptTouchEvent(view: RecyclerView, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> updateInteraction(touching = true)
                MotionEvent.ACTION_POINTER_UP -> updateInteraction(touching = event.pointerCount > 1)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> updateInteraction(touching = false)
            }
            return false
        }

        override fun onTouchEvent(view: RecyclerView, event: MotionEvent) = Unit

        override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit
    }

    private val attachListener = object : android.view.View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: android.view.View) {
            attachmentRevision++
            onPresentationInvalidated()
        }

        override fun onViewDetachedFromWindow(view: android.view.View) {
            attachmentRevision++
            updateInteraction(touching = false, scrolling = false)
        }
    }

    fun attach(recyclerView: RecyclerView) {
        this.recyclerView?.let { previous ->
            previous.removeOnScrollListener(scrollListener)
            previous.removeOnItemTouchListener(touchListener)
            previous.removeOnAttachStateChangeListener(attachListener)
        }
        attachmentRevision++
        updateInteraction(touching = false, scrolling = false)
        spanCount = computeSpanCount()
        libraryAdapter.viewMode = pref.getHomeViewMode()
        libraryAdapter.progressStyle = pref.getHomeProgressStyle()
        libraryAdapter.coverWidthPx = context.resources.displayMetrics.widthPixels / spanCount
        val layoutManager = GridLayoutManager(context, spanCount)
        layoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (position < headerCount() || libraryAdapter.viewMode == HomeViewMode.LIST) {
                    spanCount
                } else 1
        }
        gridLayoutManager = layoutManager
        this.recyclerView = recyclerView
        recyclerView.layoutManager = layoutManager
        recyclerView.adapter = ConcatAdapter(chipRow, sectionsAdapter, libraryAdapter)
        recyclerView.addOnScrollListener(scrollListener)
        recyclerView.addOnItemTouchListener(touchListener)
        recyclerView.addOnAttachStateChangeListener(attachListener)
    }

    fun onHostStopped() {
        hostStopped = true
        attachmentRevision++
        updateInteraction(touching = false, scrolling = false)
    }

    fun onHostStarted() {
        hostStopped = false
        updateInteraction(scrolling = recyclerView?.scrollState?.let { it != RecyclerView.SCROLL_STATE_IDLE } == true)
    }

    private fun updateInteraction(touching: Boolean = this.touching, scrolling: Boolean = this.scrolling) {
        val wasActive = this.touching || this.scrolling
        this.touching = touching
        this.scrolling = scrolling
        val active = touching || scrolling
        if (wasActive != active) onInteractionChanged(active)
    }

    fun applyGridSize() {
        spanCount = computeSpanCount()
        libraryAdapter.coverWidthPx = context.resources.displayMetrics.widthPixels / spanCount
        gridLayoutManager?.spanCount = spanCount
        libraryAdapter.notifyDataSetChanged()
    }

    fun onInteractionBlocked(): Boolean {
        val cancel = cancelCanonicalSubmission ?: return false
        cancel()
        return true
    }

    private fun accepts(plan: LibraryPresentation.Plan): Boolean =
        !hostStopped && !(plan.canonical && (touching || scrolling))

    suspend fun submit(plan: LibraryPresentation.Plan, change: ListChange, fromTop: Boolean): Boolean {
        if (!accepts(plan)) return false
        val items = plan.items
        val sections = plan.sections
        val canonical = plan.canonical
        val revision = attachmentRevision
        val view = recyclerView
        val manager = gridLayoutManager
        val presented = libraryAdapter.currentList
        val replaces = change.replaces(presented)
        val needsAnchor = replaces || sections != sectionsAdapter.currentList || !change.keepsOrder(presented)
        val anchor = if (needsAnchor && !fromTop) captureAnchor(manager, view, presented) else null
        val scrollAtCapture = scrolledBy
        val anchorRow = anchor?.let { withContext(compute) { anchorIndex(presented, it.index, items) } }
        if (anchor != null &&
            (revision != attachmentRevision || !accepts(plan) || libraryAdapter.currentList !== presented)
        ) return false
        return suspendCoroutine { continuation ->
            var finished = false
            fun complete(accepted: Boolean) {
                if (finished) return
                finished = true
                cancelCanonicalSubmission = null
                continuation.resume(accepted)
            }
            if (canonical) {
                cancelCanonicalSubmission = {
                    libraryAdapter.submitList(libraryAdapter.currentList)
                    sectionsAdapter.submitList(sectionsAdapter.currentList)
                    complete(false)
                }
            }
            fun place() {
                if (fromTop) {
                    manager?.scrollToPositionWithOffset(0, 0)
                } else if (anchor != null && anchorRow != null && manager != null && view?.isAttachedToWindow == true) {
                    manager.scrollToPositionWithOffset(
                        headerCount() + anchorRow,
                        anchor.top - (scrolledBy - scrollAtCapture).toInt(),
                    )
                }
            }
            libraryAdapter.submitChange(items, change) rowsCommitted@{
                if (finished) return@rowsCommitted
                if (revision != attachmentRevision) {
                    complete(false)
                    return@rowsCommitted
                }
                if (replaces) place()
                sectionsAdapter.submitList(sections) sectionsCommitted@{
                    if (finished) return@sectionsCommitted
                    if (revision != attachmentRevision) {
                        complete(false)
                        return@sectionsCommitted
                    }
                    place()
                    complete(true)
                }
            }
        }
    }

    private class Anchor(val index: Int, val top: Int)

    private fun captureAnchor(
        manager: GridLayoutManager?,
        view: RecyclerView?,
        presented: List<HomeItem>,
    ): Anchor? {
        if (manager == null || view == null) return null
        for (childIndex in 0 until view.childCount) {
            val child = view.getChildAt(childIndex)
            if (manager.getDecoratedBottom(child) <= view.paddingTop ||
                manager.getDecoratedTop(child) >= view.height - view.paddingBottom
            ) continue
            val holder = view.getChildViewHolder(child)
            if (holder.bindingAdapter !== libraryAdapter) continue
            val index = holder.bindingAdapterPosition
            if (index !in presented.indices) continue
            val margin = (child.layoutParams as RecyclerView.LayoutParams).topMargin
            return Anchor(index, manager.getDecoratedTop(child) - margin - view.paddingTop)
        }
        return null
    }

    private fun headerCount(): Int = chipRow.itemCount + sectionsAdapter.itemCount

    private fun computeSpanCount(): Int =
        (context.resources.configuration.screenWidthDp / pref.getHomeGridSize().targetCellDp).coerceAtLeast(2)

    companion object {
        private const val NEIGHBOR_REACH = 32

        fun anchorIndex(presented: List<HomeItem>, index: Int, items: List<HomeItem>): Int? {
            val anchor = presented.getOrNull(index) ?: return null
            val key = anchor.stableKey
            val kept = items.indexOfLast { it.stableKey == key }
            if (kept >= 0) return kept
            if (presented.count { it.hash == anchor.hash } == 1) {
                items.withIndex().singleOrNull { it.value.hash == anchor.hash }?.let { return it.index }
            }
            var reach = NEIGHBOR_REACH
            while (true) {
                val ranks = HashMap<String, Int>()
                for (distance in 1..minOf(reach, presented.size - 1)) {
                    presented.getOrNull(index + distance)?.let { ranks.putIfAbsent(it.stableKey, distance * 2) }
                    presented.getOrNull(index - distance)?.let { ranks.putIfAbsent(it.stableKey, distance * 2 + 1) }
                }
                var best = Int.MAX_VALUE
                var found = -1
                for (position in items.indices) {
                    val rank = ranks[items[position].stableKey] ?: continue
                    if (rank <= best) {
                        best = rank
                        found = position
                    }
                }
                if (found >= 0) return found
                if (reach >= presented.size - 1) return null
                reach *= NEIGHBOR_REACH
            }
        }
    }
}
