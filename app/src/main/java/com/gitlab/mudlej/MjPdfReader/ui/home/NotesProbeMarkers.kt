// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap

internal interface ProbeGuard {
    fun killed(): List<Pair<String, FileStamp>>
    fun enter(slot: Int, uri: String, stamp: FileStamp)
    fun exit(slot: Int)
    fun close()
}

internal class NotesProbeMarkers(private val directory: File) : ProbeGuard {
    private val slots = ConcurrentHashMap<Int, RandomAccessFile>()

    override fun killed(): List<Pair<String, FileStamp>> {
        close()
        val files = directory.listFiles().orEmpty()
        val killed = files.mapNotNull { file -> runCatching { parse(file.readText()) }.getOrNull() }
        files.forEach { it.delete() }
        return killed
    }

    override fun enter(slot: Int, uri: String, stamp: FileStamp) {
        runCatching {
            val file = slots.getOrPut(slot) {
                directory.mkdirs()
                RandomAccessFile(File(directory, "slot-$slot"), "rw")
            }
            val bytes = "${stamp.size}\n${stamp.lastModified}\n$uri".toByteArray()
            synchronized(file) {
                file.seek(0)
                file.write(bytes)
                file.setLength(bytes.size.toLong())
            }
        }
    }

    override fun exit(slot: Int) {
        runCatching { slots[slot]?.let { file -> synchronized(file) { file.setLength(0) } } }
    }

    override fun close() {
        for (slot in slots.keys.toList()) {
            slots.remove(slot)?.let { file -> runCatching { synchronized(file) { file.close() } } }
        }
    }

    private fun parse(text: String): Pair<String, FileStamp>? {
        val parts = text.split('\n', limit = 3)
        if (parts.size != 3 || parts[2].isEmpty()) return null
        return parts[2] to FileStamp(parts[0].toLong(), parts[1].toLong())
    }
}
