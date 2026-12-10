// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.userhighlights

import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.debug.DebugRootDescription
import com.gitlab.mudlej.MjPdfReader.core.io.appDateTimeFormatter
import com.gitlab.mudlej.MjPdfReader.core.io.convertDateString
import com.gitlab.mudlej.MjPdfReader.core.io.localizeDate
import com.gitlab.mudlej.MjPdfReader.core.ui.AppSnackbar
import com.gitlab.mudlej.MjPdfReader.core.ui.attachFilterSearchView
import com.gitlab.mudlej.MjPdfReader.core.ui.configureSearchIcon
import com.gitlab.mudlej.MjPdfReader.core.ui.launchPicker
import com.gitlab.mudlej.MjPdfReader.core.ui.setupScreenChrome
import com.gitlab.mudlej.MjPdfReader.core.ui.applyIncognitoNightModeFromIntent
import com.gitlab.mudlej.MjPdfReader.core.ui.applyIncognitoOverlayFromIntent
import com.gitlab.mudlej.MjPdfReader.core.ui.showOptionalIcons
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityUserHighlightsBinding
import com.gitlab.mudlej.MjPdfReader.databinding.ItemHighlightColorChipBinding
import com.gitlab.mudlej.MjPdfReader.pdf.ExtractorScreen
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.gitlab.mudlej.MjPdfReader.pdf.PdfExtractor
import com.gitlab.mudlej.MjPdfReader.pdf.SweptHighlight
import com.gitlab.mudlej.MjPdfReader.pdf.DocumentAnnotationScan
import com.gitlab.mudlej.MjPdfReader.ui.lists.ListStateView
import com.gitlab.mudlej.MjPdfReader.ui.tableofcontents.TableOfContentsPathResolver
import com.gitlab.mudlej.MjPdfReader.ui.usernotes.UserNoteAdapter
import com.gitlab.mudlej.MjPdfReader.ui.usernotes.annotationComparator
import com.gitlab.mudlej.MjPdfReader.ui.usernotes.filterAnnotations
import com.gitlab.mudlej.MjPdfReader.ui.usernotes.buildAnnotationExport
import com.gitlab.mudlej.MjPdfReader.ui.usernotes.AnnotationExportLabels
import com.gitlab.mudlej.MjPdfReader.ui.usernotes.annotationColorLabel
import com.google.android.material.snackbar.Snackbar
import com.shockwave.pdfium.PdfDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

class UserHighlightsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityUserHighlightsBinding
    private lateinit var listState: ListStateView
    private lateinit var pdfExtractor: PdfExtractor
    private val annotationScan by lazy {
        DocumentAnnotationScan(applicationContext, intent.getStringExtra(PDF.filePathKey)?.let(Uri::parse))
    }
    private val extractorScreen = ExtractorScreen(this)
    private val highlightAdapter = UserNoteAdapter(::onHighlightClicked, notesMode = false)
    private var highlights: List<SweptHighlight> = listOf()
    private var query: String = ""
    private var sortByDate: Boolean = false
    private var selectedColor: Int? = null
    private var documentMeta: PdfDocument.Meta? = null
    private var actionBarMenu: Menu? = null
    private val scannedPageLiveData = MutableLiveData<Int>()

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { destinationUri ->
        destinationUri?.let(::exportHighlights)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        applyIncognitoNightModeFromIntent()
        super.onCreate(savedInstanceState)
        applyIncognitoOverlayFromIntent()
        binding = ActivityUserHighlightsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        listState = ListStateView(binding.listState)
        listState.showLoading()
        DebugRootDescription.attachLayoutDirection(binding.root)
        setupScreenChrome()
        title = getString(R.string.user_highlights_title)

        binding.userHighlightsRecyclerView.apply {
            adapter = highlightAdapter
            layoutManager = LinearLayoutManager(this@UserHighlightsActivity)
        }
        binding.progressBar.visibility = View.VISIBLE

        lifecycleScope.launch {
            annotationScan.readStamp()
            extractorScreen.open(getString(R.string.file_opening_error)) { extractor ->
                pdfExtractor = extractor
                documentMeta = withContext(Dispatchers.IO) { extractor.getMeta() }
                val pageCount = withContext(Dispatchers.IO) { extractor.getPageCount() }
                loadTableOfContentsPaths(extractor)
                scanHighlights(pageCount)
            }
        }
    }

    override fun onDestroy() {
        extractorScreen.close()
        super.onDestroy()
    }

    private fun loadTableOfContentsPaths(extractor: PdfExtractor) {
        lifecycleScope.launch {
            val resolver = TableOfContentsPathResolver.load(extractor)
            if (resolver !== TableOfContentsPathResolver.EMPTY) {
                highlightAdapter.tableOfContentsPathResolver = resolver
            }
        }
    }

    private fun scanHighlights(pageCount: Int) {
        binding.progressBar.visibility = View.GONE
        if (!annotationScan.isIndexed) {
            binding.scanProgressBar.max = pageCount
            binding.scanProgressBar.progress = 0
            binding.scanProgressBar.visibility = View.VISIBLE
        }
        scannedPageLiveData.observe(this) { pageNumber ->
            binding.scanProgressBar.progress = pageNumber
        }

        lifecycleScope.launch {
            val scanned = annotationScan.run(
                pdfExtractor,
                onPageScanned = scannedPageLiveData::postValue,
                onBatch = { batch -> withContext(Dispatchers.Main) { showHighlights(batch) } },
            )
            binding.scanProgressBar.visibility = View.GONE
            showHighlights(scanned)
            buildColorFilterChips()
        }
    }

    private fun showHighlights(annotations: List<SweptHighlight>) {
        highlights = annotations.filter { !it.pageNote }
        refreshDisplayedHighlights()
        refreshMenu()
    }

    private fun buildColorFilterChips() {
        val colors = highlights.map { it.color }.distinct()
        if (colors.size < 2) {
            binding.colorFilterScroll.visibility = View.GONE
            return
        }
        binding.colorFilterChips.removeAllViews()

        addColorChip(getString(R.string.all), null)
        colors.forEach { color -> addColorChip(colorLabel(color), color) }
        binding.colorFilterScroll.visibility = View.VISIBLE
    }

    private fun addColorChip(label: String, color: Int?) {
        val chip = ItemHighlightColorChipBinding.inflate(layoutInflater, binding.colorFilterChips, false).root
        chip.id = View.generateViewId()
        chip.text = label
        chip.isChipIconVisible = color != null
        color?.let { chip.chipIconTint = ColorStateList.valueOf(it) }
        chip.setOnClickListener {
            selectedColor = color
            refreshDisplayedHighlights()
        }
        binding.colorFilterChips.addView(chip)
        if (color == null) binding.colorFilterChips.check(chip.id)
    }

    private fun colorLabel(color: Int): String {
        return annotationColorLabel(color) { getString(it.nameRes) }
    }

    private fun refreshDisplayedHighlights(): Int {
        var displayed = filterAnnotations(highlights, query, selectedColor)
        if (sortByDate) {
            displayed = displayed.sortedWith(annotationComparator)
        }
        highlightAdapter.submitList(displayed)
        showListState(displayed.isEmpty())
        return displayed.size
    }

    private fun showListState(nothingDisplayed: Boolean) {
        when {
            !nothingDisplayed -> listState.hide()
            binding.scanProgressBar.visibility == View.VISIBLE -> listState.showLoading()
            highlights.isEmpty() -> listState.showEmpty(R.drawable.ic_highlight, R.string.no_user_highlights)
            else -> listState.showNoResults()
        }
    }

    private fun refreshMenu() {
        val menu = actionBarMenu ?: return
        configureSearchIcon(menu, highlights.isNotEmpty())
        menu.findItem(R.id.export_list)?.isVisible = highlights.isNotEmpty()
        menu.findItem(R.id.sort_by_creation_date)?.let { sortItem ->
            sortItem.isVisible = highlights.any { it.creationDate != null }
            sortItem.isChecked = sortByDate
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.annotation_list_menu, menu)
        menu.showOptionalIcons(this)
        actionBarMenu = menu
        refreshMenu()
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.attachFilterSearchView(
            binding.root,
            onQueryChanged = { newQuery ->
                query = newQuery
                refreshDisplayedHighlights()
            },
            onClosed = {
                query = ""
                refreshDisplayedHighlights()
                true
            },
        )
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            R.id.sort_by_creation_date -> {
                sortByDate = !sortByDate
                item.isChecked = sortByDate
                refreshDisplayedHighlights()
            }
            R.id.export_list -> exportLauncher.launchPicker(exportFileName()) {
                AppSnackbar.make(binding.root, R.string.toast_pick_file_error, Snackbar.LENGTH_LONG).show()
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun onHighlightClicked(item: SweptHighlight) {
        val resultIntent = Intent()
        resultIntent.putExtra(PDF.chosenTableOfContentsEntryKey, item.pageIndex)
        resultIntent.putExtra(PDF.chosenHighlightGroupKey, item.groupKey)
        resultIntent.putExtra(PDF.chosenHighlightAnnotationIndexKey, item.annotationIndex)
        item.bounds?.let { resultIntent.putExtra(PDF.chosenHighlightBoundsKey, it) }
        setResult(PDF.TABLE_OF_CONTENTS_RESULT_OK, resultIntent)
        finish()
    }

    private fun documentTitle(): String {
        val metaTitle = documentMeta?.title?.takeIf { it.isNotBlank() }
        val fileName = intent.getStringExtra(PDF.nameKey)?.takeIf { it.isNotBlank() }
        return metaTitle ?: fileName ?: getString(R.string.user_highlights_title)
    }

    private fun exportFileName(): String {
        return "${documentTitle()} - ${getString(R.string.user_highlights_title)}.txt"
    }

    private fun buildExportText(): String {
        return buildAnnotationExport(
            documentTitle(),
            documentMeta?.author,
            highlights,
            highlightAdapter.tableOfContentsPathResolver::resolve,
            AnnotationExportLabels(
                author = { getString(R.string.export_by_author, it) },
                summary = { getString(R.string.export_highlights_line, it, localizeDate(LocalDateTime.now().format(appDateTimeFormatter), resources.configuration)) },
                page = { getString(R.string.bookmark_page_label, it) },
                date = { date -> convertDateString(date)?.let { localizeDate(it, resources.configuration) } },
                quote = getString(R.string.export_quote_label),
                note = getString(R.string.note),
                sectionStart = { getString(R.string.export_section_start, it) },
                sectionEnd = { getString(R.string.export_section_end, it) },
                color = ::colorLabel,
            ),
            sortByDate = sortByDate,
            includeBlankNotes = false,
        )
    }

    private fun exportHighlights(destinationUri: Uri) {
        lifecycleScope.launch {
            val text = buildExportText()
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = contentResolver.openOutputStream(destinationUri, "wt")
                        ?: contentResolver.openOutputStream(destinationUri, "w")
                        ?: return@runCatching false
                    stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    true
                }.getOrDefault(false)
            }
            val messageRes = if (written) R.string.export_done else R.string.export_failed
            AppSnackbar.make(binding.root, getString(messageRes), Snackbar.LENGTH_SHORT).show()
        }
    }
}
