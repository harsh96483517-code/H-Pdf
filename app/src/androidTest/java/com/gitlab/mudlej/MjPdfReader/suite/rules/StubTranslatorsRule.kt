// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.rules

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.gitlab.mudlej.MjPdfReader.data.translation.TranslationApps
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import com.gitlab.mudlej.MjPdfReader.suite.fixtures.StubTranslatorSwitch
import org.junit.rules.ExternalResource

class StubTranslatorsRule : ExternalResource() {

    val one: ComponentName get() = component(ONE)
    val two: ComponentName get() = component(TWO)

    private val enabled = LinkedHashSet<ComponentName>()

    fun enableBoth() {
        listOf(one, two).forEach { setEnabled(it, true) }
        Await.until("both stub translators answer ACTION_PROCESS_TEXT", Await.DEFAULT_TIMEOUT_MS) {
            installed().containsAll(listOf(one.flattenToString(), two.flattenToString()))
        }
    }

    fun labelOf(component: ComponentName): String =
        TranslationApps.installed(TestEnvironment.targetContext)
            .first { it.component == component.flattenToString() }
            .label

    override fun after() {
        enabled.toList().forEach { runCatching { setEnabled(it, false) } }
        enabled.clear()
    }

    private fun installed(): List<String> =
        TranslationApps.installed(TestEnvironment.targetContext).map { it.component }

    private fun setEnabled(component: ComponentName, enable: Boolean) {
        val state = if (enable) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        }
        if (enable) enabled.add(component)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val automation = TestEnvironment.instrumentation.uiAutomation
            automation.adoptShellPermissionIdentity(Manifest.permission.CHANGE_COMPONENT_ENABLED_STATE)
            try {
                TestEnvironment.targetContext.packageManager
                    .setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            } finally {
                automation.dropShellPermissionIdentity()
            }
        } else {
            val testPackage = TestEnvironment.testContext.packageName
            TestEnvironment.targetContext.contentResolver.call(
                Uri.parse("content://${StubTranslatorSwitch.authority(testPackage)}"),
                if (enable) StubTranslatorSwitch.ENABLE else StubTranslatorSwitch.RESET,
                component.flattenToString(),
                null,
            )
        }
        if (!enable) enabled.remove(component)
    }

    private fun component(alias: String): ComponentName =
        ComponentName(TestEnvironment.testContext.packageName, "$FIXTURES.$alias")

    private companion object {
        const val FIXTURES = "com.gitlab.mudlej.MjPdfReader.suite.fixtures"
        const val ONE = "StubTranslatorOne"
        const val TWO = "StubTranslatorTwo"
    }
}
