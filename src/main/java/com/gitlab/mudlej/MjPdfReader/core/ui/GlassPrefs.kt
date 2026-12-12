// Written for H PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import java.util.concurrent.CopyOnWriteArraySet

/**
 * The user's Liquid Glass choices (Settings > Liquid Glass).
 *
 * Values live in the app's default SharedPreferences, so they persist across launches. A cached
 * [Snapshot] keeps reads cheap; every change clears the cache and tells the registered listeners,
 * which lets screens that are already open restyle themselves straight away.
 */
object GlassPrefs {
    const val KEY_ENABLED = "liquidGlassEnabled"
    const val KEY_BLUR = "liquidGlassBlur"
    const val KEY_TRANSPARENCY = "liquidGlassTransparency"
    const val KEY_BORDER = "liquidGlassBorder"
    const val KEY_ANIMATIONS = "liquidGlassAnimations"
    const val KEY_SPEED = "liquidGlassAnimationSpeed"
    const val KEY_HIDE_STATUS_BAR = "liquidGlassHideStatusBar"

    const val DEFAULT_ENABLED = true
    const val DEFAULT_BLUR = 60
    const val DEFAULT_TRANSPARENCY = 55
    const val DEFAULT_BORDER = 60
    const val DEFAULT_ANIMATIONS = true
    const val DEFAULT_SPEED = 100
    const val DEFAULT_HIDE_STATUS_BAR = true

    const val MIN_SPEED = 50
    const val MAX_SPEED = 200

    /** [blur], [transparency] and [border] are 0..100. [speedPercent] is 50..200 (100 = normal). */
    data class Snapshot(
        val enabled: Boolean,
        val blur: Int,
        val transparency: Int,
        val border: Int,
        val animations: Boolean,
        val speedPercent: Int,
        val hideStatusBar: Boolean,
    )

    @Volatile
    private var cached: Snapshot? = null
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    // SharedPreferences only keeps a weak reference to its listeners, so this one is held here.
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key != null && key in ALL_KEYS) {
            cached = null
            listeners.forEach { it() }
        }
    }
    private var listening = false

    fun get(context: Context): Snapshot {
        cached?.let { return it }
        val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        synchronized(this) {
            if (!listening) {
                prefs.registerOnSharedPreferenceChangeListener(prefsListener)
                listening = true
            }
        }
        val snapshot = Snapshot(
            enabled = prefs.getBoolean(KEY_ENABLED, DEFAULT_ENABLED),
            blur = prefs.getInt(KEY_BLUR, DEFAULT_BLUR).coerceIn(0, 100),
            transparency = prefs.getInt(KEY_TRANSPARENCY, DEFAULT_TRANSPARENCY).coerceIn(0, 100),
            border = prefs.getInt(KEY_BORDER, DEFAULT_BORDER).coerceIn(0, 100),
            animations = prefs.getBoolean(KEY_ANIMATIONS, DEFAULT_ANIMATIONS),
            speedPercent = prefs.getInt(KEY_SPEED, DEFAULT_SPEED).coerceIn(MIN_SPEED, MAX_SPEED),
            hideStatusBar = prefs.getBoolean(KEY_HIDE_STATUS_BAR, DEFAULT_HIDE_STATUS_BAR),
        )
        cached = snapshot
        return snapshot
    }

    fun putInt(context: Context, key: String, value: Int) {
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
            .edit().putInt(key, value).apply()
    }

    fun putBoolean(context: Context, key: String, value: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
            .edit().putBoolean(key, value).apply()
    }

    /** Puts every Liquid Glass value back to its default. */
    fun resetToDefaults(context: Context) {
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext).edit()
            .remove(KEY_ENABLED).remove(KEY_BLUR).remove(KEY_TRANSPARENCY).remove(KEY_BORDER)
            .remove(KEY_ANIMATIONS).remove(KEY_SPEED).remove(KEY_HIDE_STATUS_BAR)
            .apply()
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private val ALL_KEYS = setOf(
        KEY_ENABLED, KEY_BLUR, KEY_TRANSPARENCY, KEY_BORDER, KEY_ANIMATIONS, KEY_SPEED, KEY_HIDE_STATUS_BAR,
    )
}
