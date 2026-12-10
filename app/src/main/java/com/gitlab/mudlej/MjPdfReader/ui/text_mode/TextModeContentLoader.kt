// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.net.Uri
import androidx.annotation.MainThread
import androidx.appcompat.app.AppCompatActivity
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.core.debug.WeakRegistry
import com.gitlab.mudlej.MjPdfReader.core.debug.PdfExtractorDebug
import androidx.core.view.doOnNextLayout
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.gitlab.mudlej.MjPdfReader.pdf.PageCharMetrics
import com.gitlab.mudlej.MjPdfReader.pdf.PageObjectRegions
import com.gitlab.mudlej.MjPdfReader.pdf.PageTextInputs
import com.gitlab.mudlej.MjPdfReader.pdf.PdfExtractor
import com.gitlab.mudlej.MjPdfReader.pdf.TableOfContentsEntry
import com.gitlab.mudlej.MjPdfReader.pdf.createPdfExtractor
import com.shockwave.pdfium.PageTextTooLargeException
import com.shockwave.pdfium.PdfiumCore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

data class TextModeSwitches(
    val joinParagraphs: Boolean,
    val detectHeadings: Boolean,
    val detectCodeBlocks: Boolean,
    val hidePageHeadersAndFooters: Boolean,
    val showImages: Boolean,
)

class TextModeContentLoader(
    private val activity: AppCompatActivity,
    private val recyclerView: RecyclerView,
    private val joinParagraphs: () -> Boolean,
    private val detectHeadings: () -> Boolean,
    private val detectCodeBlocks: () -> Boolean,
    private val hidePageHeadersAndFooters: () -> Boolean = { false },
    private val showImages: () -> Boolean = { false },
) {

    var pageCount = 0
        private set
    val closing: Boolean
        get() = isClosing

    private lateinit var pdfExtractor: PdfExtractor
    private lateinit var adapter: TextModePageAdapter
    private lateinit var layoutManager: LinearLayoutManager
    private lateinit var currentPageIndex: () -> Int

    private var pendingExtractor: PdfExtractor? = null
    private var documentProfile: DocumentTextProfile? = null
    private var documentProfileReady = false
    private var documentProfileHasImages = false
    private var documentUri: Uri? = null
    private var documentPassword: String? = null
    val figureBitmaps = TextModeFigureBitmaps(activity.lifecycleScope) { key, size -> renderFigure(key, size) }

    @Volatile
    private var isClosing = false
    private val extractionMutex = Mutex()
    private val extractionJobs = Collections.synchronizedSet(mutableSetOf<Job>())
    private val loadingPages = mutableSetOf<Int>()
    private val loadingJobs = HashMap<Int, Job>()
    private val textCache = LinkedHashMap<Int, CharSequence>(CACHE_PAGE_LIMIT, 0.75f, true)
    private val preparedPages = HashMap<Int, PageTextInputs>()
    private val firstPage = AtomicReference<FirstPage?>(null)
    @Volatile
    private var firstPageJob: Job? = null
    private var cacheGeneration = 0
    private val loadVisiblePagesRunnable = Runnable {
        if (::layoutManager.isInitialized) {
            loadVisiblePages()
        }
    }

    init {
        if (BuildConfig.DEBUG) {
            debugInstances?.add(this)
        }
    }

    data class TextCacheStats(val entryCount: Int, val pageKeys: List<Int>)

    @MainThread
    fun debugTextCacheStats(): TextCacheStats? {
        if (!BuildConfig.DEBUG) {
            return null
        }
        return TextCacheStats(
            entryCount = textCache.size,
            pageKeys = textCache.keys.toList(),
        )
    }

    @MainThread
    fun debugFigureCacheStats(): TextModeFigureBitmaps.Stats? {
        if (!BuildConfig.DEBUG) {
            return null
        }
        return figureBitmaps.stats()
    }

    suspend fun open(uri: Uri, password: String?): Boolean {
        return withContext(Dispatchers.IO) {
            val extractor = extractionMutex.withLock {
                try {
                    createPdfExtractor(activity, uri, password).also { created ->
                        if (isClosing) {
                            created.close()
                        } else {
                            pendingExtractor = created
                        }
                    }
                } catch (throwable: Throwable) {
                    null
                }
            } ?: return@withContext false

            extractionMutex.withLock {
                if (isClosing) {
                    extractor.close()
                    if (pendingExtractor === extractor) {
                        pendingExtractor = null
                    }
                    return@withLock false
                }

                pdfExtractor = extractor
                pendingExtractor = null
                documentProfile = null
                documentProfileReady = false
                documentProfileHasImages = false
                documentUri = uri
                documentPassword = password
                pageCount = pdfExtractor.getPageCount()
                if (BuildConfig.DEBUG) {
                    PdfExtractorDebug.awaitTextModeSetupGate()
                }
                true
            }
        }
    }

    fun attach(
        adapter: TextModePageAdapter,
        layoutManager: LinearLayoutManager,
        currentPageIndex: () -> Int,
    ) {
        this.adapter = adapter
        this.layoutManager = layoutManager
        this.currentPageIndex = currentPageIndex
        adapter.attachFigures(figureBitmaps, ::openFigure)
    }

    @MainThread
    fun trimFigureMemory(level: Int) {
        if (isClosing) return
        val action = TextModeFigureBitmaps.trimActionFor(level)
        if (action == TextModeFigureBitmaps.TrimAction.NONE) return
        figureBitmaps.trim(action)
        if (action == TextModeFigureBitmaps.TrimAction.QUARTER) refreshVisibleFigures()
    }

    @MainThread
    fun refreshVisibleFigures() {
        if (isClosing || !::adapter.isInitialized) return
        adapter.refreshVisibleFigures()
    }

    @MainThread
    fun openFigure(span: TextModeFigureSpan) {
        if (isClosing) return
        val uri = documentUri ?: return
        val intent = TextModeFigureActivity.intent(
            activity,
            uri.toString(),
            documentPassword,
            activity.intent.getBooleanExtra(PDF.incognitoKey, false),
            span.pageIndex,
            span.region,
        )
        runCatching { activity.startActivity(intent) }
    }

    suspend fun hasText(): Boolean? = withContext(Dispatchers.IO) {
        val pages = extractionMutex.withLock {
            if (isClosing || !::pdfExtractor.isInitialized) 0 else pageCount
        }
        TextModeTextPresence.hasText(pages) { pageNumber ->
            extractionMutex.withLock {
                if (isClosing) null else pdfExtractor.getPageCharCount(pageNumber)
            }
        }
    }

    private suspend fun renderFigure(key: TextModeFigureKey, size: TextModeFigureSize) = withContext(Dispatchers.IO) {
        extractionMutex.withLock {
            if (isClosing || !::pdfExtractor.isInitialized) {
                null
            } else {
                pdfExtractor.renderPageRegion(
                    key.pageIndex + 1, key.left, key.bottom, key.right, key.top, size.widthPx, size.heightPx,
                )
            }
        }
    }

    fun prepareFirstPage(pageIndex: Int, switches: TextModeSwitches) {
        if (isClosing || pageIndex !in 0 until pageCount) return
        val job = activity.lifecycleScope.launch(Dispatchers.IO) {
            val prepared = extractionMutex.withLock {
                if (isClosing) return@withLock false
                firstPage.set(FirstPage(pageIndex, switches, extractPageState(pageIndex, switches)))
                true
            }
            if (prepared) {
                withContext(Dispatchers.Main) {
                    if (::adapter.isInitialized && !isClosing) {
                        showPreparedFirstPage(pageIndex)
                        scheduleLoadVisiblePages()
                    }
                }
            }
        }
        firstPageJob = job
        extractionJobs.add(job)
        job.invokeOnCompletion { extractionJobs.remove(job) }
    }

    suspend fun awaitFirstPage(timeoutMillis: Long) {
        val job = firstPageJob ?: return
        withTimeoutOrNull(timeoutMillis) { job.join() }
    }

    @MainThread
    fun showPreparedFirstPage(pageIndex: Int) {
        if (isClosing || !::adapter.isInitialized) return
        val state = takeFirstPage(pageIndex, currentSwitches()) ?: return
        if (state is TextModePageState.Ready) {
            cacheText(state.pageIndex, state.text)
        }
        updatePageState(state)
    }

    private fun takeFirstPage(pageIndex: Int, switches: TextModeSwitches): TextModePageState? {
        val prepared = firstPage.get() ?: return null
        if (prepared.pageIndex != pageIndex || !firstPage.compareAndSet(prepared, null)) return null
        return prepared.state.takeIf { prepared.switches == switches }
    }

    private fun currentSwitches() = TextModeSwitches(
        joinParagraphs(),
        detectHeadings(),
        detectCodeBlocks(),
        hidePageHeadersAndFooters(),
        showImages(),
    )

    fun loadAround(pageIndex: Int) {
        for (index in pageIndex - PREFETCH_DISTANCE..pageIndex + PREFETCH_DISTANCE) {
            loadPage(index)
        }
    }

    fun loadTargetWindow(pageIndex: Int) {
        val window = (pageIndex - PREFETCH_DISTANCE)..(pageIndex + JUMP_LOAD_AHEAD)
        cancelLoadsOutside(window)
        loadPage(pageIndex)
        for (index in pageIndex + 1..window.last) {
            loadPage(index)
        }
        for (index in pageIndex - 1 downTo window.first) {
            loadPage(index)
        }
    }

    private fun cancelLoadsOutside(keep: IntRange) {
        if (loadingJobs.isEmpty()) return
        for ((page, job) in loadingJobs.toList()) {
            if (page !in keep) {
                job.cancel()
            }
        }
    }

    fun loadVisiblePages() {
        val firstVisiblePage = layoutManager.findFirstVisibleItemPosition()
        val lastVisiblePage = layoutManager.findLastVisibleItemPosition()
        if (firstVisiblePage == RecyclerView.NO_POSITION || lastVisiblePage == RecyclerView.NO_POSITION) {
            loadAround(currentPageIndex())
            return
        }

        for (index in (firstVisiblePage - PREFETCH_DISTANCE)..(lastVisiblePage + PREFETCH_DISTANCE)) {
            loadPage(index)
        }
    }

    fun scheduleLoadVisiblePages() {
        recyclerView.removeCallbacks(loadVisiblePagesRunnable)
        recyclerView.post(loadVisiblePagesRunnable)
    }

    fun retryPage(pageIndex: Int) {
        loadPage(pageIndex, force = true)
    }

    fun close() {
        isClosing = true
        if (BuildConfig.DEBUG) {
            debugInstances?.remove(this)
        }
        recyclerView.removeCallbacks(loadVisiblePagesRunnable)
        firstPage.set(null)
        figureBitmaps.close()
        synchronized(extractionJobs) {
            extractionJobs.toList()
        }.forEach { it.cancel() }
        CoroutineScope(Dispatchers.IO + NonCancellable).launch {
            extractionMutex.withLock {
                pendingExtractor?.close()
                pendingExtractor = null
                if (::pdfExtractor.isInitialized) {
                    pdfExtractor.close()
                }
            }
        }
    }

    private fun loadPage(pageIndex: Int, force: Boolean = false) {
        if (pageIndex !in 0 until pageCount) return

        textCache[pageIndex]?.let { cachedText ->
            val currentState = adapter.pageState(pageIndex)
            if (currentState !is TextModePageState.Ready || currentState.text !== cachedText) {
                updatePageState(TextModePageState.Ready(pageIndex, cachedText))
                scheduleLoadVisiblePages()
            }
            return
        }
        if (loadingPages.contains(pageIndex)) return
        takeFirstPage(pageIndex, currentSwitches())?.let { state ->
            if (state is TextModePageState.Ready) {
                cacheText(state.pageIndex, state.text)
            }
            updatePageState(state)
            scheduleLoadVisiblePages()
            return
        }
        if (!force) {
            when (adapter.pageState(pageIndex)) {
                is TextModePageState.Ready,
                is TextModePageState.Empty,
                is TextModePageState.Error,
                is TextModePageState.TooLarge -> return
                else -> Unit
            }
        }

        loadingPages.add(pageIndex)
        updatePageState(TextModePageState.Loading(pageIndex))
        val switches = currentSwitches()
        val generation = cacheGeneration
        val job = activity.lifecycleScope.launch(Dispatchers.IO) {
            val state = extractionMutex.withLock {
                takeFirstPage(pageIndex, switches) ?: run {
                    val relevant = withContext(Dispatchers.Main) {
                        isPageStillWanted(pageIndex) && !textCache.containsKey(pageIndex)
                    }
                    if (relevant) extractPageState(pageIndex, switches) else null
                }
            }

            withContext(Dispatchers.Main) {
                loadingPages.remove(pageIndex)
                if (state == null) {
                    if (adapter.pageState(pageIndex) is TextModePageState.Loading) {
                        updatePageState(TextModePageState.NotLoaded(pageIndex))
                    }
                    return@withContext
                }
                if (generation != cacheGeneration) {
                    if (adapter.pageState(pageIndex) is TextModePageState.Loading) {
                        updatePageState(TextModePageState.NotLoaded(pageIndex))
                    }
                    if (isPageStillWanted(pageIndex)) {
                        loadPage(pageIndex)
                    }
                    return@withContext
                }
                if (state is TextModePageState.Ready) {
                    cacheText(state.pageIndex, state.text)
                }
                updatePageState(state)
                scheduleLoadVisiblePages()
            }
        }
        extractionJobs.add(job)
        loadingJobs[pageIndex] = job
        job.invokeOnCompletion { cause ->
            extractionJobs.remove(job)
            recyclerView.post {
                if (loadingJobs[pageIndex] === job) {
                    loadingJobs.remove(pageIndex)
                }
                if (cause != null && loadingPages.remove(pageIndex)) {
                    if (adapter.pageState(pageIndex) is TextModePageState.Loading) {
                        updatePageState(TextModePageState.NotLoaded(pageIndex))
                    }
                }
            }
        }
    }

    private suspend fun extractPageState(pageIndex: Int, switches: TextModeSwitches): TextModePageState {
        return try {
            val text = extractPageText(pageIndex, switches)
            if (text.isBlank()) {
                TextModePageState.Empty(pageIndex)
            } else {
                TextModePageState.Ready(pageIndex, text)
            }
        } catch (tooLarge: PageTextTooLargeException) {
            TextModePageState.TooLarge(pageIndex)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            TextModePageState.Error(pageIndex, throwable.message.orEmpty())
        }
    }

    private suspend fun extractPageText(pageIndex: Int, switches: TextModeSwitches): CharSequence {
        val reflowOff = !switches.joinParagraphs && !switches.detectHeadings && !switches.detectCodeBlocks
        if (reflowOff && !switches.hidePageHeadersAndFooters && !switches.showImages) {
            return TextModeTextFormatter.format(pdfExtractor.getPageTextOrThrow(pageIndex + 1))
        }
        return pdfExtractor.holdingPage(pageIndex + 1) { formatHeldPage(pageIndex, switches, reflowOff) }
    }

    private suspend fun formatHeldPage(pageIndex: Int, switches: TextModeSwitches, reflowOff: Boolean): CharSequence {
        val prepared = takePreparedPage(pageIndex)
        val objectRegions = when {
            !switches.showImages -> null
            prepared?.hasObjectRegions == true -> prepared.objectRegions
            else -> pdfExtractor.getPageObjectRegions(pageIndex + 1)
        }
        val pageHasImages = objectRegions?.let(::hasImageObjects) == true
        if (reflowOff && !switches.hidePageHeadersAndFooters && !pageHasImages) {
            return TextModeTextFormatter.format(pdfExtractor.getPageTextOrThrow(pageIndex + 1))
        }
        var metrics: PageCharMetrics? = null
        var metricsLoaded = false
        if (prepared?.metricsComplete == true) {
            metrics = prepared.metrics
            metricsLoaded = true
        }
        var profile: DocumentTextProfile? = null
        var profileLoaded = false
        suspend fun profile(): DocumentTextProfile? {
            if (!profileLoaded) {
                val known = if (metricsLoaded) PageTextInputs(metrics, objectRegions, true, switches.showImages) else null
                profile = documentProfileFor(switches.showImages, pageIndex, known)
                profileLoaded = true
            }
            return profile
        }
        if (reflowOff && profile()?.repeatingLines?.isEmpty != false && !pageHasImages) {
            return TextModeTextFormatter.format(pdfExtractor.getPageTextOrThrow(pageIndex + 1))
        }
        if (!metricsLoaded) {
            metrics = pdfExtractor.getPageCharMetrics(pageIndex + 1)
            metricsLoaded = true
        }
        val structuredText = metrics?.let {
            val pageProfile = profile()
            runCatching {
                StructuredTextFormatter.format(
                    it,
                    switches.joinParagraphs,
                    switches.detectHeadings,
                    switches.detectCodeBlocks,
                    pageProfile,
                    pageIndex,
                    switches.hidePageHeadersAndFooters,
                    objectRegions,
                    switches.showImages,
                )
            }.getOrNull()
        }
        if (structuredText != null) return TextModeFigureSpan.install(structuredText, pageIndex, figureBitmaps)
        val rawText = pdfExtractor.getPageTextOrThrow(pageIndex + 1)
        if (rawText.isBlank() && pageHasImages && objectRegions != null) {
            figuresOnlyText(objectRegions, profile(), pageIndex, switches.hidePageHeadersAndFooters)?.let { figures ->
                return TextModeFigureSpan.install(figures, pageIndex, figureBitmaps)
            }
        }
        return if (switches.joinParagraphs) {
            TextModeTextFormatter.formatJoined(rawText)
        } else {
            TextModeTextFormatter.format(rawText)
        }
    }

    private fun takePreparedPage(pageIndex: Int): PageTextInputs? {
        if (preparedPages.isEmpty()) return null
        val prepared = preparedPages.remove(pageIndex)
        preparedPages.keys.removeAll { abs(it - pageIndex) > JUMP_LOAD_AHEAD }
        return prepared
    }

    private fun figuresOnlyText(
        objectRegions: PageObjectRegions,
        profile: DocumentTextProfile?,
        pageIndex: Int,
        hidePageHeadersAndFooters: Boolean,
    ): CharSequence? {
        return runCatching {
            StructuredTextFormatter.formatFigures(objectRegions, profile, pageIndex, hidePageHeadersAndFooters)
        }.getOrNull()
    }

    private fun hasImageObjects(objectRegions: PageObjectRegions): Boolean = FigureRegionFinder.mayHoldFigures(objectRegions)

    private suspend fun documentProfileFor(showImages: Boolean, pageIndex: Int, known: PageTextInputs?): DocumentTextProfile? {
        if (documentProfileReady && (!showImages || documentProfileHasImages)) return documentProfile
        val built = try {
            withContext(NonCancellable) { buildDocumentProfile(showImages, pageIndex, known) }
        } catch (throwable: Throwable) {
            null
        }
        if (isClosing) return null
        documentProfile = built
        documentProfileReady = true
        documentProfileHasImages = showImages
        return built
    }

    private suspend fun buildDocumentProfile(showImages: Boolean, pageIndex: Int, known: PageTextInputs?): DocumentTextProfile? {
        val builder = DocumentTextProfileBuilder(PdfiumCore::mapPresentationFormMarks)
        val kept = (pageIndex - PREFETCH_DISTANCE)..(pageIndex + PREFETCH_DISTANCE)
        preparedPages.clear()
        val complete = coroutineScope {
            val samples = ArrayList<Deferred<DocumentTextProfileSample>>()
            for (sampleIndex in DocumentTextProfileBuilder.samplePageIndexes(pageCount)) {
                if (isClosing) break
                val inputs = if (sampleIndex == pageIndex && known != null) {
                    known
                } else {
                    pdfExtractor.getPageTextInputs(sampleIndex + 1, sampleIndex == pageIndex, showImages)
                }
                if (sampleIndex != pageIndex && sampleIndex in kept && inputs.metricsComplete) preparedPages[sampleIndex] = inputs
                val metrics = inputs.metrics
                val objectRegions = inputs.objectRegions
                if (metrics == null && objectRegions == null) continue
                samples.add(async(Dispatchers.Default) {
                    DocumentTextProfileBuilder.sample(sampleIndex, metrics, objectRegions, PdfiumCore::mapPresentationFormMarks)
                })
            }
            val ready = samples.awaitAll()
            if (isClosing) {
                false
            } else {
                ready.forEach(builder::add)
                true
            }
        }
        if (!complete) return null
        val outline = ArrayList<DocumentOutlineEntry>()
        runCatching { collectOutline(pdfExtractor.getTableOfContents(), outline) }
        return builder.build(outline, pageCount)
    }

    private fun collectOutline(entries: List<TableOfContentsEntry>, into: MutableList<DocumentOutlineEntry>) {
        for (entry in entries) {
            val title = entry.title
            if (!title.isNullOrBlank()) into.add(DocumentOutlineEntry(title, entry.level, entry.pageIdx.toInt()))
            if (entry.hasSubEntries()) collectOutline(entry.subEntries, into)
        }
    }

    fun invalidateAndReload() {
        if (recyclerView.isComputingLayout) {
            recyclerView.post { invalidateAndReload() }
            return
        }
        cacheGeneration++
        firstPage.set(null)
        textCache.clear()
        if (!showImages()) figureBitmaps.clear()
        if (!::adapter.isInitialized || !::layoutManager.isInitialized) return

        val firstVisiblePage = layoutManager.findFirstVisibleItemPosition()
        val lastVisiblePage = layoutManager.findLastVisibleItemPosition()
        adapter.submitPageCount(pageCount)
        if (firstVisiblePage == RecyclerView.NO_POSITION || lastVisiblePage == RecyclerView.NO_POSITION) {
            loadTargetWindow(currentPageIndex())
        } else {
            for (index in (firstVisiblePage - PREFETCH_DISTANCE)..(lastVisiblePage + PREFETCH_DISTANCE)) {
                loadPage(index)
            }
        }
        recyclerView.doOnNextLayout { loadVisiblePages() }
    }

    private fun isPageStillWanted(pageIndex: Int): Boolean {
        if (isClosing || !::layoutManager.isInitialized) return false

        val nearCurrent = pageIndex in (currentPageIndex() - PREFETCH_DISTANCE)..(currentPageIndex() + JUMP_LOAD_AHEAD)
        if (nearCurrent) return true

        val firstVisiblePage = layoutManager.findFirstVisibleItemPosition()
        val lastVisiblePage = layoutManager.findLastVisibleItemPosition()
        if (firstVisiblePage == RecyclerView.NO_POSITION || lastVisiblePage == RecyclerView.NO_POSITION) return true

        return pageIndex in (firstVisiblePage - PREFETCH_DISTANCE)..(lastVisiblePage + PREFETCH_DISTANCE)
    }

    private fun updatePageState(state: TextModePageState) {
        if (recyclerView.isComputingLayout || recyclerView.isInLayout) {
            recyclerView.post { updatePageState(state) }
            return
        }
        if (state is TextModePageState.Loading && !loadingPages.contains(state.pageIndex)) {
            return
        }
        adapter.updatePageState(state)
    }

    private fun cacheText(pageIndex: Int, text: CharSequence) {
        textCache[pageIndex] = text
        if (textCache.size <= CACHE_PAGE_LIMIT) return

        val firstVisiblePage = layoutManager.findFirstVisibleItemPosition()
        val lastVisiblePage = layoutManager.findLastVisibleItemPosition()
        val protectedRange = if (firstVisiblePage == RecyclerView.NO_POSITION || lastVisiblePage == RecyclerView.NO_POSITION) {
            (currentPageIndex() - PREFETCH_DISTANCE)..(currentPageIndex() + JUMP_LOAD_AHEAD)
        } else {
            (firstVisiblePage - PREFETCH_DISTANCE)..(lastVisiblePage + PREFETCH_DISTANCE)
        }

        val iterator = textCache.keys.iterator()
        while (textCache.size > CACHE_PAGE_LIMIT && iterator.hasNext()) {
            val eldestPageIndex = iterator.next()
            if (eldestPageIndex == pageIndex || eldestPageIndex in protectedRange) continue
            iterator.remove()
            updatePageState(TextModePageState.NotLoaded(eldestPageIndex))
        }
    }

    private class FirstPage(val pageIndex: Int, val switches: TextModeSwitches, val state: TextModePageState)

    companion object {
        private val debugInstances = if (BuildConfig.DEBUG) WeakRegistry<TextModeContentLoader>() else null

        fun debugLiveInstances(): List<TextModeContentLoader> = debugInstances?.snapshot().orEmpty()

        private const val PREFETCH_DISTANCE = 2
        private const val JUMP_LOAD_AHEAD = 8
        private const val CACHE_PAGE_LIMIT = 24
    }
}
