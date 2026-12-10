// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.text_mode

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.util.LruCache
import androidx.annotation.MainThread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch

class TextModeFigureBitmaps(
    private val scope: CoroutineScope,
    val maxBytes: Int = TextModeFigureGeometry.cacheMaxBytes(Runtime.getRuntime().maxMemory()),
    private val render: suspend (TextModeFigureKey, TextModeFigureSize) -> Bitmap?,
) {

    var onLoaded: ((TextModeFigureKey) -> Unit)? = null
    var onEvicted: ((TextModeFigureKey) -> Unit)? = null

    private val cache = object : LruCache<TextModeFigureKey, Bitmap>(maxBytes) {
        override fun sizeOf(key: TextModeFigureKey, value: Bitmap): Int = value.allocationByteCount

        override fun entryRemoved(evicted: Boolean, key: TextModeFigureKey, oldValue: Bitmap, newValue: Bitmap?) {
            if (evicted) onEvicted?.invoke(key)
        }
    }
    private val inFlight = HashMap<TextModeFigureKey, Job>()
    private var wanted: List<TextModeFigureKey> = emptyList()

    @Volatile
    private var closed = false

    data class Stats(val entryCount: Int, val sizeBytes: Int, val maxBytes: Int, val pendingCount: Int)

    fun renderSize(key: TextModeFigureKey): TextModeFigureSize =
        TextModeFigureGeometry.renderSizeWithin(key.widthPx, key.heightPx, maxBytes)

    fun renderBytes(key: TextModeFigureKey): Long {
        val size = renderSize(key)
        return size.widthPx.toLong() * size.heightPx * TextModeFigureGeometry.BYTES_PER_PIXEL
    }

    @MainThread
    fun trim(action: TrimAction) {
        when (action) {
            TrimAction.NONE -> Unit
            TrimAction.QUARTER -> cache.trimToSize(maxBytes / TRIM_FRACTION)
            TrimAction.CLEAR -> clear()
        }
    }

    fun cached(key: TextModeFigureKey): Bitmap? {
        if (closed) return null
        return cache.get(key)
    }

    @MainThread
    fun update(keys: List<TextModeFigureKey>) {
        if (closed) return
        wanted = keys
        val wantedSet = keys.toHashSet()
        for ((key, job) in inFlight.toList()) {
            if (key !in wantedSet) {
                inFlight.remove(key)
                job.cancel()
            }
        }
        for (key in keys) {
            if (key in inFlight || cache.get(key) != null) continue
            inFlight[key] = scope.launch { runRender(key) }
        }
        touchWanted(null)
    }

    private fun touchWanted(except: TextModeFigureKey?) {
        for (index in wanted.indices.reversed()) {
            val key = wanted[index]
            if (key != except) cache.get(key)
        }
    }

    private suspend fun runRender(key: TextModeFigureKey) {
        val self = currentCoroutineContext()[Job]
        val bitmap = try {
            render(key, renderSize(key))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (throwable: Throwable) {
            null
        } finally {
            if (inFlight[key] === self) inFlight.remove(key)
        }
        if (bitmap == null || closed || key !in wanted) return
        if (bitmap.allocationByteCount > maxBytes) return
        touchWanted(key)
        cache.put(key, bitmap)
        onLoaded?.invoke(key)
    }

    @MainThread
    fun clear() {
        wanted = emptyList()
        val jobs = inFlight.values.toList()
        inFlight.clear()
        jobs.forEach { it.cancel() }
        cache.evictAll()
    }

    @MainThread
    fun close() {
        closed = true
        onLoaded = null
        onEvicted = null
        clear()
    }

    @MainThread
    fun stats(): Stats = Stats(cache.snapshot().size, cache.size(), cache.maxSize(), inFlight.size)

    enum class TrimAction { NONE, QUARTER, CLEAR }

    companion object {
        const val TRIM_FRACTION = 4

        fun trimActionFor(level: Int): TrimAction = when {
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> TrimAction.CLEAR
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> TrimAction.QUARTER
            else -> TrimAction.NONE
        }
    }
}
