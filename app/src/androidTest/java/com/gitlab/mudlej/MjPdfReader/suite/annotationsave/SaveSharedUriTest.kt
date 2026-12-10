// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.annotationsave

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.TextView
import androidx.core.content.IntentCompat
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.VerificationModes.times
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.rule.IntentsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.SharedCopyMode
import com.gitlab.mudlej.MjPdfReader.suite.annotations.AnnotationJournalFile
import com.gitlab.mudlej.MjPdfReader.suite.annotations.AnnotationReaderUi
import com.gitlab.mudlej.MjPdfReader.suite.actions.ShareIntents
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.Snackbars
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.data.Records
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.Fixtures
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.StubSharerProvider
import com.gitlab.mudlej.MjPdfReader.suite.robot.ReaderRobot
import com.gitlab.mudlej.MjPdfReader.suite.rules.IntentStubs
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class SaveSharedUriTest : SaveTestCase() {

    @get:Rule
    val intents = IntentsRule()

    @Test
    @TestId("SAVE-56")
    fun updatingASharedFileWithAWriteGrantWritesThroughTheSharedUri() {
        val shared = sharedWithWriteGrant()
        assertWritesBackWithoutAPicker(shared, expectedModes = listOf("wt"))
    }

    @Test
    @TestId("SAVE-57")
    fun updatingASharedFileWithoutAWriteGrantSaysItOpensThePicker() {
        grantAllFilesAccess()
        neverKeepCopies()
        val source = place(SaveFixtures.NORMAL)
        val name = ownedName(SaveFixtures.NORMAL)
        val shared = StubSharerProvider.registerPath(name, source.absolutePath)
        val before = SaveDigest.of(source)

        launch(shared).use {
            val journal = journal()
            makeOneHighlight(SaveFixtures.NORMAL)
            AnnotationJournalFile.awaitLineCount(journal, 1)
            IntentStubs.stubEveryOutgoingIntent()

            tapSaveAndAwaitSheet()
            assertEquals(
                "without a write grant the sheet must say the user picks the file to update",
                listOf(string(R.string.update_existing_file_pick), SaveSheet.saveAsNewCopyLabel()),
                SaveSheet.optionLabels(),
            )
            SaveSheet.tapItem(string(R.string.update_existing_file_pick))

            intended(hasAction(Intent.ACTION_OPEN_DOCUMENT))
            assertEquals(
                "the app must not try to write a shared file it was not allowed to change",
                emptyList<String>(),
                StubSharerProvider.requestedWriteModes(name),
            )
            SaveDigest.assertStaysUnchanged("a cancelled picker must not touch the shared file", source, before)
            AnnotationReaderUi.awaitSaveFabVisible()
            AnnotationJournalFile.assertLineCountStays(journal, 1)
        }
    }

    @Test
    @TestId("SAVE-58")
    fun aProviderThatRefusesTruncateModeIsWrittenInReadWriteTruncateMode() {
        val shared = sharedWithWriteGrant()
        StubSharerProvider.refuseWriteModes(shared.name, "wt")
        assertWritesBackWithoutAPicker(shared, expectedModes = listOf("wt", "rwt"))
    }

    @Test
    @TestId("SAVE-60")
    fun aPlainWriteThatKeepsTheOldBytesLeavesOnlyTheNewFile() {
        val shared = sharedWithWriteGrant(padded = true)
        StubSharerProvider.refuseWriteModes(shared.name, "wt", "rwt")
        StubSharerProvider.keepOldBytesOnWrite(shared.name, "w")
        assertWritesBackWithoutAPicker(shared, expectedModes = listOf("wt", "rwt", "w"))
    }

    @Test
    @TestId("SAVE-61")
    fun aTruncateModeThatKeepsTheOldBytesLeavesOnlyTheNewFile() {
        val shared = sharedWithWriteGrant(padded = true)
        StubSharerProvider.keepOldBytesOnWrite(shared.name, "wt")
        assertWritesBackWithoutAPicker(shared, expectedModes = listOf("wt"))
    }

    @Test
    @TestId("SAVE-62")
    fun aProviderThatTakesWritesThroughAPipeReceivesTheWholeFile() {
        val shared = sharedWithWriteGrant(padded = true)
        StubSharerProvider.serveWritesThroughPipe(shared.name)
        assertWritesBackWithoutAPicker(shared, expectedModes = listOf("wt"))
    }

    @Test
    @TestId("SAVE-66")
    fun aDocumentSharedWithAWriteGrantWritesThroughTheSharedUriWithoutAllFilesAccess() {
        neverKeepCopies()
        val source = place(SaveFixtures.NORMAL)
        val name = ownedName(SaveFixtures.NORMAL)
        val uri = StubSharerProvider.registerWritableDocumentPath(name, source.absolutePath)
        assertTrue(
            "the shared link is a documents provider link",
            DocumentsContract.isDocumentUri(TestEnvironment.targetContext, uri),
        )
        withholdAllFilesAccess()
        assertWritesBackWithoutAPicker(SharedFile(name, uri, source), expectedModes = listOf("wt"))
    }

    @Test
    @TestId("SAVE-59")
    fun aReopenedKeptCopyOfASharedFileIsNamedAsTheCopyOnThisDevice() {
        val kept = keptCopyOfASharedFile()

        launch(kept.copyUri).use {
            val journal = journal()
            makeOneHighlight(SaveFixtures.NORMAL)
            AnnotationJournalFile.awaitLineCount(journal, 1)

            tapSaveAndAwaitSheet()
            assertEquals(
                "the sheet must say that the copy on this device is what gets updated",
                listOf(string(R.string.update_device_copy), SaveSheet.saveAsNewCopyLabel()),
                SaveSheet.optionLabels(),
            )
            SaveSheet.tapItem(string(R.string.update_device_copy))
            awaitSaveCompleted(journal)
        }

        assertNotEquals("the kept copy carries the saved highlight", kept.copyBefore, SaveDigest.awaitSettled(kept.copy))
        SaveDigest.assertUnchanged("the shared original is not written", kept.source, kept.sourceBefore)
    }

    @Test
    @TestId("SAVE-64")
    fun updatingTheKeptCopyOffersToSendBackTheSavedFile() {
        val kept = keptCopyOfASharedFile()
        IntentStubs.stubChooser()

        launch(kept.copyUri).use {
            val journal = journal()
            makeOneHighlight(SaveFixtures.NORMAL)
            AnnotationJournalFile.awaitLineCount(journal, 1)

            tapSaveAndAwaitSheet()
            SaveSheet.tapItem(string(R.string.update_device_copy))
            Snackbars.awaitText(string(R.string.highlights_saved), Await.LONG_TIMEOUT_MS)
            assertEquals(
                "the saved message offers to send back the file the save changed",
                string(R.string.send_back),
                snackbarActionText(),
            )
            onView(withId(com.google.android.material.R.id.snackbar_action)).perform(click())

            val payload = ShareIntents.payloadOf(ShareIntents.awaitChooser())
            awaitSaveCompleted(journal)
            val saved = SaveDigest.awaitSettled(kept.copy)
            assertNotEquals("the kept copy carries the saved highlight", kept.copyBefore, saved)
            assertEquals("the copy is sent through the share sheet", Intent.ACTION_SEND, payload.action)
            assertEquals("the copy is sent as a PDF", "application/pdf", payload.type)
            val stream = IntentCompat.getParcelableExtra(payload, Intent.EXTRA_STREAM, Uri::class.java)
            assertNotNull("the share carries the saved file", stream)
            assertTrue("the recipient may read the file", payload.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(
                "the shared bytes are the saved kept copy",
                saved,
                SaveDigest.of(stream!!),
            )
        }
        SaveDigest.assertUnchanged("the shared original is not written", kept.source, kept.sourceBefore)
    }

    @Test
    @TestId("SAVE-65")
    fun updatingAFileOnThisDeviceDoesNotOfferToSendBack() {
        grantAllFilesAccess()

        openReader(SaveFixtures.SMALL) { _, _ ->
            val journal = journal()
            makeOneHighlight(SaveFixtures.SMALL)
            AnnotationJournalFile.awaitLineCount(journal, 1)

            tapSaveAndAwaitSheet()
            SaveSheet.chooseUpdateExisting()
            Snackbars.awaitText(string(R.string.highlights_saved), Await.LONG_TIMEOUT_MS)
            assertNull("a file that did not come from another app has nothing to send back", snackbarActionText())
            awaitSaveCompleted(journal)
        }
    }

    private class SharedFile(val name: String, val uri: Uri, val file: File)

    private class KeptCopy(
        val source: File,
        val sourceBefore: FileFingerprint,
        val copyUri: Uri,
        val copy: File,
        val copyBefore: FileFingerprint,
    )

    private fun neverKeepCopies() {
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.NEVER_COPY.name)
    }

    private fun keptCopyOfASharedFile(): KeptCopy {
        grantAllFilesAccess()
        SettingsSeeder.seed(Preferences.sharedCopyModeKey, SharedCopyMode.ALWAYS_COPY.name)
        val source = placeWhereOnlyTheSharerReaches(SaveFixtures.NORMAL)
        val name = ownedName(SaveFixtures.NORMAL)
        val shared = StubSharerProvider.registerPath(name, source.absolutePath)
        val sourceBefore = SaveDigest.of(source)

        lateinit var copyUri: Uri
        launch(shared).use {
            val fileHash = reader.awaitState("the shared reader has a document identity") {
                !it.fileHash.isNullOrEmpty()
            }.fileHash!!
            val record = Records.awaitRow(fileHash, "the record moves to the kept copy", Await.LONG_TIMEOUT_MS) {
                it?.sourceUri == shared.toString() && it.uri != shared
            }!!
            copyUri = record.uri
        }
        val copy = Await.untilNotNull("the kept copy is on this device", Await.LONG_TIMEOUT_MS) {
            keptCopies().singleOrNull()
        }
        return KeptCopy(source, sourceBefore, copyUri, copy, SaveDigest.of(copy))
    }

    private fun snackbarActionText(): String? = TestEnvironment.onMainThread {
        val activity = TestEnvironment.resumedActivity() ?: return@onMainThread null
        val action = activity.findViewById<TextView>(com.google.android.material.R.id.snackbar_action)
        if (action == null || !action.isShown) null else action.text.toString()
    }

    private fun sharedWithWriteGrant(padded: Boolean = false): SharedFile {
        grantAllFilesAccess()
        neverKeepCopies()
        val source = place(SaveFixtures.NORMAL)
        if (padded) {
            padWithAnEmptyUpdate(source)
        }
        val name = ownedName(SaveFixtures.NORMAL)
        val uri = StubSharerProvider.registerWritablePath(name, source.absolutePath)
        return SharedFile(name, uri, source)
    }

    private fun assertWritesBackWithoutAPicker(shared: SharedFile, expectedModes: List<String>) {
        val before = SaveDigest.of(shared.file)
        val intent = ReaderRobot.viewIntent(shared.uri).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)

        ActivityScenario.launch<MainActivity>(intent).use {
            awaitReaderReady()
            val journal = journal()
            makeOneHighlight(SaveFixtures.NORMAL)
            AnnotationJournalFile.awaitLineCount(journal, 1)
            IntentStubs.stubEveryOutgoingIntent()

            tapSaveAndAwaitSheet()
            assertEquals(
                "with a write grant the sheet offers to update the same file",
                SaveSheet.updateExistingLabel(),
                SaveSheet.optionLabels().first(),
            )
            SaveSheet.chooseUpdateExisting()
            Snackbars.awaitText(string(R.string.highlights_saved), Await.LONG_TIMEOUT_MS)
            assertNull("a save that reached the other app has nothing to send back", snackbarActionText())
            awaitSaveCompleted(journal)

            intended(hasAction(Intent.ACTION_OPEN_DOCUMENT), times(0))
            assertEquals(
                "the save writes through the shared URI",
                expectedModes,
                StubSharerProvider.requestedWriteModes(shared.name),
            )
            assertEquals(
                "the app closes the write stream before it reads the file back to verify it",
                0,
                StubSharerProvider.readsWhileWriteOpen(shared.name),
            )
        }

        val after = SaveDigest.awaitSettled(shared.file)
        assertNotEquals("the shared file now carries the saved highlight", before, after)
        assertTrue("the shared file is still a PDF", SaveDigest.startsWithPdfMagic(shared.file))
        val saved = shared.file.readBytes()
        assertEquals("no byte of the old file is left behind the new one", -1, indexOf(saved, PAD_MARKER))
        assertEquals("the shared file holds exactly one cross reference start", 1, occurrences(saved, "startxref"))
        reopen(shared.file) {
            assertEquals("the shared file carries the highlight that was saved", 1, highlightGroupsOnPage(0).size)
        }
    }

    private fun padWithAnEmptyUpdate(file: File) {
        val data = file.readBytes()
        val text = String(data, Charsets.ISO_8859_1)
        fun field(pattern: String): String = Regex(pattern).find(text)?.groupValues?.get(1)
            ?: throw AssertionError("${file.name} lacks the trailer field $pattern needed for the padded copy")
        val size = field("""/Size (\d+)""")
        val root = field("""/Root (\d+) 0 R""")
        val info = field("""/Info (\d+) 0 R""")
        val id = field("""/ID\s*\[\s*<([0-9A-Fa-f]+)>""")
        val prev = text.substringAfterLast("startxref").trim().substringBefore('\n').trim()
        val pad = "%" + PAD_MARKER.repeat(PAD_REPEATS) + "\n"
        val xrefAt = data.size + pad.length
        val tail = "xref\n0 1\n0000000000 65535 f \ntrailer\n<< /Size $size /Root $root 0 R /Info $info 0 R " +
            "/Prev $prev /ID [<$id> <$id>] >>\nstartxref\n$xrefAt\n%%EOF\n"
        file.appendBytes((pad + tail).toByteArray(Charsets.ISO_8859_1))
        assertTrue("the padded copy carries the old bytes padding", file.length() > data.size + PAD_REPEATS)
    }

    private fun indexOf(data: ByteArray, needle: String): Int =
        String(data, Charsets.ISO_8859_1).indexOf(needle)

    private fun occurrences(data: ByteArray, needle: String): Int =
        Regex(Regex.escape(needle)).findAll(String(data, Charsets.ISO_8859_1)).count()

    private fun keptCopies(): List<File> {
        val imported = File(TestEnvironment.targetContext.filesDir, "imported").listFiles()?.toList().orEmpty()
        val documents = File(Fixtures.externalRoot, "Documents/MJ PDF").listFiles()?.toList().orEmpty()
        return (imported + documents).filter {
            it.isFile && it.name.startsWith(cleanup.prefix()) && it.name.endsWith(".pdf", ignoreCase = true)
        }
    }

    private fun string(resId: Int): String = TestEnvironment.targetContext.getString(resId)

    private companion object {
        const val PAD_MARKER = "MJPDFOLDBYTES"
        const val PAD_REPEATS = 20_000
    }
}
