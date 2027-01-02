package io.github.pwpp08.notes.reading

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.tray
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.InputStream
import kotlin.math.abs

/** On-device spelling checker for recognized handwritten words, with the dictionaries that come with the app. */
object InkSpellcheck {
    private val hungarianChars = setOf('á', 'é', 'í', 'ó', 'ö', 'ő', 'ú', 'ü', 'ű')

    @Volatile private var dictionaries: Map<Language, Dictionary> = emptyMap()

    /** Reads the dictionaries, once. It takes a moment, so not on the main thread. */
    @Synchronized
    fun load(open: (String) -> InputStream) {
        if (dictionaries.isNotEmpty()) return
        fun <T> lines(name: String, use: (Sequence<String>) -> T) = open("dictionaries/$name").bufferedReader().useLines(use)
        dictionaries = Language.entries.associateWith { language ->
            // English takes both spellings. Each .dic file starts with a count, which is no word.
            val words = if (language == Language.English) listOf("en", "en-gb") else listOf(language.tag)
            lines("${language.tag}.aff") { aff ->
                Dictionary(aff, words.flatMap { tag -> lines("$tag.dic") { it.drop(1).toList() } }.asSequence())
            }
        }
    }

    fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(cur, 0, prev, 0, prev.size)
        }
        return prev[b.length]
    }

    /** Whether [word] is spelled right in either language, or was ignored. */
    fun isKnown(word: String, ignored: Set<String> = emptySet()): Boolean {
        val clean = word.trim { !it.isLetter() }
        if (clean.isEmpty()) return true
        val lower = clean.lowercase()
        return lower in ignored || dictionaries.values.any { it.has(lower) }
    }

    /**
     * Up to 3 spelling suggestions if [word] looks misspelled, or empty if it is right or not
     * checked: short words, numbers and anything else with more than letters in it.
     */
    fun suggest(word: String, ignored: Set<String> = emptySet(), language: String = ""): List<String> {
        if (word.any { it.isDigit() }) return emptyList()
        val clean = word.trim { !it.isLetter() }
        if (clean.length < 4 || clean.any { !it.isLetter() } || clean.all { it.isUpperCase() }) return emptyList()
        if (isKnown(clean, ignored)) return emptyList()
        val lower = clean.lowercase()
        val hungarian = language.startsWith("hu") || lower.any { it in hungarianChars }
        val near = dictionaries[if (hungarian) Language.Hungarian else Language.English]?.near(lower).orEmpty()
        return if (clean.first().isUpperCase()) near.map { it.replaceFirstChar(Char::uppercase) } else near
    }

    /**
     * Whether another reading of the line has a number where [word] stands. Handwritten digits are
     * easily read as letters, and a number is not a spelling mistake.
     */
    fun mayBeNumber(word: ReadWord, line: ReadLine): Boolean = line.guesses.any { guess ->
        placeWords(guess, line.clumps).any { other ->
            other.text.any { it.isDigit() } && other.strokes.count { it in word.strokes } * 2 > word.strokes.size
        }
    }
}

private data class MisspelledWord(
    val key: String,
    val raw: String,
    val suggestions: List<String>,
    val box: Bounds,
    val pageId: String,
    val strokes: Set<String>,
)

/** Long enough after a change for the page to have been read again. */
private const val REREAD = 5_000L

/** Whether all the ink of a word is still there, and still around the middle of where it was read. */
internal fun stillThere(word: Bounds, ink: List<Bounds?>): Boolean {
    if (ink.isEmpty() || ink.any { it == null }) return false
    val now = ink.filterNotNull().reduce(Bounds::plus)
    val slack = (word.tall * 0.35f).coerceAtLeast(8f)
    return abs((now.left + now.right) / 2 - (word.left + word.right) / 2) <= slack &&
        abs((now.top + now.bottom) / 2 - (word.top + word.bottom) / 2) <= slack
}

/** Red dotted underlines under misspelled handwritten words with a compact fix/ignore popover. */
@Composable
fun SpellcheckLayer(doc: Doc, editor: PageEditor, view: PageView) {
    val readings = LocalReadings.current ?: return
    val changes = readings.changes(doc.id)
    var ignored by remember(doc.id) { mutableStateOf(emptySet<String>()) }
    var activeKey by remember(doc.id) { mutableStateOf<String?>(null) }
    var expanded by remember(activeKey) { mutableStateOf(false) }

    val context = LocalContext.current
    val found by produceState(emptyList<MisspelledWord>(), changes, editor, ignored, editor.version) {
        suspend fun check() {
            val pages = readings.textOf(doc.id)
            // Leaves are read here, on the main thread, and the words are looked up beside it.
            val leaves = pages.associate { it.pageId to editor.leaf(it.pageId) }
            value = withContext(Dispatchers.Default) {
                InkSpellcheck.load(context.assets::open)
                val out = ArrayList<MisspelledWord>()
                for (page in pages) {
                    val leaf = leaves[page.pageId] ?: continue
                    for (line in page.lines) {
                        val altTokens = line.guesses.drop(1).flatMap { g ->
                            g.split(' ').map { it.trim { ch -> !ch.isLetter() }.lowercase() }
                        }.filter { it.isNotEmpty() }.toSet()
                        for (word in line.words) {
                            val lower = word.text.trim { !it.isLetter() }.lowercase()
                            // Skip flagging if another ML Kit recognition candidate reads this word cleanly.
                            val backedByGuess = altTokens.any { alt ->
                                alt != lower && InkSpellcheck.editDistance(lower, alt) <= 2 && InkSpellcheck.isKnown(alt, ignored)
                            }
                            if (backedByGuess || InkSpellcheck.mayBeNumber(word, line)) continue
                            val suggestions = InkSpellcheck.suggest(word.text, ignored, page.language)
                            if (suggestions.isEmpty()) continue
                            val box = word.box.run { Bounds(left + leaf.left, top + leaf.top, right + leaf.left, bottom + leaf.top) }
                            val key = "${page.pageId}:${word.text}:${box.left.toInt()}:${box.top.toInt()}"
                            out += MisspelledWord(key, word.text, suggestions, box, page.pageId, word.strokes.toSet())
                        }
                    }
                }
                out
            }
        }
        check()
        // Ink that was moved or written again reads the same, which is not announced as a change.
        delay(REREAD)
        check()
    }
    // A page is read again only once the pen has rested, so what was erased or moved loses its line here.
    val flagged = remember(found, editor.version) {
        val marks = editor.marks.associateBy { it.row.id }
        found.filter { item -> stillThere(item.box, item.strokes.map { marks[it]?.reach }) }
    }

    if (flagged.isEmpty() || view.busy) return
    val v = view.viewport
    val red = colors.red
    val density = LocalDensity.current
    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }

    for (item in flagged) {
        val s = v.toScreen(item.box)
        val wDp = with(density) { (s.right - s.left).coerceAtLeast(24f).toDp() }
        val open = activeKey == item.key
        Box(
            Modifier.layout { measurable, limits ->
                val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                layout(0, 0) { placed.place(s.left.toInt(), (s.bottom - 2f).toInt()) }
            }.width(wDp).heightIn(min = 20.dp)
                .clickable(role = Role.Button) { activeKey = if (open) null else item.key }
                .semantics { contentDescription = tr("Spelling: {0}", item.raw) },
        ) {
            Canvas(Modifier.width(wDp).height(4.dp).align(Alignment.TopStart)) {
                drawLine(red, Offset(0f, 2f), Offset(size.width, 2f), strokeWidth = 2.5f, pathEffect = dash)
            }
        }
        AnimatedVisibility(
            open,
            Modifier.layout { measurable, limits ->
                val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                layout(0, 0) { placed.place(s.left.toInt(), (s.top - placed.height - 10f).coerceAtLeast(8f).toInt()) }
            },
        ) {
            val leaf = editor.leaf(item.pageId)
            val color = editor.marks.firstOrNull { it.row.id in item.strokes }?.row?.color ?: android.graphics.Color.BLACK
            val size = (item.box.tall.coerceAtLeast(16f) * 1.15f).coerceIn(22f, 96f)
            Column(
                Modifier.tray().clip(NotesShapes.control).background(colors.surface).border(1.dp, colors.line, NotesShapes.control),
            ) {
                Row(
                    Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val primary = item.suggestions.first()
                    Box(
                        Modifier.heightIn(min = 40.dp).clip(NotesShapes.button)
                            .clickable(role = Role.Button) {
                                if (leaf != null) {
                                    writeInHandOrTyped(
                                        view.context, editor, leaf, primary,
                                        item.box.left, item.box.bottom - item.box.tall * 0.12f,
                                        size, color, replaceStrokeIds = item.strokes,
                                    )
                                }
                                activeKey = null
                            }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Txt(primary, style = NotesType.bodyStrong, color = colors.ink) }
                    Box(Modifier.width(1.dp).height(20.dp).background(colors.line))
                    Box(
                        Modifier.heightIn(min = 40.dp).clip(NotesShapes.button)
                            .clickable(role = Role.Button) {
                                ignored = ignored + item.raw.trim { !it.isLetter() }.lowercase()
                                activeKey = null
                            }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Txt(tr("Ignore"), style = NotesType.caption, color = colors.ink2) }
                    if (item.suggestions.size > 1) {
                        Box(Modifier.width(1.dp).height(20.dp).background(colors.line))
                        Box(
                            Modifier.heightIn(min = 40.dp).clip(NotesShapes.button)
                                .clickable(role = Role.Button) { expanded = !expanded }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) { Txt(tr("More\u2026"), style = NotesType.caption, color = colors.ink3) }
                    }
                }
                if (expanded && item.suggestions.size > 1) {
                    Row(
                        Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (alt in item.suggestions.drop(1)) {
                            Box(
                                Modifier.heightIn(min = 36.dp).clip(NotesShapes.chip)
                                    .background(colors.panel)
                                    .border(1.dp, colors.line, NotesShapes.chip)
                                    .clickable(role = Role.Button) {
                                        if (leaf != null) {
                                            writeInHandOrTyped(
                                                view.context, editor, leaf, alt,
                                                item.box.left, item.box.bottom - item.box.tall * 0.12f,
                                                size, color, replaceStrokeIds = item.strokes,
                                            )
                                        }
                                        activeKey = null
                                    }.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) { Txt(alt, style = NotesType.caption, color = colors.ink) }
                        }
                    }
                }
            }
        }
    }
}
