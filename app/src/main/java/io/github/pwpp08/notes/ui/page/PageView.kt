package io.github.pwpp08.notes.ui.page

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.graphics.withMatrix
import androidx.core.graphics.withSave
import androidx.ink.authoring.ExperimentalInkHandoffApi
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.rendering.android.view.ViewStrokeRenderer
import androidx.ink.strokes.Stroke
import androidx.input.motionprediction.MotionEventPredictor
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.StrokeKind
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.hypot

/** Paper size in page units, in the proportions of A4. A canvas has no edges. */
private val sheet = Bounds(0f, 0f, 840f, 1188f)

class PaperColors(val desk: Int, val paper: Int, val line: Int, val dot: Int, val accent: Int, val handle: Int)

/**
 * Shows a page and turns pen and finger into ink, erasing, selecting and moving about.
 * A plain view rather than Compose, because the pen must reach the screen in the same frame.
 */
@SuppressLint("ViewConstructor")
class PageView(
    context: Context,
    private val editor: PageEditor,
    private val tools: Tools,
    private val type: DocType,
) : FrameLayout(context), InProgressStrokesFinishedListener {

    var colors: PaperColors = PaperColors(0, 0, 0, 0, 0, 0)
        set(value) {
            field = value
            redraw()
        }
    var inkColor = 0

    private val dp = resources.displayMetrics.density
    private val zoomLimits = 0.25f * dp..8f * dp

    /** Read by the toolbar too, to place the selection's menu. */
    var viewport by mutableStateOf(Viewport(dp, 0f, 0f))
        private set

    /** True while a selection is being dragged, when its menu would be in the way. */
    var busy by mutableStateOf(false)
        private set

    private val dry = Dry()
    private val wet = InProgressStrokesView(context)
    private val over = Over()

    init {
        addView(dry)
        addView(wet)
        addView(over)
        wet.addFinishedStrokesListener(this)
        wet.eagerInit()
        editor.onChange = ::redraw
        contentDescription = "Page"
    }

    private fun redraw() {
        dry.invalidate()
        over.invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (type == DocType.Notebook && oldw == 0) {
            // Start with the whole width of the sheet, but no larger than life.
            viewport = Viewport(minOf(1.25f * dp, (w - 160 * dp) / sheet.right), 0f, 0f)
        }
        look(viewport)
    }

    private fun look(next: Viewport) {
        viewport = if (type == DocType.Notebook) next.keeping(sheet, width.toFloat(), height.toFloat(), 24 * dp) else next
        if (type == DocType.Notebook) {
            // Wet ink is cut off at the paper's edge, as dry ink is.
            val s = viewport.toScreen(sheet)
            wet.maskPath = Path().apply {
                fillType = Path.FillType.EVEN_ODD
                addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
                addRect(s.left, s.top, s.right, s.bottom, Path.Direction.CW)
            }
        }
        redraw()
    }

    // Pen and finger

    private enum class Job { Ink, Erase, Lasso, Move, Scale, Rotate }

    private var job: Job? = null
    private var pointer = -1
    private var lastX = 0f
    private var lastY = 0f
    private var startX = 0f
    private var startY = 0f
    private var live = Affine()
    private val loop = ArrayList<Float>()

    private var strokeId: InProgressStrokeId? = null
    private val pending = mutableMapOf<InProgressStrokeId, Pair<StrokeKind, Preset>>()
    private val predictor = MotionEventPredictor.newInstance(this)

    override fun onInterceptTouchEvent(event: MotionEvent) = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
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
                    fingers.down(event)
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
        return tools.fingerWrites || grip(event.getX(index), event.getY(index)) != null
    }

    private fun startJob(event: MotionEvent, index: Int) {
        val x = event.getX(index)
        val y = event.getY(index)
        pointer = event.getPointerId(index)
        startX = x
        startY = y
        lastX = x
        lastY = y
        live = Affine()
        val px = viewport.toPageX(x)
        val py = viewport.toPageY(y)
        val tool = if (SPen.erases(event, index)) Tool.Eraser else tools.tool
        val held = if (tool == Tool.Eraser) null else grip(x, y)
        if (held == null) editor.deselect()
        job = held ?: when (tool) {
            Tool.Pen, Tool.Highlighter -> {
                if (type == DocType.Notebook && !sheet.contains(px, py)) return
                Job.Ink
            }
            Tool.Eraser -> Job.Erase
            Tool.Lasso -> Job.Lasso
        }
        when (job) {
            Job.Ink -> {
                requestUnbufferedDispatch(event)
                predictor.record(event)
                val kind = if (tool == Tool.Pen) StrokeKind.Pen else StrokeKind.Highlighter
                val preset = tools.current(kind)
                val toPage = Matrix().apply {
                    setTranslate(-viewport.x, -viewport.y)
                    postScale(1 / viewport.scale, 1 / viewport.scale)
                }
                strokeId = wet.startStroke(event, pointer, brush(kind, preset.color, preset.size, inkColor), toPage)
                    .also { pending[it] = kind to preset }
                android.util.Log.i("NotesProbe", "start")
            }
            Job.Erase -> rubTo(x, y)
            Job.Lasso -> {
                loop.clear()
                loop += px
                loop += py
            }
            else -> busy = true
        }
        over.invalidate()
    }

    private fun moveJob(event: MotionEvent) {
        val index = event.findPointerIndex(pointer)
        if (index < 0) return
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
        val box = editor.selection?.bounds
        when (job) {
            Job.Erase -> rubTo(x, y)
            Job.Lasso -> {
                loop += viewport.toPageX(x)
                loop += viewport.toPageY(y)
            }
            Job.Move -> live = Affine.move((x - startX) / viewport.scale, (y - startY) / viewport.scale)
            Job.Scale -> if (box != null) {
                // The opposite corner stays where it is.
                val s = viewport.toScreen(box)
                val before = hypot(startX - s.left, startY - s.top)
                val by = (hypot(x - s.left, y - s.top) / before.coerceAtLeast(1f)).coerceIn(0.1f, 10f)
                live = Affine.scale(by, box.left, box.top)
            }
            Job.Rotate -> if (box != null) {
                val s = viewport.toScreen(box)
                val turn = atan2(y - s.centerY, x - s.centerX) - atan2(startY - s.centerY, startX - s.centerX)
                live = Affine.rotate(turn, box.centerX, box.centerY)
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
        live = Affine()
        busy = false
        when (job) {
            Job.Ink -> strokeId?.let {
                if (keep) wet.finishStroke(event, pointer, it) else {
                    wet.cancelStroke(it, event)
                    pending.remove(it)
                }
                strokeId = null
            }
            Job.Erase -> editor.finishRubbing(keep)
            Job.Lasso -> {
                if (keep) editor.select(Loop(loop.toFloatArray()))
                loop.clear()
            }
            Job.Move, Job.Scale, Job.Rotate -> if (keep && change != Affine()) editor.place(change)
            null -> Unit
        }
        job = null
        pointer = -1
        redraw()
    }

    /** Finished ink moves from the wet layer to the page within one frame, so it never blinks. */
    override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
        for ((id, stroke) in strokes) {
            val (kind, preset) = pending.remove(id) ?: continue
            editor.add(listOf(stroke), kind, preset)
        }
        wet.removeFinishedStrokes(strokes.keys)
    }

    /**
     * Brings ink that is still on its way over to the page now. Must run before the page is
     * taken off the screen: by then the wet layer has let go of it.
     */
    @OptIn(ExperimentalInkHandoffApi::class)
    fun finishWriting() {
        val t = System.nanoTime()
        val waiting = pending.size
        val ok = wet.flush(2000, TimeUnit.MILLISECONDS)
        android.util.Log.i("NotesProbe", "flush $ok, waiting $waiting, left ${pending.size}, ${(System.nanoTime() - t) / 1000000} ms")
    }

    /** What a touch at this point does to the selection, or null when it misses. */
    private fun grip(x: Float, y: Float): Job? {
        val s = viewport.toScreen(editor.selection?.bounds ?: return null).grown(selectionPadding)
        fun near(hx: Float, hy: Float) = hypot(x - hx, y - hy) < 24 * dp
        return when {
            near(s.right, s.bottom) -> Job.Scale
            near(s.centerX, s.top - knobDistance) -> Job.Rotate
            s.contains(x, y) -> Job.Move
            else -> null
        }
    }

    /** One finger drags the page, two also zoom. A quick tap with two undoes, with three redoes. */
    private inner class Fingers {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var on = false
        private var most = 0
        private var moved = false
        private var since = 0L
        private var count = 0
        private var x = 0f
        private var y = 0f
        private var spread = 0f
        private var travelled = 0f

        fun drop() {
            on = false
        }

        fun down(event: MotionEvent) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN || !on) {
                if (SPen.isNear) return
                on = true
                most = 0
                moved = false
                travelled = 0f
                since = event.eventTime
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
            val (x0, y0, spread0) = Triple(x, y, spread)
            measure(event, except = -1)
            travelled += hypot(x - x0, y - y0) + kotlin.math.abs(spread - spread0)
            if (!moved && travelled < slop) return
            moved = true
            val zoom = if (count > 1 && spread0 > 1) spread / spread0 else 1f
            look(viewport.moved(x - x0, y - y0, zoom, x0, y0, zoomLimits))
        }

        fun up(event: MotionEvent, canceled: Boolean) {
            if (!on) return
            if (canceled) return drop()
            measure(event, except = event.actionIndex)
            if (count > 0) return
            on = false
            if (moved || event.eventTime - since > 350) return
            when (most) {
                1 -> editor.deselect()
                2 -> editor.undo()
                3 -> editor.redo()
            }
        }
    }

    private val fingers = Fingers()

    fun paste() = editor.paste(tools.clipboard, viewport.toPageX(width / 2f), viewport.toPageY(height / 2f))

    // Drawing

    private val eraserRadius get() = 9 * dp
    private val selectionPadding get() = 8 * dp
    private val knobDistance get() = 28 * dp

    /** The paper and all finished ink. */
    private inner class Dry : View(context) {
        private val renderer = ViewStrokeRenderer(CanvasStrokeRenderer.create(), this)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // Not "matrix": inside withSave that would mean the canvas's own.
        private val toScreen = Matrix()

        override fun onDraw(canvas: Canvas) {
            val v = viewport
            val seen = Bounds(v.toPageX(0f), v.toPageY(0f), v.toPageX(width.toFloat()), v.toPageY(height.toFloat()))
            canvas.drawColor(if (type == DocType.Canvas) colors.paper else colors.desk)
            canvas.withSave {
                if (type == DocType.Notebook) {
                    val s = v.toScreen(sheet)
                    paint.color = colors.paper
                    drawRect(s.left, s.top, s.right, s.bottom, paint)
                    clipRect(s.left, s.top, s.right, s.bottom)
                    squares(this, v, s)
                } else {
                    dots(this, v)
                }
                val selected = editor.selection?.ids.orEmpty()
                renderer.drawWithStrokes(this) { scope ->
                    for (m in editor.visible) {
                        val moving = busy && m.row.id in selected
                        if (!moving && m.bounds?.touches(seen) != true) continue
                        val at = if (moving) m.row.place.then(live) else m.row.place
                        toScreen.setValues(floatArrayOf(at.a, at.b, at.c, at.d, at.e, at.f, 0f, 0f, 1f))
                        toScreen.postScale(v.scale, v.scale)
                        toScreen.postTranslate(v.x, v.y)
                        withMatrix(toScreen) { scope.drawStroke(m.stroke) }
                    }
                }
            }
        }

        /** Lines or dots this far apart on the page; doubled when zoomed out, so they never crowd. */
        private fun step(v: Viewport): Float {
            var step = 24f
            while (step * v.scale < 12 * dp) step *= 2
            return step
        }

        private fun squares(canvas: Canvas, v: Viewport, s: Bounds) {
            paint.color = colors.line
            paint.strokeWidth = dp
            val step = step(v) * v.scale
            var x = s.left + step
            while (x < s.right) {
                if (x in 0f..width.toFloat()) canvas.drawLine(x, maxOf(s.top, 0f), x, minOf(s.bottom, height.toFloat()), paint)
                x += step
            }
            var y = s.top + step
            while (y < s.bottom) {
                if (y in 0f..height.toFloat()) canvas.drawLine(maxOf(s.left, 0f), y, minOf(s.right, width.toFloat()), y, paint)
                y += step
            }
        }

        private fun dots(canvas: Canvas, v: Viewport) {
            val step = step(v) * v.scale
            val across = (width / step).toInt() + 2
            val down = (height / step).toInt() + 2
            val points = FloatArray(across * down * 2)
            var i = 0
            for (row in 0 until down) for (column in 0 until across) {
                points[i++] = v.x.mod(step) + (column - 1) * step
                points[i++] = v.y.mod(step) + (row - 1) * step
            }
            paint.color = colors.dot
            paint.strokeWidth = 2 * dp
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawPoints(points, paint)
        }
    }

    /** The lasso, the box around a selection, and the eraser's edge. */
    private inner class Over : View(context) {
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * dp
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dashes = DashPathEffect(floatArrayOf(6 * dp, 5 * dp), 0f)

        override fun onDraw(canvas: Canvas) {
            line.color = colors.accent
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
            val box = editor.selection?.bounds ?: return
            val s = viewport.toScreen(box).grown(selectionPadding)
            val v = viewport
            // The live change happens on the page; the box is drawn in pixels.
            val onScreen = Matrix().apply {
                setTranslate(-v.x, -v.y)
                postScale(1 / v.scale, 1 / v.scale)
                postConcat(Matrix().apply { setValues(floatArrayOf(live.a, live.b, live.c, live.d, live.e, live.f, 0f, 0f, 1f)) })
                postScale(v.scale, v.scale)
                postTranslate(v.x, v.y)
            }
            canvas.withMatrix(onScreen) {
                line.pathEffect = dashes
                drawRoundRect(s.left, s.top, s.right, s.bottom, 6 * dp, 6 * dp, line)
                line.pathEffect = null
                drawLine(s.centerX, s.top, s.centerX, s.top - knobDistance, line)
                fill.color = colors.handle
                for ((hx, hy) in listOf(s.right to s.bottom, s.centerX to s.top - knobDistance)) {
                    drawCircle(hx, hy, 7 * dp, fill)
                    drawCircle(hx, hy, 7 * dp, line)
                }
            }
        }
    }
}
