// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.core.ui.WindowChrome
import com.gitlab.mudlej.MjPdfReader.core.ui.applyIncognitoNightModeFromIntent
import com.gitlab.mudlej.MjPdfReader.core.ui.applyIncognitoOverlayFromIntent
import com.gitlab.mudlej.MjPdfReader.core.ui.toast
import com.gitlab.mudlej.MjPdfReader.databinding.ActivityTextModeFigureBinding
import com.gitlab.mudlej.MjPdfReader.pdf.PDF
import com.gitlab.mudlej.MjPdfReader.pdf.PdfExtractor
import com.gitlab.mudlej.MjPdfReader.pdf.createPdfExtractor
import com.gitlab.mudlej.MjPdfReader.pdf.grantPdfReadAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class TextModeFigureActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTextModeFigureBinding
    private val renderMutex = Mutex()
    private var extractor: PdfExtractor? = null
    private var loadJob: Job? = null
    private var sharpJob: Job? = null
    private var figure: Figure? = null
    private var fitBitmap: Bitmap? = null
    private var sharpSize: TextModeFigureSize? = null
    private var sharpShown = false

    @Volatile
    private var closed = false

    private class Figure(val pageIndex: Int, val region: TextModeFigureSpanMarker)

    override fun onCreate(savedInstanceState: Bundle?) {
        applyIncognitoNightModeFromIntent()
        super.onCreate(savedInstanceState)
        applyIncognitoOverlayFromIntent()
        binding = ActivityTextModeFigureBinding.inflate(layoutInflater)
        setContentView(binding.root)
        WindowChrome.enterFullscreen(window)

        val pdfPath = intent.getStringExtra(PDF.filePathKey)
        val figure = figureFrom(intent)
        if (pdfPath.isNullOrBlank() || figure == null) {
            finish()
            return
        }
        this.figure = figure
        binding.figureZoomView.restoreState(savedInstanceState?.getFloatArray(ZOOM_STATE_KEY))
        loadJob = lifecycleScope.launch {
            load(Uri.parse(pdfPath), intent.getStringExtra(PDF.passwordKey), figure)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            WindowChrome.enterFullscreen(window)
        }
    }

    private suspend fun load(uri: Uri, password: String?, figure: Figure) {
        val opened = withContext(Dispatchers.IO) {
            renderMutex.withLock {
                if (closed) {
                    null
                } else {
                    runCatching { createPdfExtractor(this@TextModeFigureActivity, uri, password) }.getOrNull()
                        ?.also { extractor = it }
                }
            }
        }
        if (opened == null) {
            failAndFinish()
            return
        }
        val displayedWidth = TextModeFigureGeometry.displayedWidth(figure.region)
        val displayedHeight = TextModeFigureGeometry.displayedHeight(figure.region)
        val screenWidth = resources.displayMetrics.widthPixels
        val maxMemory = Runtime.getRuntime().maxMemory()
        val fitSize = TextModeFigureGeometry.viewerRenderSize(displayedWidth, displayedHeight, screenWidth, 1, maxMemory)
        val sharp = TextModeFigureGeometry.viewerRenderSize(
            displayedWidth, displayedHeight, screenWidth, TextModeFigureGeometry.VIEWER_SCREEN_WIDTHS, maxMemory,
        )
        val first = fitSize?.let { render(figure, it) }
        if (first == null) {
            failAndFinish()
            return
        }
        fitBitmap = first
        binding.figureZoomView.setBitmap(first)
        binding.figureProgressBar.visibility = View.GONE
        if (sharp == null || sharp.widthPx <= first.width) return
        sharpSize = sharp
        loadSharp()
    }

    private fun loadSharp() {
        val current = figure ?: return
        val size = sharpSize ?: return
        if (sharpShown || sharpJob?.isActive == true) return
        sharpJob = lifecycleScope.launch {
            render(current, size)?.let {
                binding.figureZoomView.setBitmap(it)
                sharpShown = true
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (fitBitmap != null) loadSharp()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (TextModeFigureBitmaps.trimActionFor(level) != TextModeFigureBitmaps.TrimAction.CLEAR) return
        sharpJob?.cancel()
        val fit = fitBitmap ?: return
        if (sharpShown) {
            binding.figureZoomView.setBitmap(fit)
            sharpShown = false
        }
    }

    private suspend fun render(figure: Figure, size: TextModeFigureSize): Bitmap? {
        return withContext(Dispatchers.IO) {
            renderMutex.withLock {
                val current = extractor
                if (closed || current == null) {
                    null
                } else {
                    current.renderPageRegion(
                        figure.pageIndex + 1,
                        figure.region.left,
                        figure.region.bottom,
                        figure.region.right,
                        figure.region.top,
                        size.widthPx,
                        size.heightPx,
                    )
                }
            }
        }
    }

    private fun failAndFinish() {
        if (closed || isFinishing) return
        toast(this, getString(R.string.failed_to_load_pages), Toast.LENGTH_LONG)
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::binding.isInitialized) {
            outState.putFloatArray(ZOOM_STATE_KEY, binding.figureZoomView.saveState())
        }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        closed = true
        loadJob?.cancel()
        sharpJob?.cancel()
        CoroutineScope(Dispatchers.IO + NonCancellable).launch {
            renderMutex.withLock {
                extractor?.close()
                extractor = null
            }
        }
        super.onDestroy()
    }

    companion object {
        private const val FIGURE_KEY = "textModeFigure"
        private const val ZOOM_STATE_KEY = "textModeFigureZoom"

        fun intent(
            context: Context,
            pdfPath: String,
            password: String?,
            incognito: Boolean,
            pageIndex: Int,
            region: TextModeFigureSpanMarker,
        ): Intent {
            return Intent(context, TextModeFigureActivity::class.java).also { intent ->
                intent.putExtra(PDF.filePathKey, pdfPath)
                intent.putExtra(PDF.passwordKey, password)
                intent.putExtra(PDF.incognitoKey, incognito)
                intent.putExtra(PDF.pageNumberKey, pageIndex)
                intent.putExtra(
                    FIGURE_KEY,
                    floatArrayOf(region.left, region.bottom, region.right, region.top, region.pageRotation.toFloat()),
                )
                intent.grantPdfReadAccess(pdfPath)
            }
        }

        private fun figureFrom(intent: Intent): Figure? {
            val pageIndex = intent.getIntExtra(PDF.pageNumberKey, -1)
            val values = intent.getFloatArrayExtra(FIGURE_KEY) ?: return null
            if (pageIndex < 0 || values.size < 5) return null
            val region = TextModeFigureSpanMarker(
                left = values[0],
                bottom = values[1],
                right = values[2],
                top = values[3],
                pageWidth = 0f,
                pageHeight = 0f,
                kind = 0,
                pageRotation = values[4].toInt(),
            )
            if (!(region.right > region.left) || !(region.top > region.bottom)) return null
            return Figure(pageIndex, region)
        }
    }
}
