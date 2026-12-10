// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.pdf

import org.junit.Assert.assertEquals
import org.junit.Test

class PageThumbnailSizeTest {
    @Test fun commonPagesKeepTheRequestedWidthAndTheirAspectRatio() {
        assertEquals(PageThumbnailSize(320, 452), PageThumbnailSize.fit(320, 595, 842))
        assertEquals(PageThumbnailSize(320, 213), PageThumbnailSize.fit(320, 300, 200))
        assertEquals(PageThumbnailSize(120, 480), PageThumbnailSize.fit(120, 100, 400))
    }

    @Test fun extremelyTallPagesShrinkToFourTimesTheWidthKeepingTheirShape() {
        assertEquals(PageThumbnailSize(3, 2400), PageThumbnailSize.fit(600, 20, 14400))
        assertEquals(PageThumbnailSize(120, 480), PageThumbnailSize.fit(120, 1, 4))
    }

    @Test fun extremelyWidePagesKeepAtLeastOneRow() {
        assertEquals(PageThumbnailSize(600, 1), PageThumbnailSize.fit(600, 14400, 20))
    }
}
