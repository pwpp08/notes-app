package io.github.pwpp08.notes.reading

import android.content.ClipData
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.TEXT_EDGE
import io.github.pwpp08.notes.ui.page.TextPainter
import io.github.pwpp08.notes.ui.page.drawForOlder
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Handwriting as text. [strokes] is the ink it was read from, and [tall] how high a line of it is. */
class Converted(val text: String, val strokes: Set<String>, val tall: Float)

/** The words among [lines] whose ink was [chosen], line by line. Null when there are none. */
fun converted(lines: List<ReadLine>, chosen: Set<String>): Converted? {
    val kept = lines.map { line -> line to line.words.filter { w -> w.strokes.isNotEmpty() && w.strokes.all(chosen::contains) } }.filter { it.second.isNotEmpty() }
    if (kept.isEmpty()) return null
    val heights = kept.map { (_, words) -> words.map { it.box }.reduce(Bounds::plus).tall }.sorted()
    return Converted(
        kept.joinToString("\n") { (_, words) -> words.joinToString(" ") { it.text } },
        kept.flatMap { (_, words) -> words.flatMap { it.strokes } }.toSet(), heights[heights.size / 2],
    )
}

/** How long to wait for a page that is still being read, in milliseconds. */
private const val PATIENCE = 9_000L

/** Shows what the ink with these ids says, to copy it or to put typed words in its place. */
@Composable
fun ToTextDialog(ids: Set<String>, doc: Doc, editor: PageEditor, onClose: () -> Unit) {
    val readings = LocalReadings.current ?: return
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val pen = remember(ids) { editor.marks.filter { it.row.id in ids && it.row.kind == StrokeKind.Pen }.associateBy { it.row.id } }
    var found by remember { mutableStateOf<Converted?>(null) }
    var text by remember { mutableStateOf("") }
    var late by remember { mutableStateOf(false) }
    val changes = readings.changes(doc.id)
    val scraps = remember(pen) {
        pen.values.mapNotNull { mark ->
            val points = mark.path
            if (points.isEmpty()) null else Scrap(mark.row.id, mark.row.z, points)
        }
    }
    LaunchedEffect(scraps) {
        if (found != null) return@LaunchedEffect
        val direct = readings.readSelection(scraps)
        val now = converted(direct, pen.keys)
        if (now != null) {
            found = now
            text = now.text
            return@LaunchedEffect
        }
        // Fallback while a language model finishes downloading or if cached lines already cover it.
        readings.look(doc.id)
        delay(PATIENCE)
        late = true
    }
    LaunchedEffect(changes, late) {
        if (found != null) return@LaunchedEffect
        val pages = pen.values.map { it.row.pageId }.toSet()
        val lines = readings.textOf(doc.id).filter { it.pageId in pages }.flatMap { it.lines }
        val now = converted(lines, pen.keys) ?: return@LaunchedEffect
        // Ink that is not in any line yet was written since the page was read. A drawing never is.
        val seen = lines.flatMapTo(HashSet()) { line -> line.clumps.flatMap { it.strokes } }
        if (!late && pen.keys.any { it !in seen }) return@LaunchedEffect
        found = now
        text = now.text
    }
    NotesDialog(tr("To text"), onClose) {
        val now = found
        if (now == null) {
            val hurdle = readings.hurdle(Language.preferred)
            Txt(
                hurdle ?: if (late) tr("No writing could be read here.") else tr("Reading the writing\u2026"),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.ink3, maxLines = 3,
            )
            return@NotesDialog
        }
        Txt(tr("Correct what was misread."), style = NotesType.caption, color = colors.ink3)
        BasicTextField(
            text, { text = it }, Modifier.fillMaxWidth().semantics { contentDescription = tr("What was read") },
            textStyle = NotesType.body.copy(color = colors.ink), cursorBrush = SolidColor(colors.blue),
            decorationBox = { input -> Box(Modifier.heightIn(min = 96.dp).border(1.dp, colors.line, NotesShapes.button).padding(12.dp)) { input() } },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(tr("Copy"), {
                scope.launch { clipboard.setClipEntry(ClipData.newPlainText("Notely", text).toClipEntry()) }
                onClose()
            }, icon = R.drawable.ic_copy)
        }
        WideButton(tr("Replace"), {
            val marks = now.strokes.mapNotNull(pen::get)
            val box = marks.mapNotNull { it.bounds }.reduceOrNull(Bounds::plus)
            if (box != null) {
                val note = marks.map { it.row.onItem }.distinct().singleOrNull()?.takeIf { id -> editor.items.any { it.id == id } }
                val color = marks.map { it.row.color }.distinct().singleOrNull() ?: StrokeRow.AUTO
                // Tails and high letters are part of a written line, and make it higher than the letters' size.
                val words = Words(text.trim(), (0.8f * now.tall).coerceIn(10f, 120f), color = color, on = note)
                val painter = TextPainter(ResourcesCompat.getFont(context, R.font.space_grotesk))
                val room = editor.leafNear(box.centerX, box.centerY).takeIf { it.page.pdfPage != null || editor.leaves.size > 1 }?.let { it.bounds.right - box.left } ?: Float.MAX_VALUE
                val width = minOf(maxOf(painter.widthOf(words), box.wide + 2 * TEXT_EDGE), maxOf(room, 80f))
                val left = box.left - TEXT_EDGE
                val top = box.top - TEXT_EDGE
                val item = editor.drafted(words, Bounds(left, top, left + width, top + painter.heightOf(words, width)))
                editor.replace(now.strokes, item)
                drawForOlder(context, editor, item)
            }
            onClose()
        }, enabled = text.isNotBlank())
    }
}
