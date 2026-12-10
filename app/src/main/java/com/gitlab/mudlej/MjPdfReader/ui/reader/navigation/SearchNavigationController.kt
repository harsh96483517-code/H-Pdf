// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.navigation

import android.app.Activity
import android.content.Intent
import android.graphics.Rect
import android.graphics.RectF
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.debug.SearchTestHooks
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.ui.reader.DocumentState
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.gitlab.mudlej.MjPdfReader.pdf.SearchResult
import com.gitlab.mudlej.MjPdfReader.pdf.grantPdfReadAccess
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityMainBinding
import com.gitlab.mudlej.MjPdfReader.databinding.SnackbarSearchControlsBinding
import com.gitlab.mudlej.MjPdfReader.ui.search.SearchActivity
import com.gitlab.mudlej.MjPdfReader.ui.search.SearchCoordinator
import com.gitlab.mudlej.MjPdfReader.ui.search.SearchSessionCache
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.core.text.NormalizedTextMapper
import com.github.barteksc.pdfviewer.PDFView
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

class SearchNavigationController(
    private val activity: Activity,
    private val binding: ActivityMainBinding,
    private val pdf: DocumentState,
    private val pref: Preferences,
    private val isIncognito: () -> Boolean,
    private val historyManager: ReaderHistoryManager,
    private val scope: CoroutineScope,
    private val launchSearch: (Intent) -> Unit,
    private val onTopBarBottomChanged: (Int) -> Unit = {},
) {

    private val cursor = SearchHitCursor()
    private var query = ""
    private var ignoreAccents = false
    private var activeHighlightPageNumber: Int? = null
    private var snackbar: Snackbar? = null
    private var barBaseTopMargin: Int? = null
    private var publishedTopBarBottom = 0
    private var counterView: TextView? = null
    private var messageView: TextView? = null
    private var pendingLabelRestore: Runnable? = null
    private var previousButton: View? = null
    private var nextButton: View? = null
    private var showHitJob: Job? = null
    private var rawTextCachePage = -1
    private var rawTextCache: String? = null
    private var hitsByPageSource: List<SearchSessionCache.Hit>? = null
    private var hitsByPage: Map<Int, List<SearchSessionCache.Hit>> = emptyMap()
    private val pageMatches = HashMap<Int, PageMatches>()
    private val pendingMatchPages = HashSet<Int>()
    private val matchJobs = ArrayList<Job>()
    private var matchGeneration = 0
    private val matchSource = PDFView.SearchMatchSource { pageIndex -> peekOtherMatches(pageIndex) }

    private val activeSearchListener = object : SearchCoordinator.Listener {
        override fun onProgress(pagesScanned: Int, pageCount: Int) = Unit

        override fun onResults(results: List<SearchResult>, finished: Boolean) {
            if (!cursor.subscribedToActiveSearch) {
                return
            }
            val wasPending = cursor.pendingAutoJump
            cursor.onResults(results, finished)
            if (wasPending) {
                maybeAutoJump()
                updateControls()
                return
            }
            updateControls()
        }
    }

    val isActive: Boolean
        get() = snackbar != null || activeHighlightPageNumber != null

    fun start(searchResult: SearchResult, resultQuery: String?, resultIgnoreAccents: Boolean) {
        query = resultQuery?.trim().takeUnless { it.isNullOrBlank() }
            ?: pdf.lastQuery?.trim().orEmpty()
        ignoreAccents = resultIgnoreAccents
        unsubscribeFromActiveSearch()
        clearPageMatches()
        val session = SearchSessionCache.get(pdf.fileHash, query, ignoreAccents)
        cursor.hasFullSession = session != null
        cursor.hits = session?.hits?.sortedBy { it.resultIndex }
            ?: listOf(
                SearchSessionCache.Hit(
                    pageNumber = searchResult.pageNumber,
                    originalIndex = searchResult.originalIndex,
                    resultIndex = searchResult.searchResultIndexInList,
                    text = searchResult.text,
                    inputStart = searchResult.inputStart,
                    inputEnd = searchResult.inputEnd,
                )
            )
        if (session == null) {
            cursor.subscribedToActiveSearch =
                SearchCoordinator.subscribeIfRunning(pdf.fileHash, query, ignoreAccents, activeSearchListener)
        }
        cursor.restorePosition(searchResult.searchResultIndexInList)
        historyManager.recordJump(ReaderHistoryManager.Origin.SEARCH, searchResult.pageNumber - 1)
        showSnackbar()
        showCurrentHit()
    }

    fun startQuery(rawQuery: String, rawIgnoreAccents: Boolean) {
        reset()
        query = rawQuery.trim()
        ignoreAccents = rawIgnoreAccents
        cursor.autoJumpAnchorPage = binding.pdfView.visiblePageIndex
        val session = SearchSessionCache.get(pdf.fileHash, query, ignoreAccents)
        if (session != null) {
            cursor.hasFullSession = true
            cursor.hits = session.hits.sortedBy { it.resultIndex }
            showSnackbar()
            if (cursor.hits.isEmpty()) {
                enterNoResultsState()
                updateControls()
                return
            }
            cursor.currentPosition = cursor.hits
                .indexOfFirst { it.pageNumber - 1 >= cursor.autoJumpAnchorPage }
                .takeIf { it >= 0 }
                ?: 0
            historyManager.recordJump(ReaderHistoryManager.Origin.SEARCH, cursor.hits[cursor.currentPosition].pageNumber - 1)
            showCurrentHit()
            return
        }
        cursor.pendingAutoJump = true
        cursor.subscribedToActiveSearch = true
        showSnackbar()
        updateControls()
        SearchCoordinator.startOrSubscribe(
            activity,
            pdf.uri?.toString(),
            pdf.password,
            pdf.fileHash,
            query,
            ignoreAccents,
            activeSearchListener,
        )
    }

    private fun maybeAutoJump() {
        val position = cursor.autoJumpTarget()
        if (position != null) {
            historyManager.recordJump(ReaderHistoryManager.Origin.SEARCH, cursor.hits[position].pageNumber - 1)
            showCurrentHit()
        } else if (cursor.noResults) {
            enterNoResultsState()
        }
    }

    private fun unsubscribeFromActiveSearch() {
        cursor.pendingAutoJump = false
        cursor.subscribedToActiveSearch = false
        SearchCoordinator.unsubscribe(activeSearchListener)
    }

    fun clearHighlight() {
        showHitJob?.cancel()
        showHitJob = null
        clearPageMatches()
        binding.pdfView.clearSearchMatches()
        activeHighlightPageNumber = null
    }

    private fun clearPageMatches() {
        matchGeneration++
        matchJobs.forEach { it.cancel() }
        matchJobs.clear()
        pendingMatchPages.clear()
        pageMatches.clear()
        hitsByPageSource = null
        hitsByPage = emptyMap()
    }

    private fun peekOtherMatches(pageIndex: Int): Array<Rect>? {
        val hits = hitsOnPage(pageIndex) ?: return null
        val matches = pageMatches[pageIndex]
        if (matches == null || matches.hitCount != hits.size) {
            requestPageMatches(pageIndex, hits)
        }
        val currentResultIndex = cursor.hits.getOrNull(cursor.currentPosition)?.resultIndex
        return matches?.excluding(currentResultIndex)
    }

    private fun hitsOnPage(pageIndex: Int): List<SearchSessionCache.Hit>? {
        val hits = cursor.hits
        if (hitsByPageSource !== hits) {
            hitsByPageSource = hits
            hitsByPage = hits.groupBy { it.pageNumber - 1 }
        }
        return hitsByPage[pageIndex]
    }

    private fun requestPageMatches(pageIndex: Int, hits: List<SearchSessionCache.Hit>) {
        if (!pendingMatchPages.add(pageIndex)) {
            return
        }
        val generation = matchGeneration
        val matchQueryLength = query.length
        val job = scope.launch {
            val bounds = withContext(Dispatchers.IO) {
                val rawText = binding.pdfView.getPageRawText(pageIndex + 1)
                hitBounds(pageIndex + 1, hits, rawText, matchQueryLength)
            }
            if (generation != matchGeneration) {
                return@launch
            }
            pendingMatchPages.remove(pageIndex)
            pageMatches[pageIndex] =
                PageMatches(hits.size, hits.indices.associate { hits[it].resultIndex to bounds[it] })
            binding.pdfView.invalidate()
        }
        matchJobs.removeAll { it.isCompleted }
        matchJobs.add(job)
    }

    private suspend fun hitBounds(
        pageNumber: Int,
        hits: List<SearchSessionCache.Hit>,
        rawText: String,
        queryLength: Int,
    ): Array<Array<Rect>> {
        val index = NormalizedTextMapper.Index(rawText)
        val starts = IntArray(hits.size)
        val counts = IntArray(hits.size)
        hits.forEachIndexed { position, hit ->
            currentCoroutineContext().ensureActive()
            val matchLength = if (hit.matchLength > 0) hit.matchLength else queryLength
            val rawRange = index.toRawRange(hit.originalIndex, matchLength) ?: return@forEachIndexed
            starts[position] = rawRange.first
            counts[position] = rawRange.last + 1 - rawRange.first
        }
        currentCoroutineContext().ensureActive()
        return binding.pdfView.getPageTextBounds(pageNumber, starts, counts)
    }

    fun reset() {
        unsubscribeFromActiveSearch()
        rawTextCachePage = -1
        rawTextCache = null
        clearHighlight()
        dismissSnackbar()
        cursor.hits = emptyList()
        cursor.currentPosition = -1
        cursor.hasFullSession = false
    }

    fun resetAndReload() {
        if (!isActive) {
            return
        }
        reset()
    }

    fun onActivityDestroyed() {
        unsubscribeFromActiveSearch()
        dismissSnackbar()
    }

    private fun dismissSnackbar() {
        cancelPendingLabelRestore()
        snackbar?.dismiss()
        snackbar = null
        barBaseTopMargin = null
        notifyTopBarBottom(0)
        counterView = null
        messageView = null
        previousButton = null
        nextButton = null
    }

    private fun showSnackbar() {
        if (snackbar != null) {
            return
        }
        val bar = AppSnackbar.make(binding.root, activity.getString(R.string.results), Snackbar.LENGTH_INDEFINITE)
        bar.setAction(activity.getString(R.string.cleared_done)) {
            SearchCoordinator.cancel(pdf.fileHash, query, ignoreAccents)
            unsubscribeFromActiveSearch()
            clearHighlight()
        }
        bar.addCallback(object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                if (snackbar === transientBottomBar) {
                    unsubscribeFromActiveSearch()
                    clearHighlight()
                    cancelPendingLabelRestore()
                    snackbar = null
                    barBaseTopMargin = null
                    notifyTopBarBottom(0)
                    counterView = null
                    messageView = null
                    previousButton = null
                    nextButton = null
                }
            }
        })
        bar.view.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            if (snackbar === bar) {
                publishTopBarBottom(view)
            }
        }
        val marginRefresher = ViewTreeObserver.OnGlobalLayoutListener {
            if (snackbar === bar) {
                refreshTopMargin(bar.view)
            }
        }
        bar.view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                view.viewTreeObserver.addOnGlobalLayoutListener(marginRefresher)
            }

            override fun onViewDetachedFromWindow(view: View) {
                view.viewTreeObserver.removeOnGlobalLayoutListener(marginRefresher)
            }
        })
        val textView = bar.actionMessage { openResultsList() }
        messageView = textView
        (textView.parent as? ViewGroup)?.let { content ->
            val controls = SnackbarSearchControlsBinding.inflate(LayoutInflater.from(content.context), content)
            content.findViewById<View>(com.google.android.material.R.id.snackbar_action)?.let { action ->
                content.removeView(action)
                content.addView(action)
            }
            controls.searchPreviousButton.setOnClickListener { showPrevious() }
            controls.searchNextButton.setOnClickListener { showNext() }
            previousButton = controls.searchPreviousButton
            counterView = controls.searchCounter
            nextButton = controls.searchNextButton
        }
        snackbar = bar
        bar.show()
    }

    private fun showPrevious() {
        if (!cursor.previous()) return
        if (BuildConfig.DEBUG) {
            SearchTestHooks.noteNavigationAction()
        }
        showCurrentHit()
    }

    private fun showNext() {
        if (!cursor.next()) return
        if (BuildConfig.DEBUG) {
            SearchTestHooks.noteNavigationAction()
        }
        showCurrentHit()
    }

    private fun showCurrentHit() {
        cancelPendingLabelRestore()
        val hit = cursor.hits.getOrNull(cursor.currentPosition) ?: return
        showHitJob?.cancel()
        val failHighlight = BuildConfig.DEBUG && SearchTestHooks.consumeSearchHighlightFailure()
        val matchQueryLength = query.length
        showHitJob = scope.launch {
            val cached = if (rawTextCachePage == hit.pageNumber) rawTextCache else null
            val (rawText, textBounds) = withContext(Dispatchers.IO) {
                val text = cached ?: binding.pdfView.getPageRawText(hit.pageNumber)
                val bounds = if (failHighlight) {
                    emptyArray()
                } else {
                    hitBounds(hit.pageNumber, listOf(hit), text, matchQueryLength)[0]
                }
                text to bounds
            }
            if (cursor.hits.getOrNull(cursor.currentPosition) !== hit) {
                return@launch
            }
            rawTextCachePage = hit.pageNumber
            rawTextCache = rawText
            applyCurrentHit(hit, textBounds)
        }
    }

    private fun applyCurrentHit(hit: SearchSessionCache.Hit, textBounds: Array<Rect>) {
        binding.pdfView.showCurrentSearchMatch(hit.pageNumber, textBounds)
        binding.pdfView.setSearchMatchSource(matchSource)
        if (textBounds.isEmpty()) {
            activeHighlightPageNumber = null
            showFailedToHighlightMessage()
            binding.pdfView.jumpUsingPageNumber(hit.pageNumber)
        }
        else {
            activeHighlightPageNumber = hit.pageNumber
            val targetZoom = if (pref.getSearchZoomToResult()) {
                max(binding.pdfView.zoom, binding.pdfView.midZoom).coerceAtMost(binding.pdfView.maxZoom)
            } else {
                binding.pdfView.zoom
            }
            val screenRect =
                binding.pdfView.focusOnPdfRect(hit.pageNumber - 1, unionPdfRect(textBounds), targetZoom)
            if (screenRect == null) {
                binding.pdfView.jumpUsingPageNumber(hit.pageNumber)
            }
            positionSnackbar(screenRect)
        }
        updateControls()
    }

    private fun showFailedToHighlightMessage() {
        val bar = snackbar
        val message = messageView
        if (bar == null || message == null) {
            AppSnackbar.make(binding.root, R.string.failed_to_highlight_search_result, Snackbar.LENGTH_SHORT).show()
            return
        }
        message.text = activity.getString(R.string.failed_to_highlight_search_result)
        val restore = Runnable {
            pendingLabelRestore = null
            messageView?.text = activity.getString(R.string.results)
        }
        pendingLabelRestore = restore
        bar.view.postDelayed(restore, FAILED_HIGHLIGHT_LABEL_MILLIS)
    }

    private fun cancelPendingLabelRestore() {
        val restore = pendingLabelRestore ?: return
        pendingLabelRestore = null
        snackbar?.view?.removeCallbacks(restore)
        messageView?.text = activity.getString(R.string.results)
    }

    private fun unionPdfRect(bounds: Array<Rect>): RectF {
        return RectF(
            bounds.minOf { it.left }.toFloat(),
            bounds.maxOf { it.top }.toFloat(),
            bounds.maxOf { it.right }.toFloat(),
            bounds.minOf { it.bottom }.toFloat(),
        )
    }

    private fun positionSnackbar(matchScreenRect: RectF?) {
        val bar = snackbar ?: return
        val params = bar.view.layoutParams as? FrameLayout.LayoutParams ?: return
        val viewHeight = binding.pdfView.height
        val nearBottom = matchScreenRect != null && viewHeight > 0
                && matchScreenRect.centerY() > viewHeight * BOTTOM_AREA_START
        val gravity = if (nearBottom) {
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        } else {
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
        val baseTopMargin = barBaseTopMargin ?: params.topMargin.also { barBaseTopMargin = it }
        val topMargin = if (nearBottom) topMarginBelowBars(bar.view, baseTopMargin) else baseTopMargin
        if (params.gravity != gravity || params.topMargin != topMargin) {
            params.gravity = gravity
            params.topMargin = topMargin
            bar.view.layoutParams = params
        }
    }

    private fun refreshTopMargin(barView: View) {
        val params = barView.layoutParams as? FrameLayout.LayoutParams ?: return
        val baseTopMargin = barBaseTopMargin ?: return
        if (params.gravity and Gravity.VERTICAL_GRAVITY_MASK != Gravity.TOP) {
            return
        }
        val topMargin = topMarginBelowBars(barView, baseTopMargin)
        if (params.topMargin != topMargin) {
            params.topMargin = topMargin
            barView.layoutParams = params
        }
    }

    private fun publishTopBarBottom(barView: View) {
        val params = barView.layoutParams as? FrameLayout.LayoutParams
        val parent = barView.parent as? View
        val atTop = params != null && params.gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.TOP
        if (!atTop || parent == null || !barView.isAttachedToWindow) {
            notifyTopBarBottom(0)
            return
        }
        val parentLocation = IntArray(2)
        parent.getLocationInWindow(parentLocation)
        notifyTopBarBottom(parentLocation[1] + barView.bottom)
    }

    private fun notifyTopBarBottom(bottomInWindow: Int) {
        if (bottomInWindow == publishedTopBarBottom) {
            return
        }
        publishedTopBarBottom = bottomInWindow
        onTopBarBottomChanged(bottomInWindow)
    }

    private fun topMarginBelowBars(barView: View, baseTopMargin: Int): Int {
        val parent = barView.parent as? View ?: return baseTopMargin
        val parentLocation = IntArray(2)
        parent.getLocationInWindow(parentLocation)
        val statusBarBottom = ViewCompat.getRootWindowInsets(parent)
            ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            ?.top ?: 0
        return SearchBarPlacement.topMargin(baseTopMargin, parentLocation[1], statusBarBottom, visibleAppBarBottom())
    }

    private fun visibleAppBarBottom(): Int {
        if ((activity as? AppCompatActivity)?.supportActionBar?.isShowing != true) {
            return 0
        }
        val container = activity.findViewById<View>(androidx.appcompat.R.id.action_bar_container) ?: return 0
        if (!container.isShown) {
            return 0
        }
        val location = IntArray(2)
        container.getLocationInWindow(location)
        return location[1] + container.height
    }

    private fun updateControls() {
        val controlsVisible = cursor.controlsVisible()
        val visibility = if (controlsVisible) View.VISIBLE else View.GONE
        previousButton?.visibility = visibility
        counterView?.visibility = visibility
        nextButton?.visibility = visibility
        if (!controlsVisible) {
            return
        }
        counterView?.text = activity.getString(R.string.search_result_counter, cursor.currentPosition + 1, cursor.hits.size)
        setButtonEnabled(previousButton, cursor.hits.size > 1)
        setButtonEnabled(nextButton, cursor.hits.size > 1)
    }

    private fun setButtonEnabled(button: View?, enabled: Boolean) {
        button?.isEnabled = enabled
        button?.alpha = if (enabled) 1f else 0.35f
    }

    private fun enterNoResultsState() {
        val label = messageView ?: return
        label.text = activity.getString(R.string.search_no_results)
        label.setOnClickListener(null)
        label.isClickable = false
        label.isEnabled = false
    }

    private fun openResultsList() {
        cursor.pendingAutoJump = false
        Intent(activity, SearchActivity::class.java).also { searchIntent ->
            searchIntent.putExtra(PDF.filePathKey, pdf.uri.toString())
            searchIntent.putExtra(PDF.passwordKey, pdf.password)
            searchIntent.putExtra(PDF.incognitoKey, isIncognito())
            pdf.fileHash?.let { searchIntent.putExtra(PDF.fileHashKey, it) }
            if (query.isNotBlank()) {
                searchIntent.putExtra(PDF.searchQueryKey, query)
            }
            cursor.hits.getOrNull(cursor.currentPosition)?.let { hit ->
                searchIntent.putExtra(PDF.resultPositionInListKey, hit.resultIndex)
            }
            searchIntent.grantPdfReadAccess(pdf.uri.toString())
            launchSearch(searchIntent)
        }
    }

    companion object {
        private const val BOTTOM_AREA_START = 0.6f
        private const val FAILED_HIGHLIGHT_LABEL_MILLIS = 1600L
    }
}

internal class PageMatches(val hitCount: Int, private val bounds: Map<Int, Array<Rect>>) {
    private var excludedResultIndex: Int? = null
    private var others: Array<Rect>? = null

    fun excluding(resultIndex: Int?): Array<Rect> {
        val cached = others
        if (cached != null && excludedResultIndex == resultIndex) {
            return cached
        }
        val result = bounds.entries
            .filter { it.key != resultIndex }
            .flatMap { it.value.asList() }
            .toTypedArray()
        excludedResultIndex = resultIndex
        others = result
        return result
    }
}

internal class SearchHitCursor {
    var hits: List<SearchSessionCache.Hit> = emptyList()
    var currentPosition = -1
    var hasFullSession = false
    var subscribedToActiveSearch = false
    var pendingAutoJump = false
    var autoJumpAnchorPage = 0
    private var finished = false
    var noResults = false
        private set

    fun onResults(results: List<SearchResult>, finished: Boolean) {
        val currentResultIndex = hits.getOrNull(currentPosition)?.resultIndex
        hits = SearchCoordinator.appendHits(hits, results)
        this.finished = finished
        if (finished) {
            subscribedToActiveSearch = false
            hasFullSession = hits.isNotEmpty()
        }
        if (pendingAutoJump) return
        currentPosition = hits.indexOfFirst { it.resultIndex == currentResultIndex }
            .takeIf { it >= 0 }
            ?: currentPosition.coerceIn(0, hits.lastIndex.coerceAtLeast(0))
    }

    fun restorePosition(resultIndex: Int) {
        currentPosition = hits.indexOfFirst { it.resultIndex == resultIndex }.takeIf { it >= 0 } ?: 0
    }

    fun autoJumpTarget(): Int? {
        noResults = false
        val position = hits.indexOfFirst { it.pageNumber - 1 >= autoJumpAnchorPage }
        if (position >= 0) {
            pendingAutoJump = false
            currentPosition = position
            return position
        }
        if (!finished) return null
        pendingAutoJump = false
        if (hits.isEmpty()) {
            noResults = true
            return null
        }
        currentPosition = 0
        return 0
    }

    fun previous(): Boolean {
        if (hits.isEmpty()) return false
        if (pendingAutoJump) {
            pendingAutoJump = false
            currentPosition = hits.lastIndex
        } else if (hits.size < 2) {
            return false
        } else {
            currentPosition = if (currentPosition > 0) currentPosition - 1 else hits.lastIndex
        }
        return true
    }

    fun next(): Boolean {
        if (hits.isEmpty()) return false
        if (pendingAutoJump) {
            pendingAutoJump = false
            currentPosition = 0
        } else if (hits.size < 2) {
            return false
        } else {
            currentPosition = if (currentPosition < hits.lastIndex) currentPosition + 1 else 0
        }
        return true
    }

    fun controlsVisible(): Boolean = (hasFullSession || subscribedToActiveSearch) && hits.isNotEmpty()
}
