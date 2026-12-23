package io.github.pwpp08.notes.ui.page

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.ink.brush.Brush
import androidx.ink.brush.BrushBehavior
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.BrushPaint
import androidx.ink.brush.BrushTip
import androidx.ink.brush.StockBrushes
import androidx.ink.brush.behavior.DampingNode
import androidx.ink.brush.behavior.OutOfRange
import androidx.ink.brush.behavior.ProgressDomain
import androidx.ink.brush.behavior.SourceNode
import androidx.ink.brush.behavior.TargetNode
import androidx.ink.geometry.ImmutableAffineTransform
import androidx.ink.geometry.Intersection.intersects
import androidx.ink.geometry.MutableParallelogram
import androidx.ink.geometry.MutableSegment
import androidx.ink.geometry.MutableVec
import androidx.ink.storage.decode
import androidx.ink.storage.encode
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import androidx.ink.strokes.StrokeInputBatch
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.InkChange
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.newId
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** How finely ink is shaped, in page units. Fine enough to stay smooth at full zoom. */
private const val EPSILON = 0.05f

/**
 * Our own pen, because the stock one shows pressure only near the top of the range. Half as
 * thick at the lightest touch, as thick as chosen at ordinary pressure, and 1.6 times when
 * pressed hard. Ink without pressure, such as a finger's, keeps the chosen thickness.
 * Old notes are drawn with this too, so changing it changes them.
 */
private val penFamily by lazy {
    val pressure = SourceNode(
        source = SourceNode.Source.NORMALIZED_PRESSURE,
        sourceValueRangeStart = 0f,
        sourceValueRangeEnd = 1f,
        sourceOutOfRangeBehavior = OutOfRange.CLAMP,
    )
    // Just enough smoothing to hide the sensor's steps without lagging behind the hand.
    val smooth = DampingNode(dampOver = ProgressDomain.TIME_IN_SECONDS, strength = 0.04f, input = pressure)
    val thickness = TargetNode(
        target = TargetNode.Target.SIZE_MULTIPLIER,
        targetModifierRangeStart = 0.5f,
        targetModifierRangeEnd = 1.6f,
        input = smooth,
    )
    BrushFamily(
        tip = BrushTip(scaleX = 1f, scaleY = 1f, cornerRounding = 1f, behaviors = listOf(BrushBehavior(terminalNode = thickness))),
        paint = BrushPaint(),
    )
}

// By version, so that a library update never changes old notes.
private val highlighterFamily by lazy { StockBrushes.highlighter(version = StockBrushes.HighlighterVersion.V1) }

fun brush(kind: StrokeKind, color: Int, size: Float, ink: Int): Brush = Brush.createWithColorIntArgb(
    if (kind == StrokeKind.Pen) penFamily else highlighterFamily,
    if (color == StrokeRow.AUTO) ink else color,
    size,
    EPSILON,
)

/**
 * A saved stroke, ready to draw. Rows are saved in the measure of their own page; everything
 * here is in the measure of the whole document, where that page starts at [left] and [top].
 */
class Mark(val row: StrokeRow, val stroke: Stroke, val left: Float, val top: Float) {
    val at: Affine = if (left == 0f && top == 0f) row.place else row.place.then(Affine.move(left, top))
    val place = at.run { ImmutableAffineTransform(a, b, c, d, e, f) }

    /** Null for a stroke with nothing to show. */
    val bounds: Bounds? =
        stroke.shape.computeBoundingBox()?.let { Bounds(it.xMin, it.yMin, it.xMax, it.yMax).after(at) }

    /** The pen's path, x and y in turn. */
    val path: FloatArray by lazy {
        val at = StrokeInput()
        FloatArray(stroke.inputs.size * 2).also { out ->
            for (i in 0 until stroke.inputs.size) {
                stroke.inputs.populate(i, at)
                out[2 * i] = this.at.x(at.x, at.y)
                out[2 * i + 1] = this.at.y(at.x, at.y)
            }
        }
    }

    companion object {
        fun of(row: StrokeRow, ink: Int, left: Float = 0f, top: Float = 0f) = Mark(
            row,
            Stroke(brush(row.kind, row.color, row.size, ink), StrokeInputBatch.decode(ByteArrayInputStream(row.inputs))),
            left,
            top,
        )
    }
}

class Selection(val ids: Set<String>, val bounds: Bounds)

/** Paper size in page units, in the proportions of A4. */
const val SHEET_WIDTH = 840f
const val SHEET_HEIGHT = 1188f

/** Room between two pages, with the page number in it. */
const val SHEET_GAP = 44f

/** A page of a document, laid out below the ones before it. Its ink is measured from [left] and [top]. */
class Leaf(val page: Page, val index: Int, val top: Float) {
    private val width = page.width ?: SHEET_WIDTH
    private val height = page.height ?: SHEET_HEIGHT
    private val margin = page.margin ?: 0f

    /** Pages of different widths share one middle line. */
    val left = (SHEET_WIDTH - width) / 2

    /** The whole paper, margins included. */
    val bounds = Bounds(left - margin, top, left + width + margin, top + height)

    companion object {
        fun laidOut(pages: List<Page>): List<Leaf> {
            var top = 0f
            return pages.sortedWith(compareBy({ it.position }, { it.id })).mapIndexed { i, page ->
                Leaf(page, i, top).also { top = it.bounds.bottom + SHEET_GAP }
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
    private val now: () -> Long = System::currentTimeMillis,
    private val save: (InkChange) -> Unit,
) {
    var leaves by mutableStateOf(Leaf.laidOut(pages))
        private set
    private var leafOf = leaves.associateBy { it.page.id }

    /** Everything placed on the pages, lowest first. */
    var items by mutableStateOf(items)
        private set

    /** In drawing order: highlighter lies under ink, however late it was drawn. */
    var marks = strokes.map { row -> leafOf[row.pageId].let { Mark.of(row, ink, it?.left ?: 0f, it?.top ?: 0f) } }.sortedWith(drawingOrder)
        private set
    val history = History()
    var selection by mutableStateOf<Selection?>(null)
        private set

    /** Called when there is something new to draw. */
    var onChange: () -> Unit = {}

    /** Goes up with every change that is saved, for whoever shows the pages elsewhere. */
    var version by mutableIntStateOf(0)
        private set

    private var topZ = maxOf(strokes.maxOfOrNull { it.z } ?: 0, items.maxOfOrNull { it.z } ?: 0)

    private fun mark(row: StrokeRow, stroke: Stroke) = leafOf[row.pageId].let { Mark(row, stroke, it?.left ?: 0f, it?.top ?: 0f) }

    /** The page at this height in the document, counting the gap below it. A canvas has only one. */
    fun leafNear(y: Float) = leaves.lastOrNull { it.top <= y } ?: leaves.first()

    /** Rubbed out in the gesture under way; saved together when it ends. */
    private val rubbed = linkedMapOf<String, Mark>()

    val visible get() = if (rubbed.isEmpty()) marks else marks.filter { it.row.id !in rubbed }

    /** Where an item is in the measure of the document, before it is turned. */
    fun boundsOf(item: PlacedItem): Bounds {
        val left = (leafOf[item.pageId]?.left ?: 0f) + item.x
        val top = (leafOf[item.pageId]?.top ?: 0f) + item.y
        return Bounds(left, top, left + item.width, top + item.height)
    }

    fun setInk(color: Int) {
        if (color == ink) return
        ink = color
        marks = marks.map { m ->
            if (m.row.color != StrokeRow.AUTO) m
            else mark(m.row, m.stroke.copy(brush(m.row.kind, m.row.color, m.row.size, ink)))
        }
        version++
        onChange()
    }

    /** Takes a finished stroke, drawn in the measure of the page it is on. */
    fun add(stroke: Stroke, kind: StrokeKind, preset: Preset, pageId: String) {
        if (stroke.inputs.isEmpty()) return
        val bytes = ByteArrayOutputStream().also { stroke.inputs.encode(it) }.toByteArray()
        val row = StrokeRow(newId(), pageId, ++topZ, kind, preset.color, preset.size, Affine(), bytes, now())
        // The stroke just drawn is reused, so the first redraw costs nothing.
        commit(InkChange(added = listOf(row)), mapOf(row.id to mark(row, stroke)))
    }

    // Pages

    /** Puts an empty page after the given one, on the same paper. */
    fun addPage(after: Int = leaves.lastIndex) {
        val new = Page(newId(), leaves[after].page.docId, after + 1, now(), paper = leaves[after].page.paper)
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

    fun setPaper(paper: Paper) {
        val pages = leaves.map { it.page }
        commit(InkChange(pagesRemoved = pages, pagesAdded = pages.map { it.copy(paper = paper, changedAt = now()) }))
    }

    // Things on the page

    /** Puts something on a page, on top of what is there. [make] gets the page's id and the item's z. */
    fun addItem(leaf: Leaf, make: (pageId: String, z: Long) -> PlacedItem): PlacedItem =
        make(leaf.page.id, ++topZ).also { commit(InkChange(itemsAdded = listOf(it))) }

    fun changeItem(item: PlacedItem) {
        val old = items.find { it.id == item.id } ?: return
        commit(InkChange(itemsRemoved = listOf(old), itemsAdded = listOf(item.copy(changedAt = now()))))
    }

    fun removeItem(id: String) {
        items.find { it.id == id }?.let { commit(InkChange(itemsRemoved = listOf(it))) }
    }

    private fun commit(change: InkChange, ready: Map<String, Mark> = emptyMap()) {
        history.record(change)
        show(change, ready)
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
        fun StrokeRow.same(o: StrokeRow) = changedAt == o.changedAt && pageId == o.pageId && z == o.z && color == o.color &&
            size == o.size && kind == o.kind && place == o.place && inputs.contentEquals(o.inputs)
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
        val old = marks.associateBy { it.row.id }
        if (change.pagesRemoved.isNotEmpty() || change.pagesAdded.isNotEmpty()) {
            val moved = (change.pagesRemoved + change.pagesAdded).map { it.id }.toSet()
            leaves = Leaf.laidOut(leaves.map { it.page }.filter { it.id !in moved } + change.pagesAdded)
            leafOf = leaves.associateBy { it.page.id }
        }
        if (change.itemsRemoved.isNotEmpty() || change.itemsAdded.isNotEmpty()) {
            val altered = (change.itemsRemoved + change.itemsAdded).map { it.id }.toSet()
            items = (items.filter { it.id !in altered } + change.itemsAdded).sortedWith(compareBy({ it.z }, { it.id }))
        }
        val gone = (change.removed + change.added).map { it.id }.toSet()
        val new = change.added.map { row -> ready[row.id] ?: remake(row, old[row.id]) }
        val kept = marks.filter { it.row.id !in gone }
            .map { m -> leafOf[m.row.pageId].let { if (it == null || it.top == m.top && it.left == m.left) m else mark(m.row, m.stroke) } }
        marks = (kept + new).sortedWith(drawingOrder)
        version++
        if (keep) save(change)
        onChange()
    }

    /** Reuses the shape when only the place or color is different. */
    private fun remake(row: StrokeRow, old: Mark?): Mark = when {
        old == null -> leafOf[row.pageId].let { Mark.of(row, ink, it?.left ?: 0f, it?.top ?: 0f) }
        old.row.color == row.color -> mark(row, old.stroke)
        else -> mark(row, old.stroke.copy(brush(row.kind, row.color, row.size, ink)))
    }

    fun undo() {
        selection = null
        history.undo()?.let { show(it) }
    }

    fun redo() {
        selection = null
        history.redo()?.let { show(it) }
    }

    // Eraser

    private val rubber = MutableParallelogram()

    /** Rubs out every stroke touched between two points of the eraser's path. */
    fun rub(x0: Float, y0: Float, x1: Float, y1: Float, radius: Float) {
        val area = Bounds(minOf(x0, x1), minOf(y0, y1), maxOf(x0, x1), maxOf(y0, y1)).grown(radius)
        rubber.populateFromSegmentAndPadding(MutableSegment(MutableVec(x0, y0), MutableVec(x1, y1)), radius)
        val before = rubbed.size
        for (m in visible) {
            if (m.bounds?.touches(area) == true && m.stroke.shape.intersects(rubber, m.place)) rubbed[m.row.id] = m
        }
        if (rubbed.size > before) onChange()
    }

    fun finishRubbing(keep: Boolean) {
        val gone = rubbed.values.map { it.row }
        rubbed.clear()
        if (keep && gone.isNotEmpty()) commit(InkChange(removed = gone)) else onChange()
    }

    // Lasso

    fun select(loop: Loop) {
        val area = loop.bounds
        selectOnly(marks.filter { area != null && it.bounds?.touches(area) == true && loop.holds(it.path) }.map { it.row.id }.toSet())
    }

    private fun selectOnly(ids: Set<String>) {
        val bounds = marks.filter { it.row.id in ids }.mapNotNull { it.bounds }.reduceOrNull(Bounds::plus)
        selection = bounds?.let { Selection(ids, it) }
        onChange()
    }

    fun deselect() {
        if (selection == null) return
        selection = null
        onChange()
    }

    private fun selected() = selection?.let { s -> marks.filter { it.row.id in s.ids } }.orEmpty()

    private fun alter(change: (Mark) -> StrokeRow) {
        val picked = selected()
        if (picked.isEmpty()) return
        commit(InkChange(picked.map { it.row }, picked.map(change)))
        selectOnly(picked.map { it.row.id }.toSet())
    }

    /** The row for a stroke at [at] in the document, on the page where its middle now lies. */
    private fun StrokeRow.settled(at: Affine, middle: Float?): StrokeRow {
        val leaf = leafNear(middle ?: 0f)
        return copy(pageId = leaf.page.id, place = at.then(Affine.move(-leaf.left, -leaf.top)), changedAt = now())
    }

    fun place(change: Affine) = alter { it.row.settled(it.at.then(change), it.bounds?.after(change)?.centerY) }

    /** Highlighter keeps its see-through strength whatever color it is given. */
    fun recolor(color: Int) = alter { mark ->
        val it = mark.row
        val fit = when {
            it.kind == StrokeKind.Pen -> color
            color == StrokeRow.AUTO -> it.color
            else -> (color and 0xFFFFFF) or (0x66 shl 24)
        }
        it.copy(color = fit, changedAt = now())
    }

    fun delete() {
        val rows = selected().map { it.row }
        selection = null
        if (rows.isNotEmpty()) commit(InkChange(removed = rows))
    }

    /** Copies are placed in the measure of the document, so strokes from several pages keep together. */
    fun copied(): List<StrokeRow> = selected().map { it.row.copy(place = it.at, changedAt = it.row.changedAt) }

    /** Puts copies of [rows] around a point and selects them, ready to be moved. */
    fun paste(rows: List<StrokeRow>, x: Float, y: Float) {
        val boxes = rows.map { Mark.of(it, ink).bounds }
        val bounds = boxes.filterNotNull().reduceOrNull(Bounds::plus) ?: return
        val shift = Affine.move(x - bounds.centerX, y - bounds.centerY)
        val new = rows.zip(boxes) { row, box ->
            row.copy(id = newId(), z = ++topZ, changedAt = now()).settled(row.place.then(shift), box?.after(shift)?.centerY)
        }
        commit(InkChange(added = new))
        selectOnly(new.map { it.id }.toSet())
    }

    private companion object {
        val drawingOrder = compareBy<Mark>({ it.row.kind == StrokeKind.Pen }, { it.row.z })
    }
}
