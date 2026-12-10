// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WhatsNewReleaseTest {

    @Test
    fun missingLegacyPreferenceRoutesToVersion3() {
        assertEquals(WhatsNewRelease.VERSION_3, whatsNewReleaseForUpgrade(0, 60))
    }

    @Test
    fun version2UpgradeRoutesToVersion3() {
        assertEquals(WhatsNewRelease.VERSION_3, whatsNewReleaseForUpgrade(56, 60))
    }

    @Test
    fun upgradesFromBeforeVersion32RouteToTheVersion32Page() {
        assertEquals(WhatsNewRelease.VERSION_3_2, whatsNewReleaseForUpgrade(57, 60))
        assertEquals(WhatsNewRelease.VERSION_3_2, whatsNewReleaseForUpgrade(58, 60))
        assertEquals(WhatsNewRelease.VERSION_3_2, whatsNewReleaseForUpgrade(58, 59))
    }

    @Test
    fun upgradesFromVersion32RouteToTheCurrentRelease() {
        assertEquals(WhatsNewRelease.CURRENT, whatsNewReleaseForUpgrade(59, 60))
        assertEquals(WhatsNewRelease.CURRENT, whatsNewReleaseForUpgrade(60, 61))
    }

    @Test
    fun currentOrNewerVersionDoesNotShowWhatsNew() {
        assertNull(whatsNewReleaseForUpgrade(60, 60))
        assertNull(whatsNewReleaseForUpgrade(61, 60))
    }
}
