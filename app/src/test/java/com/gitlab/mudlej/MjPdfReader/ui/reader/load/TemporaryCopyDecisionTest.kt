// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.load

import com.gitlab.mudlej.MjPdfReader.data.SharedCopyMode
import org.junit.Assert.*
import org.junit.Test

class TemporaryCopyDecisionTest {
    private val megabyte = 1024L * 1024
    private val applicationId = "com.gitlab.mudlej.MjPdfReader"

    @Test fun onlyExternalContentProvidersAreEligible() {
        assertTrue(isTemporaryCopyEligible("content", "com.example.share", applicationId))
        for (scheme in listOf(null, "file", "https", "CONTENT")) {
            assertFalse(isTemporaryCopyEligible(scheme, "com.example.share", applicationId))
        }
        for (authority in listOf(null, "media", "com.android.externalstorage.documents",
            "com.android.providers.downloads.documents", "com.android.providers.media.documents",
            applicationId, "$applicationId.fileprovider", "${applicationId}Other")) {
            assertFalse(isTemporaryCopyEligible("content", authority, applicationId))
        }
    }

    @Test fun unknownSizeNeverAsksForConsentInCurrentBehavior() {
        assertFalse(temporaryCopyNeedsConsent(null, 0))
        assertFalse(temporaryCopyNeedsConsent(null, null))
        assertTrue(temporaryCopyFits(null, 0))
    }

    @Test fun exactlyTwoHundredAndFiftyMegabytesDoesNotAskInCurrentBehavior() {
        assertFalse(temporaryCopyNeedsConsent(250 * megabyte, null))
        assertFalse(temporaryCopyNeedsConsent(250 * megabyte, 750 * megabyte))
        assertTrue(temporaryCopyNeedsConsent(250 * megabyte + 1, null))
    }

    @Test fun freeSpaceAtTheFloorFitsButOneByteLessRequiresConsent() {
        val size = 10 * megabyte
        val free = 510 * megabyte
        assertTrue(temporaryCopyFits(size, free))
        assertFalse(temporaryCopyNeedsConsent(size, free))
        assertFalse(temporaryCopyFits(size, free - 1))
        assertTrue(temporaryCopyNeedsConsent(size, free - 1))
        assertTrue(temporaryCopyFits(size, null))
        assertFalse(temporaryCopyNeedsConsent(size, null))
    }

    @Test fun neverCopySkipsEverySizeAndSpaceCondition() {
        for ((size, free) in listOf(1L to 1000L, 251L to 1000L, 10L to 509L)) {
            assertEquals(SharedCopyDecision.SKIP, sharedCopyDecision(SharedCopyMode.NEVER_COPY, size * megabyte, free * megabyte))
        }
        assertEquals(SharedCopyDecision.SKIP, sharedCopyDecision(SharedCopyMode.NEVER_COPY, null, null))
    }

    @Test fun askRequiresConsentForEverySizeAndSpaceCondition() {
        for ((size, free) in listOf(1L to 1000L, 251L to 1000L, 10L to 509L)) {
            assertEquals(SharedCopyDecision.ASK, sharedCopyDecision(SharedCopyMode.ASK, size * megabyte, free * megabyte))
        }
        assertEquals(SharedCopyDecision.ASK, sharedCopyDecision(SharedCopyMode.ASK, null, null))
    }

    @Test fun alwaysCopyStillAsksForLargeFilesAndLowSpace() {
        assertEquals(SharedCopyDecision.COPY, sharedCopyDecision(SharedCopyMode.ALWAYS_COPY, megabyte, 1000 * megabyte))
        assertEquals(SharedCopyDecision.ASK, sharedCopyDecision(SharedCopyMode.ALWAYS_COPY, 251 * megabyte, 1000 * megabyte))
        assertEquals(SharedCopyDecision.ASK, sharedCopyDecision(SharedCopyMode.ALWAYS_COPY, 10 * megabyte, 509 * megabyte))
        assertEquals(SharedCopyDecision.COPY, sharedCopyDecision(SharedCopyMode.ALWAYS_COPY, null, null))
    }

    @Test fun copyAndJustReadAreRememberedOnlyWhenChecked() {
        assertNull(rememberedMode(CopyConsentChoice.COPY, false))
        assertNull(rememberedMode(CopyConsentChoice.JUST_READ, false))
        assertEquals(SharedCopyMode.ALWAYS_COPY, rememberedMode(CopyConsentChoice.COPY, true))
        assertEquals(SharedCopyMode.NEVER_COPY, rememberedMode(CopyConsentChoice.JUST_READ, true))
    }

    @Test fun grantingAccessNeverChangesTheCopyMode() {
        assertNull(rememberedMode(CopyConsentChoice.GRANT_ACCESS, false))
        assertNull(rememberedMode(CopyConsentChoice.GRANT_ACCESS, true))
    }

}
