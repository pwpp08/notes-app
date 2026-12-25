package io.github.pwpp08.notes.ui.page

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RenderNode
import android.view.View
import androidx.core.graphics.withClip
import androidx.core.graphics.withMatrix
import androidx.core.graphics.withSave
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.PlacedItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.round

/** Side of a cell in pixels. */
private const val CELL = 512

/** Strokes recorded together, and so again when one of them changes. */
private const val CHUNK = 64

/**
 * Keeps everything that lies on the paper as pictures of [CELL] by [CELL] pixels on the graphics
 * chip, so that moving about only moves pictures. Lives on the screen's thread.
 *
 * A cell is a [RenderNode] with a layer. Its ink is recorded in chunks, so that a change to one
 * stroke records few others again. All cells of a [Sheet] are drawn for one zoom. While pinching
 * the sheet is stretched; when that settles, or goes too far, a new sheet takes over cell by cell.
 *
 * On Android 14 a recorded mesh is freed under the renderer's feet when nothing here holds it,
 * and Ink holds only the last one it drew of each stroke. Therefore: every sheet has a [Painter]
 * of its own, a cell holds its strokes, and a cell with a changed stroke is recorded again before
 * the next frame or dropped.
 */
class InkCache(
    private val view: View,
    private val dp: Float,
    private val editor: PageEditor,
    private val sheets: Boolean,
    /** How all of it goes over what is drawn before, or null for simply on top. */
    private val blend: (() -> BlendMode)? = null,
    /** Which ink it keeps. */
    private val takes: (Mark) -> Boolean = { true },
    /** Which items it keeps. */
    private val takesItems: (PlacedItem) -> Boolean = { true },
    /** The ink that is drawn as part of an item, and not by itself. */
    private val inkOn: (PlacedItem) -> List<Mark> = { emptyList() },
    private val newPainter: () -> Painter,
) {
    /** Draws items lying under the ink, in the measure of the viewport. Call [touch] when one looks different. */
    var drawItems: (Painter, Canvas, List<PlacedItem>, Viewport) -> Unit = { _, _, _, _ -> }

    /** How many strokes have been recorded so far, for tests. */
    var recorded = 0
        private set

    /** True when all there is to see has been recorded sharply, and what is just off the screen too. */
    var settled = false
        private set

    private class Chunk(val marks: List<Mark>, val rough: Boolean, val node: RenderNode)

    private inner class Cell(val sheet: Sheet, val x: Int, val y: Int) {
        private val side = CELL / sheet.scale.toDouble()
        // A pixel wider, for soft edges.
        val area = Bounds((x * side).toFloat(), (y * side).toFloat(), ((x + 1) * side).toFloat(), ((y + 1) * side).toFloat()).grown(1 / sheet.scale)
        private val port = Viewport(sheet.scale, -x * CELL.toFloat(), -y * CELL.toFloat())
        private var chunks = emptyList<Chunk>()
        private var todo: List<Mark>? = null
        private val made = ArrayList<Chunk>()
        private var next = 0

        /** Holds on to the ink on cards and notes, as [chunks] does to that on the page. */
        private var faces = emptyList<Any>()
        private var shaping = false

        /** Null for a cell with nothing in it. */
        var node: RenderNode? = null
            private set
        var built = false
            private set

        /** Shows something that is no longer so. */
        var stale = false
            private set

        /** Shows some strokes coarsely, because their shapes were not ready. */
        val rough get() = built && chunks.any { it.rough }

        fun touch() {
            stale = true
            todo = null
        }

        /** Android drops recordings that have been off the screen. */
        fun check() {
            if (!built || node?.hasDisplayList() != false) return
            built = false
            node = null
            chunks = emptyList()
            todo = null
        }

        /**
         * Records what is new, as far as possible until [deadline], and says whether the cell is ready.
         * With [hurry] ink whose shape is not ready is drawn as lines rather than waited for.
         */
        fun build(deadline: Long, hurry: Boolean): Boolean {
            if (shaping && !hurry) return false
            val list = todo ?: editor.marksIn(area).filter { it.row.id !in lifted && takes(it) }.also {
                todo = it
                next = 0
                made.clear()
            }
            val raw = list.filter { !sheet.thin(it) && !it.ready(sheet.fine) }
            if (hurry && stale && raw.size <= 24) raw.forEach { it.shape(sheet.fine) }
            else if (raw.isNotEmpty()) {
                shape(raw)
                if (!hurry) return false
            }
            val old = chunks.filter { !it.rough && it.node.hasDisplayList() }.associateBy { it.marks[0] }
            while (next < list.size) {
                val known = old[list[next]]?.takeIf { it.marks.size <= list.size - next && it.marks == list.subList(next, next + it.marks.size) }
                if (known != null) {
                    made += known
                    next += known.marks.size
                    continue
                }
                var end = next + 1
                while (end < list.size && end - next < CHUNK && list[end] !in old) end++
                made += record(list.subList(next, end).toList())
                next = end
                if (next < list.size && System.nanoTime() > deadline) return false
            }
            chunks = made.toList()
            made.clear()
            todo = null
            finish()
            return true
        }

        private fun shape(raw: List<Mark>) {
            if (shaping) return
            shaping = true
            workers.launch {
                raw.chunked(raw.size / 4 + 1).map { part -> launch { for (m in part) m.shape(sheet.fine) } }.joinAll()
                view.post {
                    shaping = false
                    view.invalidate()
                }
            }
        }

        private fun record(marks: List<Mark>): Chunk {
            val rough = marks.any { !sheet.thin(it) && !it.ready(sheet.fine) }
            recorded += marks.size
            val node = RenderNode("ink")
            node.setPosition(0, 0, CELL, CELL)
            node.clipToBounds = false
            val canvas = node.beginRecording(CELL, CELL)
            sheet.draw(canvas, marks, port)
            node.endRecording()
            return Chunk(marks, rough, node)
        }

        private fun finish() {
            built = true
            stale = false
            val items = editor.itemsIn(area).filter { it.id !in lifted && takesItems(it) }
            // The frame being drawn may still need what the cards showed before.
            val before = faces
            faces = items.mapNotNull { editor.faces[it.shown] } + items.flatMap(inkOn)
            if (before.isNotEmpty()) view.postDelayed({ before.size }, 1000)
            if (chunks.isEmpty() && items.isEmpty()) {
                node = null
                return
            }
            val picture = node ?: RenderNode("cell")
            picture.setPosition(0, 0, CELL, CELL)
            picture.setUseCompositingLayer(true, blend?.let { mode -> Paint().apply { blendMode = mode() } })
            picture.pivotX = 0f
            picture.pivotY = 0f
            val canvas = picture.beginRecording(CELL, CELL)
            if (items.isNotEmpty()) canvas.withSave { drawItems(sheet.painter, this, items, port) }
            for (c in chunks) canvas.drawRenderNode(c.node)
            picture.endRecording()
            node = picture
        }

        /** Whole pixels at every edge, so that no seam shows between cells however the sheet is stretched. */
        fun place(v: Viewport): Boolean {
            val r = v.scale / sheet.scale.toDouble()
            fun edge(from: Float, i: Int) = round(from + i * CELL * r).toFloat()
            left = edge(v.x, x)
            top = edge(v.y, y)
            right = edge(v.x, x + 1)
            bottom = edge(v.y, y + 1)
            node?.let {
                it.translationX = left
                it.translationY = top
                it.scaleX = (right - left) / CELL
                it.scaleY = (bottom - top) / CELL
            }
            return node != null
        }

        var left = 0f
        var top = 0f
        var right = 0f
        var bottom = 0f
    }

    /** All cells recorded for one zoom. */
    private inner class Sheet(val scale: Float, val painter: Painter) {
        val cells = HashMap<Long, Cell>()
        val fine = scale > 8 * dp
        private val sketch = Sketch()

        fun cell(x: Int, y: Int) = cells.getOrPut((x.toLong() shl 32) or (y.toLong() and 0xFFFFFFFFL)) { Cell(this, x, y) }

        /** About a pixel wide, where plain lines look the same. */
        fun thin(m: Mark) = m.width * scale < 0.6f * dp

        /** Ink in drawing order, cut off at the edge of its paper. */
        fun draw(canvas: Canvas, marks: List<Mark>, v: Viewport) {
            runs(marks, { it.row.pageId }) { page, onPage ->
                val paper = if (sheets) editor.paperOf(page)?.let(v::toScreen) else null
                canvas.withSave {
                    if (paper != null) clipRect(paper.left, paper.top, paper.right, paper.bottom)
                    runs(onPage, { thin(it) || !it.ready(fine) && !it.ready(false) }) { simple, run ->
                        if (simple) sketch.draw(canvas, run, v, 0.4f * dp) else for (m in run) painter.stroke(canvas, m, m.at, v, fine && m.ready(true))
                    }
                }
            }
        }
    }

    private inline fun <K> runs(marks: List<Mark>, by: (Mark) -> K, use: (K, List<Mark>) -> Unit) {
        var from = 0
        while (from < marks.size) {
            val key = by(marks[from])
            var to = from + 1
            while (to < marks.size && by(marks[to]) == key) to++
            use(key, marks.subList(from, to))
            from = to
        }
    }

    private val workers = CoroutineScope(Dispatchers.Default)
    private var front: Sheet? = null

    /** The sheet from before a zoom, shown where the new one has nothing yet. */
    private var back: Sheet? = null
    private var last = Viewport(0f, 0f, 0f)
    private var zoomedAt = 0L

    private fun sheet(scale: Float) = Sheet(scale, newPainter())

    /** Holds on to the sheet's meshes until the last frame with them is surely done. */
    private fun retire(sheet: Sheet?) {
        if (sheet != null) view.postDelayed({ sheet.cells.clear() }, 1000)
    }

    /** What lies in [area] has changed, or everything. Shows in the next frame. */
    fun touch(area: Bounds?) {
        if (area == null) {
            retire(front)
            retire(back)
            front = null
            back = null
        } else for (sheet in listOfNotNull(front, back)) for (cell in sheet.cells.values) if (cell.area.touches(area)) cell.touch()
        lift?.port = null
        settled = false
        view.invalidate()
    }

    // What is being dragged leaves its cells and is drawn on top

    private class Lift(val marks: List<Mark>, val items: List<PlacedItem>, val box: Bounds, val painter: Painter, val shown: Boolean) {
        val node = RenderNode("lifted")
        var port: Viewport? = null
    }

    private var lift: Lift? = null
    private var lifted = emptySet<String>()

    /** With [shown] off it only leaves its cells, for another cache to draw. */
    fun lift(ids: Set<String>, shown: Boolean = true) {
        drop()
        val marks = editor.marks.filter { it.row.id in ids }
        val items = editor.items.filter { it.id in ids }
        val box = ((marks + items.flatMap(inkOn)).mapNotNull { it.reach } + items.map(editor::reachOf)).reduceOrNull(Bounds::plus) ?: return
        lifted = ids
        lift = Lift(marks, items, box, newPainter(), shown).also(::touchUnder)
    }

    fun drop() {
        val old = lift ?: return
        lift = null
        lifted = emptySet()
        touchUnder(old)
        view.postDelayed({ old.node.discardDisplayList() }, 1000)
    }

    private fun touchUnder(lift: Lift) {
        for (m in lift.marks + lift.items.flatMap(inkOn)) m.reach?.let { touch(it) }
        lift.items.forEach { touch(editor.reachOf(it)) }
    }

    private fun drawLift(canvas: Canvas, lift: Lift, v: Viewport, live: Affine) {
        if (lift.port != v || !lift.node.hasDisplayList()) {
            lift.port = v
            // Android leaves out what lies outside a recording, so this one is as large as what it holds.
            val box = v.toScreen(lift.box)
            lift.node.setPosition(box.left.toInt() - 1, box.top.toInt() - 1, box.right.toInt() + 1, box.bottom.toInt() + 1)
            val into = lift.node.beginRecording()
            val port = v.copy(x = v.x - lift.node.left, y = v.y - lift.node.top)
            drawItems(lift.painter, into, lift.items, port)
            for (m in lift.marks) lift.painter.stroke(into, m, m.at, port)
            lift.node.endRecording()
        }
        // The change is in the measure of the document, the recording in pixels.
        val onScreen = Matrix().apply {
            setTranslate(-v.x, -v.y)
            postScale(1 / v.scale, 1 / v.scale)
            postConcat(Matrix().apply { setValues(floatArrayOf(live.a, live.b, live.c, live.d, live.e, live.f, 0f, 0f, 1f)) })
            postScale(v.scale, v.scale)
            postTranslate(v.x, v.y)
        }
        canvas.withMatrix(onScreen) { drawRenderNode(lift.node) }
    }

    /** Draws items and ink over the paper, and what is lifted moved by [live]. */
    fun draw(canvas: Canvas, v: Viewport, live: Affine = Affine()) {
        if (view.width == 0 || view.height == 0) return
        if (!canvas.isHardwareAccelerated) return drawPlainly(canvas, v)
        val start = System.nanoTime()
        if (v.scale != last.scale) zoomedAt = start
        // While nothing moves, a longer frame goes unnoticed and gets everything done sooner.
        val patience = if (v == last) 3 else 1
        last = v
        val fresh = front == null
        var now = front ?: sheet(v.scale).also { front = it }
        val stretch = v.scale / now.scale
        val resting = start - zoomedAt > 120_000_000
        if (stretch != 1f && (stretch < 0.5f || stretch > 2f || resting)) {
            retire(back)
            back = now
            now = sheet(v.scale).also { front = it }
        }
        val zooming = v.scale != now.scale

        // Whatever is wrong is put right at once. The rest gets part of each frame, what can be seen first.
        val seen = span(now, v, 0)
        val missing = ArrayList<Cell>()
        var more = false
        now.cells.values.removeAll { it.stale && !seen.holds(it) }
        seen.each(now) { cell ->
            cell.check()
            if (cell.stale && cell.built) cell.build(Long.MAX_VALUE, true)
            if (!cell.built) missing += cell
        }
        back?.let { old -> for (cell in old.cells.values) if (cell.stale && cell.built) cell.build(Long.MAX_VALUE, true) }
        val middle = Bounds(v.toPageX(view.width / 2f), v.toPageY(view.height / 2f), 0f, 0f)
        fun covered(cell: Cell) = back?.cells?.values?.any { it.built && it.area.contains(cell.area.centerX, cell.area.centerY) } == true
        fun Cell.away() = hypot(area.centerX - middle.left, area.centerY - middle.top)
        missing.sortBy { it.away() }
        val limit = if (fresh) Long.MAX_VALUE else start + patience * 8_000_000
        missing.removeAll { cell -> System.nanoTime() < limit && cell.build(limit, hurry = !covered(cell)) }
        if (missing.isNotEmpty()) more = true
        else seen.each(now) { cell ->
            if (cell.rough) {
                more = true
                if (System.nanoTime() < limit) cell.build(limit, false)
            }
        }
        if (!more && !zooming) {
            val spare = start + patience * 4_000_000
            span(now, v, 1).each(now) { cell ->
                cell.check()
                if (!cell.built && (System.nanoTime() > spare || !cell.build(spare, false))) more = true
            }
        }
        val near = span(now, v, if (zooming) 1 else 2)
        now.cells.values.removeAll { !near.holds(it) }

        val old = back
        if (old != null && missing.isNotEmpty()) {
            val holes = Path()
            for (cell in missing) {
                cell.place(v)
                holes.addRect(cell.left, cell.top, cell.right, cell.bottom, Path.Direction.CW)
            }
            canvas.withClip(holes) { for (cell in old.cells.values) if (cell.built && cell.place(v)) drawRenderNode(cell.node!!) }
        } else if (old != null) {
            retire(old)
            back = null
        }
        // Cells off the screen are drawn too: Android forgets what is left out.
        for (cell in now.cells.values) if (cell.built && cell.place(v)) canvas.drawRenderNode(cell.node!!)
        lift?.takeIf { it.shown }?.let { drawLift(canvas, it, v, live) }

        settled = !more && !zooming
        if (more) view.postInvalidateOnAnimation() else if (zooming) view.postInvalidateDelayed(130)
    }

    /** For a picture of the screen made without the graphics chip. */
    private fun drawPlainly(canvas: Canvas, v: Viewport) {
        val seen = v.seen(view.width, view.height)
        val sheet = sheet(v.scale)
        drawItems(sheet.painter, canvas, editor.itemsIn(seen).filter(takesItems), v)
        val layer = blend?.let { mode -> canvas.saveLayer(null, Paint().apply { blendMode = mode() }) }
        sheet.draw(canvas, editor.marksIn(seen).filter(takes), v)
        layer?.let(canvas::restoreToCount)
    }

    private class Span(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        fun holds(cell: Cell) = cell.x in left..right && cell.y in top..bottom
        inline fun each(sheet: Sheet, use: (Cell) -> Unit) {
            for (y in top..bottom) for (x in left..right) use(sheet.cell(x, y))
        }
    }

    /** The cells on the screen and [around] it. */
    private fun span(sheet: Sheet, v: Viewport, around: Int): Span {
        val size = CELL * (v.scale / sheet.scale.toDouble())
        fun at(pixel: Int, from: Float) = floor((pixel - from) / size).toInt()
        return Span(at(0, v.x) - around, at(0, v.y) - around, at(view.width - 1, v.x) + around, at(view.height - 1, v.y) + around)
    }
}
