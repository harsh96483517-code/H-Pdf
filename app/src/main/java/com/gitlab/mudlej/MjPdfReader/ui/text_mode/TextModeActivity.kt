// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnNextLayout
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.ui.reader.DocumentState
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.gitlab.mudlej.MjPdfReader.pdf.grantPdfReadAccess
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityTextModeBinding
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.AppDatabase
import com.gitlab.mudlej.MjPdfReader.data.entity.TextModeReflowOverride
import com.gitlab.mudlej.MjPdfReader.ui.gotopage.GoToPageActivity
import com.gitlab.mudlej.MjPdfReader.ui.gotopage.showGoToPageDialog
import com.gitlab.mudlej.MjPdfReader.ui.tableofcontents.TableOfContentsActivity
import com.gitlab.mudlej.MjPdfReader.ui.tableofcontents.TableOfContentsState
import com.gitlab.mudlej.MjPdfReader.core.ui.WindowChrome
import com.gitlab.mudlej.MjPdfReader.core.ui.applyIncognitoNightModeFromIntent
import com.gitlab.mudlej.MjPdfReader.core.ui.applyIncognitoOverlayFromIntent
import com.google.android.material.slider.Slider
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TextModeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTextModeBinding
    private lateinit var adapter: TextModePageAdapter
    private lateinit var layoutManager: LinearLayoutManager
    private lateinit var pdfRepository: PdfRepository
    private lateinit var historyPolicy: HistoryPolicy
    private lateinit var contentLoader: TextModeContentLoader
    private lateinit var controlsController: TextModeControlsController
    private lateinit var pdfUri: Uri

    private val typographyController = TextModeTypographyController(
        this,
        { settings },
        ::updateSettings,
        ReflowControls(
            getJoinParagraphs = { joinParagraphsEnabled },
            getDetectHeadings = { detectHeadingsEnabled },
            getCodeBlocks = { codeBlocksEnabled },
            getHidePageHeadersAndFooters = { hidePageHeadersAndFootersEnabled },
            getShowImages = { showImagesEnabled },
            onJoinParagraphsChanged = ::setJoinParagraphs,
            onDetectHeadingsChanged = ::setDetectHeadings,
            onCodeBlocksChanged = ::setCodeBlocks,
            onHidePageHeadersAndFootersChanged = ::setHidePageHeadersAndFooters,
            onShowImagesChanged = ::setShowImages,
            onReset = ::resetReflowOverrides,
        ),
    )

    private var pdfPassword: String? = null
    private var fileHash: String? = null
    private var pageCount = 0
    private var currentPageIndex = 0
    private var sliderTracking = false
    private var sliderGestureCancelled = false
    private var resultPrepared = false
    private var settings = TextModeSettings()
    private var joinParagraphsOverride: Boolean? = null
    private var detectHeadingsOverride: Boolean? = null
    private var codeBlocksOverride: Boolean? = null
    private var hidePageHeadersAndFootersOverride: Boolean? = null
    private var showImagesOverride: Boolean? = null
    private var reflowOverridesKnown = false
    private var tableOfContentsState = TableOfContentsState()
    private var savedPageIndex = -1
    private var setupJob: Job? = null
    private var requestedPageIndex = RecyclerView.NO_POSITION
    private var holdAttempts = 0
    private var imagesOnlyNoticeDone = false
    private var imagesOnlyNotice: AlertDialog? = null

    private val tableOfContentsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        result.data?.let { tableOfContentsState = TableOfContentsState.from(it) }
        if (result.resultCode == PDF.TABLE_OF_CONTENTS_RESULT_OK) {
            val pageIndex = result.data?.getIntExtra(PDF.chosenTableOfContentsEntryKey, currentPageIndex)
                ?: return@registerForActivityResult
            scrollToPage(pageIndex)
        }
    }

    private val goToPageGridLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == PDF.GO_TO_PAGE_RESULT_OK) {
            val pageIndex = result.data?.getIntExtra(PDF.chosenPageIndexKey, -1) ?: -1
            if (pageIndex >= 0) {
                scrollToPage(pageIndex)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applyIncognitoNightModeFromIntent()
        super.onCreate(savedInstanceState)
        applyIncognitoOverlayFromIntent()
        binding = ActivityTextModeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupWindowChrome()
        createCoreServices()
        restoreState(savedInstanceState)
        initPdfProperties()
        if (!::pdfUri.isInitialized) return
        startDocumentSetup()
    }

    private fun setupWindowChrome() {
        WindowChrome.show(this, window, supportActionBar)
        WindowChrome.enterFullscreen(window)
        ViewCompat.setOnApplyWindowInsetsListener(binding.readerControlsCard) { view, insets ->
            val bottomInset = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            val params = view.layoutParams as ViewGroup.MarginLayoutParams
            val margin = resources.getDimensionPixelSize(R.dimen.spacing_medium) + bottomInset
            if (params.bottomMargin != margin) {
                params.bottomMargin = margin
                view.layoutParams = params
            }
            insets
        }
    }

    private fun createCoreServices() {
        pdfRepository = PdfRepository(AppDatabase.getInstance(applicationContext))
        val sharedPreferences = PreferenceManager.getDefaultSharedPreferences(this)
        settings = TextModeSettings.load(sharedPreferences)
        val preferences = Preferences(sharedPreferences)
        historyPolicy = HistoryPolicy(preferences) { intent.getBooleanExtra(PDF.incognitoKey, false) }
        val hideDelayMillis = preferences.getHideDelay().toLong() + CONTROLS_EXTRA_HIDE_DELAY_MS
        contentLoader = TextModeContentLoader(
            this,
            binding.textPagesRecyclerView,
            { joinParagraphsEnabled },
            { detectHeadingsEnabled },
            { codeBlocksEnabled },
            { hidePageHeadersAndFootersEnabled },
            { showImagesEnabled },
        )
        controlsController = TextModeControlsController(binding, hideDelayMillis)
    }

    private fun startDocumentSetup() {
        applyReaderTheme()
        val knownFileHash = fileHash
        val requestedPageIndex = currentPageIndex
        val savedSwitches = if (reflowOverridesKnown) currentSwitches() else null
        setupJob = lifecycleScope.launch {
            showLoading()
            val setup = withContext(Dispatchers.IO) {
                if (!contentLoader.open(pdfUri, pdfPassword)) return@withContext null
                val pages = contentLoader.pageCount
                if (pages <= 0) return@withContext DocumentSetup(pages, knownFileHash, null)
                val firstPageIndex = requestedPageIndex.coerceIn(0, pages - 1)
                val guessedSwitches = savedSwitches ?: switchesFor(null)
                contentLoader.prepareFirstPage(firstPageIndex, guessedSwitches)
                val hash = knownFileHash ?: pdfRepository.resolveIdentity(this@TextModeActivity, pdfUri)
                val override = if (savedSwitches == null) hash?.let { pdfRepository.findTextModeReflow(it) } else null
                val switches = savedSwitches ?: switchesFor(override)
                if (switches != guessedSwitches) contentLoader.prepareFirstPage(firstPageIndex, switches)
                DocumentSetup(pages, hash, override)
            }
            if (setup == null) {
                if (!contentLoader.closing) {
                    badFileExit()
                }
                return@launch
            }
            pageCount = setup.pageCount
            if (pageCount <= 0) {
                badFileExit()
                return@launch
            }
            fileHash = setup.fileHash
            setup.override?.let { override ->
                joinParagraphsOverride = override.textModeJoinParagraphs
                detectHeadingsOverride = override.textModeDetectHeadings
                codeBlocksOverride = override.textModeCodeBlocks
                hidePageHeadersAndFootersOverride = override.textModeHidePageHeadersAndFooters
                showImagesOverride = override.textModeShowImages
            }
            reflowOverridesKnown = true
            currentPageIndex = currentPageIndex.coerceIn(0, pageCount - 1)
            contentLoader.awaitFirstPage(FIRST_PAGE_WAIT_MS)
            initReader()
            hideLoading()
            showImagesOnlyNotice()
        }
    }

    private fun showImagesOnlyNotice() {
        if (imagesOnlyNoticeDone) return
        lifecycleScope.launch {
            if (contentLoader.hasText() != false || isFinishing || imagesOnlyNoticeDone) return@launch
            if (imagesOnlyNotice != null) return@launch
            imagesOnlyNotice = MaterialAlertDialogBuilder(this@TextModeActivity)
                .setTitle(R.string.text_mode)
                .setMessage(R.string.text_mode_images_only)
                .setPositiveButton(R.string.ok) { _, _ -> imagesOnlyNoticeDone = true }
                .setOnCancelListener { imagesOnlyNoticeDone = true }
                .show()
        }
    }

    private fun currentSwitches() = TextModeSwitches(
        joinParagraphsEnabled,
        detectHeadingsEnabled,
        codeBlocksEnabled,
        hidePageHeadersAndFootersEnabled,
        showImagesEnabled,
    )

    private fun switchesFor(override: TextModeReflowOverride?) = TextModeSwitches(
        override?.textModeJoinParagraphs ?: DEFAULT_JOIN_PARAGRAPHS,
        override?.textModeDetectHeadings ?: DEFAULT_DETECT_HEADINGS,
        override?.textModeCodeBlocks ?: DEFAULT_CODE_BLOCKS,
        override?.textModeHidePageHeadersAndFooters ?: DEFAULT_HIDE_PAGE_HEADERS_AND_FOOTERS,
        override?.textModeShowImages ?: DEFAULT_SHOW_IMAGES,
    )

    private class DocumentSetup(val pageCount: Int, val fileHash: String?, val override: TextModeReflowOverride?)

    private fun restoreState(savedInstanceState: Bundle?) {
        tableOfContentsState = savedInstanceState?.let { TableOfContentsState.from(it) } ?: TableOfContentsState.from(intent)
        currentPageIndex = savedInstanceState?.getInt(CURRENT_PAGE_KEY)
            ?: intent.getIntExtra(PDF.pageNumberKey, 0)
        fileHash = savedInstanceState?.getString(PDF.fileHashKey)
            ?: intent.getStringExtra(PDF.fileHashKey)
        savedPageIndex = currentPageIndex
        imagesOnlyNoticeDone = savedInstanceState?.getBoolean(IMAGES_ONLY_NOTICE_KEY) ?: false
        savedInstanceState?.getIntArray(REFLOW_OVERRIDES_KEY)?.takeIf { it.size == REFLOW_OVERRIDE_COUNT }?.let { saved ->
            joinParagraphsOverride = decodeOverride(saved[0])
            detectHeadingsOverride = decodeOverride(saved[1])
            codeBlocksOverride = decodeOverride(saved[2])
            hidePageHeadersAndFootersOverride = decodeOverride(saved[3])
            showImagesOverride = decodeOverride(saved[4])
            reflowOverridesKnown = true
        }
    }

    private fun encodeOverride(value: Boolean?): Int = when (value) {
        null -> OVERRIDE_UNSET
        true -> OVERRIDE_ON
        false -> OVERRIDE_OFF
    }

    private fun decodeOverride(value: Int): Boolean? = when (value) {
        OVERRIDE_ON -> true
        OVERRIDE_OFF -> false
        else -> null
    }

    private fun initPdfProperties() {
        val pdfPath = intent.getStringExtra(PDF.filePathKey)
        if (pdfPath.isNullOrBlank()) {
            badFileExit()
            return
        }

        pdfUri = Uri.parse(pdfPath)
        pdfPassword = intent.getStringExtra(PDF.passwordKey)
    }

    private fun initReader() {
        val initialPageIndex = currentPageIndex
        adapter = TextModePageAdapter(contentLoader::retryPage)
        layoutManager = LinearLayoutManager(this)
        contentLoader.attach(adapter, layoutManager) { currentPageIndex }
        binding.textPagesRecyclerView.adapter = adapter
        binding.textPagesRecyclerView.layoutManager = layoutManager
        binding.textPagesRecyclerView.itemAnimator = null
        controlsController.attachTapListener()
        binding.textPagesRecyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                holdRequestedPage()
                updateCurrentPageFromScroll()
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState != RecyclerView.SCROLL_STATE_IDLE) {
                    requestedPageIndex = RecyclerView.NO_POSITION
                }
            }
        })
        binding.textPagesRecyclerView.addOnChildAttachStateChangeListener(
            object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(view: View) {
                    contentLoader.scheduleLoadVisiblePages()
                }

                override fun onChildViewDetachedFromWindow(view: View) = Unit
            },
        )

        adapter.submitPageCount(pageCount)
        contentLoader.showPreparedFirstPage(initialPageIndex)
        adapter.applySettings(settings)
        applyReaderTheme()
        initControls()
        binding.textPagesRecyclerView.post {
            scrollToPage(initialPageIndex)
            binding.textPagesRecyclerView.post { contentLoader.loadVisiblePages() }
        }
    }

    private fun initControls() {
        binding.previousPageButton.setOnClickListener { scrollToPage(currentPageIndex - 1) }
        binding.nextPageButton.setOnClickListener { scrollToPage(currentPageIndex + 1) }
        binding.pageButton.setOnClickListener {
            showGoToPageDialog(
                this,
                currentPageIndex,
                pageCount,
                pdfUri,
                pdfPassword,
                ::scrollToPage,
                showAllPages = ::showGoToPageGrid,
            )
        }
        binding.tableOfContentsButton.setOnClickListener { showTableOfContents() }
        binding.typographyButton.setOnClickListener { typographyController.showSheet() }
        binding.backToPdfButton.setOnClickListener { finish() }

        binding.pageSlider.valueFrom = if (pageCount > 1) 1f else 0f
        binding.pageSlider.valueTo = if (pageCount > 1) pageCount.toFloat() else 1f
        binding.pageSlider.stepSize = 1f
        binding.pageSlider.isEnabled = pageCount > 1
        binding.pageSlider.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {
                sliderTracking = true
                sliderGestureCancelled = false
            }

            override fun onStopTrackingTouch(slider: Slider) {
                sliderTracking = false
                if (sliderGestureCancelled) {
                    sliderGestureCancelled = false
                    updatePageControls()
                    return
                }
                scrollToPage(currentPageIndex)
            }
        })
        binding.pageSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                seekToPage(value.toInt() - 1)
            }
        }
        updatePageControls()
        controlsController.setControlsTouchListeners { sliderGestureCancelled = true }
        controlsController.showTemporarily()
    }

    private fun updateSettings(newSettings: TextModeSettings) {
        settings = newSettings
        settings.save(PreferenceManager.getDefaultSharedPreferences(this))
        applySettingsToPages()
        applyReaderTheme()
    }

    private val joinParagraphsEnabled: Boolean
        get() = joinParagraphsOverride ?: DEFAULT_JOIN_PARAGRAPHS

    private val detectHeadingsEnabled: Boolean
        get() = detectHeadingsOverride ?: DEFAULT_DETECT_HEADINGS

    private val codeBlocksEnabled: Boolean
        get() = codeBlocksOverride ?: DEFAULT_CODE_BLOCKS

    private val hidePageHeadersAndFootersEnabled: Boolean
        get() = hidePageHeadersAndFootersOverride ?: DEFAULT_HIDE_PAGE_HEADERS_AND_FOOTERS

    private val showImagesEnabled: Boolean
        get() = showImagesOverride ?: DEFAULT_SHOW_IMAGES

    private fun setJoinParagraphs(enabled: Boolean) {
        if (joinParagraphsEnabled == enabled) return
        joinParagraphsOverride = enabled
        persistReflowOverrides()
        contentLoader.invalidateAndReload()
    }

    private fun setDetectHeadings(enabled: Boolean) {
        if (detectHeadingsEnabled == enabled) return
        detectHeadingsOverride = enabled
        persistReflowOverrides()
        contentLoader.invalidateAndReload()
    }

    private fun setCodeBlocks(enabled: Boolean) {
        if (codeBlocksEnabled == enabled) return
        codeBlocksOverride = enabled
        persistReflowOverrides()
        contentLoader.invalidateAndReload()
    }

    private fun setHidePageHeadersAndFooters(enabled: Boolean) {
        if (hidePageHeadersAndFootersEnabled == enabled) return
        hidePageHeadersAndFootersOverride = enabled
        persistReflowOverrides()
        contentLoader.invalidateAndReload()
    }

    private fun setShowImages(enabled: Boolean) {
        if (showImagesEnabled == enabled) return
        showImagesOverride = enabled
        persistReflowOverrides()
        contentLoader.invalidateAndReload()
    }

    private fun resetReflowOverrides() {
        val effectiveChanged = joinParagraphsEnabled != DEFAULT_JOIN_PARAGRAPHS ||
            detectHeadingsEnabled != DEFAULT_DETECT_HEADINGS ||
            codeBlocksEnabled != DEFAULT_CODE_BLOCKS ||
            hidePageHeadersAndFootersEnabled != DEFAULT_HIDE_PAGE_HEADERS_AND_FOOTERS ||
            showImagesEnabled != DEFAULT_SHOW_IMAGES
        val hadOverrides = joinParagraphsOverride != null || detectHeadingsOverride != null ||
            codeBlocksOverride != null || hidePageHeadersAndFootersOverride != null ||
            showImagesOverride != null
        joinParagraphsOverride = null
        detectHeadingsOverride = null
        codeBlocksOverride = null
        hidePageHeadersAndFootersOverride = null
        showImagesOverride = null
        if (hadOverrides) {
            persistReflowOverrides()
        }
        if (effectiveChanged) {
            contentLoader.invalidateAndReload()
        }
    }

    private fun persistReflowOverrides() {
        if (!historyPolicy.canRecord()) return
        val hash = fileHash ?: return
        val joinParagraphs = joinParagraphsOverride
        val detectHeadings = detectHeadingsOverride
        val codeBlocks = codeBlocksOverride
        val hidePageHeadersAndFooters = hidePageHeadersAndFootersOverride
        val showImages = showImagesOverride
        lifecycleScope.launch {
            pdfRepository.setTextModeReflow(hash, joinParagraphs, detectHeadings, codeBlocks, hidePageHeadersAndFooters, showImages)
        }
    }

    private fun applySettingsToPages() {
        if (binding.textPagesRecyclerView.isComputingLayout) {
            binding.textPagesRecyclerView.post { applySettingsToPages() }
            return
        }

        adapter.applySettings(settings)
        contentLoader.scheduleLoadVisiblePages()
    }

    private fun applyReaderTheme() {
        val colors = settings.theme.colors(this)
        window.decorView.setBackgroundColor(colors.background)
        binding.textModeRoot.setBackgroundColor(colors.background)
        binding.textPagesRecyclerView.setBackgroundColor(colors.background)
        binding.message.setTextColor(colors.label)
        binding.progressBar.setIndicatorColor(colors.label)
    }

    private fun scrollToPage(pageIndex: Int) {
        if (pageCount <= 0) return

        currentPageIndex = pageIndex.coerceIn(0, pageCount - 1)
        binding.textPagesRecyclerView.stopScroll()
        val anchoredView = layoutManager.findViewByPosition(currentPageIndex)
        if (anchoredView != null &&
            layoutManager.findFirstVisibleItemPosition() == currentPageIndex &&
            anchoredView.top == binding.textPagesRecyclerView.paddingTop
        ) {
            requestedPageIndex = RecyclerView.NO_POSITION
            updatePageControls()
            saveCurrentPage()
            return
        }
        requestedPageIndex = currentPageIndex
        holdAttempts = 0
        anchorRequestedPage()
        contentLoader.loadTargetWindow(currentPageIndex)
        binding.textPagesRecyclerView.doOnNextLayout { contentLoader.loadVisiblePages() }
        updatePageControls()
        saveCurrentPage()
    }

    private fun anchorRequestedPage() {
        binding.textPagesRecyclerView.focusedChild?.clearFocus()
        layoutManager.scrollToPositionWithOffset(requestedPageIndex, 0)
    }

    private fun holdRequestedPage() {
        val requested = requestedPageIndex
        if (requested == RecyclerView.NO_POSITION) return
        if (layoutManager.findFirstVisibleItemPosition() == requested) return
        if (holdAttempts >= MAX_HOLD_ATTEMPTS) {
            requestedPageIndex = RecyclerView.NO_POSITION
            return
        }
        holdAttempts++
        anchorRequestedPage()
    }

    private fun seekToPage(pageIndex: Int) {
        if (pageCount <= 0) return

        currentPageIndex = pageIndex.coerceIn(0, pageCount - 1)
        updatePageControls()
    }

    private fun updateCurrentPageFromScroll() {
        val firstVisiblePage = layoutManager.findFirstVisibleItemPosition()
        if (firstVisiblePage == RecyclerView.NO_POSITION) return

        contentLoader.loadVisiblePages()

        if (binding.textPagesRecyclerView.scrollState == RecyclerView.SCROLL_STATE_IDLE) return
        if (firstVisiblePage == currentPageIndex) return

        currentPageIndex = firstVisiblePage
        updatePageControls()
        saveCurrentPage()
    }

    private fun saveCurrentPage() {
        if (!historyPolicy.canRecord()) return
        val hash = fileHash ?: return
        if (savedPageIndex == currentPageIndex) return

        savedPageIndex = currentPageIndex
        lifecycleScope.launch {
            pdfRepository.setPageNumber(hash, currentPageIndex)
        }
    }

    private fun updatePageControls() {
        if (pageCount <= 0) return

        binding.pageButton.text = getString(R.string.text_mode_page_counter, currentPageIndex + 1, pageCount)
        if (!sliderTracking) {
            binding.pageSlider.value = (currentPageIndex + 1).toFloat().coerceIn(binding.pageSlider.valueFrom, binding.pageSlider.valueTo)
        }
        binding.previousPageButton.isEnabled = currentPageIndex > 0
        binding.nextPageButton.isEnabled = currentPageIndex < pageCount - 1
    }

    private fun showTableOfContents() {
        Intent(this, TableOfContentsActivity::class.java).also { bookmarkIntent ->
            bookmarkIntent.putExtra(PDF.filePathKey, pdfUri.toString())
            bookmarkIntent.putExtra(PDF.passwordKey, pdfPassword)
            bookmarkIntent.putExtra(PDF.pageNumberKey, currentPageIndex)
            bookmarkIntent.putExtra(PDF.incognitoKey, intent.getBooleanExtra(PDF.incognitoKey, false))
            tableOfContentsState.putInto(bookmarkIntent)
            bookmarkIntent.grantPdfReadAccess(pdfUri.toString())
            tableOfContentsLauncher.launch(bookmarkIntent)
        }
    }

    private fun showGoToPageGrid() {
        Intent(this, GoToPageActivity::class.java).also { gridIntent ->
            gridIntent.putExtra(PDF.filePathKey, pdfUri.toString())
            gridIntent.putExtra(PDF.passwordKey, pdfPassword)
            gridIntent.putExtra(PDF.pageNumberKey, currentPageIndex)
            gridIntent.putExtra(PDF.incognitoKey, intent.getBooleanExtra(PDF.incognitoKey, false))
            gridIntent.grantPdfReadAccess(pdfUri.toString())
            goToPageGridLauncher.launch(gridIntent)
        }
    }

    override fun onStart() {
        super.onStart()
        if (::contentLoader.isInitialized) {
            contentLoader.refreshVisibleFigures()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::contentLoader.isInitialized) {
            contentLoader.trimFigureMemory(level)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(CURRENT_PAGE_KEY, currentPageIndex)
        outState.putBoolean(IMAGES_ONLY_NOTICE_KEY, imagesOnlyNoticeDone)
        fileHash?.let { outState.putString(PDF.fileHashKey, it) }
        tableOfContentsState.putInto(outState)
        if (reflowOverridesKnown) {
            outState.putIntArray(
                REFLOW_OVERRIDES_KEY,
                intArrayOf(
                    encodeOverride(joinParagraphsOverride),
                    encodeOverride(detectHeadingsOverride),
                    encodeOverride(codeBlocksOverride),
                    encodeOverride(hidePageHeadersAndFootersOverride),
                    encodeOverride(showImagesOverride),
                ),
            )
        }
        super.onSaveInstanceState(outState)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            WindowChrome.enterFullscreen(window)
        }
    }

    override fun finish() {
        if (!resultPrepared) {
            setPageResult(Activity.RESULT_OK)
        }
        super.finish()
    }

    override fun onDestroy() {
        if (::controlsController.isInitialized) {
            controlsController.release()
        }
        if (::contentLoader.isInitialized) {
            contentLoader.close()
        }
        setupJob?.cancel()
        imagesOnlyNotice?.dismiss()
        imagesOnlyNotice = null
        super.onDestroy()
    }

    private fun setPageResult(resultCode: Int) {
        resultPrepared = true
        setResult(
            resultCode,
            Intent().putExtra(PDF.pageNumberKey, currentPageIndex),
        )
    }

    private fun showLoading() {
        binding.progressBar.visibility = View.VISIBLE
        binding.message.visibility = View.VISIBLE
    }

    private fun hideLoading() {
        binding.progressBar.visibility = View.GONE
        binding.message.visibility = View.GONE
    }

    private fun badFileExit() {
        toast(this, getString(R.string.failed_to_extract_text), Toast.LENGTH_LONG)
        setPageResult(Activity.RESULT_CANCELED)
        finish()
    }

    companion object {
        private const val CURRENT_PAGE_KEY = "CURRENT_TEXT_MODE_PAGE"
        private const val IMAGES_ONLY_NOTICE_KEY = "TEXT_MODE_IMAGES_ONLY_NOTICE_DONE"
        private const val REFLOW_OVERRIDES_KEY = "TEXT_MODE_REFLOW_OVERRIDES"
        private const val REFLOW_OVERRIDE_COUNT = 5
        private const val OVERRIDE_UNSET = -1
        private const val OVERRIDE_OFF = 0
        private const val OVERRIDE_ON = 1
        private const val CONTROLS_EXTRA_HIDE_DELAY_MS = 1500L
        private const val DEFAULT_JOIN_PARAGRAPHS = true
        private const val DEFAULT_DETECT_HEADINGS = true
        private const val DEFAULT_CODE_BLOCKS = true
        private const val DEFAULT_HIDE_PAGE_HEADERS_AND_FOOTERS = true
        private const val DEFAULT_SHOW_IMAGES = true
        private const val MAX_HOLD_ATTEMPTS = 4
        private const val FIRST_PAGE_WAIT_MS = 400L
    }
}
