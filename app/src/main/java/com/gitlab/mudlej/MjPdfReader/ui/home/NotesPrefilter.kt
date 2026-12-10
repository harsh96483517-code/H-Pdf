// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import java.io.File
import java.io.FileInputStream
import java.util.concurrent.ConcurrentLinkedQueue

internal object NotesPrefilter {
    const val MAX_BYTES = 64 * 1024
    private val NAMES = arrayOf("Annots".toByteArray(), "ObjStm".toByteArray())
    private const val SLASH = '/'.code.toByte()
    private const val HASH = '#'.code.toByte()
    private val buffers = ConcurrentLinkedQueue<ByteArray>()

    fun rulesOutNotes(file: File, size: Long = file.length()): Boolean {
        if (size <= 0L || size > MAX_BYTES) return false
        val buffer = buffers.poll() ?: ByteArray(MAX_BYTES + 1)
        return try {
            val length = FileInputStream(file).use { input -> readUpTo(input, buffer) }
            length in 1..MAX_BYTES && rulesOutNotes(buffer, length)
        } catch (_: Exception) {
            false
        } finally {
            buffers.offer(buffer)
        }
    }

    private fun readUpTo(input: FileInputStream, buffer: ByteArray): Int {
        var length = 0
        while (length < buffer.size) {
            val read = input.read(buffer, length, buffer.size - length)
            if (read < 0) break
            length += read
        }
        return length
    }

    fun rulesOutNotes(data: ByteArray, length: Int): Boolean {
        var index = 0
        while (index < length) {
            if (data[index] == SLASH && NAMES.any { startsName(data, index + 1, length, it) }) return false
            index++
        }
        return true
    }

    private fun startsName(data: ByteArray, start: Int, length: Int, name: ByteArray): Boolean {
        var index = start
        for (expected in name) {
            if (index >= length) return false
            var actual = data[index]
            if (actual == HASH && index + 2 < length) {
                actual = (hex(data[index + 1]) * 16 + hex(data[index + 2])).toByte()
                index += 2
            }
            if (actual != expected) return false
            index++
        }
        return true
    }

    private fun hex(digit: Byte): Int = when (digit.toInt().toChar()) {
        in '0'..'9' -> digit - '0'.code
        in 'a'..'f' -> digit - 'a'.code + 10
        in 'A'..'F' -> digit - 'A'.code + 10
        else -> 0
    }
}
