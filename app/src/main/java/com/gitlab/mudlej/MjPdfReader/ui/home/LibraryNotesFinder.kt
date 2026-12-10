// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.os.SystemClock
import android.util.Log
import com.gitlab.mudlej.MjPdfReader.BuildConfig
import com.gitlab.mudlej.MjPdfReader.core.debug.HomeDebugState
import com.gitlab.mudlej.MjPdfReader.core.debug.HomeTiming
import com.gitlab.mudlej.MjPdfReader.data.entity.NotesProbeEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

internal interface NotesResultStore {
    suspend fun load(): List<NotesProbeEntry>
    suspend fun save(entries: List<NotesProbeEntry>)
    suspend fun delete(uris: List<String>)
    fun exists(uri: String): Boolean
}

internal data class FileStamp(val size: Long, val lastModified: Long, val token: String = "") {
    companion object {
        private const val FNV_OFFSET = -3750763034362895579L
        private const val FNV_PRIME = 1099511628211L

        fun ofHash(size: Long, hash: String): FileStamp {
            var mixed = FNV_OFFSET
            for (char in hash) mixed = (mixed xor char.code.toLong()) * FNV_PRIME
            return FileStamp(size, -1L - (mixed and Long.MAX_VALUE))
        }
    }
}

internal class LibraryNotesFinder(
    private val scope: CoroutineScope,
    private val probe: (ProbeRequest) -> NotesProbe.Result?,
    private val passwordFor: suspend (String) -> String?,
    private val onProgress: () -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val main: CoroutineDispatcher = Dispatchers.Main,
    private val store: NotesResultStore? = null,
    private val mayForget: () -> Boolean = { true },
    private val stampOf: (HomeItem) -> FileStamp = { FileStamp(it.sizeBytes, it.lastModified) },
    private val workers: Int = 1,
    private val guard: ProbeGuard? = null,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    data class State(val withNotes: Set<String>, val checked: Int, val total: Int) {
        val finished: Boolean get() = checked >= total
    }

    private data class Known(
        val stamp: FileStamp,
        val hasNotes: Boolean,
        val failed: Boolean = false,
        val crashes: Int = 0,
    ) {
        val settled: Boolean get() = !failed || crashes >= MAX_KILLS
    }

    private class Check(
        val item: HomeItem,
        val key: String,
        val row: FileStamp,
        val stamp: FileStamp,
        val known: Known?,
        val rows: ConcurrentHashMap<String, FileStamp>,
    )

    private enum class Left { NO, YES, AS_LAST }

    private class Work(val items: List<HomeItem>) {
        val next = AtomicInteger()
        val done: Boolean get() = next.get() >= items.size
    }

    private class Run(val startedAt: Long) {
        var active = 0
        val unchanged = AtomicInteger()
        val ruledOut = AtomicInteger()
        val probed = AtomicInteger()
        val pages = AtomicLong()
        val lastNotified = AtomicLong(startedAt)
        private val unsaved = ArrayList<NotesProbeEntry>()

        fun add(entry: NotesProbeEntry): List<NotesProbeEntry>? = synchronized(unsaved) {
            unsaved += entry
            if (unsaved.size >= SAVE_BATCH) take() else null
        }

        fun rest(): List<NotesProbeEntry> = synchronized(unsaved) { take() }

        private fun take(): List<NotesProbeEntry> = unsaved.toList().also { unsaved.clear() }
    }

    private val results = ConcurrentHashMap<String, Known>()
    @Volatile private var checkedAs = ConcurrentHashMap<String, FileStamp>()
    private val restoring = Mutex()
    @Volatile private var restored = false
    @Volatile private var paused = false
    @Volatile private var work = Work(emptyList())
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val busy = BooleanArray(workers.coerceAtLeast(1))
    private val jobs = arrayOfNulls<Job>(busy.size)
    private var run: Run? = null

    init {
        scope.coroutineContext[Job]?.invokeOnCompletion { guard?.close() }
    }

    suspend fun restore() {
        val store = store ?: return
        if (restored) return
        restoring.withLock {
            if (restored) return
            withContext(io) {
                val startedAt = clock()
                val entries = store.load()
                for (entry in entries) {
                    val known = Known(
                        FileStamp(entry.size, entry.lastModified), entry.hasNotes,
                        failed = entry.crashes > 0, crashes = entry.crashes,
                    )
                    results.putIfAbsent(entry.uri, known)
                }
                val killed = guard?.killed().orEmpty().map { (uri, stamp) ->
                    val before = results[uri]?.takeIf { it.stamp == stamp }?.crashes ?: 0
                    results[uri] = Known(stamp, hasNotes = false, failed = true, crashes = before + 1)
                    NotesProbeEntry(uri, stamp.size, stamp.lastModified, hasNotes = false, crashes = before + 1)
                }
                if (killed.isNotEmpty()) store.save(killed)
                if (BuildConfig.DEBUG) {
                    HomeDebugState.noteTimed(
                        HomeTiming.NOTES_RESTORED, "restored entries=${entries.size}", clock() - startedAt,
                    )
                }
                scope.launch(io) {
                    if (!mayForget()) return@launch
                    val gone = entries.filter { !store.exists(it.uri) }.map { it.uri }
                    if (gone.isNotEmpty()) store.delete(gone)
                }
            }
            restored = true
        }
    }

    fun search(candidates: List<HomeItem>, unsafePaths: Set<String> = emptySet()): State {
        val withNotes = HashSet<String>()
        var checked = 0
        val queue = ArrayList<HomeItem>()
        val unchecked = ArrayList<HomeItem>()
        val neverOpened = ArrayList<HomeItem>()
        val rows = checkedAs
        for (item in candidates) {
            val key = item.stableKey
            val known = results[key]
            val unsafe = unsafePaths.isNotEmpty() && item.uri.path in unsafePaths
            if (known == null) {
                when {
                    unsafe -> checked++
                    item.isScanOnly -> neverOpened += item
                    else -> unchecked += item
                }
                continue
            }
            checked++
            if (known.hasNotes) withNotes += key
            if (!unsafe && rows[key] != rowOf(item)) queue += item
        }
        val unconfirmed = queue.size
        queue += unchecked
        queue += neverOpened
        val slow = synchronized(this) {
            work = Work(queue)
            fill()
            run?.let { clock() - it.startedAt >= HINT_AFTER_MS } == true
        }
        return State(withNotes, if (slow) checked - unconfirmed else checked, candidates.size)
    }

    private fun rowOf(item: HomeItem) = FileStamp(item.sizeBytes, item.lastModified, item.hash)

    fun recheck() {
        checkedAs = ConcurrentHashMap()
    }

    fun pause() {
        paused = true
        stop()
    }

    fun resume() {
        paused = false
        recheck()
    }

    fun stop() {
        synchronized(this) {
            work = Work(emptyList())
            jobs.forEach { it?.cancel() }
            run = null
        }
        if (checkedAs.isNotEmpty()) recheck()
    }

    @OptIn(DelicateCoroutinesApi::class)
    private fun fill() {
        for (slot in busy.indices) {
            if (paused || work.done || !scope.isActive) return
            if (busy[slot]) continue
            busy[slot] = true
            val current = run ?: Run(clock()).also { run = it }
            current.active++
            jobs[slot] = scope.launch(io, CoroutineStart.ATOMIC) { worker(slot, current) }
        }
    }

    private fun leave(slot: Int, run: Run, drained: Work? = null, refill: Boolean = false): Left =
        synchronized(this) {
            if (drained != null && work !== drained) return Left.NO
            busy[slot] = false
            run.active--
            val last = run.active == 0
            if (last && this.run === run) this.run = null
            if (refill) fill()
            if (last) Left.AS_LAST else Left.YES
        }

    private suspend fun worker(slot: Int, run: Run) {
        var left = Left.NO
        try {
            while (left == Left.NO) {
                coroutineContext.ensureActive()
                val current = work
                val index = current.next.getAndIncrement()
                if (index < current.items.size) {
                    check(current.items[index], run, slot)
                } else {
                    left = leave(slot, run, drained = current)
                }
            }
        } catch (error: CancellationException) {
            left = leave(slot, run, refill = true)
            throw error
        } catch (error: Exception) {
            left = leave(slot, run)
            Log.e(TAG, "The notes search stopped on an error", error)
        } finally {
            if (left == Left.AS_LAST) finish(run)
        }
    }

    private suspend fun finish(run: Run) {
        val rest = run.rest()
        if (store != null && rest.isNotEmpty()) withContext(NonCancellable) { store.save(rest) }
        if (BuildConfig.DEBUG) {
            HomeDebugState.noteTimed(
                HomeTiming.NOTES_CHECKED,
                "checked unchanged=${run.unchanged.get()} ruledOut=${run.ruledOut.get()} probed=${run.probed.get()} " +
                    "pages=${run.pages.get()}",
                clock() - run.startedAt,
            )
        }
        if (coroutineContext.isActive) withContext(main) { onProgress() }
    }

    private suspend fun check(item: HomeItem, run: Run, slot: Int) {
        val rows = checkedAs
        val key = item.stableKey
        val row = rowOf(item)
        val known = results[key]
        if (known != null && rows[key] == row) return
        val stamp = stampOf(item)
        if (known != null && known.stamp == stamp && known.settled) {
            rows[key] = row
            run.unchanged.incrementAndGet()
            reportProgress(run)
            return
        }
        if (!inFlight.add(key)) return
        try {
            if (results[key] === known) settle(Check(item, key, row, stamp, known, rows), run, slot)
        } finally {
            inFlight.remove(key)
        }
    }

    private suspend fun settle(check: Check, run: Run, slot: Int) {
        val stamp = check.stamp
        val result = probed(check.item, stamp, slot)
        if (result == null) coroutineContext.ensureActive()
        val found = result?.hasNotes == true
        val crashes = if (result == null && check.known?.stamp == stamp) check.known.crashes else 0
        results[check.key] = Known(stamp, found, failed = result == null, crashes = crashes)
        check.rows[check.key] = check.row
        if (result?.ruledOut == true) run.ruledOut.incrementAndGet() else run.probed.incrementAndGet()
        run.pages.addAndGet((result?.pagesRead ?: 0).toLong())
        if (store != null && result != null && stamp.lastModified > 0L) {
            val batch = run.add(NotesProbeEntry(check.key, stamp.size, stamp.lastModified, found))
            if (batch != null) withContext(NonCancellable) { store.save(batch) }
        }
        reportProgress(run)
    }

    private fun reportProgress(run: Run) {
        val now = clock()
        val last = run.lastNotified.get()
        if (now - last >= NOTIFY_INTERVAL_MS && run.lastNotified.compareAndSet(last, now)) {
            scope.launch(main) { onProgress() }
        }
    }

    private suspend fun probed(item: HomeItem, stamp: FileStamp, slot: Int): NotesProbe.Result? {
        val job = coroutineContext[Job]
        val keepGoing = { job?.isActive != false }
        guard?.enter(slot, item.stableKey, stamp)
        return try {
            probe(ProbeRequest(item, stamp, null, keepGoing))
                ?: passwordOf(item)?.let { probe(ProbeRequest(item, stamp, it, keepGoing)) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        } finally {
            guard?.exit(slot)
        }
    }

    private suspend fun passwordOf(item: HomeItem): String? {
        if (item.isScanOnly) return null
        return try {
            passwordFor(item.hash)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            null
        }
    }

    private companion object {
        const val TAG = "LibraryNotesFinder"
        const val NOTIFY_INTERVAL_MS = 300L
        const val HINT_AFTER_MS = 300L
        const val SAVE_BATCH = 500
        const val MAX_KILLS = 2
    }
}
