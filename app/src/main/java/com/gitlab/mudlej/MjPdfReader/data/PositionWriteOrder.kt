// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

class PositionWriteOrder {

    private val counter = AtomicLong()
    private val mutex = Mutex()
    private val lastWritten = HashMap<String, Long>()

    fun next(): Long = counter.incrementAndGet()

    suspend fun writeIfNewest(fileHash: String, order: Long, write: suspend () -> Unit) {
        mutex.withLock {
            if (order <= (lastWritten[fileHash] ?: 0L)) {
                return
            }
            lastWritten[fileHash] = order
            write()
        }
    }
}
