// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.content.ComponentCallbacks2
import com.gitlab.mudlej.MjPdfReader.ui.text_mode.TextModeFigureBitmaps.TrimAction
import org.junit.Assert.assertEquals
import org.junit.Test

class TextModeFigureTrimTest {

    @Test
    fun hiddenAndBackgroundLevelsClearTheCache() {
        for (level in listOf(
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN,
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE,
        )) {
            assertEquals("level $level", TrimAction.CLEAR, TextModeFigureBitmaps.trimActionFor(level))
        }
    }

    @Test
    fun lowAndCriticalRunningLevelsTrimToAQuarter() {
        assertEquals(TrimAction.QUARTER, TextModeFigureBitmaps.trimActionFor(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW))
        assertEquals(TrimAction.QUARTER, TextModeFigureBitmaps.trimActionFor(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL))
    }

    @Test
    fun moderateRunningAndUnknownLowLevelsKeepTheCache() {
        assertEquals(TrimAction.NONE, TextModeFigureBitmaps.trimActionFor(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE))
        assertEquals(TrimAction.NONE, TextModeFigureBitmaps.trimActionFor(0))
        assertEquals(TrimAction.NONE, TextModeFigureBitmaps.trimActionFor(-1))
    }

    @Test
    fun aQuarterOfTheCacheIsKept() {
        assertEquals(4, TextModeFigureBitmaps.TRIM_FRACTION)
    }
}
