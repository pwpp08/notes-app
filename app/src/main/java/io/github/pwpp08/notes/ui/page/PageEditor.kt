package io.github.pwpp08.notes.ui.page

import androidx.compose.runtime.getValue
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

/** A saved stroke, ready to draw. */
class Mark(val row: StrokeRow, val stroke: Stroke) {
    val place = row.place.run { ImmutableAffineTransform(a, b, c, d, e, f) }

    /** On the page, or null for a stroke with nothing to show. */
    val bounds: Bounds? =
        stroke.shape.computeBoundingBox()?.let { Bounds(it.xMin, it.yMin, it.xMax, it.yMax).after(row.place) }

    /** The pen's path on the page, x and y in turn. */
    val path: FloatArray by lazy {
        val at = StrokeInput()
        FloatArray(stroke.inputs.size * 2).also { out ->
            for (i in 0 until stroke.inputs.size) {
                stroke.inputs.populate(i, at)
                out[2 * i] = row.place.x(at.x, at.y)
                out[2 * i + 1] = row.place.y(at.x, at.y)
            }
        }
    }

    companion object {
        fun of(row: StrokeRow, ink: Int) = Mark(
            row,
            Stroke(brush(row.kind, row.color, row.size, ink), StrokeInputBatch.decode(ByteArrayInputStream(row.inputs))),
        )
    }
}

class Selection(val ids: Set<String>, val bounds: Bounds)

/** The ink on one open page. Every change goes to [save] at once. */
class PageEditor(
    private val pageId: String,
    marks: List<Mark>,
    private var ink: Int,
    private val now: () -> Long = System::currentTimeMillis,
    private val save: (InkChange) -> Unit,
) {
    /** In drawing order: highlighter lies under ink, however late it was drawn. */
    var marks = marks.sortedWith(drawingOrder)
        private set
    val history = History()
    var selection by mutableStateOf<Selection?>(null)
        private set

    /** Called when there is something new to draw. */
    var onChange: () -> Unit = {}

    private var topZ = marks.maxOfOrNull { it.row.z } ?: 0

    /** Rubbed out in the gesture under way; saved together when it ends. */
    private val rubbed = linkedMapOf<String, Mark>()

    val visible get() = if (rubbed.isEmpty()) marks else marks.filter { it.row.id !in rubbed }

    fun setInk(color: Int) {
        if (color == ink) return
        ink = color
        marks = marks.map { m ->
            if (m.row.color != StrokeRow.AUTO) m
            else Mark(m.row, m.stroke.copy(brush(m.row.kind, m.row.color, m.row.size, ink)))
        }
        onChange()
    }

    fun add(strokes: Collection<Stroke>, kind: StrokeKind, preset: Preset) {
        for (stroke in strokes) {
            if (stroke.inputs.isEmpty()) continue
            val bytes = ByteArrayOutputStream().also { stroke.inputs.encode(it) }.toByteArray()
            val row = StrokeRow(newId(), pageId, ++topZ, kind, preset.color, preset.size, Affine(), bytes, now())
            // The stroke just drawn is reused, so the first redraw costs nothing.
            commit(InkChange(emptyList(), listOf(row)), mapOf(row.id to Mark(row, stroke)))
        }
    }

    private fun commit(change: InkChange, ready: Map<String, Mark> = emptyMap()) {
        history.record(change)
        show(change, ready)
    }

    private fun show(change: InkChange, ready: Map<String, Mark> = emptyMap()) {
        val old = marks.associateBy { it.row.id }
        val gone = (change.removed + change.added).map { it.id }.toSet()
        val new = change.added.map { row -> ready[row.id] ?: remake(row, old[row.id]) }
        marks = (marks.filter { it.row.id !in gone } + new).sortedWith(drawingOrder)
        save(change)
        onChange()
    }

    /** Reuses the shape when only the place or color is different. */
    private fun remake(row: StrokeRow, old: Mark?): Mark = when {
        old == null -> Mark.of(row, ink)
        old.row.color == row.color -> Mark(row, old.stroke)
        else -> Mark(row, old.stroke.copy(brush(row.kind, row.color, row.size, ink)))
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
        if (keep && gone.isNotEmpty()) commit(InkChange(gone, emptyList())) else onChange()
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

    private fun selected() = selection?.let { s -> marks.filter { it.row.id in s.ids }.map { it.row } }.orEmpty()

    private fun alter(change: (StrokeRow) -> StrokeRow) {
        val rows = selected()
        if (rows.isEmpty()) return
        commit(InkChange(rows, rows.map(change)))
        selectOnly(rows.map { it.id }.toSet())
    }

    fun place(change: Affine) = alter { it.copy(place = it.place.then(change), changedAt = now()) }

    /** Highlighter keeps its see-through strength whatever color it is given. */
    fun recolor(color: Int) = alter {
        val fit = when {
            it.kind == StrokeKind.Pen -> color
            color == StrokeRow.AUTO -> it.color
            else -> (color and 0xFFFFFF) or (0x66 shl 24)
        }
        it.copy(color = fit, changedAt = now())
    }

    fun delete() {
        val rows = selected()
        selection = null
        if (rows.isNotEmpty()) commit(InkChange(rows, emptyList()))
    }

    fun copied(): List<StrokeRow> = selected()

    /** Puts copies of [rows] around a point and selects them, ready to be moved. */
    fun paste(rows: List<StrokeRow>, x: Float, y: Float) {
        val bounds = rows.mapNotNull { Mark.of(it, ink).bounds }.reduceOrNull(Bounds::plus) ?: return
        val shift = Affine.move(x - bounds.centerX, y - bounds.centerY)
        val new = rows.map { it.copy(id = newId(), pageId = pageId, z = ++topZ, place = it.place.then(shift), changedAt = now()) }
        commit(InkChange(emptyList(), new))
        selectOnly(new.map { it.id }.toSet())
    }

    private companion object {
        val drawingOrder = compareBy<Mark>({ it.row.kind == StrokeKind.Pen }, { it.row.z })
    }
}
