package io.github.pwpp08.notes.reading

import android.util.Log
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.StrokeInput
import io.github.pwpp08.notes.data.InkSource
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.data.typedIn
import io.github.pwpp08.notes.pdf.searchable
import io.github.pwpp08.notes.scan.InkedWord
import io.github.pwpp08.notes.scan.Track
import io.github.pwpp08.notes.scan.copied
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Trace
import io.github.pwpp08.notes.ui.page.turned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The handwriting on a page. Lines are in reading order and measured like the ink of that page. */
class PageWords(val pageId: String, val revision: Long, val lines: List<ReadLine>, val language: String = "")

/** Where some words were found. */
class NoteFind(val docId: String, val pageId: String, val boxes: List<Bounds>, val line: String) {
    val area get() = boxes.reduce(Bounds::plus)
}

/** How it stands with reading a language. */
enum class Getting { Ready, Underway, Failed }

/**
 * Reads handwriting in the background and answers what is written where. It looks at a page once
 * the pen has rested for a moment, and only reads the lines that changed.
 */
class Readings(
    private val dao: ReadingDao,
    private val source: InkSource,
    private val ink: InkStore,
    private val recogniser: Recogniser,
    private val scope: CoroutineScope,
    /** How long the pen has to be away before a page is read, in milliseconds. */
    private val rest: Long = 2_500,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _settled = MutableSharedFlow<String>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** The id of each document whose text has changed and come to rest. */
    val settled: SharedFlow<String> = _settled.asSharedFlow()

    private val _languages = MutableStateFlow<Map<Language, Getting>>(emptyMap())

    /** Which languages have been asked for, and whether they are here. */
    val languages: StateFlow<Map<Language, Getting>> = _languages.asStateFlow()

    private val waiting = HashMap<String, Job>()
    private val one = Mutex()

    /** Lines that were read lately, so that being interrupted by more writing loses nothing. */
    private val known = object : LinkedHashMap<String, List<String>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<String>>) = size > 2_000
    }

    fun start() {
        scope.launch { ink.saved.collect { look(it) } }
        scope.launch { ink.arrived.drop(1).collect { lookAtAll() } }
        scope.launch {
            // The app opens first.
            delay(2 * rest)
            lookAtAll()
        }
    }

    /** Looks at a document again after a rest, whether it was changed or its language was. */
    fun look(docId: String) = synchronized(waiting) {
        waiting.remove(docId)?.cancel()
        waiting[docId] = scope.launch(Dispatchers.Default) {
            delay(rest)
            guarded { one.withLock { readDoc(docId) } }
        }
    }

    private fun lookAtAll() {
        scope.launch(Dispatchers.Default) {
            guarded {
                val docs = source.docs()
                for (gone in dao.docs() - docs.toSet()) one.withLock { for (page in dao.pages(gone)) dao.drop(page.pageId) }
                for (doc in docs) one.withLock { readDoc(doc) }
            }
        }
    }

    private suspend fun guarded(block: suspend () -> Unit) = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Notes work without this; the next stroke tries again.
        Log.w("Readings", "Handwriting could not be read", e)
    }

    private suspend fun readDoc(docId: String) {
        ink.finishWriting()
        val preferred = Language.preferred
        val readyLangs = Language.entries.filter { recogniser.ready(it) }
        for (lang in readyLangs) _languages.update { it + (lang to Getting.Ready) }
        if (preferred !in readyLangs) fetch(preferred)
        val before = dao.pages(docId).associateBy { it.pageId }
        val stamps = source.stamps(docId)
        for (gone in before.keys - stamps.map { it.pageId }.toSet()) dao.drop(gone)
        val readyTags = readyLangs.map { it.tag }.toSet()
        val stale = stamps.filter { s -> before[s.pageId].let { if (it == null) s.strokes > 0 else it.stamp != s.stamp || it.language !in readyTags } }
        var changed = before.size > stamps.size
        if (stale.isNotEmpty() && readyLangs.isNotEmpty()) for (stamp in stale) {
            val old = before[stamp.pageId]
            val (detected, lines) = readPageAuto(stamp.pageId, readyLangs, preferred)
            val same = old != null && readLines(old.lines).map { it.text } == lines.map { it.text }
            dao.put(PageRow(stamp.pageId, docId, stamp.stamp, detected.tag, if (same) old.revision else now(), haystack(lines), lines.toJson()))
            if (!same) changed = true
        }
        if (changed) _settled.tryEmit(docId)
    }

    private suspend fun readPageAuto(pageId: String, readyLangs: List<Language>, preferred: Language): Pair<Language, List<ReadLine>> {
        val rows = source.pen(pageId, StrokeKind.Pen)
        val placeOf = rows.associate { it.id to it.place }
        // What is on a sticky note is no part of the lines on the page under it.
        val inkLines = rows.groupBy { it.onItem }.values.flatMap { on -> linesOf(on.mapNotNull(::scrap)) }
        if (inkLines.isEmpty()) return (if (preferred in readyLangs) preferred else readyLangs.first()) to emptyList()
        val chosen = if (readyLangs.size == 1) {
            readyLangs.first()
        } else {
            val sample = inkLines.take(4)
            val candidates = readyLangs.associateWith { lang ->
                sample.mapNotNull { line ->
                    val key = lang.tag + line.scraps.joinToString("") { it.id + placeOf.getValue(it.id).hashCode() }
                    (synchronized(known) { known[key] }
                        ?: recogniser.read(line, lang, "").also { synchronized(known) { known[key] = it } }).firstOrNull()
                }
            }
            detectBestLanguage(candidates, if (preferred in readyLangs) preferred else readyLangs.first())
        }
        var before = ""
        val lines = inkLines.mapNotNull { line ->
            val key = chosen.tag + line.scraps.joinToString("") { it.id + placeOf.getValue(it.id).hashCode() }
            val guesses = synchronized(known) { known[key] }
                ?: recogniser.read(line, chosen, before).also { synchronized(known) { known[key] = it } }
            if (guesses.isEmpty()) return@mapNotNull null
            before = guesses[0]
            ReadLine(guesses, line.clumps)
        }
        return chosen to lines
    }

    /** Whether [language] can be read. If not, it is fetched, and everything waiting for it is read then. */
    private suspend fun ready(language: Language): Boolean {
        if (recogniser.ready(language)) {
            _languages.update { it + (language to Getting.Ready) }
            return true
        }
        fetch(language)
        return false
    }

    private fun fetch(language: Language) {
        while (true) {
            val now = _languages.value
            if (now[language] == Getting.Underway) return
            if (_languages.compareAndSet(now, now + (language to Getting.Underway))) break
        }
        scope.launch {
            val how = try {
                recogniser.prepare(language)
                Getting.Ready
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Readings", "${language.label} could not be downloaded", e)
                Getting.Failed
            }
            _languages.update { it + (language to how) }
            if (how == Getting.Ready) lookAtAll()
        }
    }

    /** All handwriting of a document, page by page. Pages that have none, or were not read yet, are left out. */
    suspend fun textOf(docId: String): List<PageWords> {
        val rows = dao.pages(docId).associateBy { it.pageId }
        return withContext(Dispatchers.Default) {
            source.stamps(docId).mapNotNull { rows[it.pageId] }.map { PageWords(it.pageId, it.revision, readLines(it.lines), it.language) }.filter { it.lines.isNotEmpty() }
        }
    }

    /** Recognizes the selected [scraps] directly, independent of cached page rows, using auto language detection. */
    suspend fun readSelection(scraps: List<Scrap>): List<ReadLine> = withContext(Dispatchers.Default) {
        if (scraps.isEmpty()) return@withContext emptyList()
        val preferred = Language.preferred
        val readyLangs = Language.entries.filter { recogniser.ready(it) }
        for (lang in readyLangs) _languages.update { it + (lang to Getting.Ready) }
        if (preferred !in readyLangs) fetch(preferred)
        if (readyLangs.isEmpty()) return@withContext emptyList()
        val inkLines = linesOf(scraps)
        if (inkLines.isEmpty()) return@withContext emptyList()
        val chosen = if (readyLangs.size == 1) {
            readyLangs.first()
        } else {
            val sample = inkLines.take(4)
            val candidates = readyLangs.associateWith { lang ->
                sample.mapNotNull { line -> recogniser.read(line, lang, "").firstOrNull() }
            }
            detectBestLanguage(candidates, if (preferred in readyLangs) preferred else readyLangs.first())
        }
        var before = ""
        inkLines.mapNotNull { line ->
            val guesses = recogniser.read(line, chosen, before)
            if (guesses.isEmpty()) return@mapNotNull null
            before = guesses[0]
            ReadLine(guesses, line.clumps)
        }
    }

    /**
     * What one line of a calculation says, at once: digits read the same in every language, so
     * only one model is asked. Null while none is here.
     */
    suspend fun readMath(line: InkLine): String? {
        val language = listOf(Language.English, Language.preferred).plus(Language.entries).firstOrNull { recogniser.ready(it) }
        if (language == null) {
            fetch(Language.preferred)
            return null
        }
        // Powers are told by where they stand, so each stretch between them is read by itself.
        val out = StringBuilder()
        for (part in atPowers(line.scraps)) {
            val guesses = recogniser.read(InkLine(part.scraps), language, "")
            out.append(if (part.raised) "^" + (guesses.firstNotNullOfOrNull(::powerOf) ?: return "") else guesses.firstOrNull { saysAll(it, part.scraps) } ?: return "")
        }
        return out.toString()
    }

    /** Where [typed] was typed on a page or in a table there. */
    private suspend fun inTyped(typed: String, docId: String?): List<NoteFind> {
        val wanted = spellings(typed).firstOrNull() ?: return emptyList()
        return source.typed().filter { docId == null || it.docId == docId }.mapNotNull { row ->
            // Words can run on in the next line.
            val lines = typedIn(row.data)
            val line = lines.find { wanted in searchable(it) } ?: lines.firstOrNull()?.takeIf { wanted in searchable(lines.joinToString(" ")) } ?: return@mapNotNull null
            NoteFind(row.docId, row.pageId, listOf(Bounds(row.x, row.y, row.x + row.width, row.y + row.height).turned(row.turn)), line)
        }
    }

    /** Where [typed] was written, by hand or with a keyboard, in no order of documents. Within one only when [docId] is given. */
    suspend fun search(typed: String, docId: String? = null): List<NoteFind> = withContext(Dispatchers.Default) {
        val mixups = mixups()
        val wanted = spellings(typed, mixups)
        val rows = wanted.flatMap { dao.with(it) }.distinctBy { it.pageId }.filter { docId == null || it.docId == docId }
        rows.flatMap { row -> find(readLines(row.lines), wanted).map { NoteFind(row.docId, row.pageId, it.boxes, it.line) } } + inTyped(typed, docId)
    }

    /**
     * Lines of words this person wrote with the pen, with their ink, the newest first: from their notes
     * and from the handwriting test. Ink that was traced off paper is left out, since it may be anybody's.
     */
    suspend fun written(most: Int = 3_000): List<List<InkedWord>> = withContext(Dispatchers.Default) {
        val out = ArrayList<List<InkedWord>>()
        for (sample in dao.samples().takeLast(60)) out += copied(sample.meant, linesOf(inkFrom(sample.ink)))
        var words = 0
        for (row in dao.latest(400)) {
            if (words >= most) break
            val tracks = source.pen(row.pageId, StrokeKind.Pen).mapNotNull { r -> trackOf(r)?.let { r.id to it } }.toMap()
            for (line in readLines(row.lines)) {
                // Where two words hang together, nobody knows which ink is whose.
                val shared = line.words.flatMap { it.strokes }.groupingBy { it }.eachCount()
                val own = line.words.filter { w -> w.strokes.isNotEmpty() && w.strokes.all { it in tracks && shared[it] == 1 } }
                if (own.isEmpty()) continue
                out += own.map { w -> InkedWord(w.text, w.strokes.map(tracks::getValue)) }
                words += own.size
            }
        }
        out
    }

    /** Reads lines that were traced off paper. Empty when the language is not here yet; it is fetched then. */
    suspend fun read(lines: List<InkLine>, language: Language): List<String?> {
        if (!ready(language)) return emptyList()
        var before = ""
        return lines.map { line -> recogniser.read(line, language, before).firstOrNull()?.also { before = it } }
    }

    private fun trackOf(row: StrokeRow): Track? {
        val trace = Trace.of(row)
        if (trace.points.isEmpty() || trace.inputs.getToolType() == InputToolType.UNKNOWN) return null
        val at = StrokeInput()
        val pressure = if (!trace.inputs.hasPressure()) null else FloatArray(trace.inputs.size) { trace.inputs.populate(it, at); at.pressure }
        return Track(trace.points, pressure).moved { x, y -> row.place.x(x, y) to row.place.y(x, y) }
    }

    // The handwriting test

    /** Letters the samples show to be mixed up, which search makes up for. */
    private suspend fun mixups(): List<Mixup> = mixups ?: dao.samples().flatMap { score(it.meant, listOf(it.read)).mixups }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(12).map { it.key }.also { mixups = it }

    @Volatile private var mixups: List<Mixup>? = null

    /** Gets a language for the test, which has no document. */
    suspend fun want(language: Language) = ready(language)

    /** Reads a sentence that was copied by hand. The pen strokes are kept with it. */
    suspend fun test(meant: String, language: Language, rows: List<StrokeRow>): Score = withContext(Dispatchers.Default) {
        val scraps = rows.mapNotNull(::scrap)
        var before = ""
        val lines = linesOf(scraps).map { line -> recogniser.read(line, language, before).also { before = it.firstOrNull().orEmpty() } }
        val guesses = List(lines.maxOfOrNull { it.size } ?: 0) { i -> lines.joinToString(" ") { it.getOrNull(i) ?: it.firstOrNull().orEmpty() } }
        dao.put(Sample(newId(), language.tag, meant, guesses.firstOrNull().orEmpty(), scraps.inkJson(), now()))
        mixups = null
        score(meant, guesses)
    }

    private fun scrap(row: StrokeRow): Scrap? {
        val p = Trace.of(row).points
        if (p.isEmpty()) return null
        return Scrap(row.id, row.z, FloatArray(p.size) { if (it % 2 == 0) row.place.x(p[it], p[it + 1]) else row.place.y(p[it - 1], p[it]) })
    }
}
