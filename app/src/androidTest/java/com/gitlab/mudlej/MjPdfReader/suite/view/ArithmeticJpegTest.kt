// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.view

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.SHORT)
class ArithmeticJpegTest : ViewTestCase() {

    @Test
    @TestId("VIEW-64")
    fun anArithmeticCodedJpegRendersInItsOwnColoursRatherThanBlack() {
        openReader(ViewFixtures.ARITHMETIC_JPEG)
        settledFullQuality()

        val counts = ViewUi.onView(R.id.pdfView) { view ->
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            bitmap.recycle()
            Triple(pixels.size, pixels.count(::isImageColour), pixels.count(::isBlack))
        }
        val (total, imageColoured, black) = counts

        assertTrue(
            "the arithmetic coded image must cover at least a quarter of the reader in RGB 200, 40, 40, " +
                "found $imageColoured image coloured and $black black pixels of $total",
            imageColoured * 4 >= total,
        )
        assertTrue(
            "the image must not render black, found $black black pixels of $total",
            black * 100 < total,
        )
    }

    private fun isImageColour(pixel: Int): Boolean =
        abs(Color.red(pixel) - IMAGE_RED) <= TOLERANCE &&
            abs(Color.green(pixel) - IMAGE_GREEN_BLUE) <= TOLERANCE &&
            abs(Color.blue(pixel) - IMAGE_GREEN_BLUE) <= TOLERANCE

    private fun isBlack(pixel: Int): Boolean =
        Color.red(pixel) <= TOLERANCE && Color.green(pixel) <= TOLERANCE && Color.blue(pixel) <= TOLERANCE

    private companion object {
        const val IMAGE_RED = 200
        const val IMAGE_GREEN_BLUE = 40
        const val TOLERANCE = 24
    }
}
