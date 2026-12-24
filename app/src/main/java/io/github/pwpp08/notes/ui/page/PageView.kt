package io.github.pwpp08.notes.ui.page

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.OverScroller
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withMatrix
import androidx.core.graphics.withSave
import androidx.ink.authoring.ExperimentalInkHandoffApi
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.strokes.Stroke
import androidx.input.motionprediction.MotionEventPredictor
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StrokeKind
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.round

/**
 * How a document looks when it opens: as it was [left], or else with the whole width of the sheet
 * but no larger than life, at [leaf]. [top] is what a toolbar covers there.
 */
fun opening(type: DocType, left: Viewport?, leaf: Leaf?, width: Float, dp: Float, top: Float): Viewport {
    if (left != null) return left
    if (type == DocType.Canvas) return Viewport(dp, 0f, 0f)
    val scale = minOf(1.25f * dp, (width - 160 * dp) / SHEET_WIDTH)
    val down = if (leaf == null || leaf.index == 0) 0f else 24 * dp - leaf.top * scale
    return Viewport(scale, (width - SHEET_WIDTH * scale) / 2, top + down)
}

/**
 * Shows a document and turns pen and finger into ink, erasing, selecting and moving about.
 * A plain view rather than Compose, because the pen must reach the screen in the same frame.
 */
@SuppressLint("ViewConstructor")
class PageView(
    context: Context,
    val editor: PageEditor,
    private val tools: Tools,
    val type: DocType,
) : FrameLayout(context), InProgressStrokesFinishedListener {

    var colors: PaperColors = PaperColors(0, 0, 0, 0, 0, 0, 0, 0)
        set(value) {
            field = value
            redraw()
        }
    var inkColor = 0

    private val dp = resources.displayMetrics.density

    /** From five hundredths to thirty times life size on a canvas, less when so far out that numbers run out of digits. */
    private val zoomLimits: ClosedFloatingPointRange<Float>
        get() {
            if (type == DocType.Notebook) return 0.25f * dp..8f * dp
            val away = maxOf(abs(viewport.toPageX(width / 2f)), abs(viewport.toPageY(height / 2f)), 1f)
            return 0.05f * dp..maxOf(minOf(30 * dp, 4e6f / away), viewport.scale)
        }

    /** Pens draw on a canvas as thick as chosen, but never too thin to see when far away or like a wall when close. */
    private fun penScale(): Float {
        val zoom = viewport.scale / dp
        return if (type == DocType.Canvas) zoom.coerceIn(0.4f, 3f) / zoom else 1f
    }

    /** Read by the toolbar too, to place the selection's menu. */
    var viewport by mutableStateOf(Viewport(dp, 0f, 0f))
        private set

    /** Where to open: as it was left, or else at this page. Set before the view is laid out. */
    var start: Viewport? = null
    var startPage: String? = null

    /** A quick tap with one finger, in the measure of the document, when nothing is selected. */
    var onTap: (Float, Float) -> Unit = { _, _ -> }

    private var clearTop = 0f
    private var clearBottom = 0f

    /** Lets a notebook be scrolled this much further, past a toolbar that lies above or below it. */
    fun keepClear(top: Float, bottom: Float) {
        if (top == clearTop && bottom == clearBottom) return
        val by = if (type == DocType.Notebook) top - clearTop else 0f
        clearTop = top
        clearBottom = bottom
        if (width > 0) look(viewport.copy(y = viewport.y + by))
    }

    /** True while a selection is being dragged, when its menu would be in the way. */
    var busy by mutableStateOf(false)
        private set

    /** What was circled for the tutor, drawn on the page until it is replaced or cleared. */
    var circled by mutableStateOf<Loop?>(null)
        private set

    /** The ring around it, in the color of what will be asked. */
    var ringColor = 0
        set(value) {
            field = value
            over.invalidate()
        }

    fun clearCircled() {
        circled = null
        over.invalidate()
    }

    /** How far a notebook is pulled up past its end, from 0 to 1. Letting go at 1 adds a page. */
    var pull by mutableFloatStateOf(0f)
        private set

    /** All pages together, or null for a canvas, which has no edges. */
    private val stack get() = if (type == DocType.Notebook) editor.leaves.map { it.bounds }.reduce(Bounds::plus)
        .let { it.copy(top = it.top - clearTop / viewport.scale, bottom = it.bottom + clearBottom / viewport.scale) } else null

    /** The page in the middle of the screen. */
    val current get() = editor.leafNear(viewport.toPageY(height / 2f)).index

    private val images = ImagePainter(Pictures.of(context)) { arrived(it) }
    private val font = ResourcesCompat.getFont(context, R.font.space_grotesk)
    private val dry = Dry()

    /** Everything on the paper. Call its touch when something there looks different without a change to the document. */
    val cache = InkCache(dry, dp, editor, sheets = type == DocType.Notebook) { Painter(dp, images, font) }
    private val wet = InProgressStrokesView(context)
    private val over = Over()

    init {
        addView(dry)
        addView(wet)
        addView(over)
        wet.addFinishedStrokesListener(this)
        wet.eagerInit()
        cache.drawItems = { painter, canvas, placed, v -> for (i in placed) draw(painter, canvas, i, v) }
        editor.onTouched = cache::touch
        editor.onChange = ::redraw
        contentDescription = "Page"
    }

    /** A dragged item may leave its paper, one at rest is cut off at the edge. */
    private fun draw(painter: Painter, canvas: Canvas, item: PlacedItem, v: Viewport) {
        val dragged = busy && item.id in editor.selection?.ids.orEmpty()
        val paper = if (type == DocType.Canvas || dragged) null else editor.paperOf(item.pageId)?.let(v::toScreen)
        canvas.withSave {
            if (paper != null) clipRect(paper.left, paper.top, paper.right, paper.bottom)
            painter.item(this, item, editor.boundsOf(item), v, colors, editor.faces)
        }
    }

    /** A picture has been read from its file. */
    private fun arrived(image: String) {
        for (i in editor.items) if (i.image == image || editor.faces[i.shownDoc]?.items.orEmpty().any { it.image == image }) cache.touch(editor.reachOf(i))
    }

    private fun redraw() {
        dry.invalidate()
        over.invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (oldw == 0) viewport = opening(type, start, editor.leaves.find { it.page.id == startPage }, w.toFloat(), dp, clearTop)
        look(viewport)
    }

    private fun look(next: Viewport) {
        val pages = stack
        viewport = if (pages != null) next.keeping(pages, width.toFloat(), height.toFloat(), 24 * dp) else next
        trim(lastLeaf)
        redraw()
    }

    /** Wet ink is cut off at the paper's edge, as dry ink is. */
    private var lastLeaf: Leaf? = null

    private fun trim(leaf: Leaf?) {
        lastLeaf = leaf
        if (leaf == null || type == DocType.Canvas) return
        val s = viewport.toScreen(leaf.bounds)
        wet.maskPath = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
            addRect(s.left, s.top, s.right, s.bottom, Path.Direction.CW)
        }
    }

    // Moving on its own: gliding on after a flick, or to a page that was asked for

    private val scroller = OverScroller(context)
    private val glide = object : Runnable {
        override fun run() {
            if (!scroller.computeScrollOffset()) return
            look(viewport.copy(x = scroller.currX.toFloat(), y = scroller.currY.toFloat()))
            postOnAnimation(this)
        }
    }

    private fun fling(vx: Float, vy: Float) {
        val far = Int.MAX_VALUE / 4
        scroller.fling(viewport.x.toInt(), viewport.y.toInt(), vx.toInt(), vy.toInt(), -far, far, -far, far)
        postOnAnimation(glide)
    }

    fun goTo(index: Int) {
        val leaf = editor.leaves.getOrNull(index) ?: return
        val from = viewport
        val to = from.copy(y = clearTop + 24 * dp - leaf.top * from.scale)
            .keeping(stack ?: return, width.toFloat(), height.toFloat(), 24 * dp)
        scroller.forceFinished(true)
        scroller.startScroll(from.x.toInt(), from.y.toInt(), (to.x - from.x).toInt(), (to.y - from.y).toInt(), 350)
        postOnAnimation(glide)
    }

    /** Brings a point of the document to the middle of the screen. */
    fun centerOn(x: Float, y: Float) =
        lookAt(viewport.copy(x = width / 2f - x * viewport.scale, y = height / 2f - y * viewport.scale))

    fun lookAt(next: Viewport) {
        scroller.forceFinished(true)
        look(next)
    }

    // Pen and finger

    private enum class Job { Ink, Erase, Lasso, Circle, Move, Scale, Rotate }

    private var job: Job? = null
    private var pointer = -1
    private var lastX = 0f
    private var lastY = 0f
    private var startX = 0f
    private var startY = 0f
    private var live = Affine()

    /** The point that stays where it is while a corner is dragged. */
    private var anchor = Hold.Corner(0f, 0f)

    /** Tells a tap from a drag. */
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var since = 0L
    private var travelled = 0f

    /** The touch began by letting go of a selection, so a mere tap leaves no dot of ink. */
    private var letGo = false
    private val loop = ArrayList<Float>()

    private var strokeId: InProgressStrokeId? = null
    private class Pending(val kind: StrokeKind, val preset: Preset, val pageId: String, val x: Float, val y: Float)
    private val pending = mutableMapOf<InProgressStrokeId, Pending>()
    private val predictor = MotionEventPredictor.newInstance(this)

    override fun onInterceptTouchEvent(event: MotionEvent) = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) scroller.forceFinished(true)
        val index = event.actionIndex
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> when {
                job == null && works(event, index) -> {
                    fingers.drop()
                    startJob(event, index)
                }
                // A second finger means moving the page, not writing with the first one.
                job != null && event.findPointerIndex(pointer).let { it >= 0 && !event.getToolType(it).isPen() } -> {
                    endJob(event, keep = false)
                    if (event.getToolType(index).isPen()) {
                        // The finger was the writing hand, resting on a picture.
                        editor.deselect()
                        startJob(event, index)
                    } else {
                        fingers.down(event)
                    }
                }
                job == null -> fingers.down(event)
            }
            MotionEvent.ACTION_MOVE -> if (job != null) moveJob(event) else fingers.move(event)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val canceled = event.flags and MotionEvent.FLAG_CANCELED != 0
                if (job != null) {
                    if (event.getPointerId(index) == pointer) endJob(event, keep = !canceled)
                } else {
                    fingers.up(event, canceled)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (job != null) endJob(event, keep = false)
                fingers.drop()
            }
        }
        return true
    }

    private fun works(event: MotionEvent, index: Int): Boolean {
        if (event.getToolType(index).isPen()) return true
        if (event.pointerCount > 1 || SPen.isNear) return false
        return tools.fingerWrites || holdAt(event.getX(index), event.getY(index)) != null
    }

    private fun startJob(event: MotionEvent, index: Int) {
        // Finished ink lies on whole pixels. If the page does too, wet ink changes into it without a step.
        viewport = viewport.run { copy(x = round(x), y = round(y)) }
        val x = event.getX(index)
        val y = event.getY(index)
        pointer = event.getPointerId(index)
        startX = x
        startY = y
        lastX = x
        lastY = y
        live = Affine()
        since = event.eventTime
        travelled = 0f
        val px = viewport.toPageX(x)
        val py = viewport.toPageY(y)
        val leaf = editor.leafNear(py)
        val tool = if (SPen.erases(event, index)) Tool.Eraser else tools.tool
        val held = if (tool == Tool.Eraser) null else holdAt(x, y)
        letGo = held == null && editor.selection != null
        if (held == null) editor.deselect()
        if (held is Hold.Corner) anchor = held
        job = if (held != null) held.job() else when (tool) {
            Tool.Pen, Tool.Highlighter -> {
                if (type == DocType.Notebook && !leaf.bounds.contains(px, py)) return
                Job.Ink
            }
            Tool.Eraser -> Job.Erase
            Tool.Lasso -> Job.Lasso
            Tool.Ask -> Job.Circle
        }
        when (job) {
            Job.Ink -> {
                requestUnbufferedDispatch(event)
                predictor.record(event)
                val kind = if (tool == Tool.Pen) StrokeKind.Pen else StrokeKind.Highlighter
                val preset = tools.current(kind).run { copy(size = size * penScale()) }
                trim(leaf)
                // Strokes are measured from the corner of their own page, or far out on a canvas from
                // a point nearby, because big numbers would leave no digits for the fine detail.
                fun near(at: Float) = if (type == DocType.Canvas) (at / 4096).toInt() * 4096f else 0f
                val left = near(px)
                val top = near(py)
                val zoom = viewport.scale.toDouble()
                val toPage = Matrix().apply {
                    setScale(1 / viewport.scale, 1 / viewport.scale)
                    postTranslate((-viewport.x / zoom - leaf.left - left).toFloat(), (-viewport.y / zoom - leaf.top - top).toFloat())
                }
                strokeId = wet.startStroke(event, pointer, brush(kind, preset.color, preset.size, inkColor), toPage)
                    .also { pending[it] = Pending(kind, preset, leaf.page.id, left, top) }
            }
            Job.Erase -> rubTo(x, y)
            Job.Lasso, Job.Circle -> {
                if (job == Job.Circle) circled = null
                loop.clear()
                loop += px
                loop += py
            }
            else -> {
                busy = true
                cache.lift(editor.selection?.ids.orEmpty())
            }
        }
        over.invalidate()
    }

    private fun moveJob(event: MotionEvent) {
        val index = event.findPointerIndex(pointer)
        if (index < 0) return
        travelled = maxOf(travelled, hypot(event.getX(index) - startX, event.getY(index) - startY))
        if (job == Job.Ink) {
            predictor.record(event)
            val guess = predictor.predict()
            strokeId?.let { wet.addToStroke(event, pointer, it, guess) }
            guess?.recycle()
            return
        }
        // Between frames the pen reports several points; none may be skipped.
        for (h in 0 until event.historySize) jobTo(event.getHistoricalX(index, h), event.getHistoricalY(index, h))
        jobTo(event.getX(index), event.getY(index))
        over.invalidate()
    }

    private fun jobTo(x: Float, y: Float) {
        val selection = editor.selection
        val box = selection?.bounds
        when (job) {
            Job.Erase -> rubTo(x, y)
            Job.Lasso, Job.Circle -> {
                loop += viewport.toPageX(x)
                loop += viewport.toPageY(y)
            }
            Job.Move -> live = Affine.move((x - startX) / viewport.scale, (y - startY) / viewport.scale)
            Job.Scale -> if (box != null) {
                val ax = anchor.anchorX * viewport.scale + viewport.x
                val ay = anchor.anchorY * viewport.scale + viewport.y
                // Never so small that it cannot be found again.
                val least = (16 / maxOf(box.right - box.left, box.bottom - box.top, 1f)).coerceIn(0.1f, 1f)
                val by = (hypot(x - ax, y - ay) / hypot(startX - ax, startY - ay).coerceAtLeast(1f)).coerceIn(least, 10f)
                live = Affine.scale(by, anchor.anchorX, anchor.anchorY)
            }
            Job.Rotate -> if (selection != null && box != null) {
                val s = viewport.toScreen(box)
                val turn = atan2(y - s.centerY, x - s.centerX) - atan2(startY - s.centerY, startX - s.centerX)
                live = Affine.rotate(settledTurn(selection.turn, turn), box.centerX, box.centerY)
            }
            else -> Unit
        }
        lastX = x
        lastY = y
        if (busy) dry.invalidate()
    }

    private fun rubTo(x: Float, y: Float) = editor.rub(
        viewport.toPageX(lastX), viewport.toPageY(lastY), viewport.toPageX(x), viewport.toPageY(y),
        eraserRadius / viewport.scale,
    )

    private fun endJob(event: MotionEvent, keep: Boolean) {
        val change = live
        val still = keep && travelled < slop
        // A slow, small drag is a careful nudge.
        val tapped = still && event.eventTime - since < 350
        live = Affine()
        busy = false
        cache.drop()
        when (job) {
            Job.Ink -> strokeId?.let {
                if (keep && !(still && letGo)) wet.finishStroke(event, pointer, it) else {
                    wet.cancelStroke(it, event)
                    pending.remove(it)
                }
                strokeId = null
            }
            Job.Erase -> editor.finishRubbing(keep)
            Job.Lasso -> {
                if (still) tap(startX, startY) else if (keep) editor.select(Loop(loop.toFloatArray()))
                loop.clear()
            }
            Job.Circle -> {
                // A tap or a slip of the pen circles nothing.
                val ring = Loop(loop.toFloatArray())
                if (keep) circled = ring.takeIf { r -> r.bounds?.let { minOf(it.right - it.left, it.bottom - it.top) * viewport.scale > 24 * dp } == true }
                loop.clear()
            }
            // A tap on a picture may be meant for something small lying on top of it.
            Job.Move -> if (tapped && editor.selection?.hasInk == false) tap(startX, startY) else if (keep && change != Affine()) editor.place(change)
            Job.Scale, Job.Rotate -> if (keep && !tapped && change != Affine()) editor.place(change)
            null -> Unit
        }
        job = null
        pointer = -1
        redraw()
    }

    /** Selects the item under a tap, or nothing. */
    private fun tap(x: Float, y: Float) {
        val item = editor.itemAt(viewport.toPageX(x), viewport.toPageY(y))
        if (item == null) editor.deselect() else if (editor.selection?.ids?.contains(item.id) != true) editor.selectItem(item.id)
    }

    /** Finished ink moves from the wet layer to the page within one frame, so it never blinks. */
    override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
        for ((id, stroke) in strokes) {
            val from = pending.remove(id) ?: continue
            editor.add(stroke, from.kind, from.preset, from.pageId, from.x, from.y)
        }
        wet.removeFinishedStrokes(strokes.keys)
    }

    /**
     * Brings ink that is still on its way over to the page now. Must run before the page is
     * taken off the screen: by then the wet layer has let go of it.
     */
    @OptIn(ExperimentalInkHandoffApi::class)
    fun finishWriting() {
        // Normally a few milliseconds; the limit only matters on a tablet that is badly stuck.
        wet.flush(2, TimeUnit.SECONDS)
    }

    /** The part of the selection's box a touch at this point takes hold of, or null when it misses. */
    private fun holdAt(x: Float, y: Float) = editor.selection?.let { SelectionBox(it, viewport, dp).holdAt(x, y) }

    private fun Hold.job() = when (this) {
        Hold.Middle -> Job.Move
        Hold.Knob -> Job.Rotate
        is Hold.Corner -> Job.Scale
    }

    /** One finger drags the page, two also zoom. A quick tap with two undoes, with three redoes. Resting on an item picks it up. */
    private inner class Fingers {
        private var on = false
        private var most = 0
        private var moved = false
        private var since = 0L
        private var count = 0
        private var x = 0f
        private var y = 0f
        private var spread = 0f
        private var travelled = 0f
        private var speed: VelocityTracker? = null
        private var finger = -1

        private val rest = Runnable {
            if (!on || moved || most != 1) return@Runnable
            val item = editor.itemAt(viewport.toPageX(x), viewport.toPageY(y)) ?: return@Runnable
            drop()
            editor.selectItem(item.id)
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            // It can be dragged on without lifting the finger.
            job = Job.Move
            busy = true
            pointer = finger
            startX = x
            startY = y
            redraw()
        }

        fun drop() {
            on = false
            removeCallbacks(rest)
            pull = 0f
            speed?.recycle()
            speed = null
        }

        fun down(event: MotionEvent) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN || !on) {
                if (SPen.isNear) return
                on = true
                most = 0
                moved = false
                travelled = 0f
                since = event.eventTime
                speed?.recycle()
                speed = VelocityTracker.obtain()
                finger = event.getPointerId(0)
                removeCallbacks(rest)
                if (event.pointerCount == 1) postDelayed(rest, ViewConfiguration.getLongPressTimeout().toLong())
            }
            most = maxOf(most, event.pointerCount)
            measure(event, except = -1)
        }

        /** Remembers the middle of the fingers and how far apart they are. */
        private fun measure(event: MotionEvent, except: Int) {
            val at = (0 until event.pointerCount).filter { it != except }
            count = at.size
            if (at.isEmpty()) return
            x = at.map { event.getX(it) }.average().toFloat()
            y = at.map { event.getY(it) }.average().toFloat()
            spread = at.map { hypot(event.getX(it) - x, event.getY(it) - y) }.average().toFloat()
        }

        fun move(event: MotionEvent) {
            if (!on || event.pointerCount != count) return
            if (SPen.isNear) return drop()
            speed?.addMovement(event)
            val (x0, y0, spread0) = Triple(x, y, spread)
            measure(event, except = -1)
            travelled += hypot(x - x0, y - y0) + abs(spread - spread0)
            if (!moved && travelled < slop) return
            moved = true
            val zoom = if (count > 1 && spread0 > 1) spread / spread0 else 1f
            val asked = viewport.moved(x - x0, y - y0, zoom, x0, y0, zoomLimits)
            look(asked)
            // What the page would not follow counts as pulling.
            if (type == DocType.Notebook) pull = (pull + (viewport.y - asked.y) / (180 * dp)).coerceIn(0f, 1f)
        }

        fun up(event: MotionEvent, canceled: Boolean) {
            if (!on) return
            if (canceled) return drop()
            measure(event, except = event.actionIndex)
            if (count > 0) return
            speed?.computeCurrentVelocity(1000, ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat())
            val (vx, vy) = (speed?.xVelocity ?: 0f) to (speed?.yVelocity ?: 0f)
            val pulled = pull == 1f
            drop()
            if (pulled) {
                editor.addPage()
                goTo(editor.leaves.lastIndex)
                return
            }
            // After a pinch the last finger's speed means nothing.
            if (moved && most == 1 && hypot(vx, vy) > ViewConfiguration.get(context).scaledMinimumFlingVelocity) fling(vx, vy)
            if (moved || event.eventTime - since > 350) return
            when (most) {
                1 -> if (tools.tool == Tool.Lasso) tap(x, y) else if (editor.selection != null) editor.deselect() else onTap(viewport.toPageX(x), viewport.toPageY(y))
                2 -> editor.undo()
                3 -> editor.redo()
            }
        }
    }

    private val fingers = Fingers()

    fun paste() = editor.paste(tools.clipboard, viewport.toPageX(width / 2f), viewport.toPageY(height / 2f))

    // For the tutor

    /** The circled part of the page with its ring and a little around it, or null when nothing is circled. */
    fun circledPicture(): Bitmap? = circled?.let { ring ->
        val box = ring.bounds ?: return null
        val area = box.grown(24f + 0.08f * maxOf(box.right - box.left, box.bottom - box.top))
        picture(area) { canvas, v -> over.drawRing(canvas, ring.points.asList(), v, closed = true) }
    }

    /** What is on the screen now, without tools and panels. */
    fun seenPicture(): Bitmap? {
        if (width == 0 || height == 0) return null
        finishWriting()
        return viewport.run { picture(Bounds(toPageX(0f), toPageY(0f), toPageX(width.toFloat()), toPageY(height.toFloat()))) { _, _ -> } }
    }

    private fun picture(area: Bounds, more: (Canvas, Viewport) -> Unit): Bitmap {
        val scale = minOf(3f, 1536 / maxOf(area.right - area.left, area.bottom - area.top))
        val w = ((area.right - area.left) * scale).toInt().coerceAtLeast(1)
        val h = ((area.bottom - area.top) * scale).toInt().coerceAtLeast(1)
        val v = Viewport(scale, -area.left * scale, -area.top * scale)
        return createBitmap(w, h).also {
            val canvas = Canvas(it)
            dry.paper(canvas, v, w, h)
            cache.drawPlainly(canvas, v)
            more(canvas, v)
        }
    }

    // Drawing

    private val eraserRadius get() = 9 * dp

    /** The paper, and all finished ink from the [cache]. */
    private inner class Dry : View(context) {
        private val painter = Painter(dp, font = font)

        override fun onDraw(canvas: Canvas) {
            // On whole pixels, or ink would be blurred. Nobody sees half a pixel while the page moves.
            val v = viewport.run { copy(x = round(x), y = round(y)) }
            paper(canvas, v, width, height)
            cache.draw(canvas, v, live)
        }

        fun paper(canvas: Canvas, v: Viewport, width: Int, height: Int) {
            if (type == DocType.Canvas) {
                canvas.drawColor(colors.paper)
                painter.endless(canvas, editor.leaves[0].page.paper ?: Paper.Dots, v, colors)
            } else {
                canvas.drawColor(colors.desk)
                val seen = v.seen(width, height)
                for (leaf in editor.leaves) {
                    if (!leaf.bounds.grown(SHEET_GAP).touches(seen)) continue
                    painter.sheet(canvas, leaf, v, colors)
                    painter.number(canvas, leaf, v, colors)
                }
            }
        }
    }

    /** The lasso, the box around a selection, and the eraser's edge. */
    private inner class Over : View(context) {
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * dp
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

        /** A ring that closes as the notebook is pulled further, with a plus inside. */
        private fun drawPull(canvas: Canvas) {
            val x = width / 2f
            val y = height - 24 * dp - 40 * dp * pull
            val r = 22 * dp
            fill.color = colors.handle
            canvas.drawCircle(x, y, r + 4 * dp, fill)
            line.strokeWidth = 3 * dp
            canvas.drawArc(x - r, y - r, x + r, y + r, -90f, 360 * pull, false, line)
            line.strokeWidth = (if (pull == 1f) 3 else 2) * dp
            canvas.drawLine(x - 7 * dp, y, x + 7 * dp, y, line)
            canvas.drawLine(x, y - 7 * dp, x, y + 7 * dp, line)
            line.strokeWidth = 1.5f * dp
        }

        /** The thick ring for the tutor, rounded like a marker's. */
        fun drawRing(canvas: Canvas, points: List<Float>, v: Viewport, closed: Boolean) {
            if (points.size < 4) return
            line.color = ringColor
            line.strokeWidth = 7 * dp
            line.strokeCap = Paint.Cap.ROUND
            line.strokeJoin = Paint.Join.ROUND
            canvas.drawPath(
                Path().apply {
                    moveTo(points[0] * v.scale + v.x, points[1] * v.scale + v.y)
                    for (i in 2 until points.size step 2) lineTo(points[i] * v.scale + v.x, points[i + 1] * v.scale + v.y)
                    if (closed) close()
                },
                line,
            )
            line.color = colors.accent
            line.strokeWidth = 1.5f * dp
        }

        private val dashes = DashPathEffect(floatArrayOf(6 * dp, 5 * dp), 0f)

        override fun onDraw(canvas: Canvas) {
            line.color = colors.accent
            if (pull > 0) drawPull(canvas)
            if (job == Job.Circle) drawRing(canvas, loop, viewport, closed = false)
            circled?.let { drawRing(canvas, it.points.asList(), viewport, closed = true) }
            if (job == Job.Erase) canvas.drawCircle(lastX, lastY, eraserRadius, line)
            if (job == Job.Lasso && loop.size >= 4) {
                line.pathEffect = dashes
                canvas.drawPath(
                    Path().apply {
                        moveTo(loop[0] * viewport.scale + viewport.x, loop[1] * viewport.scale + viewport.y)
                        for (i in 2 until loop.size step 2) lineTo(loop[i] * viewport.scale + viewport.x, loop[i + 1] * viewport.scale + viewport.y)
                    },
                    line,
                )
                line.pathEffect = null
            }
            val selection = editor.selection ?: return
            val v = viewport
            val frame = SelectionBox(selection, v, dp)
            val s = frame.box
            // The live change happens on the page; the box is drawn in pixels.
            val onScreen = Matrix().apply {
                setTranslate(-v.x, -v.y)
                postScale(1 / v.scale, 1 / v.scale)
                postConcat(Matrix().apply { setValues(floatArrayOf(live.a, live.b, live.c, live.d, live.e, live.f, 0f, 0f, 1f)) })
                postScale(v.scale, v.scale)
                postTranslate(v.x, v.y)
            }
            onScreen.preConcat(Matrix().apply { setRotate(Math.toDegrees(selection.turn.toDouble()).toFloat(), s.centerX, s.centerY) })
            canvas.withMatrix(onScreen) {
                line.pathEffect = dashes
                drawRoundRect(s.left, s.top, s.right, s.bottom, 6 * dp, 6 * dp, line)
                line.pathEffect = null
                drawLine(s.centerX, s.top, s.centerX, frame.knobY, line)
                fill.color = colors.handle
                for ((hx, hy) in frame.corners + (s.centerX to frame.knobY)) {
                    drawCircle(hx, hy, 7 * dp, fill)
                    drawCircle(hx, hy, 7 * dp, line)
                }
            }
        }
    }
}
