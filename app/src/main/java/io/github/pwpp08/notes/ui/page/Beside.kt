package io.github.pwpp08.notes.ui.page

import android.graphics.Bitmap
import android.util.Log
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Desk
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.pdf.pdfOf
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.icon
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.LocalNotesColors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.ui.tint
import io.github.pwpp08.notes.words.inSentence
import io.github.pwpp08.notes.words.tr
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * A piece on its way from a document in the side panel to the open page. The finger that picked it
 * up stays with the panel's own view, so places are in pixels of the window here.
 */
class Carry(private val scope: CoroutineScope, private val tools: Tools, private val onNotice: (String) -> Unit) {
    /** Where pieces are put down. */
    var page: PageView? = null

    /** [picture] is null when it could not be taken. */
    class Held(val from: PageView, val docId: String, val piece: Piece, val holdX: Float, val holdY: Float, val picture: Deferred<Bitmap?>) {
        var at by mutableStateOf(Offset.Zero)
        var shown by mutableStateOf<Bitmap?>(null)

        /** Let go of over the page, and about to be there. */
        var landed by mutableStateOf<Pair<Leaf, Bounds>?>(null)
    }

    var held by mutableStateOf<Held?>(null)
        private set

    private fun View.corner() = IntArray(2).also(::getLocationInWindow).let { (x, y) -> Offset(x.toFloat(), y.toFloat()) }

    /** Takes what is on the piece as a picture, which goes on while it is being dragged. */
    private fun take(from: PageView, docId: String, piece: Piece, holdX: Float, holdY: Float) = Held(
        from, docId, piece, holdX, holdY,
        scope.async {
            try {
                pictureOf(from, piece.area, leaves = listOf(piece.leaf))
            } catch (e: IllegalStateException) {
                Log.w("Carry", "The document was closed in the meantime", e)
                null
            }
        },
    )

    /** Takes pieces out of document [docId]. */
    fun grab(docId: String) = object : PageView.Grab {
        private var finder: PieceFinder? = null

        override fun seek(view: PageView, x: Float, y: Float, then: (Piece?) -> Unit) {
            val finder = finder ?: PieceFinder(view).also { finder = it }
            scope.launch {
                then(
                    try {
                        finder.at(x, y)
                    } catch (e: IllegalStateException) {
                        Log.w("Carry", "The document was closed in the meantime", e)
                        null
                    },
                )
            }
        }

        override fun lift(view: PageView, piece: Piece, x: Float, y: Float) {
            val v = view.viewport
            val area = piece.area
            val new = take(
                view, docId, piece,
                ((v.toPageX(x) - area.left) / (area.right - area.left)).coerceIn(0f, 1f),
                ((v.toPageY(y) - area.top) / (area.bottom - area.top)).coerceIn(0f, 1f),
            )
            held = new
            carry(x, y)
            scope.launch { new.shown = new.picture.await() }
        }

        override fun carry(x: Float, y: Float) {
            held?.let { if (it.landed == null) it.at = it.from.corner() + Offset(x, y) }
        }

        override fun drop(kept: Boolean) {
            val now = held ?: return
            val spot = if (kept) spotOf(now) else null
            if (spot == null) held = null else putDown(now, spot)
        }
    }

    /** Where it would come to lie on the page, or null while it is not over the page. */
    fun spotOf(held: Held): Pair<Leaf, Bounds>? {
        held.landed?.let { return it }
        val to = page?.takeIf { it.isAttachedToWindow } ?: return null
        val at = held.at - to.corner()
        // The view goes on below a panel that lies under the page.
        if (at.x < 0 || at.y < 0 || at.x > to.width || at.y > to.freeHeight) return null
        val v = to.viewport
        val leaf = to.editor.leafNear(v.toPageX(at.x), v.toPageY(at.y))
        // A canvas has no size of its own, so there a piece stays as large as it looks.
        val by = if (to.type.paged) 1f else held.from.viewport.scale / v.scale
        return leaf to landing(held.piece.area, v.toPageX(at.x), v.toPageY(at.y), held.holdX, held.holdY, by, leaf.bounds.takeIf { to.type.paged })
    }

    /** The same without dragging: puts a piece in the middle of what is seen of the page. */
    fun add(from: PageView, docId: String, piece: Piece) {
        val to = page ?: return
        val new = take(from, docId, piece, 0.5f, 0.5f)
        new.at = to.corner() + Offset(to.width / 2f, to.freeHeight / 2f)
        spotOf(new)?.let { putDown(new, it) }
    }

    private fun putDown(now: Held, spot: Pair<Leaf, Bounds>) {
        val to = page ?: return
        now.landed = spot
        scope.launch {
            try {
                val stored = now.picture.await()?.let { ImageFiles(to.context).add(it) } ?: throw IOException("No picture of the piece")
                val (leaf, box) = spot
                // The page may be gone by now if it was deleted meanwhile.
                val on = to.editor.leaf(leaf.page.id) ?: return@launch
                val source = now.piece.run { area.run { listOf(left - now.piece.leaf.left, top - now.piece.leaf.top, right - now.piece.leaf.left, bottom - now.piece.leaf.top) } }
                val item = to.editor.addItem(on) { page, z ->
                    PlacedItem(
                        newId(), page, z, ItemKind.Image,
                        box.left - leaf.left, box.top - leaf.top, box.right - box.left, box.bottom - box.top, image = stored.name,
                        sourceDoc = now.docId, sourcePage = now.piece.leaf.page.id, sourceArea = source.joinToString(","), createdAt = System.currentTimeMillis(),
                    )
                }
                to.editor.selectItem(item.id)
                tools.grabbed()
            } catch (e: IOException) {
                Log.w("Carry", "The piece could not be saved", e)
                onNotice(tr("That piece could not be saved."))
            } finally {
                if (held === now) held = null
            }
        }
    }
}

@Composable
fun rememberCarry(page: PageView?, tools: Tools, onNotice: (String) -> Unit): Carry {
    val scope = rememberCoroutineScope()
    val carry = remember(tools) { Carry(scope, tools, onNotice) }
    DisposableEffect(carry, page) {
        carry.page = page
        onDispose { if (carry.page === page) carry.page = null }
    }
    return carry
}

/** The piece in the hand, over the panel and the page alike. Over the page it shows where it will lie. */
@Composable
fun CarryLayer(carry: Carry) {
    val held = carry.held ?: return
    var corner by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { corner = it.positionInWindow() }) {
        val spot = carry.spotOf(held)
        val page = carry.page
        Box(
            Modifier.layout { measurable, limits ->
                val box = if (spot != null && page != null) {
                    val at = IntArray(2).also(page::getLocationInWindow)
                    page.viewport.toScreen(spot.second).run { Bounds(left + at[0], top + at[1], right + at[0], bottom + at[1]) }
                } else {
                    val by = held.from.viewport.scale
                    val w = held.piece.area.run { right - left } * by
                    val h = held.piece.area.run { bottom - top } * by
                    Bounds(held.at.x - held.holdX * w, held.at.y - held.holdY * h, held.at.x + (1 - held.holdX) * w, held.at.y + (1 - held.holdY) * h)
                }
                val placed = measurable.measure(Constraints.fixed((box.right - box.left).roundToInt().coerceAtLeast(1), (box.bottom - box.top).roundToInt().coerceAtLeast(1)))
                layout(limits.maxWidth, limits.maxHeight) { placed.place((box.left - corner.x).roundToInt(), (box.top - corner.y).roundToInt()) }
            }.alpha(if (spot == null) 0.7f else 0.95f).shadow(if (held.landed == null) 12.dp else 0.dp).background(colors.paper)
                .border(1.5.dp, if (spot == null) colors.line else colors.blue)
                .semantics { contentDescription = tr("Piece being moved") },
        ) { held.shown?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) } }
    }
}

/**
 * Another document next to [host], to read and to take pieces out of. Nothing in it can be changed
 * here. [attached] are the PDFs at hand in the notebook, which come first in the list.
 */
@Composable
fun BesidePane(host: Doc, library: Library, attached: List<Doc>, store: InkStore, tools: Tools, carry: Carry, onNewFile: (() -> Unit)?) {
    val shown = (tools.beside(host.id) ?: tools.lastBeside(host.id))?.let(library::doc)?.takeIf { it.id != host.id }
        ?: attached.firstOrNull { it.id != host.id }
    var choosing by remember(host.id) { mutableStateOf(false) }
    if (shown == null || choosing) return ChooseBeside(host, library, attached, shown, onNewFile) {
        tools.readBeside(host.id, it)
        choosing = false
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(NotesShapes.control).background(colors.surface)
                .clickable(onClickLabel = tr("Choose another document"), role = Role.Button) { choosing = true }.padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(shown.type.icon(), tint = shown.type.tint(), size = 18.dp)
            Txt(shown.name, Modifier.weight(1f), NotesType.bodyStrong)
            tools.pageNumber(shown.id)?.takeIf { shown.type.paged }?.let { Txt("$it", style = NotesType.caption, color = colors.ink3) }
            Icon(R.drawable.ic_chevrons_up_down, tint = colors.ink3, size = 16.dp)
        }
        Box(Modifier.weight(1f).fillMaxWidth().clip(NotesShapes.control).clipToBounds()) { key(shown.id) { Reader(shown, library, store, tools, carry) } }
    }
}

@Composable
private fun ChooseBeside(host: Doc, library: Library, attached: List<Doc>, shown: Doc?, onNewFile: (() -> Unit)?, onChoose: (Doc) -> Unit) = Column(
    Modifier.fillMaxSize().clip(NotesShapes.control).background(colors.surface).verticalScroll(rememberScrollState()).padding(12.dp),
) {
    @Composable
    fun Line(name: String, detail: String?, icon: Int, tint: Color, on: Boolean = false, onClick: () -> Unit) = Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(NotesShapes.button).background(if (on) colors.panel else colors.surface)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, tint = tint)
        Column(Modifier.weight(1f)) {
            Txt(name)
            if (detail != null) Txt(detail, style = NotesType.caption, color = colors.ink3)
        }
    }
    Txt(tr("Read a document beside this one, and drag pieces of it over."), Modifier.padding(horizontal = 12.dp, vertical = 8.dp), NotesType.caption, colors.ink3, maxLines = 3)
    if (onNewFile != null) Line(tr("New file"), tr("Attached to this {0}", host.type.label.inSentence()), R.drawable.ic_file_plus, colors.ink, onClick = onNewFile)
    val near = attached.filter { it.id != host.id }
    for (doc in near) Line(doc.name, tr("Attached"), doc.type.icon(), doc.type.tint(), doc.id == shown?.id) { onChoose(doc) }
    val others = library.recents.filter { it.id != host.id && it !in near }
    if (others.isNotEmpty()) Txt(tr("From your library"), Modifier.padding(start = 12.dp, top = 10.dp, bottom = 4.dp), NotesType.caption, colors.ink3)
    for (doc in others) Line(doc.name, library.where(doc), doc.type.icon(), doc.type.tint(), doc.id == shown?.id) { onChoose(doc) }
}

@Composable
private fun Reader(doc: Doc, library: Library, store: InkStore, tools: Tools, carry: Carry) {
    val ink = colors.pageInk.toArgb()
    val editor by produceState<PageEditor?>(null) {
        val before = store.arrived.value
        val open = store.open(doc.id)
        val made = withContext(Dispatchers.Default) {
            // Nothing is ever changed through it, so there is nothing to save.
            PageEditor(open.pages, open.strokes, open.items, ink) {}.also { it.prepare(Bounds(0f, 0f, 1400f, 900f)) }
        }
        value = made
        store.arrived.filter { it != before }.collect {
            do {
                val seen = made.version
                val now = store.read(doc.id)
            } while (!made.takeOver(now.pages, now.strokes, now.items, seen))
        }
    }
    CompositionLocalProvider(LocalNotesColors provides colors.on(doc.desk ?: Desk.Plain)) {
        Box(Modifier.fillMaxSize().background(if (doc.type == DocType.Canvas) colors.canvas else colors.desk)) {
            editor?.let { ReaderPage(doc, it, library, store, tools, carry, ink) }
        }
    }
}

@Composable
private fun BoxScope.ReaderPage(doc: Doc, editor: PageEditor, library: Library, store: InkStore, tools: Tools, carry: Carry, ink: Int) {
    var view by remember { mutableStateOf<PageView?>(null) }
    val look = colors
    val paper = remember(look, doc.type) { paperOf(look, doc.type) }
    val pdf = pdfOf(doc)
    rememberFaces(editor, library, store, tools)
    LaunchedEffect(editor, ink) { editor.setInk(ink) }
    DisposableEffect(view) {
        val open = view
        onDispose {
            if (open != null && open.width > 0) tools.leaveBeside(doc.id, open.viewport, editor.leaves[open.current].page.id.takeIf { doc.type.paged && open.current > 0 }, open.current + 1)
        }
    }
    AndroidView(
        factory = {
            PageView(it, editor, tools, doc.type, carry.grab(doc.id)).also { made ->
                made.start = tools.placeBeside(doc.id)
                made.startPage = tools.lastPage(doc.id)
                made.contentDescription = tr("Page of {0}", doc.name)
                view = made
            }
        },
        modifier = Modifier.fillMaxSize(),
        update = {
            it.inkColor = ink
            it.colors = paper
            it.pdf = pdf.pages
        },
    )
    if (pdf.missing) Txt(tr("This PDF is still on its way to this device."), Modifier.align(Alignment.Center).padding(24.dp), color = colors.ink3, maxLines = 3)
    val open = view ?: return
    val piece = open.piece
    if (piece != null && !open.busy) Row(Modifier.nextTo(open.viewport.toScreen(piece.area), 12.dp).tray().stopTaps().clip(NotesShapes.control).background(colors.surface)) {
        IconButton(R.drawable.ic_plus, tr("Add to page"), {
            open.forgetPiece()
            carry.add(open, doc.id, piece)
        })
        val scope = rememberCoroutineScope()
        IconButton(R.drawable.ic_copy, tr("Copy"), {
            open.forgetPiece()
            scope.launch { tools.copy(snapshot(open, piece.leaf, piece.area, doc.id, pdf.pages), snapshot = true) }
        })
    } else if (piece == null && !tools.hasGrabbed && carry.held == null && !pdf.missing) Txt(
        tr("Hold a picture or table and drag it to your page. Or draw a box around it with the pen."),
        Modifier.align(Alignment.BottomCenter).padding(12.dp).background(colors.action, NotesShapes.control).padding(horizontal = 14.dp, vertical = 10.dp),
        NotesType.caption, colors.onAction, maxLines = 3,
    )
}
