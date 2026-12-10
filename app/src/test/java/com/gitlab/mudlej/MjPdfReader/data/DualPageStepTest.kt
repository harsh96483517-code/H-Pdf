// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DualPageStepTest {

    @Test
    fun theActionCyclesDualPageThenFirstPageAloneThenSinglePage() {
        assertEquals(DualPageStep.DUAL, DualPageStep.OFF.next())
        assertEquals(DualPageStep.FIRST_PAGE_ALONE, DualPageStep.DUAL.next())
        assertEquals(DualPageStep.OFF, DualPageStep.FIRST_PAGE_ALONE.next())
    }

    @Test
    fun theStepIsReadFromBothSettings() {
        assertEquals(DualPageStep.OFF, DualPageStep.of(dualPage = false, firstPageAlone = false))
        assertEquals(DualPageStep.OFF, DualPageStep.of(dualPage = false, firstPageAlone = true))
        assertEquals(DualPageStep.DUAL, DualPageStep.of(dualPage = true, firstPageAlone = false))
        assertEquals(DualPageStep.FIRST_PAGE_ALONE, DualPageStep.of(dualPage = true, firstPageAlone = true))
    }

    @Test
    fun everyStepWritesBackAsItself() {
        DualPageStep.values().forEach {
            assertEquals(it, DualPageStep.of(it.dualPage, it.firstPageAlone))
        }
    }
}
