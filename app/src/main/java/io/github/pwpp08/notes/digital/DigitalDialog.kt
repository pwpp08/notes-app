package io.github.pwpp08.notes.digital

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.scale
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ai.Tutor
import io.github.pwpp08.notes.ai.TutorProblem
import io.github.pwpp08.notes.ai.webp
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.pdf.LocalPdfs
import io.github.pwpp08.notes.pdf.Pdfs
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Crop
import io.github.pwpp08.notes.ui.page.Goal
import io.github.pwpp08.notes.ui.page.Leaf
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.drawForOlder
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** The most pixels of a picture on one side that the tutor gets. */
private const val SENT = 1600

/**
 * Turns the picture [item] into a table or chart, or changes the values of one. They are shown
 * beside the picture first, because what is read off a picture can be wrong.
 */
@Composable
fun DigitalDialog(item: PlacedItem, editor: PageEditor, tutor: Tutor, library: Library, store: InkStore, onClose: () -> Unit) {
    val context = LocalContext.current
    val pdfs = LocalPdfs.current
    val picture by produceState<Bitmap?>(null, item.image) { value = pictureOf(context, item) }
    // As text, so that what was typed is still there after the tablet was turned.
    var draft by rememberSaveable { mutableStateOf(item.data) }
    var problem by remember { mutableStateOf<TutorProblem?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(picture, attempt) {
        val seen = picture ?: return@LaunchedEffect
        if (draft != null) return@LaunchedEffect
        problem = null
        try {
            val sent = withContext(Dispatchers.Default) {
                val by = SENT.toFloat() / maxOf(seen.width, seen.height)
                (if (by < 1) seen.scale((seen.width * by).roundToInt().coerceAtLeast(1), (seen.height * by).roundToInt().coerceAtLeast(1)) else seen).webp()
            }
            val read = tutor.readFigure(sent, printUnder(item, library, store, pdfs)) ?: throw TutorProblem(tr("There is no table or simple chart in this picture."))
            draft = read.json()
        } catch (e: TutorProblem) {
            problem = e
        }
    }
    NotesDialog(if (item.data == null) tr("Make digital") else tr("Edit values"), onClose, wide = 640.dp) {
        val byHand = remember(item.data) { item.data?.let(Digital::of)?.blank == true }
        if (!byHand) picture?.let {
            Image(
                it.asImageBitmap(), tr("The picture"), Modifier.fillMaxWidth().heightIn(max = 200.dp).border(1.dp, colors.line, NotesShapes.button).padding(6.dp),
                contentScale = ContentScale.Fit,
            )
        }
        val failed = problem
        val now = draft
        if (failed != null) {
            Txt(failed.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 6)
            WideButton(tr("Try again"), { attempt++ })
        } else if (now == null) {
            Txt(tr("Reading the values\u2026"), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.ink3)
        } else Values(remember { Digital.of(now) ?: Digital(DigitalKind.Table, "", listOf(""), listOf(listOf(""))) }, item, { draft = it.json() }) { done ->
            if (done == null) {
                // The picture has its own proportions again.
                val ratio = picture?.let { it.height.toFloat() / it.width } ?: (item.height / item.width)
                editor.setData(item.id, null, item.width, item.width * ratio)
            } else {
                val (wide, high) = DigitalPainter(context).sizeOf(done)
                // As large as it was scaled to, or else as large as writing, as far as the paper allows.
                val old = item.data?.let(Digital::of)?.let { DigitalPainter(context).sizeOf(it).first }
                val most = editor.leaf(item.pageId)?.takeIf { it.page.pdfPage != null || item.x + item.width <= it.width }?.let { 0.9f * it.width / wide }
                val by = (if (old == null) maxOf(1f, item.width / wide).coerceAtMost(1.4f) else item.width / old).let { if (most == null) it else minOf(it, most) }
                editor.setData(item.id, done.json(), wide * by, high * by)
                if (done.blank) editor.items.find { it.id == item.id }?.let { drawForOlder(context, editor, it) }
            }
            onClose()
        }
    }
}

/** Turns selected hand-drawn ink strokes into a digital table or chart, replacing them in one undoable step. */
@Composable
fun InkDigitalDialog(
    strokeIds: Set<String>,
    bounds: Bounds,
    picture: Bitmap,
    editor: PageEditor,
    tutor: Tutor,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var draft by rememberSaveable { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<TutorProblem?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(picture, attempt) {
        if (draft != null) return@LaunchedEffect
        problem = null
        try {
            val sent = withContext(Dispatchers.Default) {
                val by = SENT.toFloat() / maxOf(picture.width, picture.height)
                (if (by < 1) picture.scale((picture.width * by).roundToInt().coerceAtLeast(1), (picture.height * by).roundToInt().coerceAtLeast(1)) else picture).webp()
            }
            val read = tutor.readFigure(sent, null) ?: throw TutorProblem(tr("There is no table or simple chart in this picture."))
            draft = read.json()
        } catch (e: TutorProblem) {
            problem = e
        }
    }
    NotesDialog(tr("Make digital"), onClose, wide = 640.dp) {
        Image(
            picture.asImageBitmap(), tr("The picture"), Modifier.fillMaxWidth().heightIn(max = 200.dp).border(1.dp, colors.line, NotesShapes.button).padding(6.dp),
            contentScale = ContentScale.Fit,
        )
        val failed = problem
        val now = draft
        if (failed != null) {
            Txt(failed.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 6)
            WideButton(tr("Try again"), { attempt++ })
        } else if (now == null) {
            Txt(tr("Reading the values\u2026"), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.ink3)
        } else Values(remember { Digital.of(now) ?: Digital(DigitalKind.Table, "", listOf(""), listOf(listOf(""))) }, null, { draft = it.json() }) { done ->
            if (done != null) {
                val (wide, high) = DigitalPainter(context).sizeOf(done)
                val targetW = maxOf(bounds.right - bounds.left, 1f)
                val by = maxOf(0.8f, targetW / wide).coerceAtMost(1.5f)
                val dw = wide * by
                val dh = high * by
                val left = bounds.centerX - dw / 2f
                val top = bounds.centerY - dh / 2f
                val item = editor.drafted(done.json(), Bounds(left, top, left + dw, top + dh))
                editor.replace(strokeIds, item)
                drawForOlder(context, editor, item)
            }
            onClose()
        }
    }
}

@Composable
private fun Values(start: Digital, item: PlacedItem?, onDraft: (Digital) -> Unit, onDone: (Digital?) -> Unit) {
    var now by remember { mutableStateOf(start) }
    fun change(to: Digital) {
        now = to
        if (!to.tidy().isEmpty) onDraft(to)
    }
    val tidy = remember(now) { now.tidy() }
    if (now.rough) Txt(tr("Some values were estimated from the picture. Check them before you rely on them."), color = colors.ink2, maxLines = 3)
    else if (item?.data == null) Txt(tr("Compare the values with the picture before you rely on them."), color = colors.ink2, maxLines = 3)
    val kinds = tidy.kinds
    if (kinds.size > 1) Choices(kinds, tidy.kind, { change(now.copy(kind = it)) }) { Txt(it.label) }
    if (tidy.kind == DigitalKind.Lines) {
        Choices(listOf(true, false), now.smooth, { change(now.copy(smooth = it)) }) {
            Txt(if (it) tr("Smooth") else tr("Straight"), style = NotesType.caption)
        }
    }
    if (!tidy.isEmpty) Preview(tidy)
    Field(tr("Title"), now.title, tr("No title")) { change(now.copy(title = it)) }
    if (tidy.kind != DigitalKind.Table) Field(tr("Unit"), now.unit, tr("None")) { change(now.copy(unit = it)) }
    Txt(tr("Values"), style = NotesType.caption, color = colors.ink3)
    Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (r in -1 until now.rows.size) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (c in now.columns.indices) Cell(
                if (r < 0) now.columns[c] else now.rows[r].getOrElse(c) { "" },
                if (r < 0) tr("Column {0}", c + 1) else tr("Row {0}, column {1}", r + 1, c + 1),
                head = r < 0,
            ) { text ->
                fun List<String>.with() = List(maxOf(size, c + 1)) { if (it == c) text else getOrElse(it) { "" } }
                change(if (r < 0) now.copy(columns = now.columns.with()) else now.copy(rows = now.rows.mapIndexed { i, row -> if (i == r) row.with() else row }))
            }
            if (now.blank && r >= 0) IconButton(R.drawable.ic_trash_2, tr("Remove row {0}", r + 1), { change(now.without(row = r)) }, tint = colors.ink3)
        }
        if (now.blank) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (c in now.columns.indices) Row(Modifier.width(CELL), horizontalArrangement = Arrangement.Center) {
                fun widen(by: Float) = change(now.copy(widths = now.widths.mapIndexed { i, w -> if (i == c) (w * by).coerceIn(Digital.range) else w }))
                IconButton(R.drawable.ic_minus, tr("Make column {0} narrower", c + 1), { widen(0.8f) }, tint = colors.ink3)
                IconButton(R.drawable.ic_plus, tr("Make column {0} wider", c + 1), { widen(1.25f) }, tint = colors.ink3)
                if (now.columns.size > 1) IconButton(R.drawable.ic_trash_2, tr("Remove column {0}", c + 1), { change(now.without(column = c)) }, tint = colors.ink3)
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(tr("Add row"), { change(now.copy(rows = now.rows + listOf(now.columns.map { "" }))) }, icon = R.drawable.ic_plus)
        Button(tr("Add column"), { change(now.copy(columns = now.columns + "", widths = if (now.blank) now.widths + Digital.WIDTH else now.widths)) }, icon = R.drawable.ic_plus)
    }
    if (!now.blank) Txt(tr("Empty rows and columns are left out."), style = NotesType.caption, color = colors.ink3)
    WideButton(if (item == null) tr("Replace") else if (item.data == null) tr("Replace the picture") else tr("Save"), { onDone(tidy) }, enabled = !tidy.isEmpty)
    if (item?.data != null && !now.blank) Button(tr("Show the picture again"), { onDone(null) }, icon = R.drawable.ic_image)
}

private val CELL = 148.dp

@Composable
private fun Cell(value: String, label: String, head: Boolean, onChange: (String) -> Unit) = BasicTextField(
    value, onChange, Modifier.width(CELL).semantics { contentDescription = label }, singleLine = true,
    textStyle = (if (head) NotesType.bodyStrong else NotesType.body).copy(color = colors.ink), cursorBrush = SolidColor(colors.blue),
    decorationBox = { input ->
        Box(Modifier.height(48.dp).border(1.dp, if (head) colors.ink3 else colors.line, NotesShapes.button).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) { input() }
    },
)

@Composable
internal fun Preview(digital: Digital, most: Dp = 280.dp) {
    val context = LocalContext.current
    val painter = remember { DigitalPainter(context) }
    val (wide, high) = remember(digital) { painter.sizeOf(digital) }
    val paper = colors.paper.toArgb()
    val look = DigitalLook(ColorUtils.calculateLuminance(paper) < 0.5, paper, colors.dot.toArgb())
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.heightIn(max = most).aspectRatio(wide / high, matchHeightConstraintsFirst = high / wide > 0.5f).semantics { contentDescription = tr("Preview") }) {
            drawIntoCanvas { painter.draw(it.nativeCanvas, digital, Bounds(0f, 0f, size.width, size.height), look) }
        }
    }
}

/** The part of the picture that shows. Null while it is not on this device. */
private suspend fun pictureOf(context: Context, item: PlacedItem): Bitmap? = withContext(Dispatchers.IO) {
    val whole = item.image?.let { BitmapFactory.decodeFile(File(ImageFiles.folder(context), it).path) } ?: return@withContext null
    val c = Crop.of(item.crop)
    if (c == Crop.Whole) return@withContext whole
    val left = (c.left * whole.width).toInt()
    val top = (c.top * whole.height).toInt()
    Bitmap.createBitmap(whole, left, top, ((c.right - c.left) * whole.width).toInt().coerceIn(1, whole.width - left), ((c.bottom - c.top) * whole.height).toInt().coerceIn(1, whole.height - top))
}

/** What the PDF says in words where the piece was taken from. Goes without when that takes too long. */
private suspend fun printUnder(item: PlacedItem, library: Library, store: InkStore, pdfs: Pdfs): String? {
    val goal = Goal.of(item) ?: return null
    val area = goal.area ?: return null
    val pdf = library.doc(goal.docId)?.pdf ?: return null
    val page = store.glance(goal.docId, goal.pageId).pages.find { it.id == goal.pageId } ?: return null
    val leaf = Leaf(page, 0, 0f)
    val shares = Bounds(area.left / leaf.width, area.top / leaf.height, area.right / leaf.width, area.bottom / leaf.height)
    return withTimeoutOrNull(4_000) {
        // Reading a large PDF cannot be broken off, so it goes on by itself when it takes too long.
        CoroutineScope(Dispatchers.IO).async { pdfs.print(pdf, page.pdfPage ?: return@async null, shares) }.await()
    }
}
