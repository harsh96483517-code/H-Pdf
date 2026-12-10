// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.content.ActivityNotFoundException
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityOptionsCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerLaunchTest {

    private class FakeLauncher(private val failure: RuntimeException? = null) : ActivityResultLauncher<String>() {
        val launched = mutableListOf<String>()

        override val contract: ActivityResultContract<String, *> = ActivityResultContracts.CreateDocument("text/plain")

        override fun launch(input: String, options: ActivityOptionsCompat?) {
            failure?.let { throw it }
            launched.add(input)
        }

        override fun unregister() = Unit
    }

    @Test
    fun aDeviceWithNoPickerRunsTheMissingBranchInsteadOfCrashing() {
        val launcher = FakeLauncher(ActivityNotFoundException())
        var missing = 0

        val opened = launcher.launchPicker("notes.txt") { missing++ }

        assertFalse(opened)
        assertEquals(1, missing)
    }

    @Test
    fun aWorkingPickerReceivesTheInputAndTheMissingBranchStaysQuiet() {
        val launcher = FakeLauncher()
        var missing = 0

        val opened = launcher.launchPicker("notes.txt") { missing++ }

        assertTrue(opened)
        assertEquals(listOf("notes.txt"), launcher.launched)
        assertEquals(0, missing)
    }

    @Test
    fun aFailureOtherThanAMissingPickerIsNotSwallowed() {
        val failure = SecurityException("denied")
        val launcher = FakeLauncher(failure)
        var missing = 0

        val thrown = assertThrows(SecurityException::class.java) {
            launcher.launchPicker("notes.txt") { missing++ }
        }

        assertSame(failure, thrown)
        assertEquals(0, missing)
    }
}
