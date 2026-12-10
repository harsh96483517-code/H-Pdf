// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.text

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.suite.backup.BackupDialog
import com.gitlab.mudlej.MjPdfReader.suite.backup.BackupFixtures
import com.gitlab.mudlej.MjPdfReader.suite.backup.BackupHashes
import com.gitlab.mudlej.MjPdfReader.suite.backup.BackupJson
import com.gitlab.mudlej.MjPdfReader.suite.backup.BackupPage
import com.gitlab.mudlej.MjPdfReader.suite.backup.BackupSeed
import com.gitlab.mudlej.MjPdfReader.suite.backup.BackupStrings
import com.gitlab.mudlej.MjPdfReader.suite.backup.BackupTestCase
import com.gitlab.mudlej.MjPdfReader.suite.backup.ImportSignals
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class TextModeBackupTest : BackupTestCase() {

    @Test
    @TestId("TXT-65")
    fun aBackupRoundTripKeepsHidePageHeadersAndFooters() {
        val tree = tree()
        BackupSeed.record(
            hash = BackupHashes.ONE,
            fileName = "hide-off.pdf",
            textModeJoinParagraphs = true,
            textModeHidePageHeadersAndFooters = false,
            textModeShowImages = false,
        )
        BackupSeed.record(
            hash = BackupHashes.TWO,
            fileName = "hide-on.pdf",
            textModeHidePageHeadersAndFooters = true,
            textModeShowImages = true,
        )
        BackupSeed.record(hash = BackupHashes.THREE, fileName = "hide-unset.pdf")

        launchBackupPage().use {
            grantFolder(tree)
            val written = exportWithDefaults(tree)
            BackupDialog.awaitTitle(BackupStrings.exportTitle, Await.LONG_TIMEOUT_MS)
            BackupDialog.dismissWithOk()

            val backup = BackupJson.of(written)
            assertEquals(
                "the backup must write Hide Page Headers and Footers off under its canonical name",
                false,
                exportedRecord(backup, BackupHashes.ONE).getBoolean(HIDE_MEMBER),
            )
            assertEquals(
                "the backup must write Hide Page Headers and Footers on under its canonical name",
                true,
                exportedRecord(backup, BackupHashes.TWO).getBoolean(HIDE_MEMBER),
            )
            assertFalse(
                "an unset Hide Page Headers and Footers switch must write no member",
                exportedRecord(backup, BackupHashes.THREE).has(HIDE_MEMBER),
            )
            assertEquals(
                "the backup must write Show Images off under its canonical name",
                false,
                exportedRecord(backup, BackupHashes.ONE).getBoolean(SHOW_IMAGES_MEMBER),
            )
            assertEquals(
                "the backup must write Show Images on under its canonical name",
                true,
                exportedRecord(backup, BackupHashes.TWO).getBoolean(SHOW_IMAGES_MEMBER),
            )
            assertFalse(
                "an unset Show Images switch must write no member",
                exportedRecord(backup, BackupHashes.THREE).has(SHOW_IMAGES_MEMBER),
            )

            BackupSeed.clearHistory()
            assertEquals(0, BackupSeed.recordCount())

            val outcome = ImportSignals.awaitImport {
                BackupPage.startImport()
                BackupFixtures.openInTree(tree, written.name)
                confirmWipeWarning()
            }
            assertEquals(ImportSignals.OUTCOME_IMPORTED, outcome)

            val off = restored(BackupHashes.ONE)
            assertEquals("Hide Page Headers and Footers off must come back off", false, off.textModeHidePageHeadersAndFooters)
            assertEquals("Join Paragraphs must come back beside it", true, off.textModeJoinParagraphs)
            assertEquals(
                "Hide Page Headers and Footers on must come back on",
                true,
                restored(BackupHashes.TWO).textModeHidePageHeadersAndFooters,
            )
            assertNull(
                "an unset Hide Page Headers and Footers switch must come back unset",
                restored(BackupHashes.THREE).textModeHidePageHeadersAndFooters,
            )
            assertEquals("Show Images off must come back off", false, off.textModeShowImages)
            assertEquals("Show Images on must come back on", true, restored(BackupHashes.TWO).textModeShowImages)
            assertNull("an unset Show Images switch must come back unset", restored(BackupHashes.THREE).textModeShowImages)
        }
    }

    @Test
    @TestId("TXT-66")
    @TestDuration(DurationCategory.SHORT)
    fun aBackupWithoutTheHideSwitchImportsWithTheSwitchUnset() {
        assertFalse(
            "the fixture must predate the switch, so it may not carry the member",
            BackupFixtures.json(THREE_SWITCHES_FIXTURE).containsText(HIDE_MEMBER),
        )
        assertFalse(
            "the fixture must predate Show Images, so it may not carry the member",
            BackupFixtures.json(THREE_SWITCHES_FIXTURE).containsText(SHOW_IMAGES_MEMBER),
        )

        launchBackupPage().use {
            val outcome = importHistoryFixture(THREE_SWITCHES_FIXTURE)
            assertEquals(ImportSignals.OUTCOME_IMPORTED, outcome)

            assertEquals(
                "both records of the backup must restore",
                listOf(SWITCHES_HASH, UNTOUCHED_HASH).sorted(),
                BackupSeed.recordHashes(),
            )
            val switches = restored(SWITCHES_HASH)
            assertEquals("Join Paragraphs must restore off", false, switches.textModeJoinParagraphs)
            assertEquals("Detect Headings must restore on", true, switches.textModeDetectHeadings)
            assertEquals("Code Blocks must restore off", false, switches.textModeCodeBlocks)
            assertNull(
                "Hide Page Headers and Footers must stay unset when the backup has no member for it",
                switches.textModeHidePageHeadersAndFooters,
            )
            assertNull("Show Images must stay unset when the backup has no member for it", switches.textModeShowImages)
            val untouched = restored(UNTOUCHED_HASH)
            assertNull("Join Paragraphs must stay unset", untouched.textModeJoinParagraphs)
            assertNull(
                "Hide Page Headers and Footers must stay unset",
                untouched.textModeHidePageHeadersAndFooters,
            )
            assertNull("Show Images must stay unset", untouched.textModeShowImages)
        }
    }

    private fun exportedRecord(backup: BackupJson, hash: String) =
        backup.record(hash) ?: throw AssertionError(
            "The backup holds no record $hash, it holds ${backup.recordHashes()}"
        )

    private fun restored(hash: String) =
        BackupSeed.recordOf(hash).also { assertNotNull("The record $hash did not come back", it) }!!

    private companion object {
        const val HIDE_MEMBER = "textModeHidePageHeadersAndFooters"
        const val SHOW_IMAGES_MEMBER = "textModeShowImages"
        const val THREE_SWITCHES_FIXTURE = "text-mode-three-switches.json"
        const val SWITCHES_HASH = "h2c5688b2824497132507328eaa92ae4e5"
        const val UNTOUCHED_HASH = "h2df409db2516855e97f2c0bc30e6babff"
    }
}
