// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.rules

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.gitlab.mudlej.MjPdfReader.suite.core.Await
import com.gitlab.mudlej.MjPdfReader.suite.core.Shell
import com.gitlab.mudlej.MjPdfReader.suite.core.TestEnvironment
import org.junit.rules.TestWatcher
import org.junit.runner.Description

class PackageDisableRule : TestWatcher() {

    private val disabled = LinkedHashSet<String>()
    private var browserHolders: List<String>? = null

    fun handlerPackagesOf(intent: Intent): Set<String> {
        val fromPackageManager = TestEnvironment.targetContext.packageManager
            .queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }
        return (fromPackageManager + fromShell(intent))
            .filterTo(LinkedHashSet()) { it.isNotBlank() && it != TestEnvironment.targetPackage }
    }

    fun disableHandlersOf(intent: Intent): Set<String> {
        val packages = LinkedHashSet<String>()
        Await.untilValue(
            "no package answers $intent any more",
            Await.DEFAULT_TIMEOUT_MS,
            read = {
                handlerPackagesOf(intent).also { answering ->
                    answering.filter { packages.add(it) }.forEach { disable(it) }
                }
            },
        ) { it.isEmpty() }
        return packages
    }

    override fun finished(description: Description) {
        disabled.forEach { Shell.executeQuietly("pm enable $it") }
        disabled.clear()
        restoreBrowserRole()
    }

    private fun disable(packageName: String) {
        if (browserHolders == null) browserHolders = browserRoleHolders()
        disabled.add(packageName)
        val output = Shell.execute("pm disable-user --user 0 $packageName")
        check(!output.contains("Exception")) { "pm disable-user --user 0 $packageName failed: $output" }
    }

    private fun restoreBrowserRole() {
        val before = browserHolders ?: return
        browserHolders = null
        val now = browserRoleHolders() ?: return
        if (now == before) return
        now.filterNot { it in before }
            .forEach { Shell.executeQuietly("cmd role remove-role-holder --user 0 $BROWSER_ROLE $it") }
        before.filterNot { it in now }
            .forEach { Shell.executeQuietly("cmd role add-role-holder --user 0 $BROWSER_ROLE $it") }
        Await.untilValue(
            "the browser role is held by $before again",
            Await.DEFAULT_TIMEOUT_MS,
            read = { browserRoleHolders() },
        ) { it == before }
    }

    private fun browserRoleHolders(): List<String>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val lines = Shell.executeQuietly("dumpsys role").lines().map { it.trim() }
        val role = lines.indexOf("name=$BROWSER_ROLE")
        if (role < 0) return null
        val holders = lines.drop(role + 1).takeWhile { it != "}" }.firstOrNull { it.startsWith("holders=") }
            ?: return emptyList()
        return holders.removePrefix("holders=").split(',').map { it.trim() }.filter { it.isNotEmpty() }.sorted()
    }

    private fun fromShell(intent: Intent): List<String> {
        val action = intent.action ?: return emptyList()
        val data = intent.data?.toString()
        val type = intent.type
        val command = buildString {
            append("cmd package query-activities --brief -a ")
            append(action)
            if (data != null) append(" -d ").append(data)
            if (type != null) append(" -t ").append(type)
        }
        return Shell.executeQuietly(command)
            .lineSequence()
            .mapNotNull { line ->
                COMPONENT_LINE.find(line)?.groupValues?.get(1)
                    ?: PACKAGE_NAME_LINE.find(line)?.groupValues?.get(1)
            }
            .toList()
    }

    private companion object {
        const val BROWSER_ROLE = "android.app.role.BROWSER"
        val COMPONENT_LINE = Regex("""^\s*([A-Za-z0-9_.]+)/[A-Za-z0-9_.$]+\s*$""")
        val PACKAGE_NAME_LINE = Regex("""^\s*packageName=([A-Za-z0-9_.]+)\s*$""")
    }
}
