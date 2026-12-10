// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.databinding.TextModePageItemBinding

class TextModePageAdapter(
    private val onRetry: (Int) -> Unit,
) : RecyclerView.Adapter<TextModePageViewHolder>() {

    private val pages = mutableListOf<TextModePageState>()
    private var settings = TextModeSettings()
    private var recyclerView: RecyclerView? = null
    private var figureBitmaps: TextModeFigureBitmaps? = null
    private var onOpenFigure: ((TextModeFigureSpan) -> Unit)? = null

    private var figureUpdatePosted = false
    private val figureUpdate = Runnable {
        figureUpdatePosted = false
        updateFigureRequests()
    }
    private val figureScrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            scheduleFigureRequests()
        }
    }

    fun attachFigures(bitmaps: TextModeFigureBitmaps, onOpen: (TextModeFigureSpan) -> Unit) {
        figureBitmaps = bitmaps
        onOpenFigure = onOpen
        bitmaps.onLoaded = ::notifyFigureChanged
        bitmaps.onEvicted = ::notifyFigureChanged
        scheduleFigureRequests()
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        this.recyclerView = recyclerView
        recyclerView.addOnScrollListener(figureScrollListener)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        recyclerView.removeOnScrollListener(figureScrollListener)
        recyclerView.removeCallbacks(figureUpdate)
        figureUpdatePosted = false
        this.recyclerView = null
    }

    fun scheduleFigureRequests() {
        val pages = recyclerView ?: return
        if (figureUpdatePosted || figureBitmaps == null) return
        figureUpdatePosted = true
        pages.post(figureUpdate)
    }

    private fun updateFigureRequests() {
        val pages = recyclerView ?: return
        val bitmaps = figureBitmaps ?: return
        val slots = ArrayList<Pair<TextModeFigureKey, TextModeFigureSlot>>()
        for (index in 0 until pages.childCount) {
            (pages.getChildViewHolder(pages.getChildAt(index)) as? TextModePageViewHolder)
                ?.collectFigureSlots(pages, bitmaps, slots)
        }
        val chosen = TextModeFigureGeometry.chooseFigures(
            slots.map { it.second },
            0,
            pages.height,
            pages.height,
            bitmaps.maxBytes.toLong(),
        )
        bitmaps.update(chosen.map { slots[it].first }.distinct())
    }

    private fun notifyFigureChanged(key: TextModeFigureKey) {
        val pages = recyclerView ?: return
        for (index in 0 until pages.childCount) {
            (pages.getChildViewHolder(pages.getChildAt(index)) as? TextModePageViewHolder)?.onFigureChanged(key)
        }
    }

    fun submitPageCount(pageCount: Int) {
        pages.clear()
        pages.addAll(List(pageCount) { pageIndex -> TextModePageState.NotLoaded(pageIndex) })
        notifyDataSetChanged()
    }

    fun pageState(pageIndex: Int): TextModePageState? {
        return pages.getOrNull(pageIndex)
    }

    fun updatePageState(state: TextModePageState) {
        if (state.pageIndex !in pages.indices) return

        val previous = pages[state.pageIndex]
        pages[state.pageIndex] = state
        if (previous is TextModePageState.NotLoaded && state is TextModePageState.Loading) return

        notifyItemChanged(state.pageIndex)
    }

    fun applySettings(settings: TextModeSettings) {
        this.settings = settings
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TextModePageViewHolder {
        return TextModePageViewHolder(
            TextModePageItemBinding.inflate(LayoutInflater.from(parent.context), parent, false),
            onRetry,
            { recyclerView?.height ?: 0 },
            { recyclerView?.let { it.width - it.paddingLeft - it.paddingRight } ?: 0 },
            ::scheduleFigureRequests,
            { span -> onOpenFigure?.invoke(span) },
        )
    }

    fun refreshVisibleFigures() {
        scheduleFigureRequests()
    }

    override fun onViewAttachedToWindow(holder: TextModePageViewHolder) {
        holder.onAttached()
        scheduleFigureRequests()
    }

    override fun onViewDetachedFromWindow(holder: TextModePageViewHolder) {
        holder.onDetached()
        scheduleFigureRequests()
    }

    override fun onViewRecycled(holder: TextModePageViewHolder) {
        scheduleFigureRequests()
    }

    override fun onBindViewHolder(holder: TextModePageViewHolder, position: Int) {
        holder.bind(pages[position], settings)
    }

    override fun getItemCount() = pages.size
}
