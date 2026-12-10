// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class PositionWriteOrderTest {

    private val order = PositionWriteOrder()
    private val written = mutableListOf<Int>()

    @Test
    fun anOlderPositionArrivingAfterANewerOneIsDropped() = runBlocking {
        val older = order.next()
        val newer = order.next()

        order.writeIfNewest("doc", newer) { written += 7 }
        order.writeIfNewest("doc", older) { written += 3 }

        assertEquals(listOf(7), written)
    }

    @Test
    fun positionsOfDifferentDocumentsDoNotDropEachOther() = runBlocking {
        val first = order.next()
        val second = order.next()

        order.writeIfNewest("a", second) { written += 2 }
        order.writeIfNewest("b", first) { written += 1 }

        assertEquals(listOf(2, 1), written)
    }

    @Test
    fun aNewerPositionWaitsForAnOlderWriteInProgressAndLandsLast() = runBlocking {
        val older = order.next()
        val newer = order.next()
        val olderStarted = CompletableDeferred<Unit>()
        val releaseOlder = CompletableDeferred<Unit>()

        val olderJob = launch {
            order.writeIfNewest("doc", older) {
                olderStarted.complete(Unit)
                releaseOlder.await()
                written += 3
            }
        }
        olderStarted.await()
        val newerJob = launch(start = CoroutineStart.UNDISPATCHED) {
            order.writeIfNewest("doc", newer) { written += 7 }
        }
        yield()
        releaseOlder.complete(Unit)
        olderJob.join()
        newerJob.join()

        assertEquals(listOf(3, 7), written)
    }
}
