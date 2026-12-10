// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.homescreen

import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinnedPageRectTest {

    @Test
    fun aPortraitPageStaysCenteredAndKeepsItsShape() {
        val page = pinnedPageRect(432f, 210f, 297f)

        assertEquals(432f - page.right, page.left, 0.01f)
        assertEquals(432f - page.bottom, page.top, 0.01f)
        assertEquals(210f / 297f, (page.right - page.left) / (page.bottom - page.top), 0.001f)
    }

    @Test
    fun everyCornerOfThePageStaysInsideTheCircleThatLaunchersKeep() {
        val iconSize = 432f
        val safeRadius = iconSize * 33f / 108f
        for ((width, height) in listOf(210f to 297f, 297f to 210f, 100f to 100f, 50f to 400f)) {
            val page = pinnedPageRect(iconSize, width, height)
            val halfWidth = (page.right - page.left) / 2f
            val halfHeight = (page.bottom - page.top) / 2f
            val cornerDistance = sqrt(halfWidth * halfWidth + halfHeight * halfHeight)
            assertTrue("$width x $height reaches $cornerDistance", cornerDistance <= safeRadius)
        }
    }

    @Test
    fun theShortcutIconFollowsTheScreenDensityUpTo256Pixels() {
        assertEquals(108, shortcutIconSizePx(1f))
        assertEquals(216, shortcutIconSizePx(2f))
        assertEquals(256, shortcutIconSizePx(2.625f))
        assertEquals(256, shortcutIconSizePx(4f))
    }

    @Test
    fun theShortcutIconStaysWellUnderTheSizeThatCrashedALauncher() {
        val largestIconBytes = shortcutIconSizePx(4f) * shortcutIconSizePx(4f) * 4
        assertTrue("$largestIconBytes bytes", largestIconBytes <= 262_144)
    }
}
