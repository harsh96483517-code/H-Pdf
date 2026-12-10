// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import com.gitlab.mudlej.MjPdfReader.data.entity.SourceFingerprint
import com.gitlab.mudlej.MjPdfReader.data.entity.fingerprint
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.LibraryIndex
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.ScanPhase
import java.net.URI
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.withContext

internal class HomeRecordCache {
    data class Identity(val hash: String, val uri: String, val sourceUri: String?)
    data class Snapshot(val epoch: Long, val availability: Map<String, Availability>)

    private var identities: Set<Identity> = emptySet()
    private var availability: Map<String, Availability> = emptyMap()
    private var lastSources: Map<String, SourceFingerprint>? = null
    private var lastCompletedSources: Map<String, SourceFingerprint>? = null
    @Volatile var epoch: Long = 0L
        private set

    internal class RecordsDiff(val identities: Set<Identity>, val reusableUris: Set<String>)

    internal class IndexState(
        val identities: Set<Identity>,
        val sources: Map<String, SourceFingerprint>?,
        val completedSources: Map<String, SourceFingerprint>?,
    )

    internal class IndexDiff(
        val sources: Map<String, SourceFingerprint>,
        val completedSources: Map<String, SourceFingerprint>,
        val changedUris: Set<String>,
    )

    internal fun identities(): Set<Identity> = identities

    internal fun indexState() = IndexState(identities, lastSources, lastCompletedSources)

    internal fun applyRecords(diff: RecordsDiff) {
        availability = availability.filterKeys { it in diff.reusableUris }
        identities = diff.identities
        epoch++
    }

    fun invalidate() {
        epoch++
        availability = emptyMap()
    }

    internal fun applyIndex(diff: IndexDiff): Boolean {
        lastSources = diff.sources
        lastCompletedSources = diff.completedSources
        if (diff.changedUris.isEmpty()) return false
        availability = availability - diff.changedUris
        epoch++
        return true
    }

    suspend fun resolve(
        context: CoroutineContext = EmptyCoroutineContext,
        probe: suspend (String) -> Availability,
    ): Snapshot? {
        val requestedEpoch = epoch
        val known = availability
        val records = identities
        val resolved = withContext(context) {
            val resolved = known.toMutableMap()
            for (uri in records.map { it.uri }.distinct()) {
                if (uri !in resolved) resolved[uri] = probe(uri)
                if (epoch != requestedEpoch) return@withContext null
            }
            resolved.toMap()
        } ?: return null
        if (epoch != requestedEpoch) return null
        availability = resolved
        return Snapshot(requestedEpoch, availability)
    }

    internal companion object {
        fun diffRecords(previous: Set<Identity>, records: List<Identity>): RecordsDiff? {
            val next = records.toSet()
            if (previous == next) return null

            val previousSources = previous.map { it.uri to it.sourceUri }.toSet()
            val reusableUris = next.mapTo(HashSet()) { it.uri }
            for (record in next) {
                if ((record.uri to record.sourceUri) !in previousSources) {
                    reusableUris.remove(record.uri)
                }
            }
            return RecordsDiff(next, reusableUris)
        }

        fun diffIndex(state: IndexState, index: LibraryIndex): IndexDiff? {
            if (!index.loaded) return null

            val currentSources = index.entries.associate { it.path to it.fingerprint }
            val previousSources = state.sources ?: currentSources
            val previousCompletedSources = state.completedSources ?: previousSources
            val scanCompleted = !index.active && index.phase != ScanPhase.PAUSED
            val refreshContentUris = scanCompleted && currentSources != previousCompletedSources
            val completedSources = if (scanCompleted) currentSources else previousCompletedSources
            if (currentSources == previousSources && !refreshContentUris) {
                return IndexDiff(currentSources, completedSources, emptySet())
            }

            val changedUris = HashSet<String>()
            for (record in state.identities) {
                val uri = runCatching { URI(record.uri) }.getOrNull() ?: continue
                val changed = when (uri.scheme) {
                    "file" -> previousSources[uri.path] != currentSources[uri.path]
                    "content" -> refreshContentUris
                    else -> false
                }
                if (changed) changedUris.add(record.uri)
            }
            return IndexDiff(currentSources, completedSources, changedUris)
        }
    }
}
