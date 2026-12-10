// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.pdf

import android.graphics.Bitmap
import android.util.Log
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.core.debug.PdfExtractorDebug
import com.shockwave.pdfium.PdfDocument
import com.shockwave.pdfium.PdfiumCore
import java.io.IOException

private const val TAG = "PdfExtractor"
private const val MAX_METRICS_CHARS = 20_000

class PageTextInputs(
    val metrics: PageCharMetrics?,
    val objectRegions: PageObjectRegions?,
    val metricsComplete: Boolean,
    val hasObjectRegions: Boolean,
)

data class PageAnnotations(
    val highlights: List<PdfDocument.HighlightAnnotation>,
    val notes: List<PdfDocument.PageNote>,
)

class PdfExtractor(
    private val pdfiumCore: PdfiumCore,
    private val pdfDocument: PdfDocument
) {

    private var debugCounted = false
    @PublishedApi
    internal val heldPages = HashSet<Int>()

    init {
        if (BuildConfig.DEBUG) {
            debugCounted = true
            PdfExtractorDebug.onExtractorCreated()
        }
    }

    fun getPageText(pageNumber: Int): String {
        return try {
            getPageTextOrThrow(pageNumber)
        }
        catch (throwable: Throwable) {
            Log.e(TAG, "getPageText: failed for page $pageNumber", throwable)
            ""
        }
    }

    fun getPageTextOrThrow(pageNumber: Int): String {
        if (BuildConfig.DEBUG && PdfExtractorDebug.consumePageTextFault(pageNumber)) {
            throw IOException("debug page text fault on page $pageNumber")
        }
        val index = getIndex(pageNumber) ?: return ""
        if (BuildConfig.DEBUG) {
            PdfExtractorDebug.onPageExtraction()
        }
        var opened = false

        pdfiumCore.openPage(pdfDocument, index)
        opened = true
        return try {
            pdfiumCore.getPageText(pdfDocument, index)
        }
        finally {
            if (opened) {
                releasePage(index)
            }
        }
    }

    inline fun <T> holdingPage(pageNumber: Int, block: () -> T): T {
        val index = pageNumber - 1
        if (index < 0 || !heldPages.add(index)) return block()
        try {
            return block()
        }
        finally {
            heldPages.remove(index)
            closeHeldPage(index)
        }
    }

    @PublishedApi
    internal fun closeHeldPage(index: Int) {
        try {
            pdfiumCore.closePage(pdfDocument, index)
        }
        catch (throwable: Throwable) {
            Log.e(TAG, "holdingPage: failed to close page ${index + 1}", throwable)
        }
    }

    fun getPageTextInputs(pageNumber: Int, headingTags: Boolean, objectRegions: Boolean): PageTextInputs {
        return holdingPage(pageNumber) {
            val regions = if (objectRegions) getPageObjectRegions(pageNumber) else null
            val metrics = getPageCharMetrics(pageNumber, headingTags)
            PageTextInputs(metrics, regions, headingTags || metrics == null, objectRegions)
        }
    }

    fun getPageCharMetrics(pageNumber: Int): PageCharMetrics? = getPageCharMetrics(pageNumber, true)

    fun getPageCharMetrics(pageNumber: Int, headingTags: Boolean): PageCharMetrics? {
        val index = getIndex(pageNumber) ?: return null
        if (BuildConfig.DEBUG) {
            PdfExtractorDebug.onPageExtraction()
        }
        return try {
            var opened = false
            try {
                pdfiumCore.openPage(pdfDocument, index)
                opened = true
                val textPagePtr = pdfiumCore.openTextPage(pdfDocument, index)
                if (textPagePtr == 0L) {
                    return null
                }
                val charCount = pdfiumCore.textCountChars(pdfDocument, index)
                if (charCount <= 0 || charCount > MAX_METRICS_CHARS) {
                    return null
                }
                val raw = pdfiumCore.textCharMetricsWithFontNames(pdfDocument, index, 0, charCount, headingTags)
                val metrics = PageCharMetrics.fromRawWithHeadingTags(raw.values, raw.fontNames)
                if (metrics == null && raw.values.isNotEmpty()) {
                    Log.e(TAG, "getPageCharMetrics: unexpected metrics size ${raw.values.size} for $charCount chars on page $pageNumber")
                }
                metrics
            }
            finally {
                if (opened) {
                    releasePage(index)
                }
            }
        }
        catch (throwable: Throwable) {
            Log.e(TAG, "getPageCharMetrics: failed for page $pageNumber", throwable)
            null
        }
    }

    fun getPageCharCount(pageNumber: Int): Int? {
        val index = getIndex(pageNumber) ?: return null
        return try {
            var opened = false
            try {
                pdfiumCore.openPage(pdfDocument, index)
                opened = true
                if (pdfiumCore.openTextPage(pdfDocument, index) == 0L) {
                    return null
                }
                pdfiumCore.textCountChars(pdfDocument, index)
            }
            finally {
                if (opened) {
                    releasePage(index)
                }
            }
        }
        catch (throwable: Throwable) {
            Log.e(TAG, "getPageCharCount: failed for page $pageNumber", throwable)
            null
        }
    }

    fun getPageObjectRegions(pageNumber: Int): PageObjectRegions? {
        val index = getIndex(pageNumber) ?: return null
        return try {
            var opened = false
            try {
                pdfiumCore.openPage(pdfDocument, index)
                opened = true
                val geometry = pdfiumCore.getPageGeometry(pdfDocument, index)
                val raw = pdfiumCore.getPageObjectRegions(pdfDocument, index)
                PageObjectRegions.fromPageGeometry(raw.values, geometry, raw.truncated)
            }
            finally {
                if (opened) {
                    releasePage(index)
                }
            }
        }
        catch (throwable: Throwable) {
            Log.e(TAG, "getPageObjectRegions: failed for page $pageNumber", throwable)
            null
        }
    }

    fun renderPageRegion(
        pageNumber: Int,
        left: Float,
        bottom: Float,
        right: Float,
        top: Float,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap? {
        if (!PageObjectRegions.isRenderableSize(widthPx, heightPx) ||
            !PageObjectRegions.isRenderableRegion(left, bottom, right, top)
        ) {
            return null
        }
        val index = getIndex(pageNumber) ?: return null
        var bitmap: Bitmap? = null
        return try {
            var opened = false
            try {
                pdfiumCore.openPage(pdfDocument, index)
                opened = true
                val created = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
                bitmap = created
                val rendered = pdfiumCore.renderPageRegion(
                    pdfDocument, created, index,
                    left.toDouble(), bottom.toDouble(), right.toDouble(), top.toDouble(),
                )
                if (rendered) {
                    created
                }
                else {
                    bitmap = null
                    created.recycle()
                    null
                }
            }
            finally {
                if (opened) {
                    pdfiumCore.closePage(pdfDocument, index)
                }
            }
        }
        catch (throwable: Throwable) {
            bitmap?.recycle()
            Log.e(TAG, "renderPageRegion: failed for page $pageNumber", throwable)
            null
        }
    }

    fun getPageCount() = pdfiumCore.getPageCount(pdfDocument)

    fun renderPageThumbnail(pageIndex: Int, widthPx: Int): Bitmap? {
        return try {
            var opened = false
            try {
                pdfiumCore.openPage(pdfDocument, pageIndex)
                opened = true
                val pageWidth = pdfiumCore.getPageWidthPoint(pdfDocument, pageIndex)
                val pageHeight = pdfiumCore.getPageHeightPoint(pdfDocument, pageIndex)
                if (pageWidth <= 0 || pageHeight <= 0 || widthPx <= 0) {
                    return null
                }
                val size = PageThumbnailSize.fit(widthPx, pageWidth, pageHeight)
                val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.RGB_565)
                pdfiumCore.renderPageBitmap(pdfDocument, bitmap, pageIndex, 0, 0, size.width, size.height)
                bitmap
            }
            finally {
                if (opened) {
                    pdfiumCore.closePage(pdfDocument, pageIndex)
                }
            }
        }
        catch (throwable: Throwable) {
            Log.e(TAG, "renderPageThumbnail: failed for page $pageIndex", throwable)
            null
        }
    }

    fun getPageLinks(pageNumber: Int): List<PdfDocument.Link> {
        var opened = false
        try {
            pdfiumCore.openPage(pdfDocument, pageNumber)
            opened = true
        }
        catch (throwable: Throwable) {
            Log.e(TAG, "getPageLinks: failed to open page $pageNumber", throwable)
            return listOf()
        }
        return try {
            pdfiumCore.getPageLinks(pdfDocument, pageNumber).filter { it.uri != null }
        }
        finally {
            if (opened) {
                pdfiumCore.closePage(pdfDocument, pageNumber)
            }
        }
    }

    fun getPageAnnotations(pageIndex: Int): PageAnnotations? {
        if (!PdfExtractorDebug.forcesFullAnnotationPageReads() && !pageMayHoldListedAnnotations(pageIndex)) {
            return PageAnnotations(listOf(), listOf())
        }
        var opened = false
        try {
            opened = pdfiumCore.openPage(pdfDocument, pageIndex) != 0L
        }
        catch (throwable: Throwable) {
            Log.e(TAG, "getPageAnnotations: failed to open page $pageIndex", throwable)
            return null
        }
        if (!opened) {
            Log.e(TAG, "getPageAnnotations: failed to open page $pageIndex")
            return null
        }
        PdfExtractorDebug.onAnnotationPageRead()
        return try {
            PageAnnotations(
                highlights = pdfiumCore.getHighlightAnnotations(pdfDocument, pageIndex),
                notes = pdfiumCore.getPageNotes(pdfDocument, pageIndex),
            )
        }
        finally {
            if (opened) {
                pdfiumCore.closePage(pdfDocument, pageIndex)
            }
        }
    }

    private fun pageMayHoldListedAnnotations(pageIndex: Int): Boolean {
        return try {
            pdfiumCore.pageMayHoldListedAnnotations(pdfDocument, pageIndex)
        }
        catch (throwable: Throwable) {
            Log.e(TAG, "pageMayHoldListedAnnotations: failed on page $pageIndex", throwable)
            true
        }
    }

    fun getPageHighlights(pageIndex: Int): List<PdfDocument.HighlightAnnotation> {
        var opened = false
        try {
            pdfiumCore.openPage(pdfDocument, pageIndex)
            opened = true
        }
        catch (throwable: Throwable) {
            Log.e(TAG, "getPageHighlights: failed to open page $pageIndex", throwable)
            return listOf()
        }
        PdfExtractorDebug.onAnnotationPageRead()
        return try {
            pdfiumCore.getHighlightAnnotations(pdfDocument, pageIndex)
        }
        finally {
            if (opened) {
                pdfiumCore.closePage(pdfDocument, pageIndex)
            }
        }
    }

    fun getMeta(): PdfDocument.Meta? {
        return try {
            pdfiumCore.getDocumentMeta(pdfDocument)
        }
        catch (throwable: Throwable) {
            Log.e(TAG, "getMeta: failed to read document meta", throwable)
            null
        }
    }

    fun getTableOfContents(): List<TableOfContentsEntry> {
        val tableOfContents = pdfiumCore.getTableOfContents(pdfDocument)
        return tableOfContents.mapIndexed { index, bookmark -> TableOfContentsEntry(bookmark, level = 0, path = index.toString()) }
    }

    fun getAllLinks(): List<Link> {
        val links = mutableListOf<Link>()
        for (i in 0 until getPageCount()) {
            val pageLinks = getPageLinks(i)
            for (link in pageLinks) {
                if (link.uri.isNullOrEmpty() || link.uri.isBlank()) {
                    continue
                }
                links.add(Link(
                    text = "",      // couldn't be extracted yet
                    url = link.uri,
                    pageNumber = i + 1
                ))
            }
        }
        return links
    }

    fun close() {
        try {
            pdfiumCore.closeDocument(pdfDocument)
        } catch (throwable: Throwable) {
            Log.e(TAG, "close: failed to close document", throwable)
        }
        if (BuildConfig.DEBUG && debugCounted) {
            debugCounted = false
            PdfExtractorDebug.onExtractorClosed()
        }
    }

    private fun releasePage(index: Int) {
        if (index !in heldPages) {
            pdfiumCore.closePage(pdfDocument, index)
        }
    }

    private fun getIndex(pageNumber: Int): Int? {
        return if (pageNumber < 1) null else pageNumber - 1
    }
}
