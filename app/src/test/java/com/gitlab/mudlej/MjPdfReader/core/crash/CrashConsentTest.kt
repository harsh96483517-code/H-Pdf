// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.crash

import android.content.Context
import android.os.Bundle
import com.gitlab.mudlej.MjPdfReader.support.FakeFilesContext
import org.acra.ReportField
import org.acra.builder.ReportBuilder
import org.acra.config.CoreConfiguration
import org.acra.config.ReportingAdministrator
import org.acra.data.CrashReportData
import org.acra.file.CrashReportPersister
import org.acra.interaction.ReportInteraction
import org.acra.plugins.Plugin
import org.acra.plugins.PluginLoader
import org.acra.sender.ReportSender
import org.acra.sender.ReportSenderFactory
import org.acra.startup.Report
import org.acra.startup.StartupProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CrashConsentTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val context: Context by lazy { FakeFilesContext(temp.newFolder("files"), temp.newFolder("cache")) }

    @Test
    fun aSilentReportIsNeverApproved() {
        assertFalse(CrashConsent.userApproved(report(silent = true, dialogSent = true)))
        assertFalse(CrashConsent.isNotSilent(report(silent = true, dialogSent = true)))
    }

    @Test
    fun aReportWithoutTheSilentFieldIsTreatedAsSilent() {
        assertFalse(CrashConsent.isNotSilent(report(silent = null, dialogSent = true)))
        assertFalse(CrashConsent.userApproved(report(silent = null, dialogSent = true)))
    }

    @Test
    fun aSilentFieldStoredAsTextIsNotTrusted() {
        assertFalse(CrashConsent.isNotSilent(report(silent = "false", dialogSent = true)))
        assertFalse(CrashConsent.userApproved(report(silent = "false", dialogSent = true)))
    }

    @Test
    fun aReportTheDialogNeverSentIsNotApproved() {
        assertTrue(CrashConsent.isNotSilent(report(silent = false, dialogSent = false)))
        assertFalse(CrashConsent.userApproved(report(silent = false, dialogSent = false)))
    }

    @Test
    fun aReportTheUserSentFromTheDialogIsApproved() {
        assertTrue(CrashConsent.userApproved(report(silent = false, dialogSent = true)))
    }

    @Test
    fun theApprovalSurvivesTheReportFileRoundTrip() {
        val file = temp.newFile("approved.stacktrace")
        CrashReportPersister().store(report(silent = false, dialogSent = true), file)
        assertTrue(CrashConsent.userApproved(CrashReportPersister().load(file)))
        CrashReportPersister().store(report(silent = true, dialogSent = true), file)
        assertFalse(CrashConsent.userApproved(CrashReportPersister().load(file)))
    }

    @Test
    fun theSenderForwardsOnlyReportsTheUserApproved() {
        val delegate = RecordingSender()
        val sender = ConsentReportSender(delegate)

        sender.send(context, report(silent = true, dialogSent = true))
        sender.send(context, report(silent = true, dialogSent = true), Bundle())
        sender.send(context, report(silent = false, dialogSent = false))
        sender.send(context, report(silent = false, dialogSent = false), Bundle())
        sender.send(context, report(silent = null, dialogSent = true), Bundle())
        assertEquals(0, delegate.sent.size)

        sender.send(context, report(silent = false, dialogSent = true))
        sender.send(context, report(silent = false, dialogSent = true), Bundle())
        assertEquals(2, delegate.sent.size)
    }

    @Test
    fun theSenderKeepsTheDelegateForegroundMode() {
        assertTrue(ConsentReportSender(RecordingSender(foreground = true)).requiresForeground())
        assertFalse(ConsentReportSender(RecordingSender(foreground = false)).requiresForeground())
    }

    @Test
    fun theLoaderWrapsEverySenderFactory() {
        val delegate = RecordingSender()
        val loader = ConsentPluginLoader(FakeLoader(listOf(RecordingSenderFactory(delegate), RecordingSenderFactory(delegate))))
        val config = CoreConfiguration(pluginLoader = loader)

        val enabled = loader.loadEnabled(config, ReportSenderFactory::class.java)
        val all = loader.load(ReportSenderFactory::class.java)

        assertEquals(2, enabled.size)
        assertEquals(2, all.size)
        assertTrue((enabled + all).all { it is ConsentReportSenderFactory })
        (enabled + all).forEach { factory ->
            factory.create(context, config).send(context, report(silent = true, dialogSent = true), Bundle())
        }
        assertEquals(0, delegate.sent.size)
    }

    @Test
    fun theLoaderDropsASenderFactoryItCannotGate() {
        val loader = ConsentPluginLoader(FakeLoader(listOf(RecordingSenderFactory(RecordingSender()))))
        val config = CoreConfiguration(pluginLoader = loader)

        assertTrue(loader.load(RecordingSenderFactory::class.java).isEmpty())
        assertTrue(loader.loadEnabled(config, RecordingSenderFactory::class.java).isEmpty())
        assertTrue(loader.load(Plugin::class.java).none { it is RecordingSenderFactory })
    }

    @Test
    fun theLoaderAddsTheGuardAsAdministratorAndStartupProcessor() {
        val loader = ConsentPluginLoader(FakeLoader(emptyList()))
        val config = CoreConfiguration(pluginLoader = loader)

        assertTrue(loader.loadEnabled(config, ReportingAdministrator::class.java).any { it is CrashConsentGuard })
        assertTrue(loader.loadEnabled(config, StartupProcessor::class.java).any { it is CrashConsentGuard })
    }

    @Test
    fun theGuardRefusesToCollectASilentReport() {
        val config = CoreConfiguration(pluginLoader = FakeLoader(listOf(FakeInteraction())))
        assertFalse(CrashConsentGuard().shouldStartCollecting(context, config, ReportBuilder().sendSilently()))
        assertTrue(CrashConsentGuard().shouldStartCollecting(context, config, ReportBuilder()))
    }

    @Test
    fun theGuardRefusesToCollectWhenNoDialogCanAsk() {
        val config = CoreConfiguration(pluginLoader = FakeLoader(emptyList()))
        assertFalse(CrashConsentGuard().shouldStartCollecting(context, config, ReportBuilder()))
    }

    @Test
    fun theGuardRefusesToCollectWhenItsCheckFails() {
        val config = CoreConfiguration(pluginLoader = ThrowingLoader())
        assertFalse(CrashConsentGuard().shouldStartCollecting(context, config, ReportBuilder()))
    }

    @Test
    fun theGuardRefusesToSendCollectedSilentData() {
        val config = CoreConfiguration(pluginLoader = FakeLoader(emptyList()))
        val guard = CrashConsentGuard()
        assertFalse(guard.shouldSendReport(context, config, report(silent = true, dialogSent = false)))
        assertFalse(guard.shouldSendReport(context, config, report(silent = null, dialogSent = false)))
        assertTrue(guard.shouldSendReport(context, config, report(silent = false, dialogSent = false)))
    }

    @Test
    fun theStartupSweepDeletesEveryReportTheUserDidNotApprove() {
        val config = CoreConfiguration(pluginLoader = FakeLoader(emptyList()))
        val approvedSilent = stored("approved-silent", silent = true, dialogSent = false, approved = true)
        val approvedUnasked = stored("approved-unasked", silent = false, dialogSent = false, approved = true)
        val approvedNoField = stored("approved-no-field", silent = null, dialogSent = true, approved = true)
        val approvedByUser = stored("approved-by-user", silent = false, dialogSent = true, approved = true)
        val pendingCrash = stored("pending-crash", silent = false, dialogSent = false, approved = false)
        val pendingSilent = stored("pending-silent", silent = true, dialogSent = false, approved = false)
        val unreadable = Report(temp.newFile("unreadable").apply { writeText("not json") }, true)
        val missing = Report(File(temp.root, "missing"), true)
        val reports = listOf(approvedSilent, approvedUnasked, approvedNoField, approvedByUser, pendingCrash, pendingSilent, unreadable, missing)

        CrashConsentGuard().processReports(context, config, reports)

        assertTrue(approvedSilent.delete)
        assertTrue(approvedUnasked.delete)
        assertTrue(approvedNoField.delete)
        assertFalse(approvedByUser.delete)
        assertFalse(pendingCrash.delete)
        assertTrue(pendingSilent.delete)
        assertTrue(unreadable.delete)
        assertTrue(missing.delete)
    }

    private fun stored(name: String, silent: Any?, dialogSent: Boolean, approved: Boolean): Report {
        val file = temp.newFile(name)
        CrashReportPersister().store(report(silent, dialogSent), file)
        return Report(file, approved)
    }

    private fun report(silent: Any?, dialogSent: Boolean): CrashReportData = CrashReportData().apply {
        when (silent) {
            is Boolean -> put(ReportField.IS_SILENT, silent)
            is String -> put(ReportField.IS_SILENT.name, silent)
        }
        put(ReportField.STACK_TRACE, "java.lang.Throwable: probe")
        if (dialogSent) {
            put(ReportField.USER_COMMENT, "")
            put(ReportField.USER_EMAIL, "")
        }
    }

    private class RecordingSender(private val foreground: Boolean = false) : ReportSender {
        val sent = mutableListOf<CrashReportData>()

        override fun send(context: Context, errorContent: CrashReportData) {
            sent += errorContent
        }

        override fun requiresForeground(): Boolean = foreground
    }

    private class RecordingSenderFactory(private val sender: ReportSender) : ReportSenderFactory {
        override fun create(context: Context, config: CoreConfiguration): ReportSender = sender
    }

    private class FakeInteraction : ReportInteraction {
        override fun performInteraction(context: Context, config: CoreConfiguration, reportFile: File): Boolean = false
    }

    private class FakeLoader(private val plugins: List<Plugin>) : PluginLoader {
        override fun <T : Plugin> load(clazz: Class<T>): List<T> = plugins.filter { clazz.isInstance(it) }.map { clazz.cast(it) }

        override fun <T : Plugin> loadEnabled(config: CoreConfiguration, clazz: Class<T>): List<T> =
            load(clazz).filter { it.enabled(config) }
    }

    private class ThrowingLoader : PluginLoader {
        override fun <T : Plugin> load(clazz: Class<T>): List<T> = throw IllegalStateException("loader failed")

        override fun <T : Plugin> loadEnabled(config: CoreConfiguration, clazz: Class<T>): List<T> =
            throw IllegalStateException("loader failed")
    }
}
