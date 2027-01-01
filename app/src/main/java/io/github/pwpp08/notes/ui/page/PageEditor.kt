package io.github.pwpp08.notes.ui.page

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.ink.geometry.ImmutableAffineTransform
import androidx.ink.geometry.Intersection.intersects
import androidx.ink.geometry.MutableParallelogram
import androidx.ink.geometry.MutableSegment
import androidx.ink.geometry.MutableVec
import androidx.ink.storage.decode
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import androidx.ink.strokes.StrokeInputBatch
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.Extra
import io.github.pwpp08.notes.data.InkChange
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Link
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.data.NoteColor
import io.github.pwpp08.notes.data.Orientation
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.Sticky
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.Tape
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.data.extra
import io.github.pwpp08.notes.data.layer
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.data.put
import io.github.pwpp08.notes.data.stacking
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.digital.DigitalKind
import io.github.pwpp08.notes.reading.Scrap
import io.github.pwpp08.notes.reading.scribbledOut
import io.github.pwpp08.notes.reading.shortId
import io.github.pwpp08.notes.reading.sourcesOf
import io.github.pwpp08.notes.style.PageFlow
import io.github.pwpp08.notes.style.PaperTint
import io.github.pwpp08.notes.style.Template
import io.github.pwpp08.notes.ui.theme.DarkNotesColors
import io.github.pwpp08.notes.ui.theme.LightNotesColors
import androidx.compose.ui.graphics.toArgb
import io.github.pwpp08.notes.voice.Moment
import java.io.ByteArrayInputStream
import java.util.stream.Collectors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/** What the pen did, read from its saved form. Shared by all versions of a stroke. */
class Trace(val inputs: StrokeInputBatch) {
    /** The pen's path, x and y in turn, in the measure of the stroke itself. */
    val points = StrokeInput().let { at ->
        FloatArray(inputs.size * 2).also { out ->
            for (i in 0 until inputs.size) {
                inputs.populate(i, at)
                out[2 * i] = at.x
                out[2 * i + 1] = at.y
            }
        }
    }
    val box: Bounds? = if (points.isEmpty()) null else {
        var (l, t) = points
        var (r, b) = points
        for (i in points.indices step 2) {
            l = minOf(l, points[i])
            r = maxOf(r, points[i])
            t = minOf(t, points[i + 1])
            b = maxOf(b, points[i + 1])
        }
        Bounds(l, t, r, b)
    }

    companion object {
        fun of(row: StrokeRow) = Trace(StrokeInputBatch.decode(ByteArrayInputStream(row.inputs)))
    }
}

/**
 * A saved stroke. Rows are saved in the measure of their own page; everything here is in the
 * measure of the whole document, where that page starts at [left] and [top].
 * Working out the shape takes most of the time, so it waits until the stroke is looked at.
 * [from] is another version of the same stroke, whose shape may be reused.
 */
class Mark(val row: StrokeRow, val trace: Trace, val ink: Int, val left: Float, val top: Float, private val from: Stroke? = null) {
    val at: Affine = if (left == 0f && top == 0f) row.place else row.place.then(Affine.move(left, top))
    val place get() = at.run { ImmutableAffineTransform(a, b, c, d, e, f) }
    val color get() = if (row.color == StrokeRow.AUTO) ink else row.color

    /** What kind of pen drew it, null for the ordinary one. */
    val look = Look.of(row.look)

    /** How thick it is on the page, however it has been scaled. */
    val width = row.size * at.run { sqrt(abs(a * e - b * d)) }

    private val shaped = lazy {
        val brush = brush(row.kind, row.color, row.size, ink, look = look)
        if (from == null) Stroke(brush, trace.inputs) else if (from.brush == brush) from else from.copy(brush)
    }
    val stroke by shaped

    /** Shaped more finely, for looking at from very close. */
    private val finer = lazy { stroke.copy(brush(row.kind, row.color, row.size, ink, FINE, look)) }

    /** Null for a stroke with nothing to show. Exact, so it needs the shape. */
    val bounds: Bounds? by lazy { stroke.shape.computeBoundingBox()?.let { Bounds(it.xMin, it.yMin, it.xMax, it.yMax).after(at) } }

    /** A box that surely holds the stroke, known without its shape. */
    val reach: Bounds? = trace.box?.grown(row.size * look.widest / 2 + 3)?.after(at)

    fun shape(fine: Boolean) = if (fine) finer.value else stroke

    /** Whether [shape] has its answer at hand. */
    fun ready(fine: Boolean) = if (fine) finer.isInitialized() else from != null || shaped.isInitialized()

    /** The same stroke in another place, color or both. */
    fun with(row: StrokeRow, ink: Int, left: Float, top: Float) =
        Mark(row, trace, ink, left, top, if (shaped.isInitialized()) stroke else from)

    /** The pen's path, x and y in turn. */
    val path: FloatArray get() = trace.points.let { p ->
        FloatArray(p.size) { if (it % 2 == 0) at.x(p[it], p[it + 1]) else at.y(p[it - 1], p[it]) }
    }

    companion object {
        /** Highlighter lies under ink, however late it was drawn. */
        val drawingOrder = compareBy<Mark>({ it.row.kind == StrokeKind.Pen }, { it.row.z }, { it.row.id })

        fun of(row: StrokeRow, ink: Int, left: Float = 0f, top: Float = 0f) = Mark(row, Trace.of(row), ink, left, top)
    }
}

/** Paper size in page units, in the proportions of A4. */
const val SHEET_WIDTH = 840f
const val SHEET_HEIGHT = 1188f

val Page.orientation get() = if ((width ?: SHEET_WIDTH) > (height ?: SHEET_HEIGHT)) Orientation.Landscape else Orientation.Portrait

/** An ordinary sheet, lying this way round. */
fun Page.lying(way: Orientation) = when (way) {
    Orientation.Portrait -> copy(width = null, height = null)
    Orientation.Landscape -> copy(width = SHEET_HEIGHT, height = SHEET_WIDTH)
}

/** Room between two pages, with the page number in it. */
const val SHEET_GAP = 44f

/** Room between the two pages of a spread. */
const val SPINE = 6f

/** A page of a document, laid out below the ones before it. Its ink is measured from [left] and [top]. */
class Leaf(val page: Page, val index: Int, val top: Float, across: Float? = null) {
    val width = page.width ?: SHEET_WIDTH
    val height = page.height ?: SHEET_HEIGHT
    private val margin = page.margin ?: 0f

    /** Pages of different widths share one middle line, unless they lie side by side. */
    val left = across?.plus(margin) ?: ((SHEET_WIDTH - width) / 2)

    /** The whole paper, margins included. */
    val bounds = Bounds(left - margin, top, left + width + margin, top + height)

    /** The page without its margins, where a PDF's page is printed. */
    val printed = Bounds(left, top, left + width, top + height)

    /** Where an item on this page is in the document, before it is turned. */
    fun boundsOf(item: PlacedItem) =
        Bounds(left + item.x, top + item.y, left + item.x + item.width, top + item.y + item.height)

    /**
     * Whether highlighter lets the print of a PDF through here. Not once anything is placed on
     * the page under the ink, because it then has to lie on top of that.
     */
    fun showsThrough(items: List<PlacedItem>) = page.pdfPage != null && items.none { it.pageId == page.id && it.layer == 0 }

    companion object {
        fun laidOut(pages: List<Page>, flow: PageFlow = PageFlow.Down): List<Leaf> {
            var top = 0f
            var across = 0f
            return pages.sortedWith(compareBy({ it.position }, { it.id })).mapIndexed { i, page ->
                if (flow == PageFlow.Down) Leaf(page, i, top).also { top = it.bounds.bottom + SHEET_GAP }
                // Two of a spread almost touch, like the pages of an open book.
                else Leaf(page, i, 0f, across).also { across = it.bounds.right + if (flow == PageFlow.Pairs && i % 2 == 0) SPINE else SHEET_GAP }
            }
        }
    }
}

/** One open document. Every change goes to [save] at once. */
class PageEditor(
    pages: List<Page>,
    strokes: List<StrokeRow>,
    items: List<PlacedItem>,
    private var ink: Int,
    val history: History = History(),
    private val now: () -> Long = System::currentTimeMillis,
    flow: PageFlow = PageFlow.Down,
    private val save: (InkChange) -> Unit,
) {
    /** Which way the pages follow each other. [arrange] changes it. */
    var flow = flow
        private set

    var leaves by mutableStateOf(Leaf.laidOut(pages, flow))
        private set
    private var leafOf = leaves.associateBy { it.page.id }

    /** Everything placed on the pages, lowest first. */
    var items by mutableStateOf(items.sortedWith(stacking))
        private set

    /** The sticky notes among them by their id, which is what their ink names. */
    private var notes = notesOf(items)
    private var foldedAny = notes.values.any(::isFolded)

    private fun notesOf(items: List<PlacedItem>) = items.filter { it.extra is Sticky }.associateBy { it.id }

    /** Tape that was tapped to look under it. Not saved, so all is covered when the document is opened again. */
    var open by mutableStateOf(emptySet<String>())
        private set

    /** In drawing order. */
    var marks: List<Mark> = strokes.parallelStream().map(::read).collect(Collectors.toList()).sortedWith(Mark.drawingOrder)
        private set

    /** The same by place. */
    private var index = MarkIndex(marks)

    /** What the documents and recordings placed here look like, by their id. [refresh] sets it. */
    var faces by mutableStateOf<Map<String, Face>>(emptyMap())
        private set

    var selection by mutableStateOf<Selection?>(null)
        private set

    /** The selected picture is being cropped: its edges can be dragged. Ends when it is let go of. */
    val cropping get() = beingCropped != null && selection?.ids?.singleOrNull() == beingCropped

    private var beingCropped by mutableStateOf<String?>(null)

    /** Called when there is something new to draw. */
    var onChange: () -> Unit = {}

    /** Called before that, with each place where ink or an item came or went, or null for everywhere. */
    var onTouched: (Bounds?) -> Unit = {}

    /** Goes up with every change that is saved, for whoever shows the pages elsewhere. */
    var version by mutableIntStateOf(0)
        private set

    private var topZ = maxOf(strokes.maxOfOrNull { it.z } ?: 0, items.maxOfOrNull { it.z } ?: 0)

    /** The color of ink that goes by the paper, on this page: a page with a color of its own decides it. */
    fun inkFor(pageId: String, plain: Int = ink): Int = PaperTint.of(leafOf[pageId]?.page?.paperTint)
        ?.let { (if (it.night) DarkNotesColors else LightNotesColors).pageInk.toArgb() } ?: plain

    private fun read(row: StrokeRow) = leafOf[row.pageId].let { Mark.of(row, inkFor(row.pageId), it?.left ?: 0f, it?.top ?: 0f) }
    private fun Mark.remade(row: StrokeRow = this.row) = leafOf[row.pageId].let { with(row, inkFor(row.pageId), it?.left ?: 0f, it?.top ?: 0f) }

    /** Lays the pages out the other way. Nothing saved changes, since all of it is measured from its page. */
    fun arrange(to: PageFlow) {
        if (to == flow) return
        finishRubbing(keep = true)
        flow = to
        selection = null
        leaves = Leaf.laidOut(leaves.map { it.page }, to)
        leafOf = leaves.associateBy { it.page.id }
        marks = marks.map { it.remade() }
        index = MarkIndex(marks)
        version++
        onTouched(null)
        onChange()
    }

    /** The page at this place in the document, counting the gap after it. A canvas has only one. */
    fun leafNear(x: Float, y: Float) =
        (if (flow == PageFlow.Down) leaves.lastOrNull { it.top <= y } else leaves.lastOrNull { it.bounds.left - SPINE / 2 <= x }) ?: leaves.first()

    /** Rubbed out in the gesture under way; saved together when it ends. */
    private val rubbed = linkedMapOf<String, Mark>()

    /** What that left of strokes that were only touched in part. */
    private val pieces = linkedMapOf<String, Mark>()

    /** Tape items rubbed out in the gesture under way; saved together when it ends. */
    private val rubbedItems = linkedMapOf<String, PlacedItem>()

    val visible get() = if (rubbed.isEmpty()) marks else (marks.filter { it.row.id !in rubbed } + pieces.values).sortedWith(Mark.drawingOrder)

    /** The sticky note this was written on, or null for ink of the page. */
    fun noteOf(mark: Mark): PlacedItem? = mark.row.onItem?.let(notes::get)

    private var inked: Pair<List<Mark>, Map<String?, List<Mark>>>? = null

    /** The ink on a sticky note that is open, in drawing order. */
    fun inkOn(item: PlacedItem): List<Mark> {
        if (notes.isEmpty() || (item.extra as? Sticky)?.folded != false) return emptyList()
        val all = inkOf(item.id)
        if (rubbed.isEmpty()) return all
        return (all.filter { it.row.id !in rubbed } + pieces.values.filter { it.row.onItem == item.id }).sortedWith(Mark.drawingOrder)
    }

    private fun inkOf(note: String): List<Mark> {
        val now = inked?.takeIf { it.first === marks } ?: (marks to marks.filter { it.row.onItem != null }.groupBy { it.row.onItem }).also { inked = it }
        return now.second[note].orEmpty()
    }

    /** Per-document layers (local JSON, zero DB migration). */
    var layers: LayerStore = LayerStore(null)

    /** Forces the view cache to repaint after layer visibility or lock state changes. */
    fun redrawLayers() {
        version++
        for (leaf in leaves) onTouched(leaf.bounds)
        onChange()
    }

    /** What there may be to see of ink in [area], in drawing order. What is on a folded note or hidden layer is not. */
    fun marksIn(area: Bounds): List<Mark> = index.find(area).let { all ->
        val found = all.filter { m ->
            (!foldedAny || noteOf(m)?.let(::isFolded) != true) &&
                (!layers.hasCustomLayers || layers.isStrokeVisible(m.row.id))
        }
        if (rubbed.isEmpty()) return@let found
        val left = found.filter { it.row.id !in rubbed }
        val cut = pieces.values.filter { it.reach?.touches(area) == true }
        if (cut.isEmpty()) left else (left + cut).sortedWith(Mark.drawingOrder)
    }

    /** Works out the shapes of the ink in [area], so that it can be drawn at once. Not for the screen's thread. */
    fun prepare(area: Bounds) = marksIn(area).parallelStream().forEach { it.shape(fine = false) }

    /** The items that may show in [area], lowest first. */
    fun itemsIn(area: Bounds) = if (items.isEmpty()) items else items.filter {
        it.id !in rubbedItems &&
            (!layers.hasCustomLayers || layers.isItemVisible(it.id)) &&
            reachOf(it).touches(area)
    }

    /** The upright box around an item as it lies on the page. */
    fun reachOf(item: PlacedItem) = boundsOf(item).turned(item.turn)

    fun leaf(pageId: String) = leafOf[pageId]

    /** The paper that cuts this ink off. */
    fun paperOf(pageId: String) = leafOf[pageId]?.bounds

    /** Where an item is in the measure of the document, before it is turned. */
    fun boundsOf(item: PlacedItem) = (leafOf[item.pageId] ?: leaves[0]).boundsOf(item)

    /** The topmost item at a point of the document. */
    fun itemAt(x: Float, y: Float) = items.lastOrNull { boundsOf(it).holds(x, y, it.turn) && !it.isAway(notes) }

    /** The topmost one that [fits]. */
    fun itemAt(x: Float, y: Float, fits: (PlacedItem) -> Boolean) = items.lastOrNull { fits(it) && boundsOf(it).holds(x, y, it.turn) && !it.isAway(notes) }

    /** The sticky note that ink at this point goes on. */
    fun noteAt(x: Float, y: Float) = if (notes.isEmpty()) null else itemAt(x, y) { it.extra is Sticky && !isFolded(it) }

    /** Tape that hides this point. */
    fun coverAt(x: Float, y: Float) = itemAt(x, y) { it.extra is Tape && it.id !in open }

    /** Whether something on a note is folded away with it. */
    fun isAway(item: PlacedItem) = item.isAway(notes)

    fun refresh(faces: Map<String, Face>) {
        val changed = items.filter { this.faces[it.shown] !== faces[it.shown] }
        this.faces = faces
        version++
        for (i in changed) onTouched(reachOf(i))
        onChange()
    }

    fun setInk(color: Int) {
        if (color == ink) return
        ink = color
        marks = marks.map { if (it.row.color == StrokeRow.AUTO) it.remade() else it }
        index = MarkIndex(marks)
        version++
        onTouched(null)
        onChange()
    }

    /** Takes a finished stroke, drawn from the point [x], [y] of the page it is on, on that page or on a sticky [note]. */
    fun add(stroke: Stroke, kind: StrokeKind, preset: Preset, pageId: String, x: Float = 0f, y: Float = 0f, moment: Moment? = null, note: String? = null) {
        if (!stroke.inputs.isEmpty()) add(markOf(stroke.inputs, kind, preset, pageId, x, y, moment, stroke, note))
    }

    private fun add(mark: Mark) = commit(InkChange(added = listOf(mark.row)), mapOf(mark.row.id to mark))

    /** A stroke that is not in the document yet. [drawn] is its shape, if that is known. */
    fun markOf(inputs: StrokeInputBatch, kind: StrokeKind, preset: Preset, pageId: String, x: Float, y: Float, moment: Moment?, drawn: Stroke? = null, note: String? = null, id: String = newId()): Mark {
        val look = preset.look?.key?.takeIf { kind == StrokeKind.Pen }
        val row = StrokeRow(id, pageId, ++topZ, kind, preset.color, preset.size, Affine.move(x, y), inputs.bytes(), now(), moment?.recording, moment?.at, look, note)
        // The stroke just drawn is reused, so the first redraw costs nothing.
        return leafOf[pageId].let { Mark(row, Trace(inputs), inkFor(pageId), it?.left ?: 0f, it?.top ?: 0f, drawn) }
    }

    /** Puts [clean] where [drawn] was. Two steps, so that undoing once brings back what the hand drew. */
    fun addShape(drawn: Mark, clean: Mark) {
        add(drawn)
        commit(InkChange(removed = listOf(drawn.row), added = listOf(clean.row)), mapOf(clean.row.id to clean))
    }

    /** Removes [removeIds] and adds [added] in a single undoable step. */
    fun replaceStrokes(removeIds: Set<String>, added: List<Mark>) {
        val removed = marks.filter { it.row.id in removeIds }.map { it.row }
        if (removed.isEmpty() && added.isEmpty()) return
        commit(InkChange(removed = removed, added = added.map { it.row }), added.associateBy { it.row.id })
    }

    /**
     * Deletes what the newest stroke was scribbled over, and the scribble with it. A step of its own
     * after the stroke, so that undoing it once leaves a drawing that only looked like a scribble.
     */
    fun deleteScribbled(): Boolean {
        // Shading with a pencil looks just like it.
        val scribble = marks.maxByOrNull { it.row.z }?.takeIf { it.row.kind == StrokeKind.Pen && it.look != Look.Pencil } ?: return false
        val area = scribble.reach ?: return false
        val under = marksIn(area).filter { it !== scribble && it.row.kind == StrokeKind.Pen && it.row.pageId == scribble.row.pageId && noteOf(it) == noteOf(scribble) && it.path.isNotEmpty() }
        val gone = scribbledOut(scribble.path, under.map { Scrap(it.row.id, it.row.z, it.path) }).map { it.id }.toSet()
        if (gone.isEmpty()) return false
        commit(InkChange(removed = under.map { it.row }.filter { it.id in gone } + scribble.row))
        return true
    }

    // Pages

    /** Puts an empty page after the given one, on the same paper. */
    fun addPage(after: Int = leaves.lastIndex) {
        val new = leaves[after].page.run {
            Page(newId(), docId, after + 1, now(), paper = paper, paperTint = paperTint, template = template, width = width, height = height, margin = margin)
        }
        val later = leaves.drop(after + 1).map { it.page }
        commit(InkChange(pagesRemoved = later, pagesAdded = listOf(new) + later.map { it.copy(position = it.position + 1, changedAt = now()) }))
    }

    /** Takes a page away with everything on it. The last one stays. */
    fun deletePage(index: Int) {
        if (leaves.size == 1) return
        selection = null
        val gone = leaves[index].page
        val later = leaves.drop(index + 1).map { it.page }
        commit(
            InkChange(
                removed = marks.map { it.row }.filter { it.pageId == gone.id },
                itemsRemoved = items.filter { it.pageId == gone.id },
                pagesRemoved = listOf(gone) + later,
                pagesAdded = later.map { it.copy(position = it.position - 1, changedAt = now()) },
            ),
        )
    }

    /** Moves a page to another place, with everything on it. */
    fun movePage(from: Int, to: Int) {
        if (from == to || from !in leaves.indices || to !in leaves.indices) return
        selection = null
        val order = leaves.map { it.page }.toMutableList().apply { add(to, removeAt(from)) }
        val changed = order.withIndex().filter { (i, page) -> page.position != i }
        commit(InkChange(pagesRemoved = changed.map { it.value }, pagesAdded = changed.map { (i, page) -> page.copy(position = i, changedAt = now()) }))
    }

    /** Extra paper on both sides of every page. What was written there comes back with it. */
    fun setMargin(margin: Float) {
        val pages = leaves.map { it.page }.filter { (it.margin ?: 0f) != margin }
        if (pages.isEmpty()) return
        selection = null
        commit(InkChange(pagesRemoved = pages, pagesAdded = pages.map { it.copy(margin = margin, changedAt = now()) }))
    }

    /** The paper of every page but the PDF's own, plain or with a [template] printed on it. */
    fun setPaper(paper: Paper, template: Template? = null) {
        val pages = leaves.map { it.page }.filter { it.pdfPage == null }
        commit(InkChange(pagesRemoved = pages, pagesAdded = pages.map { it.copy(paper = paper, template = template?.key, changedAt = now()) }))
    }

    /** The paper color of every page but the PDF's own. */
    fun setPaperTint(tint: String?) {
        val pages = leaves.map { it.page }.filter { it.pdfPage == null && it.paperTint != tint }
        if (pages.isEmpty()) return
        commit(InkChange(pagesRemoved = pages, pagesAdded = pages.map { it.copy(paperTint = tint, changedAt = now()) }))
    }

    /**
     * Turns every page but the PDF's own. What is written on a page stays where it is, unless it
     * would fall off the edge: then all of it is made just small enough to fit.
     */
    fun setOrientation(way: Orientation) {
        val turning = leaves.filter { it.page.pdfPage == null && it.page.orientation != way }
        if (turning.isEmpty()) return
        selection = null
        val removed = ArrayList<StrokeRow>()
        val added = ArrayList<StrokeRow>()
        val itemsRemoved = ArrayList<PlacedItem>()
        val itemsAdded = ArrayList<PlacedItem>()
        val turned = turning.map { leaf ->
            val page = leaf.page.lying(way).copy(changedAt = now())
            val rows = marks.filter { it.row.pageId == leaf.page.id }
            val placed = items.filter { it.pageId == leaf.page.id }
            val used = (rows.mapNotNull { it.bounds } + placed.map(::reachOf)).reduceOrNull(Bounds::plus)
            if (used != null) {
                // What already lay beyond the edge does not count.
                val right = minOf(used.right, leaf.printed.right) - leaf.left
                val bottom = minOf(used.bottom, leaf.printed.bottom) - leaf.top
                val by = minOf(1f, (page.width ?: SHEET_WIDTH) / maxOf(right, 1f), (page.height ?: SHEET_HEIGHT) / maxOf(bottom, 1f))
                if (by < 1f) {
                    for (m in rows) {
                        removed += m.row
                        added += m.row.copy(place = m.row.place.then(Affine.scale(by, 0f, 0f)), changedAt = now())
                    }
                    for (i in placed) {
                        itemsRemoved += i
                        itemsAdded += i.scaled(by).copy(x = i.x * by, y = i.y * by, width = i.width * by, height = i.height * by, changedAt = now())
                    }
                }
            }
            page
        }
        commit(InkChange(removed, added, turning.map { it.page }, turned, itemsRemoved, itemsAdded))
    }

    /** Marks a page with a color and perhaps a name, or with null takes the bookmark away. */
    fun setBookmark(pageId: String, color: Int?, name: String? = null) {
        val page = leafOf[pageId]?.page ?: return
        val new = page.copy(bookmark = color, bookmarkName = name?.trim()?.takeIf { it.isNotEmpty() && color != null }, changedAt = now())
        if (new.bookmark != page.bookmark || new.bookmarkName != page.bookmarkName) commit(InkChange(pagesRemoved = listOf(page), pagesAdded = listOf(new)))
    }

    // Things on the page

    /** Puts something on a page, on top of what is there. [make] gets the page's id and the item's z. */
    fun addItem(leaf: Leaf, make: (pageId: String, z: Long) -> PlacedItem): PlacedItem =
        make(leaf.page.id, ++topZ).also { commit(InkChange(itemsAdded = listOf(it))) }

    /** Puts typed words, tape, a note or a link on the page that [box], in the measure of the document, is on. */
    fun put(extra: Extra, box: Bounds, with: PlacedItem.() -> PlacedItem = { this }): PlacedItem = drafted(extra.json(), box).with().also { commit(InkChange(itemsAdded = listOf(it))) }

    /** The same without putting it there yet. */
    fun drafted(extra: Extra, box: Bounds) = drafted(extra.json(), box)

    fun drafted(data: String, box: Bounds): PlacedItem {
        val leaf = leafNear(box.centerX, box.centerY)
        return PlacedItem(
            newId(), leaf.page.id, ++topZ, ItemKind.Image, box.left - leaf.left, box.top - leaf.top, box.right - box.left, box.bottom - box.top,
            data = data, createdAt = now(),
        )
    }

    /** Puts a table on the page, by the JSON of its Digital. */
    fun addTable(data: String, box: Bounds) = drafted(data, box).also { commit(InkChange(itemsAdded = listOf(it))) }

    /** Puts [item] where some ink was. */
    fun replace(ink: Set<String>, item: PlacedItem) {
        selection = null
        commit(InkChange(removed = marks.filter { it.row.id in ink }.map { it.row }, itemsAdded = listOf(item)))
    }

    /** Shows and saves something that is still being made, such as words while they are typed. [made] turns all of it into one step. */
    fun making(before: PlacedItem?, after: PlacedItem?) {
        if (before != after) show(InkChange(itemsRemoved = listOfNotNull(before), itemsAdded = listOfNotNull(after)))
    }

    /** Records what [making] did since [before] as one step. */
    fun made(before: PlacedItem?, after: PlacedItem?) {
        if (before?.copy(changedAt = 0) != after?.copy(changedAt = 0)) history.record(InkChange(itemsRemoved = listOfNotNull(before), itemsAdded = listOfNotNull(after)))
    }

    /** Gives the notes and tape that are selected another color. */
    fun recolor(color: NoteColor) {
        val old = selectedItems().filter { it.extra is Sticky || it.extra is Tape }
        val new = old.map { item ->
            item.copy(data = item.extra.let { if (it is Sticky) it.copy(color = color) else (it as Tape).copy(color = color) }.json(), changedAt = now())
        }
        if (old.isNotEmpty()) commit(InkChange(itemsRemoved = old, itemsAdded = new))
    }

    fun changeItem(item: PlacedItem) {
        val old = items.find { it.id == item.id } ?: return
        commit(InkChange(itemsRemoved = listOf(old), itemsAdded = listOf(item.copy(changedAt = now()))))
        selection?.ids?.let { if (item.id in it) selectOnly(it) }
    }

    /** Takes an item away, and a sticky note with everything on it. */
    fun removeItem(id: String) {
        val old = items.find { it.id == id } ?: return
        if (selection?.ids?.contains(id) == true) selection = null
        commit(InkChange(removed = inkOf(id).map { it.row }, itemsRemoved = listOf(old) + thingsOn(setOf(id))))
    }

    /** Typed words and links that go along with these sticky notes. */
    private fun thingsOn(notes: Set<String>) = items.filter { it.extra?.on?.let(notes::contains) == true }

    // Sticky notes and tape

    private fun isFolded(item: PlacedItem) = (item.extra as? Sticky)?.folded == true

    /**
     * Folds a note away to a small square where its corner is, or opens it again. Where nothing
     * may be changed, as on a phone, it is not [kept].
     */
    fun fold(id: String, away: Boolean, kept: Boolean = true) {
        val old = items.find { it.id == id } ?: return
        val note = old.extra as? Sticky ?: return
        if (note.folded == away) return
        val box = boundsOf(old)
        // A note that was made larger, or is for a canvas seen from far, folds to a larger square.
        val side = if (away) maxOf(old.width, old.height) * Sticky.FOLDED / Sticky.SIDE else old.width
        val by = side / Sticky.FOLDED
        if (by <= 0f) return
        val wide = if (away) side else note.width * by
        val high = if (away) side else note.height * by
        // Its upper right corner stays where it is.
        val part = Bounds(box.right - wide, box.top, box.right, box.top + high).cutFrom(box, old.turn)
        val new = old.copy(data = note.copy(folded = away, width = old.width / by, height = old.height / by).json()).let {
            val leaf = leafOf[old.pageId] ?: return
            it.copy(x = part.left - leaf.left, y = part.top - leaf.top, width = wide, height = high, changedAt = now())
        }
        selection = null
        val change = InkChange(itemsRemoved = listOf(old), itemsAdded = listOf(new))
        if (kept) commit(change) else show(change, keep = false)
    }

    /** Whether a point is on the corner by which an open note is folded away, which counts as at least [least] wide. */
    fun onCorner(note: PlacedItem, x: Float, y: Float, least: Float): Boolean {
        val box = boundsOf(note)
        val back = turning(box, -note.turn)
        val corner = maxOf((note.extra as Sticky).corner(note.width, note.height), minOf(least, minOf(note.width, note.height) / 2))
        return Bounds(box.right - corner, box.top, box.right, box.top + corner).contains(back.x(x, y), back.y(x, y))
    }

    /** Opens tape, or covers what is under it again. */
    fun peek(id: String, look: Boolean = id !in open) {
        if ((id in open) == look) return
        open = if (look) open + id else open - id
        items.find { it.id == id }?.let { onTouched(reachOf(it)) }
        onChange()
    }

    /** Toggles an arrow connection from one sticky note to another on the same page. */
    fun linkSticky(fromId: String, toId: String) {
        if (fromId == toId) return
        val old = items.find { it.id == fromId } ?: return
        val note = old.extra as? Sticky ?: return
        val next = if (toId in note.linksTo) note.linksTo - toId else note.linksTo + toId
        val updated = old.copy(data = note.copy(linksTo = next).json(), changedAt = now())
        commit(InkChange(itemsRemoved = listOf(old), itemsAdded = listOf(updated)))
    }

    /** Links or unlinks a flashcard id on a Tape item to turn it into an active-recall mask. */
    fun linkTapeCard(tapeId: String, cardId: String?) {
        val old = items.find { it.id == tapeId } ?: return
        val tape = old.extra as? Tape ?: return
        if (tape.cardId == cardId) return
        val updated = old.copy(data = tape.copy(cardId = cardId).json(), changedAt = now())
        commit(InkChange(itemsRemoved = listOf(old), itemsAdded = listOf(updated)))
    }

    fun coverAll() = open.forEach { peek(it, false) }

    /** Lets everything in [area] be seen: opens the tape over it, and the note it is on. */
    fun uncover(area: Bounds, kept: Boolean) {
        for (i in items) if (i.extra is Tape && reachOf(i).touches(area)) peek(i.id, true)
        if (foldedAny) index.find(area).mapNotNull(::noteOf).filter(::isFolded).distinct().forEach { fold(it.id, false, kept) }
    }

    private fun commit(change: InkChange, ready: Map<String, Mark> = emptyMap()) {
        val active = layers.activeLayerId
        if (active != DocLayer.BASE_ID) {
            val removedStrokeIds = change.removed.map { it.id }.toSet()
            for (s in change.added) if (s.id !in removedStrokeIds) layers.assignStroke(s.id, active)
            val removedItemIds = change.itemsRemoved.map { it.id }.toSet()
            for (i in change.itemsAdded) if (i.id !in removedItemIds) layers.assignItem(i.id, active)
        }
        val whole = withStaleAnswers(change)
        history.record(whole)
        show(whole, ready)
    }

    /**
     * A written answer goes with what it answers: once a stroke it was worked out from is gone, so
     * is the answer, in the same step, so that one undo brings both back.
     */
    private fun withStaleAnswers(change: InkChange): InkChange {
        if (change.removed.isEmpty()) return change
        val staying = change.added.mapTo(HashSet()) { it.id }
        val gone = change.removed.mapNotNullTo(HashSet()) { row -> row.id.takeIf { it !in staying } }
        if (gone.isEmpty()) return change
        val short = gone.mapTo(HashSet(), ::shortId)
        val stale = marks.map { it.row }.filter { row -> row.id !in gone && row.id !in staying && sourcesOf(row.id).any(short::contains) }
        if (stale.isEmpty()) return change
        return change.run { InkChange(removed + stale, added, pagesRemoved, pagesAdded, itemsRemoved, itemsAdded) }
    }

    /**
     * Takes over what another tablet changed. [seen] is the [version] from before the rows were
     * read; false means something was drawn since, so they have to be read again. This cannot be
     * undone from here, but what the person did themselves still can.
     */
    fun takeOver(pages: List<Page>, strokes: List<StrokeRow>, items: List<PlacedItem>, seen: Int): Boolean {
        if (version != seen) return false
        // A document that was deleted elsewhere closes by itself.
        if (pages.isEmpty()) return true
        val oldPages = leaves.associate { it.page.id to it.page }
        val oldItems = this.items.associateBy { it.id }
        val oldStrokes = marks.associate { it.row.id to it.row }
        val change = InkChange(
            removed = strokes.map { it.id }.toSet().let { ids -> oldStrokes.values.filter { it.id !in ids } },
            added = strokes.filter { new -> oldStrokes[new.id]?.same(new) != true },
            pagesRemoved = oldPages.values - pages.toSet(),
            pagesAdded = pages.filter { it != oldPages[it.id] },
            itemsRemoved = oldItems.values - items.toSet(),
            itemsAdded = items.filter { it != oldItems[it.id] },
        )
        val lists = change.run { listOf(removed, added, pagesRemoved, pagesAdded, itemsRemoved, itemsAdded) }
        if (lists.all { it.isEmpty() }) return true
        topZ = maxOf(topZ, strokes.maxOfOrNull { it.z } ?: 0, items.maxOfOrNull { it.z } ?: 0)
        val touched = (change.removed + change.added).map { it.id }.toSet()
        if (selection?.ids?.any { it in touched } == true) selection = null
        show(change, keep = false)
        return true
    }

    private fun show(change: InkChange, ready: Map<String, Mark> = emptyMap(), keep: Boolean = true) {
        val repaged = change.pagesRemoved.isNotEmpty() || change.pagesAdded.isNotEmpty()
        if (repaged) {
            val moved = (change.pagesRemoved + change.pagesAdded).map { it.id }.toSet()
            leaves = Leaf.laidOut(leaves.map { it.page }.filter { it.id !in moved } + change.pagesAdded, flow)
            leafOf = leaves.associateBy { it.page.id }
        }
        val touched = ArrayList<Bounds>()
        if (change.itemsRemoved.isNotEmpty() || change.itemsAdded.isNotEmpty()) {
            val altered = (change.itemsRemoved + change.itemsAdded).map { it.id }.toSet()
            touched += (items.filter { it.id in altered } + change.itemsAdded).map(::reachOf)
            val before = notes
            items = (items.filter { it.id !in altered } + change.itemsAdded).sortedWith(stacking)
            notes = notesOf(items)
            foldedAny = notes.values.any(::isFolded)
            // Ink can reach over the edge of its note, and is ink of the page once that is gone.
            for (id in altered) if (id in before || id in notes) for (m in inkOf(id)) m.reach?.let { touched += it }
        }
        val next = ArrayList(marks)
        val old = HashMap<String, Mark>()
        val gone = (change.removed + change.added).mapTo(HashSet()) { it.id }
        // A new stroke is in no list yet, and looking for it among thousands would cost a frame.
        if (change.removed.isNotEmpty() || ready.isEmpty()) next.removeAll { m -> (m.row.id in gone).also { if (it) old[m.row.id] = m } }
        val new = change.added.map { row -> ready[row.id] ?: old[row.id]?.remade(row) ?: read(row) }
        if (new.size == 1) next.add(-next.binarySearch(new[0], Mark.drawingOrder) - 1, new[0])
        else if (new.isNotEmpty()) (next + new).sortedWith(Mark.drawingOrder).let { next.clear(); next.addAll(it) }
        if (repaged) {
            next.replaceAll { m -> leafOf[m.row.pageId].let { if (it == null || it.top == m.top && it.left == m.left && m.ink == inkFor(m.row.pageId)) m else m.remade() } }
            index = MarkIndex(next)
        } else {
            old.values.forEach(index::remove)
            new.forEach(index::add)
            for (m in old.values + new) m.reach?.let { touched += it }
        }
        marks = next
        version++
        if (keep) save(change)
        if (repaged) onTouched(null) else touched.forEach(onTouched)
        onChange()
    }

    fun undo() = step(history::undo)

    fun redo() = step(history::redo)

    /** A picture that is being cropped stays in hand, as long as it is there. */
    private fun step(take: () -> InkChange?) {
        // What is being rubbed out right now is a step too, and the newest one.
        finishRubbing(keep = true)
        val cropped = selection?.ids?.takeIf { cropping }?.single()
        selection = null
        take()?.let { show(it) }
        if (cropped != null && items.any { it.id == cropped }) startCropping(cropped)
    }

    // Eraser

    private val rubber = MutableParallelogram()

    /**
     * Rubs out every stroke touched between two points of the eraser's path, or with [parts] only
     * what it touches of them. With [onlyHighlighter] writing stays; with [onlyTape] only tape goes.
     */
    fun rub(x0: Float, y0: Float, x1: Float, y1: Float, radius: Float, parts: Boolean = false, onlyHighlighter: Boolean = false, onlyTape: Boolean = false) {
        val area = Bounds(minOf(x0, x1), minOf(y0, y1), maxOf(x0, x1), maxOf(y0, y1)).grown(radius)
        if (onlyTape) {
            var any = false
            for (item in itemsIn(area)) {
                if (item.extra !is Tape) continue
                if (!itemTouched(item, x0, y0, x1, y1, radius)) continue
                rubbedItems[item.id] = item
                onTouched(reachOf(item))
                any = true
            }
            if (any) onChange()
            return
        }
        rubber.populateFromSegmentAndPadding(MutableSegment(MutableVec(x0, y0), MutableVec(x1, y1)), radius)
        // Nothing is rubbed out that cannot be seen: what is under tape, or under the note that the eraser is on.
        if (coverAt(x1, y1) != null) return
        val note = noteAt(x1, y1)
        val near = marksIn(area).filter { (!onlyHighlighter || it.row.kind == StrokeKind.Highlighter) && noteOf(it) == note }
        var any = false
        for (m in near) {
            val left = if (parts || m.look?.broken == true) m.spared(x0, y0, x1, y1, radius) else null
            // Between two dots there is no ink to touch, but there is a line.
            if (if (parts) left == null else left == null && (m.bounds?.touches(area) != true || !m.stroke.shape.intersects(rubber, m.place))) continue
            any = true
            // A piece that is cut again was never saved.
            if (pieces.remove(m.row.id) == null) rubbed[m.row.id] = m
            if (parts) for (p in left.orEmpty()) m.cut(p).let { pieces[it.row.id] = it }
            m.reach?.let(onTouched)
        }
        if (any) onChange()
    }

    /** Whether a segment padded by [radius] reaches an item's box, respecting its rotation. */
    private fun itemTouched(item: PlacedItem, x0: Float, y0: Float, x1: Float, y1: Float, radius: Float): Boolean {
        val box = boundsOf(item)
        if (item.turn == 0f) return segmentTouches(x0, y0, x1, y1, box.grown(radius))
        val back = turning(box, -item.turn)
        return segmentTouches(back.x(x0, y0), back.y(x0, y0), back.x(x1, y1), back.y(x1, y1), box.grown(radius))
    }

    /** What stays of a stroke, or null when the eraser does not touch it. Its round ends stop where the eraser was. */
    private fun Mark.spared(x0: Float, y0: Float, x1: Float, y1: Float, radius: Float): List<Stretch>? {
        val back = at.inverse() ?: return null
        if (width <= 0f) return null
        val path = trace.points
        val reach = radius * row.size / width + row.size / 2
        val left = spared(path, back.x(x0, y0), back.y(x0, y0), back.x(x1, y1), back.y(x1, y1), reach)
        if (left.singleOrNull() == Stretch(0.0, path.size / 2 - 1.0)) return null
        // Or rubbing would leave dots.
        return left.filter { path.lengthOf(it) > row.size / 2 }
    }

    private fun Mark.cut(part: Stretch): Mark {
        val (inputs, began) = trace.inputs.part(part)
        val piece = row.copy(id = newId(), inputs = inputs.bytes(), changedAt = now(), recordedAt = row.recordedAt?.plus(began))
        return Mark(piece, Trace(inputs), ink, left, top)
    }

    fun finishRubbing(keep: Boolean) {
        val gone = rubbed.values.toList()
        val left = pieces.toMap()
        val goneItems = rubbedItems.values.toList()
        rubbed.clear()
        pieces.clear()
        rubbedItems.clear()
        if (keep && (gone.isNotEmpty() || goneItems.isNotEmpty())) {
            if (goneItems.isNotEmpty()) {
                val ids = goneItems.map { it.id }.toSet()
                if (selection?.ids?.any { it in ids } == true) selection = null
                open = open - ids
            }
            return commit(InkChange(removed = gone.map { it.row }, added = left.values.map { it.row }, itemsRemoved = goneItems), left)
        }
        for (m in gone) m.reach?.let(onTouched)
        for (i in goneItems) onTouched(reachOf(i))
        onChange()
    }

    /** Removes all ink and items on the given page, as one undoable step. Does nothing when it is already empty. */
    fun clearPage(pageId: String) {
        finishRubbing(keep = true)
        val rows = marks.map { it.row }.filter { it.pageId == pageId }
        val placed = items.filter { it.pageId == pageId }
        if (rows.isEmpty() && placed.isEmpty()) return
        val ids = rows.map { it.id }.toSet() + placed.map { it.id }
        if (selection?.ids?.any { it in ids } == true) selection = null
        open = open - placed.map { it.id }.toSet()
        commit(InkChange(removed = rows, itemsRemoved = placed))
    }

    // Lasso

    private fun PlacedItem.matches(images: Boolean, text: Boolean, extras: Boolean): Boolean = when (extra) {
        is Words -> text
        is Sticky, is Tape, is Link -> extras
        null -> if (data?.let(Digital::of) != null) extras else images
    }

    fun select(loop: Loop, ink: Boolean = true, images: Boolean = true, text: Boolean = true, extras: Boolean = true) {
        val area = loop.bounds ?: return selectOnly(emptySet())
        val placed = items.filter { it.matches(images, text, extras) && loop.holds(boundsOf(it).spread(it.turn)) && !it.isAway(notes) }.map { it.id }.toSet()
        val picked = if (!ink) emptySet() else marksIn(area).filter { loop.holds(it.path) && !isUnder(it, placed) }.map { it.row.id }.toSet()
        val strokes = if (picked.isEmpty()) picked else picked + withFloatingMarks(picked, placed)
        selectOnly(strokes + placed + linkedTo(strokes, placed, extras))
    }

    /** Grabs orphaned dots, accents, and short crossbars sitting directly above selected letters. */
    private fun withFloatingMarks(selectedIds: Set<String>, placed: Set<String>): Set<String> {
        val selectedMarks = marks.filter { it.row.id in selectedIds && it.row.kind == StrokeKind.Pen }
        val boxes = selectedMarks.mapNotNull { it.bounds }
        if (boxes.isEmpty()) return emptySet()
        val heights = boxes.map { it.bottom - it.top }.filter { it > 0f }.sorted()
        val scale = heights.getOrElse(heights.size / 2) { 1f }.coerceAtLeast(8f)
        val group = boxes.reduce(Bounds::plus)
        val search = Bounds(group.left - 0.5f * scale, group.top - 1.1f * scale, group.right + 0.5f * scale, group.bottom + 0.2f * scale)
        val extra = HashSet<String>()
        for (mark in marksIn(search)) {
            if (mark.row.id in selectedIds || mark.row.kind != StrokeKind.Pen || isUnder(mark, placed)) continue
            val b = mark.bounds ?: continue
            val w = b.right - b.left
            val h = b.bottom - b.top
            val small = maxOf(w, h) <= 0.6f * scale || (h <= 0.35f * scale && w <= 1.5f * scale)
            if (!small) continue
            val belongs = boxes.any { m ->
                val gapX = maxOf(0f, maxOf(m.left - b.right, b.left - m.right))
                val above = b.bottom <= m.top + 0.4f * scale && m.top - b.bottom <= 0.9f * scale
                above && gapX <= 0.4f * scale
            }
            if (belongs) extra += mark.row.id
        }
        return extra
    }

    fun selectRect(bounds: Bounds, ink: Boolean = true, images: Boolean = true, text: Boolean = true, extras: Boolean = true) {
        val placed = items.filter { it.matches(images, text, extras) && reachOf(it).touches(bounds) && !it.isAway(notes) }.map { it.id }.toSet()
        val strokes = if (!ink) emptySet() else marksIn(bounds).filter { pathTouches(it.path, bounds) && !isUnder(it, placed) }.map { it.row.id }.toSet()
        selectOnly(strokes + placed + linkedTo(strokes, placed, extras))
    }

    /** A link goes where its word goes. */
    private fun linkedTo(strokes: Set<String>, placed: Set<String>, extras: Boolean): List<String> {
        if (!extras || strokes.isEmpty()) return emptyList()
        return items.filter { it.extra is Link && it.id !in placed }.filter { link ->
            val box = boundsOf(link)
            val word = marksIn(box).filter { m -> m.bounds?.let { box.contains(it.centerX, it.centerY) } == true }
            word.isNotEmpty() && word.all { it.row.id in strokes }
        }.map { it.id }
    }

    /** Whether ink lies hidden under a sticky note that is not among [taken] itself. */
    private fun isUnder(mark: Mark, taken: Set<String>): Boolean {
        if (notes.isEmpty()) return false
        val box = mark.bounds ?: return false
        val over = noteAt(box.centerX, box.centerY) ?: return false
        return over.id != mark.row.onItem && over.id !in taken
    }

    /**
     * Selects the handwritten word at a point, or the whole [sentence] it is in, and says whether
     * there was one within [slop] of it. On a sticky note only that note's ink counts.
     */
    fun selectWritten(x: Float, y: Float, sentence: Boolean, paged: Boolean, slop: Float, extras: Boolean = true): Boolean {
        if (coverAt(x, y) != null) return false
        val note = noteAt(x, y)?.id
        val leaf = leafNear(x, y)
        // A canvas has no pages to stop at, so only what is written near by is looked through.
        val near = if (paged) leaf.bounds.grown(slop) else Bounds(x - NEAR, y - NEAR, x + NEAR, y + NEAR)
        val strokes = marksIn(near).mapNotNull { m ->
            if (m.row.kind != StrokeKind.Pen || m.row.onItem != note || (note == null && isUnder(m, emptySet()))) return@mapNotNull null
            m.bounds?.let { ReflowStroke(m.row.id, it) }
        }
        val ids = writtenAt(strokes, x, y, sentence, slop) ?: return false
        selectOnly(ids + linkedTo(ids, emptySet(), extras))
        return true
    }

    fun selectItem(id: String) = selectOnly(setOf(id))

    /** Shows a picture as the table or chart that was read from it, or as the picture again. Its middle and its width stay. */
    fun setData(id: String, data: String?, width: Float, height: Float) {
        val old = items.find { it.id == id } ?: return
        val x = old.x + (old.width - width) / 2
        val y = old.y + (old.height - height) / 2
        // Never off the top or the left of the paper, where its buttons would be out of reach.
        changeItem(old.copy(data = data, x = if (old.x >= 0) maxOf(0f, x) else x, y = if (old.y >= 0) maxOf(0f, y) else y, width = width, height = height))
    }

    /** Selects a picture so that its edges can be dragged. */
    fun startCropping(id: String) {
        if (items.none { it.id == id && it.kind == ItemKind.Image && it.data == null }) return
        selectItem(id)
        beingCropped = id
        onChange()
    }

    fun stopCropping() {
        beingCropped = null
        onChange()
    }

    /** Leaves only [part] of the picture in hand to be seen, a box within the whole of it before it is turned. */
    fun crop(part: Bounds) {
        val item = selectedItems().singleOrNull()?.takeIf { it.kind == ItemKind.Image } ?: return
        val old = boundsOf(item)
        if (part == old) return
        val new = item.settled(part.cutFrom(old, item.turn), item.turn).copy(crop = Crop.of(part, item.wholeOf(old)).text())
        commit(InkChange(itemsRemoved = listOf(item), itemsAdded = listOf(new)))
        selectOnly(setOf(item.id))
    }

    private val PlacedItem.table get() = data?.takeIf { kind == ItemKind.Image && extra == null }?.let(Digital::of)?.takeIf { it.kind == DigitalKind.Table }

    private fun selectOnly(ids: Set<String>) {
        if (ids != selection?.ids) beingCropped = null
        val ink = marks.filter { it.row.id in ids }.mapNotNull { it.bounds }
        val placed = items.filter { it.id in ids }
        val one = placed.singleOrNull().takeIf { ink.isEmpty() }
        selection = if (one != null) Selection(ids, boundsOf(one), one.turn, hasInk = false, onlyInk = false, rewraps = one.table != null)
        else (ink + placed.map { boundsOf(it).turned(it.turn) }).reduceOrNull(Bounds::plus)?.let {
            Selection(ids, it, hasInk = ink.isNotEmpty(), onlyInk = ink.isNotEmpty() && placed.isEmpty())
        }
        onChange()
    }

    fun deselect() {
        if (selection == null) return
        selection = null
        onChange()
    }

    private fun selected() = selection?.let { s -> marks.filter { it.row.id in s.ids } }.orEmpty()

    private fun selectedItems() = selection?.let { s -> items.filter { it.id in s.ids } }.orEmpty()

    /** What goes along when something is done to the selection: also what is on the notes in it. */
    private fun taken(): Pair<List<Mark>, List<PlacedItem>> {
        val placed = selectedItems()
        val on = placed.filter { it.id in notes }.map { it.id }.toSet()
        if (on.isEmpty()) return selected() to placed
        val ids = selection?.ids.orEmpty()
        return marks.filter { it.row.id in ids || it.row.onItem in on } to (placed + thingsOn(on)).distinct()
    }

    /** All that is lifted off the page when the selection is dragged. Notes bring their ink by themselves. */
    val inHand: Set<String> get() = selection?.ids.orEmpty().let { ids -> if (notes.isEmpty()) ids else ids + thingsOn(ids).map { it.id } }

    /** The sticky note that something at a point goes on, unless that note is being moved too. */
    private fun onto(x: Float, y: Float, moving: Set<String>) = noteAt(x, y)?.id?.takeIf { it !in moving }

    /** Letters grow and shrink with their box. */
    private fun PlacedItem.scaled(by: Float) = (extra as? Words)?.let { copy(data = it.copy(size = it.size * by).json()) } ?: this

    /** The row for a stroke at [at] in the document, on the page where its middle now lies. */
    private fun StrokeRow.settled(at: Affine, middle: Pair<Float, Float>?): StrokeRow {
        val leaf = leafNear(middle?.first ?: 0f, middle?.second ?: 0f)
        return copy(pageId = leaf.page.id, place = at.then(Affine.move(-leaf.left, -leaf.top)), changedAt = now())
    }

    /** The same for an item that now fills [box], before it is turned. */
    private fun PlacedItem.settled(box: Bounds, turn: Float): PlacedItem {
        val leaf = leafNear(box.centerX, box.centerY)
        return copy(
            pageId = leaf.page.id, x = box.left - leaf.left, y = box.top - leaf.top,
            width = box.right - box.left, height = box.bottom - box.top, turn = turn, changedAt = now(),
        )
    }

    /** Moves, resizes or turns all that is selected, as one step. */
    fun place(change: Affine) {
        val ids = selection?.ids ?: return
        val (ink, placed) = taken()
        if (ink.isEmpty() && placed.isEmpty()) return
        val moving = placed.associateBy { it.id }
        commit(
            InkChange(
                removed = ink.map { it.row },
                added = ink.map { m ->
                    val box = m.bounds?.after(change)
                    val note = m.row.onItem?.let(moving::get)
                    // It stays on the page its note is on, or it would be cut off.
                    if (note != null) m.row.settled(m.at.then(change), boundsOf(note).placed(change).let { it.centerX to it.centerY })
                    else m.row.copy(onItem = box?.let { onto(it.centerX, it.centerY, moving.keys) }, changedAt = now()).settled(m.at.then(change), box?.let { it.centerX to it.centerY })
                },
                itemsRemoved = placed,
                itemsAdded = placed.map {
                    val box = boundsOf(it).placed(change)
                    val extra = it.scaled(hypot(change.a, change.d)).extra
                    val new = if (extra == null) it else it.copy(data = extra.put(extra.on?.takeIf(moving::containsKey) ?: onto(box.centerX, box.centerY, moving.keys)).json())
                    new.settled(box, it.turn + turnOf(change))
                },
            ),
        )
        selectOnly(ids)
    }

    /** Moves each selected stroke by its own reflow translation, as one undoable step. */
    fun reflow(moves: Map<String, Affine>) {
        if (moves.isEmpty() || moves.values.all { it == Affine() }) return
        val ids = selection?.ids ?: return
        val ink = selected().filter { it.row.id in moves }
        if (ink.isEmpty()) return
        commit(
            InkChange(
                removed = ink.map { it.row },
                added = ink.map { m ->
                    val change = moves.getValue(m.row.id)
                    val box = m.bounds?.after(change)
                    m.row.copy(onItem = box?.let { onto(it.centerX, it.centerY, emptySet()) }, changedAt = now())
                        .settled(m.at.then(change), box?.let { it.centerX to it.centerY })
                },
            ),
        )
        selectOnly(ids)
    }

    /** Highlighter keeps its see-through strength whatever color it is given. */
    fun recolor(color: Int) {
        val ids = selection?.ids ?: return
        val ink = selected().map { it.row }
        if (ink.isEmpty()) return
        val new = ink.map {
            val fit = when {
                it.kind == StrokeKind.Pen -> color
                color == StrokeRow.AUTO -> it.color
                else -> (color and 0xFFFFFF) or SEE_THROUGH
            }
            it.copy(color = fit, changedAt = now())
        }
        commit(InkChange(ink, new))
        selectOnly(ids)
    }

    fun delete() {
        val (ink, placed) = taken()
        val rows = ink.map { it.row }
        selection = null
        if (rows.isNotEmpty() || placed.isNotEmpty()) commit(InkChange(removed = rows, itemsRemoved = placed))
    }

    /** Copies are placed in the measure of the document, so things from several pages keep together. */
    fun copied() = taken().let { (ink, placed) ->
        Copied(
            ink.map { it.row.copy(place = it.at, changedAt = it.row.changedAt) },
            placed.map { item -> boundsOf(item).let { item.copy(x = it.left, y = it.top) } },
        )
    }

    /** Puts a copy of what is selected next to it. */
    fun duplicate() {
        val at = selection?.bounds ?: return
        paste(copied(), at.centerX + 24, at.centerY + 24)
    }

    /** Puts copies around a point and selects them, ready to be moved. */
    fun paste(copied: Copied, x: Float, y: Float) {
        val rows = copied.strokes
        val boxes = rows.map { Mark.of(it, ink).bounds }
        val places = copied.items.map { Bounds(it.x, it.y, it.x + it.width, it.y + it.height) }
        val bounds = (boxes.filterNotNull() + copied.items.zip(places) { item, box -> box.turned(item.turn) })
            .reduceOrNull(Bounds::plus) ?: return
        val shift = Affine.move(x - bounds.centerX, y - bounds.centerY)
        // What was on a note that is copied goes on the copy.
        val ids = copied.items.associate { it.id to newId() }
        val spots = copied.items.zip(places).associate { (item, box) -> item.id to box.after(shift) }
        val placed = copied.items.sortedWith(stacking).map { item ->
            val box = spots.getValue(item.id)
            val new = item.copy(id = ids.getValue(item.id), z = ++topZ, createdAt = now())
            val extra = item.extra
            (if (extra == null) new else new.copy(data = extra.put(extra.on?.let(ids::get) ?: noteAt(box.centerX, box.centerY)?.id).json())).settled(box, item.turn)
        }
        val new = rows.zip(boxes) { row, box ->
            val at = box?.after(shift)
            val note = row.onItem?.takeIf(ids::containsKey)
            val on = if (note != null) ids[note] else at?.let { noteAt(it.centerX, it.centerY)?.id }
            row.copy(id = newId(), z = ++topZ, changedAt = now(), onItem = on).settled(row.place.then(shift), (note?.let(spots::get) ?: at)?.let { it.centerX to it.centerY })
        }
        commit(InkChange(added = new, itemsAdded = placed))
        selectOnly((new.filter { it.onItem !in ids.values }.map { it.id } + placed.map { it.id }).toSet())
    }
}

/** Whether a line segment intersects an axis-aligned box. */
internal fun segmentTouches(x0: Float, y0: Float, x1: Float, y1: Float, box: Bounds): Boolean {
    var t0 = 0f
    var t1 = 1f
    val dx = x1 - x0
    val dy = y1 - y0
    fun clip(p: Float, q: Float): Boolean {
        if (p == 0f) return q >= 0f
        val r = q / p
        if (p < 0f) {
            if (r > t1) return false
            if (r > t0) t0 = r
        } else {
            if (r < t0) return false
            if (r < t1) t1 = r
        }
        return true
    }
    return clip(-dx, x0 - box.left) && clip(dx, box.right - x0) && clip(-dy, y0 - box.top) && clip(dy, box.bottom - y0)
}

/** Whether a stroke path (x, y pairs) intersects an axis-aligned box. */
internal fun pathTouches(path: FloatArray, box: Bounds): Boolean {
    if (path.size < 2) return false
    if (path.size == 2) return box.contains(path[0], path[1])
    for (i in 0 until path.size - 2 step 2) {
        if (segmentTouches(path[i], path[i + 1], path[i + 2], path[i + 3], box)) return true
    }
    return false
}

