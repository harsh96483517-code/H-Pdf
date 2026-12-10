// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.reader.actions

sealed interface SaveCopyResult {
    class Saved(val name: String) : SaveCopyResult
    object Failed : SaveCopyResult
    class PreviousNotRestored(val keptName: String?, val keptPublicly: Boolean) : SaveCopyResult
}

class SaveCopyHandoff {

    var running = false
        private set

    private var receiver: ((SaveCopyResult) -> Unit)? = null
    private var undelivered: SaveCopyResult? = null

    fun start() {
        running = true
    }

    fun finish(result: SaveCopyResult) {
        running = false
        val current = receiver
        if (current == null) {
            undelivered = result
        } else {
            current(result)
        }
    }

    fun attach(newReceiver: (SaveCopyResult) -> Unit) {
        receiver = newReceiver
        val waiting = undelivered ?: return
        undelivered = null
        newReceiver(waiting)
    }

    fun detach(oldReceiver: (SaveCopyResult) -> Unit) {
        if (receiver === oldReceiver) {
            receiver = null
        }
    }
}

internal fun saveCopyStillApplies(
    requestedSource: String?,
    requestedLoadToken: Long?,
    currentSource: String,
    currentLoadToken: Long,
): Boolean {
    if (requestedSource != currentSource) {
        return false
    }
    return requestedLoadToken == null || requestedLoadToken == currentLoadToken
}
