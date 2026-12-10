// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.ConditionTimeoutException
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeActivity
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeContentLoader
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeFigureBitmaps
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeFigureSpan
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModePageSnapshot
import kotlin.math.abs

object FigureFixtures {

    const val OBJECT_REPLACEMENT = '￼'

    const val BETWEEN_PARAGRAPHS = "text-figure-between-paragraphs.pdf"
    const val BETWEEN_PARAGRAPHS_PAGES = 3
    const val BETWEEN_BEFORE = "The harbour master kept a camera in the watch room"
    const val BETWEEN_AFTER = "A visitor from the museum took the box away"
    const val BETWEEN_WIDTH_POINTS = 400f
    const val BETWEEN_HEIGHT_POINTS = 250f

    const val TWO_COLUMNS = "text-figure-two-columns.pdf"
    const val COLUMN_LEFT_FIRST = "The harbour master kept a camera in the watch room"
    const val COLUMN_LEFT_SECOND = "A visitor from the museum took the box away"
    const val COLUMN_RIGHT_BEFORE = "The pilots said the camera was a nuisance"
    const val COLUMN_RIGHT_AFTER = "In the long summer evenings he printed the plates"

    const val SLICED = "text-figure-sliced.pdf"
    const val SLICED_BEFORE = "Most of the plates were lost in the flood"
    const val SLICED_AFTER = "The catalogue gives each print a number"
    const val SLICED_WIDTH_POINTS = 400f
    const val SLICED_HEIGHT_POINTS = 240f

    const val TINY_DECORATION = "text-figure-tiny-decoration.pdf"
    const val TINY_FIRST = "The surviving prints show the old crane"
    const val TINY_SECOND = "Several prints carry a second number in pencil"

    const val REPEATING_LOGO = "text-figure-repeating-logo.pdf"
    const val REPEATING_LOGO_PAGES = 6
    const val REPEATING_PHOTO_PAGE = 2

    const val ROTATED = "text-figure-rotated.pdf"
    const val ROTATED_PAGES = 2
    const val ROTATED_WIDTH_POINTS = 300f
    const val ROTATED_HEIGHT_POINTS = 150f

    const val CROP_OFFSET = "text-figure-crop-offset.pdf"
    const val CROP_BEFORE = "The catalogue gives each print a number"
    const val CROP_AFTER = "The pilots said the camera was a nuisance"
    const val CROP_WIDTH_POINTS = 240f
    const val CROP_HEIGHT_POINTS = 160f

    const val SCAN = "text-figure-scan.pdf"
    const val SCAN_WIDTH_POINTS = 612f
    const val SCAN_HEIGHT_POINTS = 792f

    const val BACKGROUND = "text-figure-background.pdf"
    const val BACKGROUND_BEFORE = "The smell of the fixing bath reached the chart room"
    const val BACKGROUND_AFTER = "The museum now shows six of the prints"
    const val BACKGROUND_WIDTH_POINTS = 300f
    const val BACKGROUND_HEIGHT_POINTS = 180f

    const val HEAVY = "text-figure-heavy-60.pdf"
    const val HEAVY_PAGES = 60

    const val VECTORS = "text-figure-vectors.pdf"
    const val VECTOR_CHART_PAGE = 0
    const val VECTOR_TABLE_PAGE = 1
    const val VECTOR_BOXED_PAGE = 2
    const val VECTOR_CHART_BEFORE = "The harbour master kept a camera in the watch room"
    const val VECTOR_CHART_CAPTION = "Figure 1. Ships entering the harbour in each decade, 1900 to 1950."
    const val VECTOR_CHART_AFTER = "The surviving prints show the old crane"
    const val VECTOR_CHART_WIDTH_POINTS = 302f
    const val VECTOR_CHART_HEIGHT_POINTS = 202f
    val VECTOR_CHART_LABELS = listOf("1910", "1920", "1930", "1940")
    val VECTOR_CHART_TICKS = listOf("0", "50", "100", "150")
    const val VECTOR_TABLE_BEFORE = "The catalogue gives each print a number"
    const val VECTOR_TABLE_AFTER = "The pilots said the camera was a nuisance"
    val VECTOR_TABLE_CELLS = listOf("Tonnage", "Mary Rose", "Northern Star", "340 tons", "Pilot Seven", "1924")
    const val VECTOR_BOXED_BEFORE = "In the long summer evenings he printed the plates"
    const val VECTOR_BOXED_TEXT = "When he retired the camera went to his nephew"
    const val VECTOR_BOXED_AFTER = "Visitors are most interested in the print of the crane"

    const val TURNED_90 = "text-figure-turned-90.pdf"
    const val TURNED_270 = "text-figure-turned-270.pdf"
    const val TURNED_PAGES = 4
    const val TURNED_HEADER = "The Harbour Gazette"
    val TURNED_HEADINGS = listOf("The Camera", "The Flood", "The Museum", "The Ferry")
    const val TURNED_FIGURE_WIDTH_POINTS = 240f
    const val TURNED_FIGURE_HEIGHT_POINTS = 150f

    fun turnedParagraphs(pageIndex: Int): List<String> =
        listOf(sentences(pageIndex * 3, 2), sentences(pageIndex * 3 + 2, 2))

    fun sentences(start: Int, count: Int): String =
        (0 until count).joinToString(" ") { SENTENCES[(start + it) % SENTENCES.size] }

    const val TALL_PAGE = "text-figure-tall-page.pdf"
    const val TALL_PAGE_FIGURES = 12

    val RED = Color.rgb(220, 30, 30)
    val GREEN = Color.rgb(30, 160, 60)
    val BLUE = Color.rgb(40, 70, 210)
    val YELLOW = Color.rgb(240, 200, 20)
    val MAGENTA = Color.rgb(200, 40, 200)
    val WHITE = Color.rgb(255, 255, 255)

    val UPRIGHT_QUADRANTS = listOf("red", "green", "blue", "yellow")
    val ROTATE_90_QUADRANTS = listOf("blue", "red", "yellow", "green")
    val ROTATE_270_QUADRANTS = listOf("green", "yellow", "red", "blue")

    private val SENTENCES = listOf(
        "The harbour master kept a camera in the watch room and photographed every ship that came in past the mole.",
        "Most of the plates were lost in the flood of that spring, but a few survived in a tin box under the stairs.",
        "The surviving prints show the old crane, the coal sheds and the pilot boat tied up at the north steps.",
        "A visitor from the museum took the box away in the autumn and returned it with every print catalogued.",
        "The catalogue gives each print a number, a date and a line about the weather on the day it was taken.",
        "Several prints carry a second number in pencil on the back, which nobody has been able to explain.",
        "The pilots said the camera was a nuisance, because the harbour master stood on the steps to use it.",
        "He would not move for anybody while the shutter was open, not even for the mail boat in a rising wind.",
        "In the long summer evenings he printed the plates himself in a cupboard behind the chart room.",
        "The smell of the fixing bath reached the chart room, and the pilots complained about that as well.",
        "When he retired the camera went to his nephew, who used it once at a wedding and then sold it.",
        "The tin box stayed in the watch room for another forty years before anyone thought to open it.",
        "The museum now shows six of the prints in a glass case beside the model of the pilot boat.",
        "Visitors are most interested in the print of the crane, which was taken down the year after the flood.",
        "The harbour itself has changed less than the prints suggest, since the mole and the steps are still there.",
        "Only the sheds are gone, and the space where they stood is a car park for the ferry.",
    )

    private val NAMED = listOf(
        "red" to RED, "green" to GREEN, "blue" to BLUE, "yellow" to YELLOW, "magenta" to MAGENTA, "white" to WHITE,
    )

    fun colourName(color: Int): String = NAMED.minBy { (_, named) -> distance(color, named) }.let { (name, named) ->
        if (distance(color, named) <= COLOUR_TOLERANCE) name else "other ${Integer.toHexString(color)}"
    }

    private fun distance(a: Int, b: Int): Int =
        abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b))

    private const val COLOUR_TOLERANCE = 90
}

class TextFigures(private val text: TextModeRobot) {

    fun figureMarks(pageText: CharSequence): Int = pageText.count { it == FigureFixtures.OBJECT_REPLACEMENT }

    fun awaitFigures(position: Int, count: Int, timeoutMs: Long = Await.LONG_TIMEOUT_MS): TextModePageSnapshot =
        Await.untilValue(
            condition = "the text mode item at position $position shows $count figures with their bitmaps drawn",
            timeoutMs = timeoutMs,
            read = { text.snapshot(position) },
        ) { snapshot ->
            snapshot != null && snapshot.pageTextVisible && !snapshot.pageText.isNullOrEmpty() &&
                snapshot.figures.size == count && snapshot.figures.all { it.bitmapLoaded && it.drawn }
        }!!

    fun pageTextView(position: Int): TextView? {
        val activity = TestEnvironment.resumedActivityOfType(TextModeActivity::class.java) ?: return null
        val pages = activity.findViewById<RecyclerView>(R.id.textPagesRecyclerView) ?: return null
        return pages.findViewHolderForAdapterPosition(position)?.itemView?.findViewById(R.id.pageText)
    }

    fun spans(position: Int): List<TextModeFigureSpan> = TestEnvironment.onMainThread {
        TextModeFigureSpan.spansIn(pageTextView(position)?.text).toList()
    }

    fun drawnFigure(position: Int, index: Int): Bitmap = TestEnvironment.onMainThread {
        val view = pageTextView(position)
            ?: throw ConditionTimeoutException("The text mode item at position $position has no page text view")
        val span = TextModeFigureSpan.spansIn(view.text).getOrNull(index)
            ?: throw ConditionTimeoutException("The page at position $position has no figure $index")
        val page = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        page.eraseColor(Color.TRANSPARENT)
        view.draw(Canvas(page))
        val bounds = span.drawnBounds
        val left = (bounds.left + view.totalPaddingLeft - view.scrollX).toInt().coerceIn(0, page.width - 1)
        val top = (bounds.top + view.totalPaddingTop - view.scrollY).toInt().coerceIn(0, page.height - 1)
        val width = bounds.width().toInt().coerceAtMost(page.width - left).coerceAtLeast(1)
        val height = bounds.height().toInt().coerceAtMost(page.height - top).coerceAtLeast(1)
        Bitmap.createBitmap(page, left, top, width, height).also { if (it !== page) page.recycle() }
    }

    fun quadrantColours(bitmap: Bitmap): List<String> = listOf(
        sampleAt(bitmap, 0.25f, 0.25f),
        sampleAt(bitmap, 0.75f, 0.25f),
        sampleAt(bitmap, 0.25f, 0.75f),
        sampleAt(bitmap, 0.75f, 0.75f),
    ).map(FigureFixtures::colourName)

    fun sampleAt(bitmap: Bitmap, fractionX: Float, fractionY: Float): Int {
        val centerX = (bitmap.width * fractionX).toInt()
        val centerY = (bitmap.height * fractionY).toInt()
        var red = 0
        var green = 0
        var blue = 0
        var count = 0
        for (dy in -SAMPLE_RADIUS..SAMPLE_RADIUS) {
            for (dx in -SAMPLE_RADIUS..SAMPLE_RADIUS) {
                val x = (centerX + dx).coerceIn(0, bitmap.width - 1)
                val y = (centerY + dy).coerceIn(0, bitmap.height - 1)
                val pixel = bitmap.getPixel(x, y)
                red += Color.red(pixel)
                green += Color.green(pixel)
                blue += Color.blue(pixel)
                count++
            }
        }
        return Color.rgb(red / count, green / count, blue / count)
    }

    fun figureScreenBounds(position: Int, index: Int): Rect = TestEnvironment.onMainThread {
        val view = pageTextView(position)
            ?: throw ConditionTimeoutException("The text mode item at position $position has no page text view")
        val span = TextModeFigureSpan.spansIn(view.text).getOrNull(index)
            ?: throw ConditionTimeoutException("The page at position $position has no figure $index")
        if (span.drawnBounds.isEmpty) {
            throw ConditionTimeoutException("Figure $index at position $position has not been drawn yet")
        }
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val bounds = span.drawnBounds
        val left = location[0] + view.totalPaddingLeft - view.scrollX + bounds.left.toInt()
        val top = location[1] + view.totalPaddingTop - view.scrollY + bounds.top.toInt()
        Rect(left, top, left + bounds.width().toInt(), top + bounds.height().toInt())
    }

    fun figureCenter(position: Int, index: Int): PointF {
        val bounds = figureScreenBounds(position, index)
        return PointF(bounds.exactCenterX(), bounds.exactCenterY())
    }

    fun figureLineHeight(position: Int, index: Int): Int = TestEnvironment.onMainThread {
        val view = pageTextView(position)
            ?: throw ConditionTimeoutException("The text mode item at position $position has no page text view")
        val spanned = view.text as android.text.Spanned
        val span = TextModeFigureSpan.spansIn(spanned)[index]
        val layout = view.layout ?: throw ConditionTimeoutException("The page text at position $position has no layout")
        val line = layout.getLineForOffset(spanned.getSpanStart(span))
        layout.getLineBottom(line) - layout.getLineTop(line)
    }

    fun bodyLineHeight(position: Int): Int = TestEnvironment.onMainThread {
        val view = pageTextView(position)
            ?: throw ConditionTimeoutException("The text mode item at position $position has no page text view")
        val layout = view.layout ?: throw ConditionTimeoutException("The page text at position $position has no layout")
        layout.getLineBottom(0) - layout.getLineTop(0)
    }

    fun contentWidth(snapshot: TextModePageSnapshot): Int = TestEnvironment.onMainThread {
        val view = pageTextView(snapshot.position)
        val textPadding = (view?.totalPaddingLeft ?: 0) + (view?.totalPaddingRight ?: 0)
        snapshot.containerMeasuredWidth - snapshot.containerPaddingLeft - snapshot.containerPaddingRight - textPadding
    }

    fun recyclerHeight(): Int = text.onActivity { it.findViewById<View>(R.id.textPagesRecyclerView).height }

    fun cacheStats(): TextModeFigureBitmaps.Stats = TestEnvironment.onMainThread {
        TextModeContentLoader.debugLiveInstances().lastOrNull()?.debugFigureCacheStats()
            ?: throw ConditionTimeoutException("No live text mode content loader with figure cache stats")
    }

    fun tapPageLabel(position: Int) {
        val bounds = TestEnvironment.onMainThread {
            val label = text.itemView(position)?.findViewById<View>(R.id.pageLabel)
                ?: throw ConditionTimeoutException("The text mode item at position $position has no page label")
            val location = IntArray(2)
            label.getLocationOnScreen(location)
            Rect(location[0], location[1], location[0] + label.width, location[1] + label.height)
        }
        TestEnvironment.uiDevice.click(bounds.centerX(), bounds.centerY())
        TestEnvironment.uiDevice.waitForIdle()
    }

    fun showControls(position: Int) {
        if (text.controlsVisibility() == View.VISIBLE) return
        tapPageLabel(position)
        Await.until("the text mode controls card is visible") { text.controlsVisibility() == View.VISIBLE }
    }

    fun hideControls(position: Int) {
        if (text.controlsVisibility() != View.VISIBLE) return
        tapPageLabel(position)
        Await.until("the text mode controls card is hidden") { text.controlsVisibility() != View.VISIBLE }
    }

    fun scrollToPage(pageIndex: Int) {
        TestEnvironment.onMainThread { text.layoutManager().scrollToPositionWithOffset(pageIndex, 0) }
        TestEnvironment.waitForIdleSync()
    }

    companion object {
        private const val SAMPLE_RADIUS = 3
    }
}
