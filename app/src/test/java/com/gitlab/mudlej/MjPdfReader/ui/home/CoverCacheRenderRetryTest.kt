// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CoverCacheRenderRetryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun marker() = File(folder.root, "covers/ab-w320.rendering")

    private fun markerLeftByKilledRenders(count: Int) = marker().apply {
        parentFile?.mkdirs()
        writeText(count.toString())
    }

    @Test fun theMarkerIsOnDiskWhileTheRenderRunsAndGoneAfterIt() {
        val marker = marker()
        var markerDuringRender: String? = null

        val result = CoverCache.renderUnlessKilledTwice(marker) {
            markerDuringRender = marker.takeIf { it.exists() }?.readText()
            "cover"
        }

        assertEquals("cover", result)
        assertEquals("a render that kills the process must leave its marker behind", "1", markerDuringRender)
        assertFalse(marker.exists())
    }

    @Test fun aCoverWhoseRenderKilledTheProcessOnceIsRenderedAgain() {
        val marker = markerLeftByKilledRenders(1)
        var markerDuringRender: String? = null

        val result = CoverCache.renderUnlessKilledTwice(marker) {
            markerDuringRender = marker.readText()
            "cover"
        }

        assertEquals("cover", result)
        assertEquals("2", markerDuringRender)
        assertFalse(marker.exists())
    }

    @Test fun aCoverWhoseRenderKilledTheProcessTwiceIsSkipped() {
        val marker = markerLeftByKilledRenders(2)
        var renders = 0

        val result = CoverCache.renderUnlessKilledTwice(marker) {
            renders++
            "cover"
        }

        assertNull(result)
        assertEquals(0, renders)
        assertTrue("the cover stays skipped on every later launch", marker.exists())
    }

    @Test fun aRenderThatFailsWithoutDyingIsRetriedNextTime() {
        val marker = marker()

        assertNull(CoverCache.renderUnlessKilledTwice<String>(marker) { null })
        assertFalse(marker.exists())
        assertEquals("cover", CoverCache.renderUnlessKilledTwice(marker) { "cover" })
    }
}
