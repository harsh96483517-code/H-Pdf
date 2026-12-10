// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.resilience

import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.SharedCopyMode
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.ReaderProbe
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.data.Records
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.StubSharerProvider
import com.gitlab.mudlej.MjPdfReader.suite.intake.StubSharer
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
class DisplayNameQueryTest : ResilienceTestCase() {

    @After
    fun clearSharer() {
        StubSharer.clear()
    }

    @Test
    @TestId("RES-56")
    @TestDuration(DurationCategory.SHORT)
    fun aSlowDisplayNameQueryStaysOffTheMainThreadAndStillTitlesTheReader() {
        StubSharer.requireInstalled()
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ASK.name)
        val uri = StubSharer.publish(KEY, fixture(ResilienceFixtures.NORMAL).readBytes())
        StubSharerProvider.setDisplayName(KEY, REPORTED_NAME)
        StubSharerProvider.delayQueries(KEY, QUERY_DELAY_MS)

        ActivityScenario.launch<MainActivity>(StubSharer.sharedViewIntent(uri)).use {
            val state = awaitReaderReady()

            assertEquals(
                "the provider must never be queried on the main thread while the document opens",
                0,
                StubSharerProvider.mainThreadQueryCount(KEY),
            )
            Await.untilValue(
                "the reader title shows the display name the provider reported",
                Await.LONG_TIMEOUT_MS,
                read = { readerTitle() },
            ) { it == REPORTED_TITLE }
            val fileHash = requireNotNull(state.fileHash) { "the loaded document must report its hash" }
            Records.awaitRow(
                fileHash,
                "the record is named after the display name the provider reported",
                Await.LONG_TIMEOUT_MS,
            ) { it?.fileName == REPORTED_TITLE }
        }
    }

    private fun readerTitle(): String = TestEnvironment.onMainThread {
        ReaderProbe.requireResumedReader().findViewById<TextView>(R.id.actionbarTitle).text.toString()
    }

    private companion object {
        const val KEY = "doc-129"
        const val REPORTED_NAME = "Quarterly report.pdf"
        const val REPORTED_TITLE = "Quarterly report"
        const val QUERY_DELAY_MS = 1_500L
    }
}
