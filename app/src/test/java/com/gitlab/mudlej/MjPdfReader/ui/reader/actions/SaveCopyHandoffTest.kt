// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveCopyHandoffTest {

    @Test
    fun aResultGoesToTheAttachedScreen() {
        val handoff = SaveCopyHandoff()
        val received = mutableListOf<SaveCopyResult>()
        handoff.attach { received += it }

        handoff.start()
        assertTrue(handoff.running)
        handoff.finish(SaveCopyResult.Failed)

        assertFalse(handoff.running)
        assertEquals(listOf(SaveCopyResult.Failed), received)
    }

    @Test
    fun aResultThatArrivesBetweenScreensGoesToTheNextScreenOnce() {
        val handoff = SaveCopyHandoff()
        val oldScreen: (SaveCopyResult) -> Unit = { throw AssertionError("delivered to a destroyed screen") }
        handoff.attach(oldScreen)
        handoff.start()
        handoff.detach(oldScreen)

        val result = SaveCopyResult.PreviousNotRestored("report.pdf", keptPublicly = true)
        handoff.finish(result)

        val newScreen = mutableListOf<SaveCopyResult>()
        handoff.attach { newScreen += it }
        assertEquals(1, newScreen.size)
        assertSame(result, newScreen.single())

        val laterScreen = mutableListOf<SaveCopyResult>()
        handoff.attach { laterScreen += it }
        assertTrue(laterScreen.isEmpty())
    }

    @Test
    fun aDestroyedScreenDetachingLateKeepsTheNewScreenAttached() {
        val handoff = SaveCopyHandoff()
        val oldScreen: (SaveCopyResult) -> Unit = { throw AssertionError("delivered to a destroyed screen") }
        val newScreen = mutableListOf<SaveCopyResult>()
        val newReceiver: (SaveCopyResult) -> Unit = { newScreen += it }
        handoff.attach(oldScreen)
        handoff.attach(newReceiver)
        handoff.detach(oldScreen)

        handoff.start()
        handoff.finish(SaveCopyResult.Failed)

        assertEquals(listOf(SaveCopyResult.Failed), newScreen)
    }

    @Test
    fun aCopyAppliesOnlyToTheDocumentItStartedWith() {
        assertTrue(saveCopyStillApplies("content://a", 3L, "content://a", 3L))
        assertFalse(saveCopyStillApplies("content://a", 3L, "content://a", 4L))
        assertFalse(saveCopyStillApplies("content://a", 3L, "content://b", 3L))
    }

    @Test
    fun afterTheProcessIsRecreatedOnlyTheSameDocumentCanReceiveTheCopy() {
        assertTrue(saveCopyStillApplies("content://a", null, "content://a", 1L))
        assertFalse(saveCopyStillApplies("content://a", null, "content://b", 1L))
    }

    @Test
    fun aDestinationWithNoRecordedRequestIsRejected() {
        assertFalse(saveCopyStillApplies(null, null, "content://a", 1L))
        assertFalse(saveCopyStillApplies(null, 1L, "content://a", 1L))
    }
}
