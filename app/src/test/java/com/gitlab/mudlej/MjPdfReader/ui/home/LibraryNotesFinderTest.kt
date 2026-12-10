// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.ui.home

import com.gitlab.mudlej.MjPdfReader.data.AppDatabase_Impl
import com.gitlab.mudlej.MjPdfReader.data.HistoryPolicy
import com.gitlab.mudlej.MjPdfReader.data.PdfRepository
import com.gitlab.mudlej.MjPdfReader.data.Preferences
import com.gitlab.mudlej.MjPdfReader.data.entity.NotesProbeEntry
import com.gitlab.mudlej.MjPdfReader.data.entity.ReadingStatus
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfEntry
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfMetadataFailure
import com.gitlab.mudlej.MjPdfReader.data.entity.ScannedPdfMetadataState
import com.gitlab.mudlej.MjPdfReader.support.InMemorySharedPreferences
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.LibraryIndex
import com.gitlab.mudlej.MjPdfReader.ui.home.scan.ScanPhase
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryNotesFinderTest {
    @get:Rule val files = TemporaryFolder()
    private val pref = Preferences(InMemorySharedPreferences())
    private val controller = HomeLibraryController(PdfRepository(AppDatabase_Impl()), pref, HistoryPolicy(pref))

    private fun scanned(name: String): ScannedPdfEntry {
        val file = files.newFile("$name.pdf").apply { writeBytes(ByteArray(10)) }
        return ScannedPdfEntry(file.path, file.length(), 1_000, "hash-$name", 3, ScannedPdfMetadataState.COMPLETE)
    }

    private fun opened(entry: ScannedPdfEntry, page: Int = 1) =
        homeRecordItem(java.io.File(entry.path)).copy(
            hash = entry.hash!!, pageNumber = page, lastOpened = LocalDateTime.of(2026, 1, 1, 0, 0),
        )

    private fun index(vararg entries: ScannedPdfEntry) =
        LibraryIndex(entries = entries.toList(), loaded = true, phase = ScanPhase.IDLE, scopeRoots = null)

    private fun presentation(finder: LibraryNotesFinder? = null) =
        LibraryPresentation(pref, controller, hasFullAccess = { true }, notesFinder = finder)

    private fun titles(plan: LibraryPresentation.Plan) = plan.items.map { it.title }.sorted()

    @Test fun hasNotesShowsProgressThenOnlyFilesWithNotes() {
        val noted = scanned("noted")
        val plain = scanned("plain")
        val probed = mutableListOf<String>()
        val renders = mutableListOf<Unit>()
        val finder = LibraryNotesFinder(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            probe = { request ->
                probed += request.item.title
                NotesProbe.Result(request.item.title == "noted", 3)
            },
            passwordFor = { null },
            onProgress = { renders += Unit },
            io = Dispatchers.Unconfined,
            main = Dispatchers.Unconfined,
        )
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)

        val first = presentation.plan(emptyList(), index(noted, plain), emptyList())
        assertEquals(emptyList<String>(), titles(first))
        assertTrue(first.sections.contains(HomeSection.ScanProgressRow(ScanProgress.FindingNotes(0, 2))))

        val second = presentation.plan(emptyList(), index(noted, plain), emptyList())
        assertEquals(listOf("noted"), titles(second))
        assertEquals(listOf(HomeSection.ActiveFilter(LibraryFilter.HAS_NOTES)), second.sections)
        assertEquals(listOf("noted", "plain"), probed.sorted())
        assertTrue(renders.isNotEmpty())

        presentation.plan(emptyList(), index(noted, plain), emptyList())
        assertEquals(2, probed.size)
    }

    @Test fun hasNotesProbesAFileAgainAfterItChanges() {
        val book = scanned("book")
        var probes = 0
        val finder = LibraryNotesFinder(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            probe = { _ ->
                probes++
                NotesProbe.Result(false, 1)
            },
            passwordFor = { null },
            onProgress = {},
            io = Dispatchers.Unconfined,
            main = Dispatchers.Unconfined,
        )
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)

        presentation.plan(emptyList(), index(book), emptyList())
        presentation.plan(emptyList(), index(book), emptyList())
        presentation.plan(emptyList(), index(book.copy(lastModified = 5_000)), emptyList())

        assertEquals(2, probes)
    }

    private fun finder(
        probe: (HomeItem, String?) -> NotesProbe.Result?,
        passwordFor: suspend (String) -> String? = { null },
        store: NotesResultStore? = null,
        mayForget: () -> Boolean = { true },
        stampOf: (HomeItem) -> FileStamp = { FileStamp(it.sizeBytes, it.lastModified) },
        workers: Int = 1,
        guard: ProbeGuard? = null,
        io: CoroutineDispatcher = Dispatchers.Unconfined,
        main: CoroutineDispatcher = Dispatchers.Unconfined,
        onProgress: () -> Unit = {},
        clock: () -> Long = { 0L },
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + io),
    ) = LibraryNotesFinder(
        scope = scope,
        probe = { request -> probe(request.item, request.password) },
        passwordFor = passwordFor,
        onProgress = onProgress,
        io = io,
        main = main,
        store = store,
        mayForget = mayForget,
        stampOf = stampOf,
        workers = workers,
        guard = guard,
        clock = clock,
    )

    private class FakeGuard(vararg killed: Pair<String, FileStamp>) : ProbeGuard {
        private var killed = killed.toList()
        val entered = java.util.Collections.synchronizedList(mutableListOf<String>())
        val open = java.util.concurrent.ConcurrentHashMap<Int, String>()

        override fun killed(): List<Pair<String, FileStamp>> = killed.also { killed = emptyList() }

        override fun enter(slot: Int, uri: String, stamp: FileStamp) {
            entered += uri
            open[slot] = uri
        }

        override fun exit(slot: Int) {
            open.remove(slot)
        }

        @Volatile var closed = false

        override fun close() {
            closed = true
        }
    }

    private class Queued : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()

        override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
            tasks += block
        }

        fun runAll() {
            while (true) (tasks.removeFirstOrNull() ?: return).run()
        }
    }

    private class FakeStore(vararg stored: NotesProbeEntry, private val missing: Set<String> = emptySet()) :
        NotesResultStore {
        val rows = stored.associateBy { it.uri }.toMutableMap()
        val saves = mutableListOf<List<NotesProbeEntry>>()
        var loads = 0

        override suspend fun load(): List<NotesProbeEntry> {
            loads++
            return rows.values.toList()
        }

        override suspend fun save(entries: List<NotesProbeEntry>) {
            kotlinx.coroutines.yield()
            synchronized(this) {
                saves += entries
                entries.forEach { rows[it.uri] = it }
            }
        }

        override suspend fun delete(uris: List<String>) {
            uris.forEach { rows.remove(it) }
        }

        override fun exists(uri: String) = uri !in missing
    }

    private fun stored(entry: ScannedPdfEntry, hasNotes: Boolean) =
        NotesProbeEntry(HomeItem.fromScan(entry).stableKey, entry.size, entry.lastModified, hasNotes)

    private fun hasNotesTitles(finder: LibraryNotesFinder, vararg entries: ScannedPdfEntry): List<String> {
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        runBlocking { finder.restore() }
        presentation.plan(emptyList(), index(*entries), emptyList())
        return titles(presentation.plan(emptyList(), index(*entries), emptyList()))
    }

    @Test fun storedResultsAreUsedWithoutProbingAgain() {
        val noted = scanned("noted")
        val plain = scanned("plain")
        var probes = 0
        val store = FakeStore(stored(noted, true), stored(plain, false))
        val finder = finder(probe = { _, _ ->
            probes++
            NotesProbe.Result(false, 1)
        }, store = store)
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        runBlocking {
            finder.restore()
            finder.restore()
        }

        val plan = presentation.plan(emptyList(), index(noted, plain), emptyList())

        assertEquals(listOf("noted"), titles(plan))
        assertEquals(listOf(HomeSection.ActiveFilter(LibraryFilter.HAS_NOTES)), plan.sections)
        assertEquals(0, probes)
        assertEquals(1, store.loads)
        assertTrue(store.saves.isEmpty())
    }

    @Test fun aStoredResultOfAChangedFileIsProbedAgainAndReplaced() {
        val book = scanned("book")
        val changed = book.copy(lastModified = 5_000)
        val store = FakeStore(stored(book, false))
        val finder = finder(probe = { _, _ -> NotesProbe.Result(true, 1) }, store = store)

        assertEquals(listOf("book"), hasNotesTitles(finder, changed))
        assertEquals(listOf(stored(changed, true)), store.rows.values.toList())
    }

    @Test fun probedFilesAreStoredButFailedProbesAreNot() {
        val noted = scanned("noted")
        val plain = scanned("plain")
        val broken = scanned("broken")
        val store = FakeStore()
        val finder = finder(probe = { item, _ ->
            if (item.title == "broken") null else NotesProbe.Result(item.title == "noted", 1)
        }, store = store)

        assertEquals(listOf("noted"), hasNotesTitles(finder, noted, plain, broken))
        assertEquals(setOf(stored(noted, true), stored(plain, false)), store.rows.values.toSet())
    }

    @Test fun aFileWithoutAModifiedTimeIsNotStored() {
        val undated = scanned("undated").copy(lastModified = 0)
        val store = FakeStore()
        val finder = finder(probe = { _, _ -> NotesProbe.Result(true, 1) }, store = store)

        assertEquals(listOf("undated"), hasNotesTitles(finder, undated))
        assertTrue(store.rows.isEmpty())
    }

    @Test fun aStoppedSearchStoresWhatItProbed() {
        val a = scanned("a")
        val b = scanned("b")
        val c = scanned("c")
        val store = FakeStore()
        lateinit var finder: LibraryNotesFinder
        finder = finder(probe = { item, _ ->
            if (item.title == "b") finder.stop()
            NotesProbe.Result(false, 1)
        }, store = store)
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)

        presentation(finder).plan(emptyList(), index(a, b, c), emptyList())

        assertEquals(setOf(stored(a, false), stored(b, false)), store.rows.values.toSet())
    }

    @Test fun storedResultsOfFilesThatAreGoneAreForgotten() {
        val kept = scanned("kept")
        val gone = scanned("gone")
        val store = FakeStore(stored(kept, true), stored(gone, true), missing = setOf(stored(gone, true).uri))
        val finder = finder(probe = { _, _ -> NotesProbe.Result(false, 1) }, store = store)

        runBlocking { finder.restore() }

        assertEquals(listOf(stored(kept, true)), store.rows.values.toList())
    }

    @Test fun aFileChangedOnDiskIsProbedAgainAtTheNextCheck() {
        val book = scanned("book")
        var onDisk = FileStamp(book.size, book.lastModified)
        var noted = false
        var probes = 0
        val store = FakeStore()
        val finder = finder(probe = { _, _ ->
            probes++
            NotesProbe.Result(noted, 1)
        }, store = store, stampOf = { onDisk })
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        presentation.plan(emptyList(), index(book), emptyList())
        assertEquals(emptyList<String>(), titles(presentation.plan(emptyList(), index(book), emptyList())))

        onDisk = FileStamp(book.size + 40, book.lastModified + 9_000)
        noted = true
        assertEquals(emptyList<String>(), titles(presentation.plan(emptyList(), index(book), emptyList())))
        assertEquals(1, probes)

        finder.recheck()
        presentation.plan(emptyList(), index(book), emptyList())

        assertEquals(listOf("book"), titles(presentation.plan(emptyList(), index(book), emptyList())))
        assertEquals(2, probes)
        assertEquals(
            listOf(NotesProbeEntry(HomeItem.fromScan(book).stableKey, book.size + 40, book.lastModified + 9_000, true)),
            store.rows.values.toList(),
        )
    }

    @Test fun anUnchangedFileIsNotProbedAgainAtTheNextCheck() {
        val book = scanned("book")
        var probes = 0
        var stamps = 0
        val finder = finder(probe = { _, _ ->
            probes++
            NotesProbe.Result(true, 1)
        }, stampOf = {
            stamps++
            FileStamp(it.sizeBytes, it.lastModified)
        })
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        presentation.plan(emptyList(), index(book), emptyList())
        presentation.plan(emptyList(), index(book), emptyList())
        assertEquals(1, stamps)

        finder.recheck()

        assertEquals(listOf("book"), titles(presentation.plan(emptyList(), index(book), emptyList())))
        assertEquals(1, probes)
        assertEquals(2, stamps)
    }

    @Test fun aStoredResultIsShownAtOnceAndCheckedAgainstTheFile() {
        val book = scanned("book")
        val store = FakeStore(stored(book, true))
        val finder = finder(
            probe = { _, _ -> NotesProbe.Result(false, 1) }, store = store,
            stampOf = { FileStamp(it.sizeBytes + 1, it.lastModified) },
        )
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        runBlocking { finder.restore() }

        val first = presentation.plan(emptyList(), index(book), emptyList())
        val second = presentation.plan(emptyList(), index(book), emptyList())

        assertEquals(listOf("book"), titles(first))
        assertEquals(listOf(HomeSection.ActiveFilter(LibraryFilter.HAS_NOTES)), first.sections)
        assertEquals(emptyList<String>(), titles(second))
        assertEquals(listOf(stored(book, false).copy(size = book.size + 1)), store.rows.values.toList())
    }

    @Test fun aFileTheProbeRulesOutIsStoredAsHavingNoNotes() {
        val small = scanned("small")
        val store = FakeStore()
        val finder = finder(probe = { _, _ -> NotesProbe.Result(false, 0, ruledOut = true) }, store = store)

        assertEquals(emptyList<String>(), hasNotesTitles(finder, small))
        assertEquals(listOf(stored(small, false)), store.rows.values.toList())
    }

    @Test fun severalWorkersProbeEveryFileOnce() {
        val entries = (1..40).map { scanned("book-$it") }
        val probed = java.util.concurrent.ConcurrentHashMap<String, Int>()
        val finder = finder(probe = { item, _ ->
            probed.merge(item.title, 1, Int::plus)
            NotesProbe.Result(item.title.endsWith("7"), 1)
        }, workers = 4)

        assertEquals(listOf("book-17", "book-27", "book-37", "book-7"), hasNotesTitles(finder, *entries.toTypedArray()))
        assertEquals(40, probed.size)
        assertTrue(probed.values.all { it == 1 })
    }

    @Test fun aFailedProbeIsTriedAgainAtTheNextCheck() {
        val locked = scanned("locked")
        var password: String? = null
        var probes = 0
        val store = FakeStore()
        val finder = finder(
            probe = { _, given ->
                probes++
                if (given == null) null else NotesProbe.Result(true, 1)
            },
            passwordFor = { password }, store = store,
        )
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        presentation.plan(listOf(opened(locked)), index(locked), emptyList())
        val before = presentation.plan(listOf(opened(locked)), index(locked), emptyList())
        assertEquals(emptyList<String>(), titles(before))
        assertEquals(listOf(HomeSection.ActiveFilter(LibraryFilter.HAS_NOTES)), before.sections.take(1))
        assertEquals(1, probes)
        assertTrue(store.rows.isEmpty())

        password = "secret"
        finder.recheck()
        presentation.plan(listOf(opened(locked)), index(locked), emptyList())

        assertEquals(listOf("locked"), titles(presentation.plan(listOf(opened(locked)), index(locked), emptyList())))
        assertEquals(1, store.rows.size)
    }

    @Test fun aFailedPasswordLookupCountsAsNoPassword() {
        val locked = scanned("locked")
        val finder = finder(probe = { _, _ -> null }, passwordFor = { throw IllegalStateException("database") })
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)

        presentation.plan(listOf(opened(locked)), index(locked), emptyList())

        assertEquals(emptyList<String>(), titles(presentation.plan(listOf(opened(locked)), index(locked), emptyList())))
    }

    @Test fun aBookWithNoFileStampIsProbedAgainWhenItsHashChanges() {
        val book = scanned("book")
        var noted = false
        var probes = 0
        val finder = finder(probe = { _, _ ->
            probes++
            NotesProbe.Result(noted, 1)
        }, stampOf = { FileStamp(0, 0, it.hash) })
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        val before = opened(book).copy(hash = "before-the-save")
        presentation.plan(listOf(before), index(book), emptyList())
        assertEquals(emptyList<String>(), titles(presentation.plan(listOf(before), index(book), emptyList())))
        assertEquals(1, probes)

        noted = true
        val after = before.copy(hash = "after-the-save")
        presentation.plan(listOf(after), index(book), emptyList())

        assertEquals(listOf("book"), titles(presentation.plan(listOf(after), index(book), emptyList())))
        assertEquals(2, probes)
    }

    @Test fun aProbeIsMarkedWhileItRunsAndClearedAfter() {
        val a = scanned("a")
        val guard = FakeGuard()
        val seenOpen = mutableListOf<Int>()
        val finder = finder(probe = { _, _ ->
            seenOpen += guard.open.size
            NotesProbe.Result(false, 1)
        }, guard = guard)
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)

        presentation(finder).plan(emptyList(), index(a), emptyList())

        assertEquals(listOf(HomeItem.fromScan(a).stableKey), guard.entered.toList())
        assertEquals(listOf(1), seenOpen)
        assertTrue(guard.open.isEmpty())
    }

    @Test fun aFileInFlightWhenTheAppDiedOnceIsProbedOnceMore() {
        val book = scanned("book")
        val killed = stored(book, false)
        val store = FakeStore()
        var probes = 0
        val finder = finder(probe = { _, _ ->
            probes++
            NotesProbe.Result(true, 1)
        }, store = store, guard = FakeGuard(killed.uri to FileStamp(killed.size, killed.lastModified)))

        assertEquals(listOf("book"), hasNotesTitles(finder, book))
        assertEquals(1, probes)
        assertEquals(listOf(stored(book, true)), store.rows.values.toList())
    }

    @Test fun aFileInFlightWhenTheAppDiedTwiceIsNotProbedAgain() {
        val book = scanned("book")
        val plain = scanned("plain")
        val once = stored(book, false).copy(crashes = 1)
        val store = FakeStore(once)
        val probed = mutableListOf<String>()
        val finder = finder(probe = { item, _ ->
            probed += item.title
            NotesProbe.Result(true, 1)
        }, store = store, guard = FakeGuard(once.uri to FileStamp(once.size, once.lastModified)))

        assertEquals(listOf("plain"), hasNotesTitles(finder, book, plain))
        assertEquals(listOf("plain"), probed)
        assertEquals(2, store.rows.getValue(once.uri).crashes)

        val changed = book.copy(lastModified = 9_000)
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        presentation.plan(emptyList(), index(changed, plain), emptyList())
        assertEquals(listOf("book", "plain"), titles(presentation.plan(emptyList(), index(changed, plain), emptyList())))
    }

    @Test fun theDeathLimitHoldsForABookStampedByItsHashUntilTheHashChanges() {
        val book = scanned("book")
        val plain = scanned("plain")
        val key = HomeItem.fromScan(book).stableKey
        val stamp = FileStamp.ofHash(book.size, book.hash!!)
        val once = NotesProbeEntry(key, stamp.size, stamp.lastModified, hasNotes = false, crashes = 1)
        val store = FakeStore(once)
        val probed = mutableListOf<String>()
        val finder = finder(
            probe = { item, _ ->
                probed += item.title
                NotesProbe.Result(true, 1)
            },
            store = store, guard = FakeGuard(key to stamp),
            stampOf = { FileStamp.ofHash(it.sizeBytes, it.hash) },
        )

        assertEquals(listOf("plain"), hasNotesTitles(finder, book, plain))
        assertEquals(listOf("plain"), probed)
        assertEquals(2, store.rows.getValue(key).crashes)
        assertEquals(stamp.lastModified, store.rows.getValue(key).lastModified)

        val replaced = book.copy(hash = "hash-of-the-replaced-book")
        finder.recheck()
        val presentation = presentation(finder)
        presentation.plan(emptyList(), index(replaced, plain), emptyList())
        assertEquals(listOf("book", "plain"), titles(presentation.plan(emptyList(), index(replaced, plain), emptyList())))
        assertEquals(listOf("plain", "book"), probed)
    }

    @Test fun aBookStampedByItsHashIsProbedOnceMoreAfterOneDeath() {
        val book = scanned("book")
        val key = HomeItem.fromScan(book).stableKey
        val probed = mutableListOf<String>()
        val finder = finder(
            probe = { item, _ ->
                probed += item.title
                NotesProbe.Result(true, 1)
            },
            store = FakeStore(), guard = FakeGuard(key to FileStamp.ofHash(book.size, book.hash!!)),
            stampOf = { FileStamp.ofHash(it.sizeBytes, it.hash) },
        )

        assertEquals(listOf("book"), hasNotesTitles(finder, book))
        assertEquals(listOf("book"), probed)
    }

    @Test fun aStampMadeFromAHashIsNeverAModifiedTimeAndDiffersByHash() {
        val first = FileStamp.ofHash(0, "h2aaaa")
        assertTrue(first.lastModified < 0)
        assertEquals(first, FileStamp.ofHash(0, "h2aaaa"))
        assertTrue(first != FileStamp.ofHash(0, "h2aaab"))
        assertTrue(FileStamp.ofHash(0, "").lastModified < 0)
    }

    @Test fun aPausedSearchProbesNothingUntilItIsResumed() {
        val book = scanned("book")
        var probes = 0
        val finder = finder(probe = { _, _ ->
            probes++
            NotesProbe.Result(true, 1)
        })
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        finder.pause()
        presentation.plan(emptyList(), index(book), emptyList())
        assertEquals(0, probes)

        finder.resume()
        presentation.plan(emptyList(), index(book), emptyList())

        assertEquals(listOf("book"), titles(presentation.plan(emptyList(), index(book), emptyList())))
        assertEquals(1, probes)
    }

    @Test fun aSearchStoppedBeforeItsWorkerStartedLeavesTheWorkerFree() {
        val book = scanned("book")
        var probes = 0
        val queued = Queued()
        val finder = finder(probe = { _, _ ->
            probes++
            NotesProbe.Result(true, 1)
        }, io = queued)
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        presentation.plan(emptyList(), index(book), emptyList())
        finder.pause()
        queued.runAll()
        assertEquals(0, probes)

        finder.resume()
        presentation.plan(emptyList(), index(book), emptyList())
        queued.runAll()

        assertEquals(1, probes)
        assertEquals(listOf("book"), titles(presentation.plan(emptyList(), index(book), emptyList())))
    }

    @Test fun aSearchStartedAfterItsOwnerIsGoneStartsNoWorker() {
        val book = scanned("book")
        var probes = 0
        val queued = Queued()
        val scope = CoroutineScope(SupervisorJob() + queued)
        val finder = finder(probe = { _, _ ->
            probes++
            NotesProbe.Result(true, 1)
        }, io = queued, scope = scope)
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        presentation.plan(emptyList(), index(book), emptyList())
        scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
        queued.runAll()

        presentation.plan(emptyList(), index(book), emptyList())
        queued.runAll()

        assertEquals(0, probes)
    }

    @Test fun theProbeMarksAreClosedOnceTheOwnerIsGoneAndItsWorkersAreDone() {
        val book = scanned("book")
        val guard = FakeGuard()
        val queued = Queued()
        val scope = CoroutineScope(SupervisorJob() + queued)
        val finder = finder(probe = { _, _ -> NotesProbe.Result(true, 1) }, guard = guard, io = queued, scope = scope)
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        presentation(finder).plan(emptyList(), index(book), emptyList())

        scope.coroutineContext[kotlinx.coroutines.Job]!!.cancel()
        assertEquals(false, guard.closed)

        queued.runAll()
        assertEquals(true, guard.closed)
        assertTrue(guard.open.isEmpty())
    }

    @Test fun aFileThatCrashedTheScanWorkerAfterItChangedKeepsItsStoredAnswerAndIsNotProbed() {
        val book = scanned("book")
        val probed = mutableListOf<String>()
        val finder = finder(probe = { item, _ ->
            probed += item.title
            NotesProbe.Result(true, 1)
        })
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        presentation.plan(emptyList(), index(book), emptyList())
        assertEquals(listOf("book"), probed)

        val crashing = book.copy(
            lastModified = 9_000,
            metadataState = ScannedPdfMetadataState.FAILED, metadataFailure = ScannedPdfMetadataFailure.WORKER_CRASH,
        )
        finder.recheck()
        presentation.plan(emptyList(), index(crashing), emptyList())
        val plan = presentation.plan(emptyList(), index(crashing), emptyList())

        assertEquals(listOf("book"), probed)
        assertEquals(listOf("book"), titles(plan))
    }

    @Test fun aProbeCutShortByAStopIsNotCountedAsChecked() {
        val book = scanned("book")
        var probes = 0
        val queued = Queued()
        lateinit var finder: LibraryNotesFinder
        finder = finder(probe = { _, _ ->
            probes++
            if (probes == 1) {
                finder.stop()
                null
            } else {
                NotesProbe.Result(true, 1)
            }
        }, io = queued)
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        presentation.plan(emptyList(), index(book), emptyList())
        queued.runAll()
        assertEquals(1, probes)

        presentation.plan(emptyList(), index(book), emptyList())
        queued.runAll()

        assertEquals(2, probes)
        assertEquals(listOf("book"), titles(presentation.plan(emptyList(), index(book), emptyList())))
    }

    @Test fun aFileThatCrashedTheScanWorkerIsNotProbed() {
        val crashing = scanned("crashing").copy(
            metadataState = ScannedPdfMetadataState.FAILED, metadataFailure = ScannedPdfMetadataFailure.WORKER_CRASH,
        )
        val fine = scanned("fine")
        val probed = mutableListOf<String>()
        val finder = finder(probe = { item, _ ->
            probed += item.title
            NotesProbe.Result(true, 1)
        })
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)
        presentation.plan(emptyList(), index(crashing, fine), emptyList())

        val plan = presentation.plan(emptyList(), index(crashing, fine), emptyList())

        assertEquals(listOf("fine"), titles(plan))
        assertEquals(listOf("fine"), probed)
        assertEquals(listOf(HomeSection.ActiveFilter(LibraryFilter.HAS_NOTES)), plan.sections)
    }

    @Test fun fourWorkersProbeSideBySideAndEachFileOnce() {
        val entries = (1..40).map { scanned("book-$it") }
        val items = entries.map { HomeItem.fromScan(it) }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        val mainThread = java.util.concurrent.Executors.newSingleThreadExecutor()
        val together = java.util.concurrent.CyclicBarrier(4)
        val probed = java.util.concurrent.ConcurrentHashMap<String, Int>()
        val guard = FakeGuard()
        val done = java.util.concurrent.CountDownLatch(1)
        val store = FakeStore()
        try {
            val finder = finder(
                probe = { item, _ ->
                    together.await(10, java.util.concurrent.TimeUnit.SECONDS)
                    probed.merge(item.title, 1, Int::plus)
                    NotesProbe.Result(item.title.endsWith("7"), 1)
                },
                store = store, workers = 4, guard = guard,
                io = pool.asCoroutineDispatcher(), main = mainThread.asCoroutineDispatcher(),
                onProgress = { done.countDown() },
            )

            finder.search(items)

            assertTrue(done.await(20, java.util.concurrent.TimeUnit.SECONDS))
            val state = finder.search(items)
            assertEquals(40, state.checked)
            assertEquals(4, state.withNotes.size)
            assertEquals(40, probed.size)
            assertTrue(probed.values.all { it == 1 })
            assertEquals(40, guard.entered.size)
            assertEquals(40, store.rows.size)
        } finally {
            pool.shutdownNow()
            mainThread.shutdownNow()
        }
    }

    @Test fun stoppingFromAnotherThreadEndsTheSearchAndStoresWhatWasProbed() {
        val entries = (1..12).map { scanned("book-$it") }
        val items = entries.map { HomeItem.fromScan(it) }
        val quick = setOf(items[0].title, items[1].title)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        val mainThread = java.util.concurrent.Executors.newSingleThreadExecutor()
        val blocked = java.util.concurrent.CountDownLatch(2)
        val release = java.util.concurrent.CountDownLatch(1)
        val started = java.util.Collections.synchronizedList(mutableListOf<String>())
        val store = FakeStore()
        try {
            val finder = finder(
                probe = { item, _ ->
                    started += item.title
                    if (item.title !in quick) {
                        blocked.countDown()
                        release.await(10, java.util.concurrent.TimeUnit.SECONDS)
                    }
                    NotesProbe.Result(false, 1)
                },
                store = store, workers = 2,
                io = pool.asCoroutineDispatcher(), main = mainThread.asCoroutineDispatcher(),
            )
            finder.search(items)
            assertTrue(blocked.await(10, java.util.concurrent.TimeUnit.SECONDS))

            finder.stop()
            release.countDown()

            val deadline = System.nanoTime() + 10_000_000_000L
            while (synchronized(store) { store.rows.size } < 4 && System.nanoTime() < deadline) Thread.sleep(10)
            Thread.sleep(100)
            assertEquals(4, started.size)
            assertEquals(started.toSet(), synchronized(store) { store.rows.values.map { row -> items.first { it.stableKey == row.uri }.title }.toSet() })
        } finally {
            release.countDown()
            pool.shutdownNow()
            mainThread.shutdownNow()
        }
    }

    @Test fun aSlowCheckOfStoredResultsShowsItsOwnProgressAndAQuickOneDoesNot() {
        val entries = (1..3).map { scanned("book-$it") }
        val items = entries.map { HomeItem.fromScan(it) }
        val index = index(*entries.toTypedArray())
        val pool = java.util.concurrent.Executors.newFixedThreadPool(1)
        val mainThread = java.util.concurrent.Executors.newSingleThreadExecutor()
        val reading = java.util.concurrent.Semaphore(0)
        val release = java.util.concurrent.Semaphore(0)
        val redrawn = java.util.concurrent.Semaphore(0)
        val redraws = java.util.concurrent.CopyOnWriteArrayList<List<HomeSection>>()
        val now = java.util.concurrent.atomic.AtomicLong(1_000)
        val store = FakeStore(*entries.map { stored(it, true) }.toTypedArray())
        lateinit var presentation: LibraryPresentation
        try {
            val finder = finder(
                probe = { _, _ -> NotesProbe.Result(true, 1) }, store = store,
                stampOf = {
                    reading.release()
                    release.tryAcquire(10, java.util.concurrent.TimeUnit.SECONDS)
                    FileStamp(it.sizeBytes, it.lastModified)
                },
                io = pool.asCoroutineDispatcher(), main = mainThread.asCoroutineDispatcher(),
                onProgress = {
                    redraws += presentation.plan(emptyList(), index, emptyList()).sections
                    redrawn.release()
                },
                clock = { now.get() },
            )
            pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
            presentation = presentation(finder)
            runBlocking { finder.restore() }
            val quiet = listOf(HomeSection.ActiveFilter(LibraryFilter.HAS_NOTES))

            val atOnce = presentation.plan(emptyList(), index, emptyList())
            assertTrue(reading.tryAcquire(10, java.util.concurrent.TimeUnit.SECONDS))
            now.set(1_299)
            val early = presentation.plan(emptyList(), index, emptyList())
            now.set(1_300)
            val late = presentation.plan(emptyList(), index, emptyList())
            release.release()
            assertTrue(redrawn.tryAcquire(10, java.util.concurrent.TimeUnit.SECONDS))
            release.release(10)
            assertTrue(redrawn.tryAcquire(10, java.util.concurrent.TimeUnit.SECONDS))
            val after = presentation.plan(emptyList(), index, emptyList())

            assertEquals(quiet, atOnce.sections)
            assertEquals(quiet, early.sections)
            assertEquals(
                quiet + HomeSection.ScanProgressRow(ScanProgress.FindingNotes(0, 3)), late.sections,
            )
            assertEquals(3, late.items.size)
            assertEquals(
                listOf(quiet + HomeSection.ScanProgressRow(ScanProgress.FindingNotes(1, 3)), quiet),
                redraws.toList(),
            )
            assertEquals(quiet, after.sections)
            assertEquals(3, finder.search(items).checked)
        } finally {
            release.release(10)
            pool.shutdownNow()
            mainThread.shutdownNow()
        }
    }

    @Test fun aQuickCheckOfStoredResultsRedrawsOnceWhenItEnds() {
        val entries = (1..3).map { scanned("book-$it") }
        val index = index(*entries.toTypedArray())
        val pool = java.util.concurrent.Executors.newFixedThreadPool(1)
        val mainThread = java.util.concurrent.Executors.newSingleThreadExecutor()
        val redrawn = java.util.concurrent.Semaphore(0)
        val store = FakeStore(*entries.map { stored(it, true) }.toTypedArray())
        try {
            val finder = finder(
                probe = { _, _ -> NotesProbe.Result(true, 1) }, store = store,
                io = pool.asCoroutineDispatcher(), main = mainThread.asCoroutineDispatcher(),
                onProgress = { redrawn.release() }, clock = { 1_000L },
            )
            pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
            val presentation = presentation(finder)
            runBlocking { finder.restore() }

            presentation.plan(emptyList(), index, emptyList())

            assertTrue(redrawn.tryAcquire(10, java.util.concurrent.TimeUnit.SECONDS))
            runBlocking(mainThread.asCoroutineDispatcher()) { }
            assertEquals(0, redrawn.availablePermits())
        } finally {
            pool.shutdownNow()
            mainThread.shutdownNow()
        }
    }

    @Test fun newWorkIsTakenWhileAnotherWorkerIsStillInsideAFile() {
        val entries = (1..6).map { scanned("book-$it") }
        val items = entries.map { HomeItem.fromScan(it) }
        val slow = items[0].title
        val pool = java.util.concurrent.Executors.newFixedThreadPool(2)
        val mainThread = java.util.concurrent.Executors.newSingleThreadExecutor()
        val inside = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val probed = java.util.concurrent.ConcurrentHashMap<String, Int>()
        fun waitFor(count: Int): Boolean {
            val deadline = System.nanoTime() + 10_000_000_000L
            while (probed.size < count && System.nanoTime() < deadline) Thread.sleep(5)
            return probed.size >= count
        }
        try {
            val finder = finder(
                probe = { item, _ ->
                    if (item.title == slow) {
                        inside.countDown()
                        release.await(20, java.util.concurrent.TimeUnit.SECONDS)
                    }
                    probed.merge(item.title, 1, Int::plus)
                    NotesProbe.Result(false, 1)
                },
                workers = 2,
                io = pool.asCoroutineDispatcher(), main = mainThread.asCoroutineDispatcher(),
            )

            finder.search(items.take(2))
            assertTrue(inside.await(10, java.util.concurrent.TimeUnit.SECONDS))
            assertTrue(waitFor(1))
            finder.search(items)

            assertTrue("the other worker waited for the slow file", waitFor(5))
            assertTrue(slow !in probed.keys)
            release.countDown()
            assertTrue(waitFor(6))
            assertTrue(probed.values.all { it == 1 })
        } finally {
            release.countDown()
            pool.shutdownNow()
            mainThread.shutdownNow()
        }
    }

    @Test fun storedResultsAreKeptWhileStorageCannotBeRead() {
        val unreachable = scanned("unreachable")
        val store = FakeStore(stored(unreachable, true), missing = setOf(stored(unreachable, true).uri))
        val finder = finder(probe = { _, _ -> NotesProbe.Result(false, 1) }, store = store, mayForget = { false })

        runBlocking { finder.restore() }

        assertEquals(listOf(stored(unreachable, true)), store.rows.values.toList())
    }

    @Test fun aRecordThatFailsToOpenIsProbedAgainWithItsPassword() {
        val locked = scanned("locked")
        val passwords = mutableListOf<String?>()
        val finder = finder(
            probe = { _, password ->
                passwords += password
                if (password == null) null else NotesProbe.Result(true, 1)
            },
            passwordFor = { hash -> "secret-for-$hash" },
        )
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)
        val presentation = presentation(finder)

        presentation.plan(listOf(opened(locked)), index(locked), emptyList())
        val plan = presentation.plan(listOf(opened(locked)), index(locked), emptyList())

        assertEquals(listOf(null, "secret-for-hash-locked"), passwords)
        assertEquals(listOf("locked"), titles(plan))
    }

    @Test fun passwordsAreOnlyLookedUpForRecordsThatFailToOpen() {
        val open = scanned("open")
        val locked = scanned("locked")
        val neverOpened = scanned("never-opened")
        val lookedUp = mutableListOf<String>()
        val finder = finder(
            probe = { item, password -> if (item.title == "open" || password != null) NotesProbe.Result(false, 1) else null },
            passwordFor = { hash ->
                lookedUp += hash
                null
            },
        )
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)

        presentation(finder).plan(listOf(opened(open), opened(locked)), index(open, locked, neverOpened), emptyList())

        assertEquals(listOf("hash-locked"), lookedUp)
    }

    @Test fun openedFilesAreProbedBeforeFilesNeverOpened() {
        val a = scanned("a")
        val b = scanned("b")
        val c = scanned("c")
        val d = scanned("d")
        val probed = mutableListOf<String>()
        val finder = finder(probe = { item, _ ->
            probed += item.title
            NotesProbe.Result(false, 1)
        })
        pref.setLibraryFilter(LibraryFilter.HAS_NOTES)

        presentation(finder).plan(listOf(opened(b), opened(d)), index(a, b, c, d), emptyList())

        assertEquals(listOf("b", "d", "a", "c"), probed)
    }
}
