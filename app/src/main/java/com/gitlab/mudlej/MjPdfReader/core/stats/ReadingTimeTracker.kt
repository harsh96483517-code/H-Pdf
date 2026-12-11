// Written for H PDF. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.core.stats

import android.content.Context
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Counts the time the reader screen is on screen, per day. Kept in a small preferences file. */
object ReadingTimeTracker {

    private const val PREFS = "reading_time_stats"
    private const val TOTAL = "total_seconds"
    private const val MAX_SESSION_SECONDS = 4 * 3600L
    private var startedAt = 0L

    class Summary(val todaySeconds: Long, val weekSeconds: Long, val totalSeconds: Long, val daysRead: Int)

    fun onResume() {
        startedAt = SystemClock.elapsedRealtime()
    }

    fun onPause(context: Context) {
        if (startedAt == 0L) return
        val seconds = ((SystemClock.elapsedRealtime() - startedAt) / 1000).coerceIn(0L, MAX_SESSION_SECONDS)
        startedAt = 0L
        if (seconds < 3) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = dayKey(0)
        prefs.edit()
            .putLong(key, prefs.getLong(key, 0L) + seconds)
            .putLong(TOTAL, prefs.getLong(TOTAL, 0L) + seconds)
            .apply()
    }

    fun summary(context: Context): Summary {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        var week = 0L
        for (i in 0..6) week += prefs.getLong(dayKey(i), 0L)
        val daysRead = prefs.all.keys.count { it.startsWith("day_") }
        return Summary(prefs.getLong(dayKey(0), 0L), week, prefs.getLong(TOTAL, 0L), daysRead)
    }

    fun format(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        return when {
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m"
            else -> "${seconds}s"
        }
    }

    private fun dayKey(daysAgo: Int): String {
        val calendar = Calendar.getInstance()
        calendar.add(Calendar.DAY_OF_YEAR, -daysAgo)
        return "day_" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.time)
    }
}
