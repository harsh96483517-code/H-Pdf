// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.resilience

import com.gitlab.mudlej.MjPdfReader.suite.core.DurationCategory
import com.gitlab.mudlej.MjPdfReader.suite.core.TestDuration
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.annotation.SourceKey
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfAnnotationSaveDestination
import com.gitlab.mudlej.MjPdfReader.suite.artifacts.ArtifactBytes
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.Dialogs
import com.gitlab.mudlej.MjPdfReader.suite.core.FileDescriptors
import com.gitlab.mudlej.MjPdfReader.suite.core.ReaderProbe
import com.gitlab.mudlej.MjPdfReader.suite.core.Snackbars
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.core.TestId
import com.gitlab.mudlej.MjPdfReader.suite.data.Records
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.Fixtures
import com.gitlab.mudlej.MjPdfReader.suite.net.LocalPdfServer
import com.gitlab.mudlej.MjPdfReader.suite.robot.ReaderRobot
import com.gitlab.mudlej.MjPdfReader.suite.robot.SelectionRobot
import com.gitlab.mudlej.MjPdfReader.suite.security.OnlineDocumentRobot
import com.gitlab.mudlej.MjPdfReader.suite.seed.SettingsSeeder
import com.gitlab.mudlej.MjPdfReader.suite.state.DocumentLoadState
import com.gitlab.mudlej.MjPdfReader.ui.reader.MainActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDateTime

@LargeTest
@RunWith(AndroidJUnit4::class)
@TestDuration(DurationCategory.NORMAL)
class OnlineLoadTest : ResilienceTestCase() {

    private val server = LocalPdfServer()
    private val selection = SelectionRobot()
    private val online = OnlineDocumentRobot()
    private val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

    @Before
    fun startServer() {
        server.start()
    }

    @After
    fun stopServerAndRemoveDownloads() {
        runCatching { server.shutdown() }
        downloads.listFiles().orEmpty()
            .filter { it.name.startsWith(DOWNLOADS_PREFIX) }
            .forEach { Fixtures.delete(it) }
    }

    @Test
    @TestId("RES-24")
    fun backgroundingDuringAThrottledDownloadKeepsIt() {
        val fixture = fixture(ResilienceFixtures.LARGE)
        val url = server.serveThrottledPdfBytes(
            THROTTLED_PATH,
            fixture.readBytes(),
            THROTTLE_BYTES_PER_PERIOD,
            THROTTLE_PERIOD_MS,
        )

        launchReaderOutsideScenarioOnline(url)
        awaitDownloadProgressAbove(MINIMUM_PROGRESS_PERCENT)

        backgroundReader()
        val progressWhileAway = awaitDownloadProgressAdvance()
        assertTrue(
            "the download must keep advancing while the app is in the background, but it stayed at " +
                "$progressWhileAway percent",
            progressWhileAway > MINIMUM_PROGRESS_PERCENT,
        )

        returnToReaderTask(url)
        val loaded = reader.awaitState("the downloaded document reports its page count", Await.VERY_LONG_TIMEOUT_MS) {
            (it.pageCount ?: 0) > 0
        }
        assertEquals(
            "the whole document must be downloaded and opened, not the part that arrived before the pause",
            ResilienceFixtures.LARGE_PAGE_COUNT as Int?,
            loaded.pageCount,
        )
        assertEquals(
            "the online document store must hold exactly one file for this URL",
            1,
            onlineStoreFileCount(),
        )
        val publicCopy = File(downloads, "$DOWNLOAD_PREFIX.pdf")
        Await.until("the completed PDF copy is published in Downloads", Await.LONG_TIMEOUT_MS) {
            publicCopy.isFile && publicCopy.length() == fixture.length()
        }
        assertEquals(
            "the completed public copy must contain exactly the downloaded PDF",
            ArtifactBytes.sha256(fixture),
            ArtifactBytes.sha256(publicCopy),
        )
        assertTrue(
            "no partial download may be left in the public Downloads directory, found ${partFiles()}",
            partFiles().isEmpty(),
        )
        ReaderProbe.finishAndRemoveReaderTasks()
    }

    @Test
    @TestId("RES-25")
    @TestDuration(DurationCategory.SHORT)
    fun losingTheConnectionMidDownloadReportsAnError() {
        val fixture = fixture(ResilienceFixtures.LARGE)
        val url = server.serveThrottledPdfBytes(
            THROTTLED_PATH,
            fixture.readBytes(),
            THROTTLE_BYTES_PER_PERIOD,
            THROTTLE_PERIOD_MS,
        )

        reader.withExternalIntent(ResilienceFixtures.onlineViewIntent(url)) {
            reader.acceptCleartextWarning()
            awaitDownloadProgressAbove(MINIMUM_PROGRESS_PERCENT)

            server.shutdown()

            ReaderProbe.awaitVisibility(R.id.progressBar, View.GONE, Await.VERY_LONG_TIMEOUT_MS)
            Snackbars.awaitText(
                TestEnvironment.targetContext.getString(R.string.toast_generic_download_error),
                Await.LONG_TIMEOUT_MS,
            )
            assertEquals(
                "with nothing loaded the pick file button must come back so the user is not stranded",
                View.VISIBLE,
                ReaderProbe.visibility(R.id.pickFileButton),
            )
            assertEquals(
                "a download cut mid body must leave nothing behind in the online document store",
                0,
                onlineStoreFileCount(),
            )
        }
    }

    @Test
    @TestId("RES-57")
    fun highlightsAddedDuringADownloadAreNotDroppedWhenItFinishes() {
        val large = fixture(ResilienceFixtures.LARGE)
        val url = server.serveThrottledPdfBytes(
            GATE_PATH,
            large.readBytes(),
            SLOW_THROTTLE_BYTES_PER_PERIOD,
            THROTTLE_PERIOD_MS,
        )
        launchReaderOutsideScenario(ReaderRobot.viewIntent(fixture(ResilienceFixtures.NORMAL)))
        val openDocument = state().documentUri

        openLinkInTheOpenReader(url)
        awaitDownloadProgressAbove(0)
        createHighlightOnCurrentPage()

        Await.until(
            "the finished download either asks about the unsaved highlight or replaces the document",
            Await.VERY_LONG_TIMEOUT_MS,
        ) {
            Dialogs.hasDialogTitled(R.string.unsaved_highlights) || reader.readStateOrNull()?.documentUri == url
        }
        assertTrue(
            "a download that finishes over unsaved highlights must ask before it replaces the document",
            Dialogs.hasDialogTitled(R.string.unsaved_highlights),
        )
        assertEquals(
            "the open document must still be the one shown while the question is up",
            openDocument,
            state().documentUri,
        )

        tapDialogButton(R.string.cancel)
        Dialogs.awaitDialogTitleGone(R.string.unsaved_highlights)
        val kept = state()
        assertEquals("Cancel must keep the open document", openDocument, kept.documentUri)
        assertEquals("Cancel must keep the highlight unsaved, not drop it", true, kept.hasUnsavedAnnotations)
        assertEquals(
            "the download progress bar must be gone once the download is over",
            View.GONE,
            ReaderProbe.visibility(R.id.progressBar),
        )

        openLinkInTheOpenReader(url)
        Dialogs.awaitDialogTitled(R.string.unsaved_highlights, Await.LONG_TIMEOUT_MS)
        tapDialogButton(R.string.discard)

        reader.awaitState("the downloaded document opens after Discard", Await.VERY_LONG_TIMEOUT_MS) {
            it.documentUri == url && it.pageCount == ResilienceFixtures.LARGE_PAGE_COUNT
        }
        val publicCopy = File(downloads, "$GATE_NAME.pdf")
        Await.until("the downloaded PDF is copied to Downloads under the link's name", Await.LONG_TIMEOUT_MS) {
            publicCopy.isFile && publicCopy.length() == large.length()
        }
        ReaderProbe.finishAndRemoveReaderTasks()
    }

    @Test
    @TestId("RES-58")
    @TestDuration(DurationCategory.SHORT)
    fun aFailedDownloadLeavesUnsavedHighlightsAloneWithoutAsking() {
        val url = server.serveNotFound(MISSING_PATH)
        launchReaderOutsideScenario(ReaderRobot.viewIntent(fixture(ResilienceFixtures.NORMAL)))
        val openDocument = state().documentUri
        createHighlightOnCurrentPage()
        val error = TestEnvironment.targetContext.getString(R.string.toast_http_code_error)

        openLinkInTheOpenReader(url)

        Await.until("the failed download reports its error or the reader asks about the highlight", Await.LONG_TIMEOUT_MS) {
            Snackbars.currentText() == error || Dialogs.hasDialogTitled(R.string.unsaved_highlights)
        }
        assertFalse(
            "a download that fails replaces nothing, so it must not ask to save or discard the highlight",
            Dialogs.hasDialogTitled(R.string.unsaved_highlights),
        )
        val after = state()
        assertEquals("the open document must stay", openDocument, after.documentUri)
        assertEquals("the highlight must stay unsaved, not be discarded", true, after.hasUnsavedAnnotations)
        ReaderProbe.finishAndRemoveReaderTasks()
    }

    @Test
    @TestId("RES-59")
    fun recreatingTheReaderDuringADownloadStillOpensTheLink() {
        val url = server.serveThrottledPdfBytes(
            RECREATE_PATH,
            fixture(ResilienceFixtures.LARGE).readBytes(),
            THROTTLE_BYTES_PER_PERIOD,
            THROTTLE_PERIOD_MS,
        )
        launchReaderOutsideScenario(ReaderRobot.viewIntent(fixture(ResilienceFixtures.NORMAL)))
        val openDocument = state().documentUri
        openLinkInTheOpenReader(url)
        awaitDownloadProgressAbove(MINIMUM_PROGRESS_PERCENT)

        val before = ReaderProbe.resumedReaderIdentity()
        ReaderProbe.onReader { it.recreate() }
        Await.until("the reader activity is recreated", Await.LONG_TIMEOUT_MS) {
            ReaderProbe.resumedReaderOrNull()?.let { System.identityHashCode(it) != before } == true
        }
        reader.awaitState("the open document is shown again after the recreation", Await.LONG_TIMEOUT_MS) {
            it.documentUri == openDocument && it.loadState == DocumentLoadState.LOADED
        }
        reader.awaitRenderIdle()
        assertEquals(
            "the download progress bar must stay up after the open document has loaded again, the download " +
                "is still running",
            View.VISIBLE,
            ReaderProbe.visibility(R.id.progressBar),
        )

        reader.awaitState(
            "the download interrupted by the recreation is taken up again and its document opens",
            Await.VERY_LONG_TIMEOUT_MS,
        ) {
            it.documentUri == url && it.pageCount == ResilienceFixtures.LARGE_PAGE_COUNT
        }
        Await.until(
            "the online document store settles on one whole file for the link, it holds ${onlineStoreFiles()}",
            Await.VERY_LONG_TIMEOUT_MS,
        ) {
            onlineStoreFiles().size == 1 && onlineStoreFiles().none { it.endsWith(PART_SUFFIX) }
        }
        ReaderProbe.finishAndRemoveReaderTasks()
    }

    @Test
    @TestId("RES-60")
    fun openingTheSameLinkAgainDuringItsDownloadDoesNotDownloadItTwice() {
        val url = server.serveThrottledPdfBytes(
            REPEAT_PATH,
            fixture(ResilienceFixtures.LARGE).readBytes(),
            THROTTLE_BYTES_PER_PERIOD,
            THROTTLE_PERIOD_MS,
        )
        launchReaderOutsideScenario(ReaderRobot.viewIntent(fixture(ResilienceFixtures.NORMAL)))
        openLinkInTheOpenReader(url)
        awaitDownloadProgressAbove(MINIMUM_PROGRESS_PERCENT)

        openLinkInTheOpenReader(url)

        reader.awaitState("the one download finishes and its document opens", Await.VERY_LONG_TIMEOUT_MS) {
            it.documentUri == url && it.pageCount == ResilienceFixtures.LARGE_PAGE_COUNT
        }
        assertEquals(
            "a link opened again while it is still downloading must not be requested a second time",
            1,
            server.requestCount,
        )
        ReaderProbe.finishAndRemoveReaderTasks()
    }

    @Test
    @TestId("RES-63")
    fun anOlderFailedRequestForALinkDoesNotCancelANewerOne() {
        val large = fixture(ResilienceFixtures.LARGE).readBytes()
        val url = server.serveThrottledPdfBytes(
            RETRY_PATH,
            large,
            SLOW_THROTTLE_BYTES_PER_PERIOD,
            THROTTLE_PERIOD_MS,
        )
        server.cutTheFirstResponseMidBody(RETRY_PATH, large, CUT_THROTTLE_BYTES_PER_PERIOD, THROTTLE_PERIOD_MS)
        val other = server.serveThrottledPdfBytes(
            OTHER_PATH,
            large,
            CUT_THROTTLE_BYTES_PER_PERIOD,
            THROTTLE_PERIOD_MS,
        )
        val error = TestEnvironment.targetContext.getString(R.string.toast_generic_download_error)
        launchReaderOutsideScenario(ReaderRobot.viewIntent(fixture(ResilienceFixtures.NORMAL)))

        openLinkInTheOpenReader(url)
        openLinkInTheOpenReader(other)
        openLinkInTheOpenReader(url)
        assertEquals("each of the three opens must reach the server", 3, server.requestCount)

        Await.until(
            "the link opens, or the cut first request reports an error over the request that replaced it",
            Await.VERY_LONG_TIMEOUT_MS,
        ) {
            reader.readStateOrNull()?.documentUri == url || Snackbars.currentText() == error
        }
        assertFalse(
            "a request that was replaced must not report its failure, the newer request is still running",
            Snackbars.currentText() == error,
        )
        reader.awaitState("the newer request for the link opens its document", Await.VERY_LONG_TIMEOUT_MS) {
            it.documentUri == url && it.pageCount == ResilienceFixtures.LARGE_PAGE_COUNT
        }
        ReaderProbe.finishAndRemoveReaderTasks()
    }

    @Test
    @TestId("RES-61")
    @TestDuration(DurationCategory.SHORT)
    fun aReaderOpenedFromALinkClosesTheOtherReaderWindowOnceTheLinkOpens() {
        SettingsSeeder.seed(Preferences.openPdfsInSeparateWindowsKey, false)
        val first = fixture(ResilienceFixtures.NORMAL)
        val url = server.servePdfBytes(WINDOW_PATH, fixture(ResilienceFixtures.SCANNED).readBytes())
        launchReaderOutsideScenario(ReaderRobot.viewIntent(first))
        assertEquals("the first document must be open in exactly one reader task", 1, ReaderProbe.readerTaskCount())

        ReaderProbe.startReader(
            ResilienceFixtures.onlineViewIntent(url).addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        )
        Await.until("the link opens a second reader task", Await.LONG_TIMEOUT_MS) {
            ReaderProbe.readerTaskCount() == 2
        }
        reader.acceptCleartextWarning()
        reader.awaitState("the linked document opens in the new reader", Await.VERY_LONG_TIMEOUT_MS) {
            it.documentUri == url && it.pageCount == ResilienceFixtures.SCANNED_PAGE_COUNT
        }

        Await.untilValue(
            condition = "with separate windows off, the reader that opened the link is the only reader task left",
            timeoutMs = Await.LONG_TIMEOUT_MS,
            read = { ReaderProbe.readerTaskCount() },
        ) { it == 1 }
        FileDescriptors.awaitSettledCountOf(first, 0)
        ReaderProbe.finishAndRemoveReaderTasks()
    }

    @Test
    @TestId("RES-62")
    fun choosingSaveWhenADownloadFinishesSavesTheHighlightThenOpensTheLink() {
        val file = fixture(ResilienceFixtures.NORMAL)
        rememberSaveDestination(file)
        val unsaved = ArtifactBytes.sha256(file)
        val url = server.serveThrottledPdfBytes(
            SAVE_PATH,
            fixture(ResilienceFixtures.LARGE).readBytes(),
            SLOW_THROTTLE_BYTES_PER_PERIOD,
            THROTTLE_PERIOD_MS,
        )
        launchReaderOutsideScenario(ReaderRobot.viewIntent(file))

        openLinkInTheOpenReader(url)
        awaitDownloadProgressAbove(0)
        createHighlightOnCurrentPage()

        Await.until(
            "the finished download either asks about the unsaved highlight or replaces the document",
            Await.VERY_LONG_TIMEOUT_MS,
        ) {
            Dialogs.hasDialogTitled(R.string.unsaved_highlights) || reader.readStateOrNull()?.documentUri == url
        }
        assertTrue(
            "a download that finishes over unsaved highlights must ask before it replaces the document",
            Dialogs.hasDialogTitled(R.string.unsaved_highlights),
        )
        tapDialogButton(R.string.save_highlights)

        reader.awaitState("the downloaded document opens once the highlight is saved", Await.VERY_LONG_TIMEOUT_MS) {
            it.documentUri == url && it.pageCount == ResilienceFixtures.LARGE_PAGE_COUNT
        }
        assertTrue(
            "Save must write the highlight into the document that was open before the link replaced it",
            ArtifactBytes.sha256(file) != unsaved,
        )
        ReaderProbe.finishAndRemoveReaderTasks()
    }

    private fun rememberSaveDestination(file: File) {
        val uri = Uri.fromFile(file)
        Records.database.pdfAnnotationSaveDestinationDao().upsert(
            PdfAnnotationSaveDestination(
                sourceKey = SourceKey.of(uri),
                destinationUri = uri.toString(),
                lastSavedHash = null,
                lastSavedAt = LocalDateTime.now(),
            )
        )
    }

    private fun openLinkInTheOpenReader(url: String) {
        online.open()
        online.openCleartext(url)
    }

    private fun createHighlightOnCurrentPage() {
        selection.longPressInsidePage(
            BodyTextTargets.horizontalFraction(0),
            BodyTextTargets.normalLine(HIGHLIGHTED_LINE),
        )
        ReaderProbe.awaitVisibility(R.id.textSelectionActionCard, View.VISIBLE)
        ReaderProbe.tapFirstHighlightSwatch()
        reader.awaitState("the reader reports an unsaved annotation", Await.LONG_TIMEOUT_MS) {
            it.hasUnsavedAnnotations == true
        }
    }

    private fun tapDialogButton(textRes: Int) {
        val label = TestEnvironment.targetContext.getString(textRes)
        val button = TestEnvironment.uiDevice.findObject(By.text(label))
            ?: TestEnvironment.uiDevice.findObject(By.text(label.uppercase()))
        assertNotNull("the dialog must offer a \"$label\" action", button)
        button!!.click()
        TestEnvironment.waitForIdleSync()
    }

    private fun onlineStoreFiles(): List<String> =
        File(TestEnvironment.targetContext.cacheDir, ONLINE_STORE_DIRECTORY)
            .listFiles().orEmpty()
            .map { it.name }

    private fun launchReaderOutsideScenarioOnline(url: String) {
        ReaderProbe.startReader(ResilienceFixtures.onlineViewIntent(url))
        com.gitlab.mudlej.MjPdfReader.suite.core.Screens.awaitResumed(
            MainActivity::class.java,
            Await.LONG_TIMEOUT_MS,
        )
        reader.acceptCleartextWarning()
    }

    private fun returnToReaderTask(url: String) {
        ReaderProbe.startReader(ResilienceFixtures.onlineViewIntent(url))
        com.gitlab.mudlej.MjPdfReader.suite.core.Screens.awaitResumed(
            MainActivity::class.java,
            Await.LONG_TIMEOUT_MS,
        )
    }

    private fun downloadProgress(): Int = runCatching {
        ReaderProbe.onReaderView(R.id.progressBar) { (it as android.widget.ProgressBar).progress }
    }.getOrDefault(-1)

    private fun awaitDownloadProgressAbove(percent: Int): Int = Await.untilValue(
        condition = "the download progress bar passes $percent percent",
        timeoutMs = Await.VERY_LONG_TIMEOUT_MS,
        read = { downloadProgress() },
    ) { it > percent }

    private fun awaitDownloadProgressAdvance(): Int {
        val start = downloadProgressWhileAway()
        return Await.untilValue(
            condition = "the download keeps advancing past $start percent while the reader is away",
            timeoutMs = Await.VERY_LONG_TIMEOUT_MS,
            read = { downloadProgressWhileAway() },
        ) { it > start }
    }

    private fun downloadProgressWhileAway(): Int = TestEnvironment.onMainThread {
        val activity = ReaderProbe.liveReaderOrNull() ?: return@onMainThread -1
        activity.findViewById<android.widget.ProgressBar>(R.id.progressBar)?.progress ?: -1
    }

    private fun onlineStoreFileCount(): Int =
        File(TestEnvironment.targetContext.cacheDir, ONLINE_STORE_DIRECTORY)
            .listFiles().orEmpty()
            .count { it.isFile && it.length() > 0 }

    private fun partFiles(): List<String> =
        downloads.listFiles().orEmpty()
            .filter { it.name.startsWith(DOWNLOAD_PREFIX) && it.name.endsWith(PART_SUFFIX) }
            .map { it.name }

    private companion object {
        const val THROTTLED_PATH = "/resilience-res24.pdf"
        const val DOWNLOAD_PREFIX = "resilience-res24"
        const val DOWNLOADS_PREFIX = "resilience-res"
        const val GATE_NAME = "resilience-res57"
        const val GATE_PATH = "/$GATE_NAME.pdf"
        const val MISSING_PATH = "/resilience-res58.pdf"
        const val RECREATE_PATH = "/resilience-res59.pdf"
        const val REPEAT_PATH = "/resilience-res60.pdf"
        const val WINDOW_PATH = "/resilience-res61.pdf"
        const val SAVE_PATH = "/resilience-res62.pdf"
        const val RETRY_PATH = "/resilience-res63.pdf"
        const val OTHER_PATH = "/resilience-res63-other.pdf"
        const val CUT_THROTTLE_BYTES_PER_PERIOD = 60L * 1024
        const val SLOW_THROTTLE_BYTES_PER_PERIOD = 100L * 1024
        const val HIGHLIGHTED_LINE = 3
        const val THROTTLE_BYTES_PER_PERIOD = 200L * 1024
        const val THROTTLE_PERIOD_MS = 1_000L
        const val MINIMUM_PROGRESS_PERCENT = 10
        const val ONLINE_STORE_DIRECTORY = "online-pdf"
        const val PART_SUFFIX = ".part"
    }
}
