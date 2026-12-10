// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.suite.fixtures

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class StubSharerProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        publishedContext = context?.applicationContext
        return true
    }

    override fun getType(uri: Uri): String = MIME_TYPE

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = nameOf(uri)
        if (mode != READ_ONLY_MODE) {
            requestedWriteModes.getOrPut(name) { CopyOnWriteArrayList() }.add(mode)
        }
        if (mode != READ_ONLY_MODE && !writableNames.contains(name)) {
            throw FileNotFoundException(
                "$AUTHORITY serves read only descriptors, so mode \"$mode\" is refused for $uri"
            )
        }
        if (refusedWriteModes[name]?.contains(mode) == true) {
            throw FileNotFoundException("$AUTHORITY refuses mode \"$mode\" for $uri")
        }
        val file = resolveFile(name)
            ?: throw FileNotFoundException("$AUTHORITY has nothing published under $name")
        openGates[name]?.let { gate ->
            if (gate.condition() && gate.claimed.compareAndSet(false, true)) {
                gate.entered.countDown()
                if (!gate.release.await(OPEN_GATE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                    throw FileNotFoundException("Timed out waiting for the debug open gate for $name")
                }
            }
        }
        if (mode != READ_ONLY_MODE && pipeWriteNames.contains(name)) {
            return pipeInto(name, file)
        }
        val truncate = if (oldBytesKeepingModes[name]?.contains(mode) == true) 0 else ParcelFileDescriptor.MODE_TRUNCATE
        val descriptorMode = when (mode) {
            READ_ONLY_MODE -> ParcelFileDescriptor.MODE_READ_ONLY
            "w", "wt" -> ParcelFileDescriptor.MODE_WRITE_ONLY or
                ParcelFileDescriptor.MODE_CREATE or truncate
            "wa" -> ParcelFileDescriptor.MODE_WRITE_ONLY or
                ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_APPEND
            "rw" -> ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE
            "rwt" -> ParcelFileDescriptor.MODE_READ_WRITE or
                ParcelFileDescriptor.MODE_CREATE or truncate
            else -> throw FileNotFoundException("$AUTHORITY does not support mode \"$mode\" for $uri")
        }
        if (mode == READ_ONLY_MODE) {
            pipeCopies[name]?.await(PIPE_COPY_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }
        val descriptor = ParcelFileDescriptor.open(file, descriptorMode)
        if (mode == READ_ONLY_MODE) {
            if (writeDescriptors[name]?.fileDescriptor?.valid() == true) {
                readsWhileWriteOpen.getOrPut(name) { AtomicInteger() }.incrementAndGet()
            }
        } else {
            writeDescriptors[name] = descriptor
        }
        return descriptor
    }

    private fun pipeInto(name: String, file: File): ParcelFileDescriptor {
        val (readSide, writeSide) = ParcelFileDescriptor.createReliablePipe()
        val copied = CountDownLatch(1)
        pipeCopies[name] = copied
        writeDescriptors[name] = writeSide
        Thread {
            try {
                ParcelFileDescriptor.AutoCloseInputStream(readSide).use { input ->
                    FileOutputStream(file).use { output ->
                        input.copyTo(output)
                        output.fd.sync()
                    }
                }
            } finally {
                copied.countDown()
            }
        }.start()
        return writeSide
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val name = nameOf(uri)
        val columns = projection?.toList() ?: listOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            mainThreadQueryNames.add(name)
            if (OpenableColumns.DISPLAY_NAME in columns) {
                mainThreadDisplayNameQueryNames.add(name)
            }
        }
        queryDelays[name]?.let { Thread.sleep(it) }
        val file = resolveFile(name)
            ?: throw FileNotFoundException("$AUTHORITY has nothing published under $name")
        val cursor = MatrixCursor(columns.toTypedArray())
        val row: Array<Any?> = columns.map { column ->
            when (column) {
                OpenableColumns.DISPLAY_NAME -> reportedDisplayNames[name] ?: name
                OpenableColumns.SIZE -> file.length()
                MediaStore.MediaColumns.DATA -> if (canonicalPathNames.contains(name)) file.absolutePath else null
                else -> null
            }
        }.toTypedArray()
        cursor.addRow(row)
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("$AUTHORITY is read only")

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("$AUTHORITY is read only")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("$AUTHORITY is read only")

    private fun nameOf(uri: Uri): String =
        uri.lastPathSegment ?: throw FileNotFoundException("$uri names no published entry")

    companion object {

        const val AUTHORITY = "mjpdf.test.sharer"
        const val STAGING_DIRECTORY = "sharer"
        const val MIME_TYPE = "application/pdf"
        const val READ_ONLY_MODE = "r"

        @Volatile
        private var publishedContext: Context? = null

        private val registeredPaths = ConcurrentHashMap<String, String>()
        private val reportedDisplayNames = ConcurrentHashMap<String, String>()
        private val canonicalPathNames: MutableSet<String> = ConcurrentHashMap.newKeySet()
        private val writableNames: MutableSet<String> = ConcurrentHashMap.newKeySet()
        private val openGates = ConcurrentHashMap<String, OpenGate>()
        private val refusedWriteModes = ConcurrentHashMap<String, Set<String>>()
        private val requestedWriteModes = ConcurrentHashMap<String, CopyOnWriteArrayList<String>>()
        private val writeDescriptors = ConcurrentHashMap<String, ParcelFileDescriptor>()
        private val readsWhileWriteOpen = ConcurrentHashMap<String, AtomicInteger>()
        private val oldBytesKeepingModes = ConcurrentHashMap<String, Set<String>>()
        private val pipeWriteNames: MutableSet<String> = ConcurrentHashMap.newKeySet()
        private val pipeCopies = ConcurrentHashMap<String, CountDownLatch>()
        private val queryDelays = ConcurrentHashMap<String, Long>()
        private val mainThreadQueryNames = CopyOnWriteArrayList<String>()
        private val mainThreadDisplayNameQueryNames = CopyOnWriteArrayList<String>()

        private class OpenGate(
            val condition: () -> Boolean,
            val entered: CountDownLatch = CountDownLatch(1),
            val release: CountDownLatch = CountDownLatch(1),
            val claimed: AtomicBoolean = AtomicBoolean(),
        )

        private fun requireContext(): Context = publishedContext
            ?: throw IllegalStateException(
                "$AUTHORITY has not been created yet. It is declared in app/src/debug/AndroidManifest.xml " +
                    "and is only available in debug builds."
            )

        val stagingRoot: File
            get() = File(requireContext().filesDir, STAGING_DIRECTORY)

        fun uriFor(name: String): Uri =
            Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(name).build()

        fun publish(name: String, bytes: ByteArray): Uri {
            stagingRoot.mkdirs()
            val target = File(stagingRoot, name)
            target.writeBytes(bytes)
            return registerPath(name, target.absolutePath)
        }

        fun registerPath(name: String, absolutePath: String): Uri {
            val file = File(absolutePath)
            if (!file.isFile) {
                throw AssertionError("Cannot serve $absolutePath through $AUTHORITY, it is not a file")
            }
            registeredPaths[name] = absolutePath
            return uriFor(name)
        }

        fun registerDocumentPath(name: String, absolutePath: String): Uri {
            registerPath(name, absolutePath)
            canonicalPathNames.add(name)
            return DocumentsContract.buildDocumentUri(AUTHORITY, name)
        }

        fun registerWritableDocumentPath(name: String, absolutePath: String): Uri {
            val uri = registerDocumentPath(name, absolutePath)
            writableNames.add(name)
            return uri
        }

        fun registerWritablePath(name: String, absolutePath: String): Uri {
            val uri = registerPath(name, absolutePath)
            writableNames.add(name)
            return uri
        }

        fun refuseWriteModes(name: String, vararg modes: String) {
            refusedWriteModes[name] = modes.toSet()
        }

        fun keepOldBytesOnWrite(name: String, vararg modes: String) {
            oldBytesKeepingModes[name] = modes.toSet()
        }

        fun serveWritesThroughPipe(name: String) {
            pipeWriteNames.add(name)
        }

        fun requestedWriteModes(name: String): List<String> = requestedWriteModes[name]?.toList().orEmpty()

        fun readsWhileWriteOpen(name: String): Int = readsWhileWriteOpen[name]?.get() ?: 0

        fun setDisplayName(name: String, reported: String) {
            reportedDisplayNames[name] = reported
        }

        fun delayQueries(name: String, delayMs: Long) {
            queryDelays[name] = delayMs
        }

        fun mainThreadQueryCount(name: String): Int = mainThreadQueryNames.count { it == name }

        fun mainThreadDisplayNameQueryCount(name: String): Int =
            mainThreadDisplayNameQueryNames.count { it == name }

        fun blockFirstOpenMatching(name: String, condition: () -> Boolean) {
            openGates.remove(name)?.release?.countDown()
            openGates[name] = OpenGate(condition)
        }

        fun awaitOpenBlocked(name: String, timeoutMs: Long): Boolean =
            openGates[name]?.entered?.await(timeoutMs, TimeUnit.MILLISECONDS) == true

        fun releaseBlockedOpen(name: String) {
            openGates.remove(name)?.release?.countDown()
        }

        fun resolveFile(name: String): File? {
            registeredPaths[name]?.let { path ->
                val registered = File(path)
                return if (registered.isFile) registered else null
            }
            val staged = File(stagingRoot, name)
            return if (staged.isFile) staged else null
        }

        fun clear() {
            openGates.values.forEach { it.release.countDown() }
            openGates.clear()
            registeredPaths.clear()
            reportedDisplayNames.clear()
            canonicalPathNames.clear()
            writableNames.clear()
            refusedWriteModes.clear()
            requestedWriteModes.clear()
            writeDescriptors.clear()
            readsWhileWriteOpen.clear()
            oldBytesKeepingModes.clear()
            pipeWriteNames.clear()
            pipeCopies.clear()
            queryDelays.clear()
            mainThreadQueryNames.clear()
            mainThreadDisplayNameQueryNames.clear()
            runCatching { stagingRoot.deleteRecursively() }
        }

        private const val OPEN_GATE_TIMEOUT_MS = 120_000L
        private const val PIPE_COPY_TIMEOUT_MS = 30_000L
    }
}
