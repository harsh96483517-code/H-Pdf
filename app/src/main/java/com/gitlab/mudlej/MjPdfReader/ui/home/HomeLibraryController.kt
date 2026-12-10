// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import android.content.Context
import android.net.Uri
import android.os.Environment
import com.gitlab.mudlej.MjPdfReader.core.io.PersistedGrantKeeper
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.entity.ReadingStatus
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.entity.NotesProbeEntry
import com.gitlab.mudlej.MjPdfReader.data.entity.PdfRecord
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfEntry
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfMetadataState
import com.gitlab.mudlej.MjPdfReader.data.entity.SourceFingerprint
import com.gitlab.mudlej.MjPdfReader.data.entity.fingerprint
import com.gitlab.mudlej.MjPdfReader.core.debug.HomeRelinkTestHooks
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.LibraryIndex
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.ScanPhase
import java.io.File
import java.util.Collections
import java.util.WeakHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

internal data class RedundantCopy(
    val record: PdfRecord,
    val originalPath: String,
    val fingerprint: SourceFingerprint,
)

class HomeLibraryController(
    private val pdfRepository: PdfRepository,
    private val pref: Preferences,
    private val historyPolicy: HistoryPolicy,
) {
    private val scanItems = Collections.synchronizedMap(WeakHashMap<ScannedPdfEntry, HomeItem>())
    private val names = NameOrder()

    fun observeRecords(): Flow<List<PdfRecord>> = pdfRepository.observeRecords()

    internal fun redundantCopies(
        scanIndex: LibraryIndex,
        records: List<PdfRecord>,
        isCopy: (Uri) -> Boolean,
    ): List<RedundantCopy> {
        val inScope = ScanScope.matcher(scanIndex.scopeRoots)
        val originals = scanIndex.entries.filter {
            it.hash != null && it.metadataState == ScannedPdfMetadataState.COMPLETE &&
                inScope(it.path) && !isCopy(Uri.fromFile(File(it.path)))
        }.groupBy { it.hash }
        return records.mapNotNull { record ->
            if (record.sourceUri == null || !isCopy(record.uri)) return@mapNotNull null
            originals[record.hash]?.firstOrNull()?.let { RedundantCopy(record, it.path, it.fingerprint) }
        }
    }

    suspend fun recordItems(
        records: List<PdfRecord>,
        annotatedTitleFormat: String,
        availabilityProbe: AvailabilityProbe,
    ): List<HomeItem> {
        val showPdfTitle = pref.getHomeShowPdfTitle()
        val items = withContext(Dispatchers.IO) {
            records
                .filter { it.fileName.isNotEmpty() }
                .map {
                    val availability = if (it.uri.scheme == "file") {
                        availabilityProbe.availabilityOf(it.uri)
                    } else Availability.ACCESS_UNKNOWN
                    HomeItem.from(
                        it, showPdfTitle, availability,
                        annotatedTitleFormat,
                    )
                }
        }
        val sort = librarySort()
        return withContext(Dispatchers.Default) { sorted(items, sort) }
    }

    internal suspend fun relinkCompletedIndex(
        scanIndex: LibraryIndex,
        records: List<PdfRecord>,
        availability: Map<String, Availability>,
        probe: AvailabilityProbe,
        isCurrent: () -> Boolean,
    ): List<String> {
        val relinked = mutableListOf<String>()
        if (!scanIndex.loaded || scanIndex.active ||
            scanIndex.phase !in setOf(ScanPhase.IDLE, ScanPhase.INCOMPLETE) ||
            !historyPolicy.canRecord() || !isCurrent()
        ) return relinked
        HomeRelinkTestHooks.noteStarted()
        try {
            HomeRelinkTestHooks.awaitRelease()
            val (candidates, missing) = withContext(Dispatchers.Default) {
                val inScope = ScanScope.matcher(scanIndex.scopeRoots)
                scanIndex.entries.filter {
                    it.hash != null && it.metadataState == ScannedPdfMetadataState.COMPLETE && inScope(it.path)
                }.groupBy { it.hash } to
                    records.filter { availability[it.uri.toString()] == Availability.MISSING }
            }
            for (record in missing) {
                if (!historyPolicy.canRecord() || !isCurrent()) return relinked
                val recordCandidates = candidates[record.hash] ?: continue
                val stillMissing = withContext(Dispatchers.IO) {
                    probe.availabilityOf(record.uri) == Availability.MISSING
                }
                if (!stillMissing) continue
                for (entry in recordCandidates) {
                    val file = File(entry.path)
                    val destination = Uri.fromFile(file)
                    if (record.uri == destination) continue
                    val repaired = pdfRepository.repairRecordIdentity(record, destination, file.nameWithoutExtension) {
                        historyPolicy.canRecord() && isCurrent() &&
                            (record.uri.scheme != "file" || record.uri.path?.let { File(it).canRead() } != true) &&
                            file.canRead() && SourceFingerprint.normalized(file.path, file.length(), file.lastModified()) == entry.fingerprint &&
                            historyPolicy.canRecord() && isCurrent()
                    }
                    if (repaired) {
                        relinked += record.uri.toString()
                        break
                    }
                }
            }
        } finally {
            HomeRelinkTestHooks.noteFinished()
        }
        return relinked
    }

    suspend fun releaseUnusedGrants(context: Context, uris: List<String>) {
        PersistedGrantKeeper.releaseUnused(context, pdfRepository, uris)
    }

    fun librarySort() = pref.getTabSort(HomeTab.LIBRARY)

    fun folderSort() = pref.getTabSort(HomeTab.FOLDERS)

    fun sorted(items: List<HomeItem>, sort: HomeSort, remember: Boolean = false): List<HomeItem> =
        names.sort(items, sort, remember)

    suspend fun bookmarkedHashes(): Set<String> = pdfRepository.findBookmarkedHashes()

    suspend fun passwordFor(hash: String): String? = pdfRepository.findPdfPassword(hash)

    internal val notesResults = object : NotesResultStore {
        override suspend fun load(): List<NotesProbeEntry> {
            pdfRepository.deleteNotesProbesOfOtherRules(NotesProbe.RULES_VERSION)
            return pdfRepository.findNotesProbes(NotesProbe.RULES_VERSION)
        }

        override suspend fun save(entries: List<NotesProbeEntry>) =
            pdfRepository.saveNotesProbes(entries.map { it.copy(rulesVersion = NotesProbe.RULES_VERSION) })

        override suspend fun delete(uris: List<String>) = pdfRepository.deleteNotesProbes(uris)

        override fun exists(uri: String): Boolean {
            val parsed = Uri.parse(uri)
            val file = parsed.path?.takeIf { parsed.scheme == "file" }?.let { File(it) } ?: return true
            return file.exists() || Environment.getExternalStorageState(file) != Environment.MEDIA_MOUNTED
        }
    }

    fun excludeMissingRecordFiles(records: List<HomeItem>, index: LibraryIndex): LibraryIndex {
        val missingPaths = records.asSequence()
            .filter { it.availability == Availability.MISSING && it.uri.scheme == "file" }
            .mapNotNull { it.uri.path }
            .toSet()
        if (missingPaths.isEmpty()) return index
        return index.copy(entries = index.entries.filterNot { it.path in missingPaths })
    }

    fun mergeDuringDiscovery(records: List<HomeItem>, entries: List<ScannedPdfEntry>): List<HomeItem> {
        val recordsByPath = records
            .filter { it.uri.scheme == "file" }
            .associateBy { it.uri.path }
        return entries.map { entry ->
            val match = recordsByPath[entry.path]
            match?.copy(
                sizeBytes = if (match.sizeBytes > 0) match.sizeBytes else entry.size,
                lastModified = if (match.lastModified > 0) match.lastModified else entry.lastModified,
                length = if (match.length > 0) match.length else entry.completedPageCount,
            ) ?: scanItem(entry)
        }.distinctBy { it.stableKey }
    }


    fun reconcileWithScan(records: List<HomeItem>, entries: List<ScannedPdfEntry>): List<HomeItem> {
        val recordsByPath = records
            .filter { it.uri.scheme == "file" }
            .associateBy { it.uri.path }
        val recordsByHash = records.associateBy { it.hash }
        return entries
            .map { entry ->
                val match = recordsByPath[entry.path] ?: entry.hash?.let { recordsByHash[it] }
                match?.copy(
                    sizeBytes = if (match.sizeBytes > 0) match.sizeBytes else entry.size,
                    lastModified = if (match.lastModified > 0) match.lastModified else entry.lastModified,
                    length = if (match.length > 0) match.length else entry.completedPageCount,
                ) ?: scanItem(entry)
            }
            .distinctBy { it.uri }
    }

    private fun scanItem(entry: ScannedPdfEntry): HomeItem =
        scanItems[entry] ?: HomeItem.fromScan(entry).also { scanItems[entry] = it }

    private val ScannedPdfEntry.completedPageCount: Int
        get() = pageCount.takeIf { metadataState == ScannedPdfMetadataState.COMPLETE } ?: 0

    fun filterByChip(items: List<HomeItem>, filter: ListFilter): List<HomeItem> {
        return when (filter) {
            ListFilter.RECENT -> items
            ListFilter.ALL -> items
            ListFilter.FAVORITE -> items.filter { it.favorite }
            ListFilter.TO_READ -> items.filter { it.readingStatus == ReadingStatus.TO_READ }
            ListFilter.READING -> items.filter { it.readingStatus == ReadingStatus.READING }
            ListFilter.ON_HOLD -> items.filter { it.readingStatus == ReadingStatus.ON_HOLD }
            ListFilter.COMPLETED -> items.filter { it.readingStatus == ReadingStatus.COMPLETED }
            ListFilter.ABANDONED -> items.filter { it.readingStatus == ReadingStatus.ABANDONED }
        }
    }

    fun continueReading(items: List<HomeItem>): List<HomeItem> {
        return items
            .filter { it.hasBeenOpened }
            .sortedByDescending { it.lastOpened }
            .take(HERO_COUNT)
    }

    fun recents(items: List<HomeItem>, excluding: List<HomeItem>): List<HomeItem> {
        val excludedHashes = excluding.map { it.hash }.toSet()
        return items
            .filter { it.hasBeenOpened && it.hash !in excludedHashes }
            .sortedByDescending { it.lastOpened }
            .take(RECENTS_COUNT)
    }

    fun filterByQuery(items: List<HomeItem>, query: String): List<HomeItem> {
        if (query.isBlank()) {
            return items
        }
        return items.filter { it.title.contains(query, ignoreCase = true) }
    }

    fun searchAll(
        records: List<HomeItem>,
        entries: List<ScannedPdfEntry>,
        query: String,
        sort: HomeSort = librarySort(),
    ): List<HomeItem> {
        if (query.isBlank()) {
            return records
        }
        val recordMatches = filterByQuery(records, query)
        val scanMatches = reconcileWithScan(records, entries)
            .filter { it.isScanOnly && it.title.contains(query, ignoreCase = true) }
        return sorted(recordMatches + scanMatches, sort)
    }

    companion object {
        private const val HERO_COUNT = 1
        private const val RECENTS_COUNT = 12
    }
}
