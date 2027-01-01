package io.github.pwpp08.notes.ui.page

import io.github.pwpp08.notes.ui.theme.LightNotesColors
import io.github.pwpp08.notes.ui.theme.DarkNotesColors
import io.github.pwpp08.notes.style.PaperTint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas as Drawing
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.withSave
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.Desk
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.pdf.LocalPdfs
import io.github.pwpp08.notes.pdf.PagePicture
import io.github.pwpp08.notes.pdf.Pdfs
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.icon
import io.github.pwpp08.notes.ui.theme.NotesColors
import io.github.pwpp08.notes.ui.tint
import io.github.pwpp08.notes.voice.LocalVoice
import io.github.pwpp08.notes.voice.Recording
import io.github.pwpp08.notes.voice.Voice
import io.github.pwpp08.notes.voice.clock
import io.github.pwpp08.notes.voice.title
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.withContext
import kotlin.math.PI

/** A card is this wide and its title this high in a measure of its own, which grows with the card. */
private const val CARD_WIDTH = 360f
private const val CARD_TITLE = 48f

/** The same for the small player of a recording: its size, its round button, and where its words and its line are. */
internal const val PLAYER_WIDTH = 280f
internal const val PLAYER_HEIGHT = 64f
internal const val PLAYER_BUTTON = 20f
internal const val PLAYER_TEXT = 64f
internal const val PLAYER_LINE = 37f

/** What the card of a document shows. Without a [leaf] that is only its name. */
class Face(
    val name: String,
    val type: DocType,
    val paper: PaperColors,
    val ink: Int,
    val icon: Drawable? = null,
    /** Says why there is nothing to open. */
    val gone: String? = null,
    val leaf: Leaf? = null,
    val marks: List<Mark> = emptyList(),
    val items: List<PlacedItem> = emptyList(),
    /** Documents on this document. They have no leaf, so nothing can show itself without end. */
    val inner: Map<String, Face> = emptyMap(),
    /** The page of a PDF under it all. */
    val print: Backdrop? = null,
    /** How long a recording is, such as 12:34. */
    val length: String = "",
) {
    /** All there is on a canvas, which has no edges of its own. */
    private val content = if (type != DocType.Canvas || leaf == null) null else
        (marks.mapNotNull { it.bounds } + items.map { leaf.boundsOf(it).turned(it.turn) }).reduceOrNull(Bounds::plus)?.grown(40f)

    /** How far the picture is moved and zoomed to fill [s]: a page by its width, a canvas with all that is on it. */
    fun within(s: Bounds): Viewport {
        val wide = s.right - s.left
        if (type != DocType.Canvas) {
            val page = leaf?.bounds ?: return Viewport(1f, 0f, 0f)
            val scale = wide / (page.right - page.left)
            return Viewport(scale, s.left - page.left * scale, s.top - page.top * scale)
        }
        val c = content ?: Bounds(0f, 0f, 0f, 0f)
        val scale = minOf(wide / maxOf(c.right - c.left, 600f), (s.bottom - s.top) / maxOf(c.bottom - c.top, 450f))
        return Viewport(scale, s.centerX - c.centerX * scale, s.centerY - c.centerY * scale)
    }

    /** Height of the picture for a width of 1. */
    val ratio get() = leaf?.takeIf { type != DocType.Canvas }?.bounds?.run { (bottom - top) / (right - left) } ?: 0.75f
}

/** Puts a document in the middle of what is on the screen, a little aside when a card is already there. */
fun PageEditor.placeCard(doc: Doc, face: Face, view: PageView) {
    val v = view.viewport
    val dp = view.resources.displayMetrics.density
    val high = CARD_TITLE / CARD_WIDTH + face.ratio
    val width = minOf(CARD_WIDTH * dp, 0.7f * view.width, 0.8f * view.freeHeight / high) / v.scale
    val height = width * high
    val leaf = leafNear(v.toPageX(view.width / 2f), v.toPageY(view.freeHeight / 2f))
    var x = v.toPageX(view.width / 2f) - width / 2 - leaf.left
    var y = v.toPageY(view.freeHeight / 2f) - height / 2 - leaf.top
    val aside = 32 * dp / v.scale
    while (items.any { it.pageId == leaf.page.id && kotlin.math.abs(it.x - x) < aside / 2 && kotlin.math.abs(it.y - y) < aside / 2 }) {
        x += aside
        y += aside
    }
    addItem(leaf) { page, z ->
        PlacedItem(newId(), page, z, ItemKind.Document, x, y, width, height, shownDoc = doc.id, createdAt = System.currentTimeMillis())
    }
}

/** Reads what documents look like. */
class Faces(
    private val context: Context,
    private val library: () -> Library,
    private val store: InkStore,
    private val tools: Tools,
    private val colors: NotesColors,
    private val pdfs: Pdfs,
    private val voice: Voice,
) {
    private val ink = colors.pageInk.toArgb()

    private fun icon(doc: Doc) = ResourcesCompat.getDrawable(context.resources, doc.type.icon(), context.theme)?.mutate()
        ?.apply { setTint(doc.type.tint(colors).toArgb()) }

    private fun plain(id: String): Face {
        val doc = library().doc(id)
        if (doc != null) return Face(doc.name, doc.type, paperOf(colors, doc.type), ink, icon(doc))
        val lost = library().rows.docs.find { it.id == id }
        val type = lost?.type ?: DocType.Notebook
        return Face(lost?.name.orEmpty(), type, paperOf(colors, type), ink, gone = if (lost == null) tr("This document was deleted") else tr("In the trash"))
    }

    /** For the id of a document or a recording, see [PlacedItem.shown]. */
    suspend fun load(id: String): Face = library().doc(id)?.let { load(it) } ?: voice.recording(id)?.let(::load) ?: plain(id)

    fun load(recording: Recording): Face =
        Face(recording.title(context), DocType.Notebook, paperOf(colors, DocType.Notebook), ink, length = recording.length?.let(::clock).orEmpty())

    /** The page that was open last. */
    suspend fun load(doc: Doc): Face {
        val seen = store.glance(doc.id, tools.lastPage(doc.id))
        return withContext(Dispatchers.Default) {
            val leaves = Leaf.laidOut(seen.pages.ifEmpty { listOf(Page("", doc.id, position = 0, createdAt = 0)) })
            val leaf = leaves.find { it.page.id == tools.lastPage(doc.id) } ?: leaves.first()
            val marks = seen.strokes.map { Mark.of(it, PaperTint.of(leaf.page.paperTint)?.let { tint -> (if (tint.night) DarkNotesColors else LightNotesColors).pageInk.toArgb() } ?: ink, leaf.left, leaf.top) }.sortedWith(Mark.drawingOrder)
            marks.parallelStream().forEach { it.shape(fine = false) }
            Face(
                doc.name, doc.type, paperOf(colors.on(doc.desk ?: Desk.Plain), doc.type), ink, icon(doc), null, leaf,
                marks,
                seen.items,
                seen.items.mapNotNull { it.shownDoc }.distinct().associateWith(::plain) +
                    seen.items.mapNotNull { it.recording }.distinct().associateWith { id -> voice.recording(id)?.let(::load) ?: plain(id) },
                leaf.page.pdfPage?.let { page -> doc.pdf?.let { pdfs.page(it, page) } }?.let { PagePicture(it) },
            )
        }
    }
}

/** Keeps the cards on the open page looking like their documents. */
@Composable
fun rememberFaces(editor: PageEditor, library: Library, store: InkStore, tools: Tools): Faces {
    val context = LocalContext.current
    val look = colors
    val newest by rememberUpdatedState(library)
    val pdfs = LocalPdfs.current
    val voice = LocalVoice.current
    val faces = remember(store, tools, look, pdfs, voice) { Faces(context, { newest }, store, tools, look, pdfs, voice) }
    val shown = remember(editor.items) { editor.items.mapNotNull { it.shownDoc }.toSet() }
    // Only what a card can show, or every stroke that marks a document as edited would load them all again.
    val known = remember(library, shown) {
        library.rows.docs.filter { it.id in shown }.associate { it.id to listOf(it.name, it.type, it.desk, library.doc(it.id) != null) }
    }
    LaunchedEffect(editor, faces, shown, known) {
        val again = store.arrived.drop(1).transform { shown.forEach { emit(it) } }
        merge(store.saved.onSubscription { shown.forEach { emit(it) } }.filter { it in shown }, again)
            .collect { editor.refresh(editor.faces + (it to faces.load(it))) }
    }
    val heard = remember(editor.items) { editor.items.mapNotNull { it.recording }.toSet() }
    LaunchedEffect(editor, faces, heard) {
        if (heard.isNotEmpty()) voice.recordings(heard).collect { editor.refresh(editor.faces + heard.associateWith { faces.load(it) }) }
    }
    return faces
}

/** Draws cards. Belongs to a [Painter], which draws what is on them. */
class CardPainter(private val painter: Painter, font: Typeface?) {
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Path()

    /** The card at [box] in the document. Empty while its [face] is still being read. */
    fun draw(canvas: Canvas, box: Bounds, turn: Float, v: Viewport, colors: PaperColors, face: Face?) {
        val s = v.toScreen(box)
        val unit = (s.right - s.left) / CARD_WIDTH
        canvas.withSave {
            if (turn != 0f) rotate(turn * 180 / PI.toFloat(), s.centerX, s.centerY)
            val seen = clipBounds
            if (s.touches(Bounds(seen.left.toFloat(), seen.top.toFloat(), seen.right.toFloat(), seen.bottom.toFloat()))) {
                outline.rewind()
                outline.addRoundRect(s.left, s.top, s.right, s.bottom, 16 * unit, 16 * unit, Path.Direction.CW)
                withSave {
                    clipPath(outline)
                    drawColor(colors.handle)
                    if (face?.leaf != null) document(this, s, unit, face) else if (face != null) note(this, s, unit, face)
                }
                edge.color = colors.dot
                edge.strokeWidth = 1.5f * unit
                drawRoundRect(s.left, s.top, s.right, s.bottom, 16 * unit, 16 * unit, edge)
            }
        }
    }

    /** The small player of a recording at [box] in the document. What moves while it plays is drawn over it by PagePlayers. */
    fun player(canvas: Canvas, box: Bounds, turn: Float, v: Viewport, colors: PaperColors, face: Face?) {
        val s = v.toScreen(box)
        val unit = (s.right - s.left) / PLAYER_WIDTH
        canvas.withSave {
            if (turn != 0f) rotate(turn * 180 / PI.toFloat(), s.centerX, s.centerY)
            fill.color = colors.handle
            drawRoundRect(s.left, s.top, s.right, s.bottom, 16 * unit, 16 * unit, fill)
            edge.color = colors.dot
            edge.strokeWidth = 1.5f * unit
            drawRoundRect(s.left, s.top, s.right, s.bottom, 16 * unit, 16 * unit, edge)
            if (face == null) return@withSave
            val left = s.left + PLAYER_TEXT * unit
            if (face.gone != null) {
                line(this, tr("This recording was deleted"), s.centerX, s.centerY, 14 * unit, (PLAYER_WIDTH - 32) * unit, colors.onLabel)
                return@withSave
            }
            val x = s.left + PLAYER_HEIGHT / 2 * unit
            fill.color = face.ink
            drawCircle(x, s.centerY, PLAYER_BUTTON * unit, fill)
            fill.color = colors.handle
            outline.rewind()
            outline.moveTo(x - 5 * unit, s.centerY - 8 * unit)
            outline.lineTo(x + 8.5f * unit, s.centerY)
            outline.lineTo(x - 5 * unit, s.centerY + 8 * unit)
            outline.close()
            drawPath(outline, fill)
            line(this, face.name, left, s.top + 19 * unit, 15 * unit, (PLAYER_WIDTH - PLAYER_TEXT - 16) * unit, face.ink, Paint.Align.LEFT)
            fill.color = colors.dot
            val y = s.top + PLAYER_LINE * unit
            drawRoundRect(left, y - 1.5f * unit, s.right - 16 * unit, y + 1.5f * unit, 1.5f * unit, 1.5f * unit, fill)
            line(this, face.length, left, s.top + 52 * unit, 11 * unit, (PLAYER_WIDTH - PLAYER_TEXT - 16) * unit, colors.onLabel, Paint.Align.LEFT)
        }
    }

    private fun document(canvas: Canvas, s: Bounds, unit: Float, face: Face) {
        val middle = s.top + CARD_TITLE / 2 * unit
        icon(canvas, face, s.left + 24 * unit, middle, unit)
        // Room on the right for the open button.
        line(canvas, face.name, s.left + 44 * unit, middle, 16 * unit, (CARD_WIDTH - 44 - CARD_TITLE) * unit, face.ink, Paint.Align.LEFT)
        val top = s.top + CARD_TITLE * unit
        canvas.withSave {
            clipRect(s.left, top, s.right, s.bottom)
            picture(this, face, face.within(s.copy(top = top)))
        }
        edge.color = face.paper.dot
        edge.strokeWidth = 1.5f * unit
        canvas.drawLine(s.left, top, s.right, top, edge)
    }

    /** What the document looks like, without a card around it. */
    fun picture(canvas: Canvas, face: Face, v: Viewport) {
        val leaf = face.leaf ?: return
        if (face.type != DocType.Canvas) {
            canvas.drawColor(face.paper.desk)
            painter.page(canvas, leaf, face.items, face.marks, v, face.paper, face.inner, face.print)
            return
        }
        canvas.drawColor(face.paper.paper)
        // The print of a canvas starts nowhere, so it is made to start far outside.
        val step = 24f * 4096 * v.scale
        val all = Bounds(v.x.mod(step) - 2 * step, v.y.mod(step) - 2 * step, Float.MAX_VALUE, Float.MAX_VALUE)
        painter.pattern(canvas, leaf.page.paper ?: Paper.Dots, v, all, face.paper)
        painter.endlessly(canvas, leaf, face.items, face.marks, v, face.paper, face.inner)
    }

    /** Only the name, or that the document is gone. */
    private fun note(canvas: Canvas, s: Bounds, unit: Float, face: Face) {
        val wide = (CARD_WIDTH - 32) * unit
        canvas.drawColor(face.paper.desk)
        icon(canvas, face, s.centerX, s.centerY - 18 * unit, unit)
        val name = s.centerY + (if (face.icon != null) 14 else -12) * unit
        if (face.name.isNotEmpty()) line(canvas, face.name, s.centerX, name, 16 * unit, wide, if (face.gone == null) face.ink else face.paper.onLabel)
        face.gone?.let { line(canvas, it, s.centerX, s.centerY + 12 * unit, 14 * unit, wide, face.paper.onLabel) }
    }

    private fun icon(canvas: Canvas, face: Face, x: Float, y: Float, unit: Float) {
        val r = 10 * unit
        face.icon?.setBounds((x - r).toInt(), (y - r).toInt(), (x + r).toInt(), (y + r).toInt())
        face.icon?.draw(canvas)
    }

    private fun line(canvas: Canvas, words: String, x: Float, y: Float, size: Float, wide: Float, color: Int, align: Paint.Align = Paint.Align.CENTER) {
        text.color = color
        text.textSize = size
        text.textAlign = align
        val fit = TextUtils.ellipsize(words, text, wide, TextUtils.TruncateAt.END).toString()
        canvas.drawText(fit, x, y - (text.ascent() + text.descent()) / 2, text)
    }
}

/** The open button in the title of every card that is large enough and not covered there. Works with the pen too. */
@Composable
fun CardButtons(editor: PageEditor, view: PageView, onOpen: (PlacedItem) -> Unit) {
    if (view.busy || editor.selection != null) return
    val least = with(LocalDensity.current) { 200.dp.toPx() }
    for (item in editor.items) {
        val face = editor.faces[item.shownDoc] ?: continue
        if (face.leaf == null) continue
        key(item.id) {
            val box = editor.boundsOf(item)
            val turned = Affine.rotate(item.turn, box.centerX, box.centerY)
            val inset = item.width / CARD_WIDTH * CARD_TITLE / 2
            val x = turned.x(box.right - inset, box.top + inset)
            val y = turned.y(box.right - inset, box.top + inset)
            val large by remember(view, item.width, least) { derivedStateOf { item.width * view.viewport.scale >= least } }
            if (large && editor.itemAt(x, y) == item) IconButton(
                R.drawable.ic_maximize_2, tr("Open {0}", face.name), { onOpen(item) },
                Modifier.layout { measurable, limits ->
                    val button = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                    layout(limits.maxWidth, limits.maxHeight) {
                        val v = view.viewport
                        button.place((x * v.scale + v.x).toInt() - button.width / 2, (y * v.scale + v.y).toInt() - button.height / 2)
                    }
                },
                tint = colors.ink3,
            )
        }
    }
}

/** A card on its way to filling the screen. [from] is where its picture was, in pixels. */
class Growing(val doc: Doc, val face: Face, val from: Bounds, val turn: Float) {
    companion object {
        fun of(doc: Doc, face: Face, item: PlacedItem, editor: PageEditor, v: Viewport): Growing {
            val box = editor.boundsOf(item)
            return Growing(doc, face, v.toScreen(box.copy(top = box.top + item.width / CARD_WIDTH * CARD_TITLE)), item.turn)
        }
    }
}

/** Grows the card's picture to where the document will show it, then calls [onDone]. */
@Composable
fun Grow(growing: Growing, tools: Tools, onDone: () -> Unit) {
    val grown = remember(growing) { Animatable(0f) }
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(growing) {
        grown.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
        done()
    }
    Grown(growing, tools) { grown.value }
}

/** The picture part of the way. All the way, it stands in for the document while that is being read. */
@Composable
fun Grown(growing: Growing, tools: Tools, progress: () -> Float = { 1f }) {
    val density = LocalDensity.current.density
    val context = LocalContext.current
    var pictures by remember { mutableIntStateOf(0) }
    val painter = remember { Painter(density, ImagePainter(Pictures.of(context)) { pictures++ }, ResourcesCompat.getFont(context, R.font.space_grotesk)) }
    Drawing(Modifier.fillMaxSize()) {
        pictures // Drawn again when one has been read.
        val face = growing.face
        val leaf = face.leaf ?: return@Drawing
        val p = progress()
        fun between(a: Float, b: Float) = a + (b - a) * p
        val a = face.within(growing.from)
        val b = opening(face.type, tools.places[growing.doc.id], leaf, size.width, density, tools.clearTop * density, leaf.bounds.run { right - left })
        val from = growing.from
        val to = if (face.type == DocType.Canvas) Bounds(0f, 0f, size.width, size.height) else b.toScreen(leaf.bounds)
        drawRect(Color(if (face.type == DocType.Canvas) face.paper.paper else face.paper.desk), alpha = p)
        drawIntoCanvas {
            it.nativeCanvas.withSave {
                rotate(growing.turn * (1 - p) * 180 / PI.toFloat(), from.centerX, from.centerY)
                clipRect(between(from.left, to.left), between(from.top, to.top), between(from.right, to.right), between(from.bottom, to.bottom))
                painter.cards.picture(this, face, Viewport(between(a.scale, b.scale), between(a.x, b.x), between(a.y, b.y)))
            }
        }
    }
}
