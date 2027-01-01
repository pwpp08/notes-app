package io.github.pwpp08.notes.ui.draw

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RenderNode
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.ink.authoring.ExperimentalInkHandoffApi
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.storage.decode
import androidx.ink.storage.encode
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInputBatch
import androidx.input.motionprediction.MotionEventPredictor
import io.github.pwpp08.notes.ui.page.Grain
import io.github.pwpp08.notes.ui.page.SPen
import io.github.pwpp08.notes.ui.page.isPen
import io.github.pwpp08.notes.ui.page.pressed
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

/** A finished line: what was saved of it, and its shape. [key] says which brush drew it, see [brushOf]. */
class PadLine(val tool: DrawTool, val color: Int, val stroke: Stroke, val key: String = tool.key) {
    /** Once, because the draft is written after every line. */
    val saved by lazy { DrawnLine(key, color, stroke.brush.size, ByteArrayOutputStream().also { stroke.inputs.encode(it) }.toByteArray()) }

    companion object {
        fun of(line: DrawnLine): PadLine {
            val tool = DrawTool.of(line.tool)
            val inputs = StrokeInputBatch.decode(ByteArrayInputStream(line.inputs))
            return PadLine(tool, line.color, Stroke(brushOf(line.tool, line.color, line.size), inputs), line.tool)
        }
    }
}

/** Draws lines in order. The eraser takes away what lies under it. */
internal fun drawLines(canvas: Canvas, renderer: CanvasStrokeRenderer, lines: List<PadLine>, toScreen: Matrix) {
    // On a layer of their own, so that the eraser takes away ink and not the paper.
    val all = canvas.saveLayer(null, null)
    val out = Paint().apply { blendMode = BlendMode.DST_OUT }
    for (line in lines) {
        val erases = line.tool == DrawTool.Eraser
        val layer = if (erases) canvas.saveLayer(null, out) else canvas.save()
        canvas.concat(toScreen)
        renderer.draw(canvas, line.stroke, toScreen)
        canvas.restoreToCount(layer)
    }
    canvas.restoreToCount(all)
}

/**
 * The paper of the drawing suite: white in both themes, drawn on with the pen, or a finger when
 * that is switched on. Lines are measured in the units of the drawing, see [DrawingData].
 */
@SuppressLint("ViewConstructor")
class DrawingPad(context: Context, start: DrawingData?, private val onChange: () -> Unit) : FrameLayout(context), InProgressStrokesFinishedListener {
    private val dp = resources.displayMetrics.density

    /** The size of the paper. Taken from the screen for a new drawing. */
    var wide = start?.wide ?: 0f
        private set
    var high = start?.high ?: 0f
        private set

    private val done = ArrayList<PadLine>(start?.lines?.map(PadLine::of).orEmpty())
    private val undone = ArrayList<PadLine>()
    val lines: List<PadLine> get() = done
    val canUndo get() = done.isNotEmpty()
    val canRedo get() = undone.isNotEmpty()

    var tool = DrawTool.Pencil
    var color = Color.BLACK
    var size = tool.size
    var fingerDraws = false
    var pressureShare = 1f

    /** Pixels for each unit of the drawing, and where its corner lies. */
    private var zoom = dp
    private var x0 = 0f
    private var y0 = 0f

    private val paper = object : View(context) {
        private val renderer = CanvasStrokeRenderer.create(Grain)

        /** The older lines, kept as a picture on the graphics chip. */
        private val old = RenderNode("drawn").apply { setUseCompositingLayer(true, null) }

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(Color.WHITE)
            val toScreen = Matrix().apply { setScale(zoom, zoom); postTranslate(x0, y0) }
            // Drawing every line again after each stroke would hold up the next one more and more.
            if (folded > done.size || done.size - folded > FOLD || !old.hasDisplayList() || old.width != width || old.height != height) {
                old.setPosition(0, 0, width, height)
                drawLines(old.beginRecording(), renderer, done, toScreen)
                old.endRecording()
                folded = done.size
            }
            // On a layer of their own, so that the eraser takes away ink and not the paper.
            val all = canvas.saveLayer(null, null)
            canvas.drawRenderNode(old)
            drawLines(canvas, renderer, done.subList(folded, done.size), toScreen)
            canvas.restoreToCount(all)
        }
    }

    /** How many lines [paper] keeps as a picture. */
    private var folded = 0
    private val wet = InProgressStrokesView(context)
    private val predictor = MotionEventPredictor.newInstance(this)

    private var pointer = -1
    private var strokeId: InProgressStrokeId? = null
    private val pending = HashMap<InProgressStrokeId, Pair<DrawTool, Int>>()

    init {
        addView(paper)
        addView(wet)
        wet.addFinishedStrokesListener(this)
        wet.textureBitmapStore = Grain
        wet.eagerInit()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w == 0 || h == 0) return
        if (wide == 0f) {
            wide = w / dp
            high = h / dp
        }
        // A drawing from a larger or smaller screen is shown whole.
        zoom = minOf(w / wide, h / high)
        x0 = (w - wide * zoom) / 2
        y0 = (h - high * zoom) / 2
        folded = 0
        paper.invalidate()
    }

    override fun onInterceptTouchEvent(event: MotionEvent) = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index = event.actionIndex
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val pen = event.getToolType(index).isPen()
                // A pen that comes down beside a resting hand takes over.
                if (pen && strokeId != null && !event.getToolType(event.findPointerIndex(pointer).coerceAtLeast(0)).isPen()) cancel(event)
                if (strokeId == null && (pen || fingerDraws && !SPen.isNear)) begin(event, index)
            }
            MotionEvent.ACTION_MOVE -> strokeId?.let { id ->
                if (event.findPointerIndex(pointer) < 0) return true
                predictor.record(event)
                val guess = predictor.predict()
                wet.addToStroke(event.pressed(pressureShare, pointer = pointer), pointer, id, guess?.pressed(pressureShare, pointer = pointer))
                guess?.recycle()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> if (event.getPointerId(index) == pointer) {
                val id = strokeId ?: return true
                if (event.flags and MotionEvent.FLAG_CANCELED != 0) cancel(event)
                else {
                    wet.finishStroke(event.pressed(pressureShare, pointer = pointer, last = true), pointer, id)
                    strokeId = null
                }
            }
            MotionEvent.ACTION_CANCEL -> cancel(event)
        }
        return true
    }

    private fun begin(event: MotionEvent, index: Int) {
        requestUnbufferedDispatch(event)
        pointer = event.getPointerId(index)
        predictor.record(event)
        val rubs = SPen.erases(event, index) || SPen.buttonHeld(event, index)
        val with = if (rubs) DrawTool.Eraser else tool
        // The eraser looks like the paper while it moves, which is just what will come of it.
        val brush = with.brush(if (with == DrawTool.Eraser) Color.WHITE else color, if (rubs && tool != DrawTool.Eraser) DrawTool.Eraser.size else size)
        val toDrawing = Matrix().apply { setTranslate(-x0, -y0); postScale(1 / zoom, 1 / zoom) }
        strokeId = wet.startStroke(event.pressed(pressureShare, pointer = pointer), pointer, brush, toDrawing).also {
            pending[it] = with to color
        }
    }

    private fun cancel(event: MotionEvent) {
        strokeId?.let {
            wet.cancelStroke(it, event)
            pending.remove(it)
        }
        strokeId = null
    }

    override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
        for ((id, stroke) in strokes) {
            val (with, ink) = pending.remove(id) ?: continue
            done += PadLine(with, ink, stroke)
            undone.clear()
        }
        paper.invalidate()
        wet.removeFinishedStrokes(strokes.keys)
        onChange()
    }

    /** Brings the newest line over now, before it is undone, saved or left. */
    @OptIn(ExperimentalInkHandoffApi::class)
    fun finishDrawing() {
        wet.flush(2, TimeUnit.SECONDS)
    }

    fun undo() {
        finishDrawing()
        undone += done.removeLastOrNull() ?: return
        if (folded > done.size) folded = 0
        paper.invalidate()
        onChange()
    }

    fun redo() {
        finishDrawing()
        done += undone.removeLastOrNull() ?: return
        paper.invalidate()
        onChange()
    }

    fun data() = DrawingData(wide, high, lines = done.map { it.saved })

    /** The part of the paper that has ink on it, with a little around it, in whole units. Null for none. */
    fun inked(): android.graphics.RectF? {
        val all = android.graphics.RectF()
        for (line in done) {
            if (line.tool == DrawTool.Eraser) continue
            val box = line.stroke.shape.computeBoundingBox() ?: continue
            all.union(box.xMin, box.yMin, box.xMax, box.yMax)
        }
        if (all.isEmpty) return null
        all.set(kotlin.math.floor(all.left - MARGIN), kotlin.math.floor(all.top - MARGIN), ceil(all.right + MARGIN), ceil(all.bottom + MARGIN))
        return all
    }

    private companion object {
        const val MARGIN = 12f

        /** How many new lines are drawn one by one before they join the picture of the old ones. */
        const val FOLD = 8
    }
}
