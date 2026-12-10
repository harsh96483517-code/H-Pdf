// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.controls

import android.content.pm.ActivityInfo
import java.util.Locale
import kotlin.math.abs

internal enum class RotationLock(val orientation: Int) {
    PORTRAIT(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT),
    LANDSCAPE(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);

    companion object {
        fun of(orientation: Int): RotationLock? = entries.firstOrNull { it.orientation == orientation }

        fun named(name: String?): RotationLock? = entries.firstOrNull { it.name == name }
    }
}

internal enum class FullscreenSetting { ZOOM_LOCK, HORIZONTAL_LOCK, ROTATION_LOCK, HIDE_MARGINS, AUTO_SCROLL }

private const val ZOOM_LOCK_KEY = "zoomLock"
private const val ZOOM_KEY = "zoom"
private const val HORIZONTAL_LOCK_KEY = "horizontalLock"
private const val ROTATION_KEY = "rotation"
private const val HIDE_MARGINS_KEY = "hideMargins"
private const val AUTO_SCROLL_KEY = "autoScroll"
private const val PAIR_SEPARATOR = ";"
private const val KEY_VALUE_SEPARATOR = "="
private const val ZOOM_TOLERANCE = 0.01

internal data class FullscreenSettings(
    val zoomLock: Boolean = false,
    val zoom: Float? = null,
    val horizontalLock: Boolean = false,
    val rotationLock: RotationLock? = null,
    val hideMargins: Boolean = false,
    val autoScroll: Boolean = false,
) {

    fun isBaseline(baseline: FullscreenSettings): Boolean =
        FullscreenSetting.entries.none { differsFrom(baseline, it) }

    fun remembered(baseline: FullscreenSettings): List<FullscreenSetting> =
        FullscreenSetting.entries.filter { differsFrom(baseline, it) }

    fun changesFrom(current: FullscreenSettings, baseline: FullscreenSettings): List<FullscreenSetting> =
        remembered(baseline).filter { differsFrom(current, it) }

    fun toStorageString(): String = buildList {
        add(pair(ZOOM_LOCK_KEY, zoomLock))
        if (zoomLock) {
            zoom?.let { add(pair(ZOOM_KEY, String.format(Locale.ROOT, "%s", it))) }
        }
        add(pair(HORIZONTAL_LOCK_KEY, horizontalLock))
        rotationLock?.let { add(pair(ROTATION_KEY, it.name)) }
        add(pair(HIDE_MARGINS_KEY, hideMargins))
        add(pair(AUTO_SCROLL_KEY, autoScroll))
    }.joinToString(PAIR_SEPARATOR)

    private fun differsFrom(other: FullscreenSettings, setting: FullscreenSetting): Boolean = when (setting) {
        FullscreenSetting.ZOOM_LOCK -> zoomLock != other.zoomLock ||
            (zoomLock && other.zoomLock && !sameZoom(zoom, other.zoom))
        FullscreenSetting.HORIZONTAL_LOCK -> horizontalLock != other.horizontalLock
        FullscreenSetting.ROTATION_LOCK -> rotationLock != other.rotationLock
        FullscreenSetting.HIDE_MARGINS -> hideMargins != other.hideMargins
        FullscreenSetting.AUTO_SCROLL -> autoScroll != other.autoScroll
    }

    companion object {
        fun fromStorageString(text: String?, baseline: FullscreenSettings): FullscreenSettings {
            if (text.isNullOrBlank()) {
                return baseline
            }
            val parsed = text.split(PAIR_SEPARATOR).mapNotNull { pair ->
                val separator = pair.indexOf(KEY_VALUE_SEPARATOR)
                if (separator < 0) {
                    null
                } else {
                    pair.substring(0, separator).trim() to pair.substring(separator + 1).trim()
                }
            }.toMap()
            val zoomLock = parsed[ZOOM_LOCK_KEY]?.let(::parseBoolean) ?: baseline.zoomLock
            val zoom = if (zoomLock) {
                val stored = parsed[ZOOM_KEY]
                if (stored == null) baseline.zoom else parseZoom(stored)
            } else null
            return FullscreenSettings(
                zoomLock = zoomLock,
                zoom = zoom,
                horizontalLock = parsed[HORIZONTAL_LOCK_KEY]?.let(::parseBoolean) ?: baseline.horizontalLock,
                rotationLock = parsed[ROTATION_KEY]?.let(RotationLock::named) ?: baseline.rotationLock,
                hideMargins = parsed[HIDE_MARGINS_KEY]?.let(::parseBoolean) ?: baseline.hideMargins,
                autoScroll = parsed[AUTO_SCROLL_KEY]?.let(::parseBoolean) ?: baseline.autoScroll,
            )
        }

        private fun parseBoolean(value: String): Boolean? = when (value) {
            "1" -> true
            "0" -> false
            else -> null
        }

        private fun parseZoom(value: String): Float? =
            value.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }
    }
}

private fun pair(key: String, value: Boolean): String = "$key${KEY_VALUE_SEPARATOR}${if (value) 1 else 0}"

private fun pair(key: String, value: String): String = "$key$KEY_VALUE_SEPARATOR$value"

private fun sameZoom(zoom: Float?, other: Float?): Boolean {
    if (zoom == null || other == null) {
        return zoom == null && other == null
    }
    val tolerance = ZOOM_TOLERANCE * maxOf(zoom.toDouble(), other.toDouble())
    return abs(zoom.toDouble() - other.toDouble()) <= tolerance
}

internal interface FullscreenSettingsStore {
    val baseline: FullscreenSettings
    val enabled: Boolean
    fun load(): FullscreenSettings
    fun save(settings: FullscreenSettings)
    fun clear()
}

internal class DocumentFullscreenSettingsStore(
    private val isEnabled: () -> Boolean,
    private val currentBaseline: () -> FullscreenSettings,
    private val read: () -> String?,
    private val write: (String?) -> Unit,
) : FullscreenSettingsStore {

    override val baseline: FullscreenSettings
        get() = currentBaseline()

    override val enabled: Boolean
        get() = isEnabled()

    override fun load(): FullscreenSettings {
        val current = baseline
        return FullscreenSettings.fromStorageString(read(), current)
    }

    override fun save(settings: FullscreenSettings) {
        val current = baseline
        write(if (settings.isBaseline(current)) null else settings.toStorageString())
    }

    override fun clear() = write(null)
}

internal class FullscreenMemorySession {
    var hidden = false
        private set

    fun hide() {
        hidden = true
    }

    companion object {
        var current = FullscreenMemorySession()
    }
}

class FullscreenMemoryEntry {
    internal var keepsSavedOnDefaultExit = true
}

internal class FullscreenMemory(
    private val store: FullscreenSettingsStore,
    private val entry: FullscreenMemoryEntry,
    private val session: () -> FullscreenMemorySession = { FullscreenMemorySession.current },
) {

    private val baseline: FullscreenSettings
        get() = store.baseline

    fun offerOnEntry(current: FullscreenSettings): List<FullscreenSetting> {
        if (!store.enabled) {
            store.clear()
            entry.keepsSavedOnDefaultExit = false
            return emptyList()
        }
        val saved = store.load()
        entry.keepsSavedOnDefaultExit = !saved.isBaseline(baseline)
        if (saved.isBaseline(baseline) || session().hidden) {
            return emptyList()
        }
        return saved.changesFrom(current, baseline)
    }

    fun restore(): FullscreenSettings {
        entry.keepsSavedOnDefaultExit = false
        return if (store.enabled) store.load() else baseline
    }

    fun startFresh() {
        entry.keepsSavedOnDefaultExit = false
        store.clear()
    }

    fun hideForSession() {
        session().hide()
    }

    fun remember(current: FullscreenSettings) {
        when {
            !store.enabled -> store.clear()
            !current.isBaseline(baseline) -> {
                store.save(current)
                entry.keepsSavedOnDefaultExit = false
            }
            !entry.keepsSavedOnDefaultExit -> store.clear()
        }
    }

    fun onLeave(current: FullscreenSettings) {
        remember(current)
        entry.keepsSavedOnDefaultExit = true
    }
}
