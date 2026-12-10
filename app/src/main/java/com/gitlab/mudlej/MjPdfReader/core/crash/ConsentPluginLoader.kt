// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.crash

import org.acra.config.CoreConfiguration
import org.acra.plugins.Plugin
import org.acra.plugins.PluginLoader
import org.acra.plugins.ServicePluginLoader
import org.acra.sender.ReportSenderFactory

class ConsentPluginLoader(
    private val services: PluginLoader = ServicePluginLoader(),
) : PluginLoader {

    override fun <T : Plugin> load(clazz: Class<T>): List<T> {
        return gated(clazz, services.load(clazz)) + guard(clazz)
    }

    override fun <T : Plugin> loadEnabled(config: CoreConfiguration, clazz: Class<T>): List<T> {
        return gated(clazz, services.loadEnabled(config, clazz)) + guard(clazz).filter { it.enabled(config) }
    }

    private fun <T : Plugin> gated(clazz: Class<T>, plugins: List<T>): List<T> = plugins.mapNotNull { plugin ->
        if (plugin !is ReportSenderFactory) {
            return@mapNotNull plugin
        }
        val gate = ConsentReportSenderFactory(plugin)
        if (clazz.isInstance(gate)) clazz.cast(gate) else null
    }

    private fun <T : Plugin> guard(clazz: Class<T>): List<T> {
        val guard = CrashConsentGuard()
        return if (clazz.isInstance(guard)) listOf(clazz.cast(guard)) else emptyList()
    }
}
