// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.io

import android.content.Intent
import org.junit.Assert.*
import org.junit.Test

class PersistedGrantReleaseTest {
    private fun grants(count: Int) = (0 until count).map { GrantInfo("content://grant/$it", it.toLong(), false) }

    @Test fun belowTheHeadroomThresholdReleasesNothing() {
        assertEquals(emptyList<GrantInfo>(), grantsToRelease(grants(119), 128))
        assertEquals(emptyList<GrantInfo>(), grantsToRelease(grants(503), 512))
    }

    @Test fun reachingTheHeadroomThresholdReleasesTheOldestReadOnlyGrant() {
        val values = grants(120).reversed()
        assertEquals(listOf(values.last()), grantsToRelease(values, 128))
        val larger = grants(504)
        assertEquals(listOf(larger.first()), grantsToRelease(larger, 512))
    }

    @Test fun excessPlusOneReadOnlyGrantsAreReleasedInTimeOrder() {
        val values = grants(122).map { if (it.time == 0L) it.copy(write = true) else it }.reversed()
        assertEquals(listOf("content://grant/1", "content://grant/2", "content://grant/3"),
            grantsToRelease(values, 128).map { it.uri })
    }

    @Test fun writeGrantsAreRetainedEvenWhenNoReadOnlyGrantsRemain() {
        assertEquals(emptyList<GrantInfo>(), grantsToRelease(grants(128).map { it.copy(write = true) }, 128))
        val values = grants(128).map { it.copy(write = it.time != 127L) }
        assertEquals(listOf(values.last()), grantsToRelease(values, 128))
    }

    @Test fun aForgottenDocumentsGrantIsReleased() {
        val forgotten = GrantInfo("content://docs/forgotten", 1, false)
        val kept = GrantInfo("content://docs/kept", 2, false)
        assertEquals(listOf(forgotten), unusedGrants(listOf(forgotten, kept), setOf(forgotten.uri), emptySet()))
    }

    @Test fun aGrantAnotherStoredReferenceStillUsesIsKept() {
        val shared = GrantInfo("content://docs/shared", 1, true)
        val forgotten = GrantInfo("content://docs/forgotten", 2, false)
        assertEquals(
            listOf(forgotten),
            unusedGrants(listOf(shared, forgotten), setOf(shared.uri, forgotten.uri), setOf(shared.uri)),
        )
    }

    @Test fun grantsOutsideTheRemovalAreNeverReleased() {
        val tree = GrantInfo("content://docs/tree/primary%3ADocuments", 1, true)
        val other = GrantInfo("content://docs/other", 2, false)
        assertEquals(emptyList<GrantInfo>(), unusedGrants(listOf(tree, other), setOf("content://docs/never-granted"), emptySet()))
    }

    @Test fun aWriteGrantIsReleasedWithBothModes() {
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, releaseFlags(GrantInfo("content://docs/read", 1, false)))
        assertEquals(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            releaseFlags(GrantInfo("content://docs/write", 1, true)),
        )
    }

    @Test fun aReadGrantOnTheForgottenFileIsFoundThroughItsCanonicalPath() {
        val picked = GrantInfo("content://downloads/document/msf%3A12", 1, false)
        val other = GrantInfo("content://downloads/document/msf%3A13", 2, false)
        val paths = mapOf(picked.uri to "/storage/emulated/0/Download/a.pdf", other.uri to "/storage/emulated/0/Download/b.pdf")
        assertEquals(
            setOf(picked.uri),
            sameFileGrants(listOf(picked, other), setOf("/storage/emulated/0/Download/a.pdf")) { paths[it] },
        )
    }

    @Test fun sameFileMatchingSkipsWriteGrantsAndDoesNoWorkWithoutAFile() {
        val write = GrantInfo("content://docs/write", 1, true)
        var lookups = 0
        assertEquals(emptySet<String>(), sameFileGrants(listOf(write), setOf("/a.pdf")) { "/a.pdf" })
        assertEquals(emptySet<String>(), sameFileGrants(listOf(GrantInfo("content://docs/read", 1, false)), emptySet()) {
            lookups++
            "/a.pdf"
        })
        assertEquals(0, lookups)
    }
}
