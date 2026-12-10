// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.crash

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.gitlab.mudlej.MjPdfReader.R
import com.gitlab.mudlej.MjPdfReader.ui.about.AboutActivity
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.acra.ACRA
import org.acra.ReportField
import org.acra.data.CrashReportData
import org.acra.file.CrashReportPersister
import org.acra.scheduler.SchedulerStarter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class CrashReportConsentDeviceTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val server = MockWebServer()
    private val bodies: MutableList<String> = Collections.synchronizedList(mutableListOf())

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                bodies += request.body.readUtf8()
                return MockResponse().setResponseCode(201).setBody("{}")
            }
        }
        server.start()
        clearReports()
        ACRA.init(app, CrashReporting.configuration(app, endpoint()), false)
    }

    @After
    fun tearDown() {
        clearReports()
        ACRA.init(app, CrashReporting.configuration(app, UNROUTABLE), false)
        clearReports()
        server.shutdown()
    }

    @Test
    fun aSilentExceptionIsNeitherStoredNorSent() {
        ACRA.errorReporter.handleSilentException(Throwable(SILENT_MARKER))
        ACRA.errorReporter.handleSilentException(IllegalStateException(SILENT_MARKER))

        SystemClock.sleep(QUIET_MS)
        assertEquals(emptyList<String>(), bodies.toList())
        assertEquals(emptyList<String>(), reportNames())
    }

    @Test
    fun theSenderDropsEveryApprovedReportTheUserNeverSent() {
        plant(approved = true, silent = true, userSent = false, ageMinutes = 0, marker = SILENT_MARKER)
        plant(approved = true, silent = true, userSent = true, ageMinutes = 30, marker = SILENT_MARKER)
        plant(approved = true, silent = false, userSent = false, ageMinutes = 0, marker = UNASKED_MARKER)
        plant(approved = true, silent = null, userSent = true, ageMinutes = 20, marker = UNASKED_MARKER)
        plant(approved = true, silent = false, userSent = true, ageMinutes = 10, marker = CONSENTED_MARKER)

        SchedulerStarter(app, CrashReporting.configuration(app, endpoint()).build()).scheduleReports(null, false)

        awaitTrue("the consented report reaches the server") { bodies.size >= 1 }
        awaitTrue("every approved report is consumed") { approvedFolder().list().isNullOrEmpty() }
        SystemClock.sleep(QUIET_MS)
        assertEquals(1, bodies.size)
        assertConsented(bodies.single())
    }

    @Test
    fun theStartupSweepDeletesReportsLeftByAnOldBuild() {
        plant(approved = true, silent = true, userSent = false, ageMinutes = 45, marker = SILENT_MARKER)
        plant(approved = true, silent = true, userSent = false, ageMinutes = 40, marker = SILENT_MARKER)
        plant(approved = true, silent = false, userSent = false, ageMinutes = 35, marker = UNASKED_MARKER)
        plant(approved = false, silent = true, userSent = false, ageMinutes = 30, marker = SILENT_MARKER)
        plant(approved = true, silent = false, userSent = true, ageMinutes = 25, marker = CONSENTED_MARKER)

        ACRA.init(app, CrashReporting.configuration(app, endpoint()), true)

        awaitTrue("the consented report reaches the server") { bodies.size >= 1 }
        awaitTrue("every left over report is gone") { reportNames().isEmpty() }
        SystemClock.sleep(QUIET_MS)
        assertEquals(1, bodies.size)
        assertConsented(bodies.single())
    }

    @Test
    fun aCrashIsSentOnlyAfterTheUserTapsSend() {
        ActivityScenario.launch(AboutActivity::class.java).use {
            thread { ACRA.errorReporter.handleException(RuntimeException(CONSENTED_MARKER), false) }
            val send = device.wait(Until.findObject(button(R.string.send)), DIALOG_TIMEOUT_MS)
            assertNotNull("the crash dialog asks before sending", send)
            SystemClock.sleep(QUIET_MS)
            assertEquals("nothing is sent while the dialog waits", 0, bodies.size)

            send.click()

            awaitTrue("the report the user sent reaches the server") { bodies.size >= 1 }
            SystemClock.sleep(QUIET_MS)
            assertEquals(1, bodies.size)
            assertConsented(bodies.single())
            assertEquals(emptyList<String>(), reportNames())
        }
    }

    @Test
    fun aCrashTheUserDeclinesIsNeverSent() {
        ActivityScenario.launch(AboutActivity::class.java).use {
            thread { ACRA.errorReporter.handleException(RuntimeException(DECLINED_MARKER), false) }
            val no = device.wait(Until.findObject(button(R.string.no)), DIALOG_TIMEOUT_MS)
            assertNotNull("the crash dialog asks before sending", no)

            no.click()

            awaitTrue("the declined report is deleted") { reportNames().isEmpty() }
            SystemClock.sleep(QUIET_MS)
            assertEquals(emptyList<String>(), bodies.toList())
        }
    }

    private fun assertConsented(body: String) {
        assertTrue(body, body.contains(CONSENTED_MARKER))
        assertTrue(body, body.contains("\"IS_SILENT\":false"))
        assertTrue(body, body.contains("\"USER_COMMENT\""))
        assertTrue(body, !body.contains(SILENT_MARKER) && !body.contains(UNASKED_MARKER))
    }

    private fun plant(approved: Boolean, silent: Boolean?, userSent: Boolean, ageMinutes: Int, marker: String) {
        val time = Date(System.currentTimeMillis() - ageMinutes * 60_000L - plantedCount++)
        val stamp = SimpleDateFormat(FILE_DATE_FORMAT, Locale.ENGLISH).format(time)
        val name = stamp + (if (silent == true) "-IS_SILENT" else "") + ".stacktrace"
        val folder = if (approved) approvedFolder() else unapprovedFolder()
        val data = CrashReportData().apply {
            if (silent != null) {
                put(ReportField.IS_SILENT, silent)
            }
            put(ReportField.STACK_TRACE, "java.lang.Throwable: $marker")
            put(ReportField.USER_CRASH_DATE, stamp)
            put(ReportField.APP_VERSION_NAME, "3.1.0")
            if (userSent) {
                put(ReportField.USER_COMMENT, "")
                put(ReportField.USER_EMAIL, "")
            }
        }
        CrashReportPersister().store(data, File(folder, name))
    }

    private var plantedCount = 0

    private fun button(text: Int) =
        By.text(Pattern.compile(Pattern.quote(app.getString(text)), Pattern.CASE_INSENSITIVE))

    private fun awaitTrue(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + SEND_TIMEOUT_MS
        while (!condition()) {
            if (SystemClock.uptimeMillis() > deadline) {
                throw AssertionError("Timed out waiting until $what. Received ${bodies.size}, left ${reportNames()}")
            }
            SystemClock.sleep(POLL_MS)
        }
    }

    private fun endpoint(): String = server.url("/classes/Report").toString()

    private fun approvedFolder(): File = app.getDir("ACRA-approved", Context.MODE_PRIVATE)

    private fun unapprovedFolder(): File = app.getDir("ACRA-unapproved", Context.MODE_PRIVATE)

    private fun reportNames(): List<String> =
        listOf(approvedFolder(), unapprovedFolder()).flatMap { it.list()?.toList().orEmpty() }

    private fun clearReports() {
        listOf(approvedFolder(), unapprovedFolder()).forEach { folder -> folder.listFiles()?.forEach { it.delete() } }
    }

    private companion object {
        const val SILENT_MARKER = "consent-test-silent-probe"
        const val UNASKED_MARKER = "consent-test-unasked-report"
        const val CONSENTED_MARKER = "consent-test-user-sent-report"
        const val DECLINED_MARKER = "consent-test-user-declined-report"
        const val UNROUTABLE = "http://127.0.0.1:9/classes/Report"
        const val FILE_DATE_FORMAT = "yyyy-MM-dd'T'HH:mm:ss.SSSZZZZZ"
        const val QUIET_MS = 8_000L
        const val SEND_TIMEOUT_MS = 45_000L
        const val DIALOG_TIMEOUT_MS = 30_000L
        const val POLL_MS = 250L
    }
}
