package io.github.pwpp08.notes.ui.page

import io.github.pwpp08.notes.digital.DigitalPainter
import io.github.pwpp08.notes.digital.Digital
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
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
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withMatrix
import androidx.core.graphics.withRotation
import androidx.core.graphics.withSave
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.ink.authoring.ExperimentalInkHandoffApi
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.strokes.Stroke
import androidx.input.motionprediction.MotionEventPredictor
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.Tape
import io.github.pwpp08.notes.data.extra
import io.github.pwpp08.notes.data.layer
import io.github.pwpp08.notes.pdf.PdfPages
import io.github.pwpp08.notes.settings.PenButton
import io.github.pwpp08.notes.settings.TwoFingerTap
import io.github.pwpp08.notes.style.PageFlow
import io.github.pwpp08.notes.voice.Moment
import io.github.pwpp08.notes.words.tr
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin

/** Control points for smoothly closing the gap of a hand-drawn ring without altering its points. */
data class RingClosure(val c1x: Float, val c1y: Float, val c2x: Float, val c2y: Float)

/**
 * Computes cubic Bézier control points bridging the last point of [points] back to the first
 * along smoothed outgoing and incoming tangents. Returns null if already closed or too short.
 */
fun ringClosureOf(points: List<Float>): RingClosure? {
    if (points.size < 4) return null
    val sx = points[0]
    val sy = points[1]
    val last = points.size - 2
    val ex = points[last]
    val ey = points[last + 1]
    val dx = sx - ex
    val dy = sy - ey
    val gap = hypot(dx, dy)
    if (!gap.isFinite() || gap < 0.5f) return null
    val ux = dx / gap
    val uy = dy / gap

    var total = 0f
    for (i in 2 until points.size step 2) {
        total += hypot(points[i] - points[i - 2], points[i + 1] - points[i - 1])
    }
    if (total < 0.5f) return null
    val window = (total * 0.08f).coerceAtLeast(8f)

    // Weighted tangent along the stroke start (traveling forward from points[0]).
    var tsx = 0f
    var tsy = 0f
    var walked = 0f
    for (i in 2 until points.size step 2) {
        val segX = points[i] - points[i - 2]
        val segY = points[i + 1] - points[i - 1]
        val len = hypot(segX, segY)
        if (len < 1e-3f) continue
        val w = (1f - walked / window).coerceAtLeast(0.15f)
        tsx += (segX / len) * w * len
        tsy += (segY / len) * w * len
        walked += len
        if (walked >= window) break
    }
    val tsLen = hypot(tsx, tsy)
    val rawStartX = if (tsLen > 1e-3f) tsx / tsLen else ux
    val rawStartY = if (tsLen > 1e-3f) tsy / tsLen else uy

    // Weighted tangent arriving at the stroke end (traveling forward into points[last]).
    var tex = 0f
    var tey = 0f
    walked = 0f
    var i = last
    while (i >= 2) {
        val segX = points[i] - points[i - 2]
        val segY = points[i + 1] - points[i - 1]
        val len = hypot(segX, segY)
        if (len >= 1e-3f) {
            val w = (1f - walked / window).coerceAtLeast(0.15f)
            tex += (segX / len) * w * len
            tey += (segY / len) * w * len
            walked += len
            if (walked >= window) break
        }
        i -= 2
    }
    val teLen = hypot(tex, tey)
    val rawEndX = if (teLen > 1e-3f) tex / teLen else ux
    val rawEndY = if (teLen > 1e-3f) tey / teLen else uy

    // Guard against tiny lift hooks bending sharply backwards and causing a self-loop.
    fun safeDir(tx: Float, ty: Float): Pair<Float, Float> {
        val dot = tx * ux + ty * uy
        if (dot >= -0.25f) return tx to ty
        val blend = ((dot + 1f) / 0.75f).coerceIn(0f, 1f)
        val bx = tx * blend + ux * (1f - blend)
        val by = ty * blend + uy * (1f - blend)
        val len = hypot(bx, by)
        return if (len > 1e-3f) (bx / len) to (by / len) else ux to uy
    }

    val (endX, endY) = safeDir(rawEndX, rawEndY)
    val (startX, startY) = safeDir(rawStartX, rawStartY)
    val dotEnd = (endX * ux + endY * uy).coerceIn(-0.5f, 1f)
    val dotStart = (startX * ux + startY * uy).coerceIn(-0.5f, 1f)
    val hEnd = (gap * (0.33f + (1f - dotEnd) * 0.22f)).coerceAtMost(gap * 0.58f)
    val hStart = (gap * (0.33f + (1f - dotStart) * 0.22f)).coerceAtMost(gap * 0.58f)

    return RingClosure(
        c1x = ex + endX * hEnd,
        c1y = ey + endY * hEnd,
        c2x = sx - startX * hStart,
        c2y = sy - startY * hStart,
    )
}

/**
 * How a document looks when it opens: as it was [left], or else with the whole width of the sheet
 * but no larger than life, at [leaf]. [top] is what a toolbar covers there, and [paper] how wide the widest sheet is.
 */
fun opening(type: DocType, left: Viewport?, leaf: Leaf?, width: Float, dp: Float, top: Float, paper: Float = SHEET_WIDTH): Viewport {
    if (left != null) return left
    if (type == DocType.Canvas) return Viewport(dp, 0f, 0f)
    val scale = minOf(1.5f * dp, (width - besidePaper(width, dp)) / paper)
    val down = if (leaf == null || leaf.index == 0) 0f else 24 * dp - leaf.top * scale
    return Viewport(scale, (width - SHEET_WIDTH * scale) / 2, top + down)
}

/** What is left free beside a sheet that is shown whole. Scales smoothly from compact 8" to large 14.6" tablets. */
internal fun besidePaper(width: Float, dp: Float) = if (width < 600 * dp) 32 * dp else minOf(200 * dp, width * 0.14f)

/** The longest pause between two taps that still count together. A pen is slower at it than a finger. */
private const val TAPS_APART = 400L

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
    /** Set for a document that is only read, with pieces to take out of it. Nothing on it can be changed then. */
    private val grab: Grab? = null,
) : FrameLayout(context), InProgressStrokesFinishedListener {

    /** What happens with pieces of a document that is only read. Places are in pixels of the view. */
    interface Grab {
        /** Looks for something at a point of the document, and says what it is, or null. */
        fun seek(view: PageView, x: Float, y: Float, then: (Piece?) -> Unit)
        fun lift(view: PageView, piece: Piece, x: Float, y: Float)
        fun carry(x: Float, y: Float)

        /** Not to be [kept] when the gesture was broken off. */
        fun drop(kept: Boolean)
    }

    /** What was marked on a document that is only read, ready to be dragged away. */
    var piece by mutableStateOf<Piece?>(null)
        private set

    fun forgetPiece() {
        piece = null
        over.invalidate()
    }

    /** Reading mode: pen and finger only move the page and tap what opens, and nothing is changed. */
    var readOnly = false
        set(value) {
            if (value == field) return
            if (value) {
                finishWriting()
                editor.deselect()
                tools.dropper = null
                ruler = null
                calipers = null
                ringed = null
                clearCircled()
                over.invalidate()
            }
            field = value
        }

    /** Whether pens and fingers can change anything here. */
    private val writes get() = tools.out && grab == null && !readOnly

    var colors: PaperColors = PaperColors(0, 0, 0, 0, 0, 0, 0, 0)
        set(value) {
            val turned = value.night != field.night
            field = value
            if (turned) {
                under?.touch(null)
                above.touch(null)
            }
            redraw()
        }
    var inkColor = 0

    /** What the pen's button does in this document, or null for the choice in the settings. */
    var penButton: PenButton? = null

    /** The PDF under the ink. It may arrive after the page is on screen. */
    var pdf: PdfPages? = null
        set(value) {
            if (value === field) return
            field = value
            if (value != null) io.github.pwpp08.notes.pdf.SwitchClock.mark("pdf-on-view")
            value?.onReady = dry::invalidate
            dry.invalidate()
        }

    /** What a search found, one list of boxes per find in the measure of the document, and which one is current. */
    var finds: List<List<Bounds>> = emptyList()
        set(value) {
            field = value
            over.invalidate()
        }
    var currentFind = -1
        set(value) {
            field = value
            over.invalidate()
        }

    /** Called with the page and the area, in the measure of the document, that was marked with the snapshot tool. */
    var onSnapshot: (Leaf, Bounds) -> Unit = { _, _ -> }

    /** Goes before [start] and [startPage]: a place someone asked for. */
    var startAt: Goal? = null

    /** Called with the point of the document whose color was asked for. */
    var onDrop: (Float, Float) -> Unit = { _, _ -> }

    private val dp = resources.displayMetrics.density

    /** From five hundredths to thirty times life size on a canvas, less when so far out that numbers run out of digits. */
    private val zoomLimits: ClosedFloatingPointRange<Float>
        get() {
            if (type.paged) return 0.25f * dp..8f * dp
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

    /** Whether [start] had the whole width of the paper in view, which may take another zoom on a turned screen. */
    var startWhole = false

    /** Whether the pages lie side by side and are turned like those of a book. */
    val sideways get() = type.paged && editor.flow != PageFlow.Down

    /** The pages that are shown together: one, or the two of a spread. */
    private fun spread(index: Int): Bounds {
        if (editor.flow != PageFlow.Pairs) return editor.leaves[index].bounds
        val first = index - index % 2
        return editor.leaves.subList(first, minOf(first + 2, editor.leaves.size)).map { it.bounds }.reduce(Bounds::plus)
    }

    /** [spread] whole and in the middle, at this zoom. */
    private fun framed(index: Int, scale: Float = fit()): Viewport {
        val on = spread(index.coerceIn(0, editor.leaves.lastIndex))
        val high = (on.bottom - on.top) * scale
        val free = height - clearTop - clearBottom
        val top = if (high <= free) clearTop + (free - high) / 2 else clearTop + 12 * dp
        return Viewport(scale, width / 2f - on.centerX * scale, top - on.top * scale)
    }

    /** Whether the whole width of the paper is in view, and no more. */
    val whole get() = type.paged && abs(viewport.scale / fit() - 1) < 0.01f

    /**
     * Takes a tap, of the pen or a finger, on something that is only offered on the page, such as
     * an answer. Says whether it did. A stroke that moves is ink as anywhere else.
     */
    var onOffer: (Float, Float) -> Boolean = { _, _ -> false }

    /** A quick tap with one finger, in the measure of the document, when nothing is selected. */
    var onTap: (Float, Float) -> Unit = { _, _ -> }

    /** The point in a recording that ink written now belongs to. */
    var moment: () -> Moment? = { null }

    /** What was written at the moment that is being played, in the measure of the document. */
    var heard: Bounds? = null
        set(value) {
            if (value == field) return
            field = value
            over.invalidate()
        }

    var clearTop = 0f
        private set
    private var clearBottom = 0f

    /** How high the page is above a toolbar or a panel at its bottom. What is put on the page goes there. */
    val freeHeight get() = height - clearBottom

    /** Lets a notebook be scrolled this much further, past a toolbar that lies above or below it. */
    fun keepClear(top: Float, bottom: Float) {
        if (top == clearTop && bottom == clearBottom) return
        val by = if (type.paged) top - clearTop else 0f
        val turned = if (sideways && width > 0 && whole) current else null
        clearTop = top
        clearBottom = bottom
        if (width > 0) look(if (turned != null) framed(turned) else viewport.copy(y = viewport.y + by))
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

    /** Whether a page can be added at the end, by a tap on the empty one there or by pulling past it. */
    var grows = true

    /** Whether pulling past the end of the last page adds a new one. */
    private val canGrow get() = type.paged && grows && writes

    private fun growPage() {
        editor.addPage()
        goTo(editor.leaves.lastIndex)
    }

    /** How far a notebook is pulled up past its end, from 0 to 1. Holding at 1 briefly and letting go adds a page. */
    var pull by mutableFloatStateOf(0f)
        private set
    private var pullFullSince = 0L
    private val pullReady get() = pull == 1f && pullFullSince > 0L && android.os.SystemClock.uptimeMillis() - pullFullSince >= 700L

    /** All pages together, or null for a canvas, which has no edges. */
    private val stack get() = if (type.paged) editor.leaves.map { it.bounds }.reduce(Bounds::plus)
        .let { it.copy(top = it.top - clearTop / viewport.scale, bottom = it.bottom + clearBottom / viewport.scale) } else null

    /** The page in the middle of the screen. */
    val current get() = editor.leafNear(viewport.toPageX(width / 2f), viewport.toPageY(freeHeight / 2f)).index

    private val images = ImagePainter(Pictures.of(context)) { arrived(it) }
    private val font = ResourcesCompat.getFont(context, R.font.space_grotesk)
    private val dry = Dry()

    /** Everything on the paper. Call its touch when something there looks different without a change to the document. */
    val cache = InkCache(dry, dp, editor, sheets = type.paged, takes = { !showsThrough(it) && editor.noteOf(it) == null }, takesItems = { it.layer == 0 }) { Painter(dp, images, font) }

    /** What lies over the ink of the page: sticky notes with theirs, links and tape. */
    private val above = InkCache(dry, dp, editor, sheets = type.paged, takes = { false }, takesItems = { it.layer > 0 && !editor.isAway(it) && it.id != typing }, inkOn = editor::inkOn) { Painter(dp, images, font) }

    /** Highlighter on the pages of a PDF, which lets the print through. Lies under all that is in [cache]. */
    private val under = if (type != DocType.Pdf) null
    else InkCache(dry, dp, editor, sheets = true, blend = { colors.through }, takes = ::showsThrough, takesItems = { false }) { Painter(dp) }

    private var pagesWithItems = pagesUnderItems()
    private fun pagesUnderItems() = editor.items.filter { it.layer == 0 }.mapTo(HashSet()) { it.pageId }

    /** Lies on the page until it is put away, and is no part of the document. */
    var ruler by mutableStateOf<Ruler?>(null)
        private set

    /** Lays the ruler in the middle of what can be seen, or takes it away. */
    fun turnRuler(out: Boolean = ruler == null) {
        ruler = if (out) middle.let { (x, y) -> Ruler(x, y) } else null
        over.invalidate()
    }

    /** Two draggable measuring jaws lying on the page. Not part of the document. */
    var calipers by mutableStateOf<Calipers?>(null)
        private set

    fun turnCalipers(out: Boolean = calipers == null) {
        calipers = if (out) middle.let { (x, y) ->
            val half = (80f / viewport.scale).coerceAtLeast(16f)
            Calipers(x - half, y, x + half, y)
        } else null
        over.invalidate()
    }

    /** Callbacks driven when the pen button is held and flicked upward. */
    var onWheelStart: ((Float, Float) -> Unit)? = null
    var onWheelMove: ((Float, Float) -> Unit)? = null
    var onWheelEnd: ((Boolean) -> Unit)? = null

    /** Called where the text tool touched the page, and with a text box that is tapped again while it is selected. */
    var onText: (x: Float, y: Float, again: PlacedItem?) -> Unit = { _, _, _ -> }

    /** Called when a pen or finger comes down, so that a split screen knows which page is worked on. */
    var onUsed: () -> Unit = {}

    /** Called when something is done on the page while a text box is typed in. */
    var onLeaveText: () -> Unit = {}

    /** What an empty lasso went around, where a PDF has print that no lasso can catch. In the measure of the document. */
    var ringed by mutableStateOf<Bounds?>(null)

    private fun showsThrough(mark: Mark) =
        mark.row.kind == StrokeKind.Highlighter && editor.noteOf(mark) == null && mark.row.pageId !in pagesWithItems && editor.leaf(mark.row.pageId)?.page?.pdfPage != null

    /** The first item on a page of a PDF, or the last one gone, moves its highlighter to the other cache. */
    private fun sortHighlighter() {
        if (under == null) return
        val now = pagesUnderItems()
        val changed = (now - pagesWithItems) + (pagesWithItems - now)
        pagesWithItems = now
        for (page in changed) editor.paperOf(page)?.let {
            cache.touch(it)
            under.touch(it)
        }
    }

    private val wet = if (grab == null) InProgressStrokesView(context) else null
    private val over = Over()

    init {
        addView(dry)
        wet?.let(::addView)
        addView(over)
        wet?.addFinishedStrokesListener(this)
        wet?.textureBitmapStore = Grain
        wet?.eagerInit()
        cache.drawItems = { painter, canvas, placed, v -> for (i in placed) if (i.id != typing) draw(painter, canvas, i, v) }
        above.drawItems = cache.drawItems
        editor.onTouched = {
            cache.touch(it)
            above.touch(it)
            under?.touch(it)
        }
        editor.onChange = {
            sortHighlighter()
            refit()
            redraw()
        }
        contentDescription = tr("Page")
    }

    /** A dragged item may leave its paper, one at rest is cut off at the edge. */
    private fun draw(painter: Painter, canvas: Canvas, item: PlacedItem, v: Viewport) {
        val dragged = busy && item.id in editor.inHand
        val paper = if (type == DocType.Canvas || dragged) null else editor.paperOf(item.pageId)?.let(v::toScreen)
        canvas.withSave {
            if (paper != null) clipRect(paper.left, paper.top, paper.right, paper.bottom)
            val on = colors.tinted(editor.leaf(item.pageId)?.page?.paperTint)
            if (item.layer == 0) painter.item(this, item, editor.boundsOf(item), v, on, editor.faces)
            else {
                // Ink that is dragged off its note is drawn in the hand.
                val gone = if (busy) editor.selection?.ids.orEmpty().takeIf { item.id !in it }.orEmpty() else emptySet()
                painter.over(this, item, editor.boundsOf(item), editor.inkOn(item).filter { it.row.id !in gone }, v, on, item.id in editor.open)
            }
        }
    }

    /** The text box that is being typed in, which is drawn by the field over the page. */
    var typing: String? = null
        set(value) {
            if (value == field) return
            val old = field
            field = value
            for (id in listOfNotNull(old, value)) editor.items.find { it.id == id }?.let {
                val reach = editor.reachOf(it)
                cache.touch(reach)
                above.touch(reach)
            }
        }

    /** A picture has been read from its file. */
    private fun arrived(image: String) {
        for (i in editor.items) if (i.image == image || editor.faces[i.shown]?.items.orEmpty().any { it.image == image }) cache.touch(editor.reachOf(i))
        if (cropping) over.invalidate()
    }

    private fun redraw() {
        dry.invalidate()
        over.invalidate()
    }

    /**
     * The wet layer is as big as the window, however much of it the page gets. Its size must not
     * change while something is being drawn: Ink 1.1.0-alpha14 then crashes in a thread of its
     * own, which happened when the side panel opened right after writing.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val window = resources.displayMetrics
        wet?.measure(
            MeasureSpec.makeMeasureSpec(maxOf(measuredWidth, window.widthPixels), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(maxOf(measuredHeight, window.heightPixels), MeasureSpec.EXACTLY),
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (oldw == 0) {
            io.github.pwpp08.notes.pdf.SwitchClock.mark("view-sized")
            measurePaper()
            val page = editor.leaves.find { it.page.id == startPage }
            viewport = if (sideways && start == null) framed(page?.index ?: 0) else opening(type, start, page, w.toFloat(), dp, clearTop, paperWidth)
            // A small screen shows but a corner of what was drawn on a tablet, so it begins with an overview.
            if (start == null && type == DocType.Canvas && tools.phone) overview()?.let { viewport = it }
            if (start != null && startWhole) viewport = viewport.moved(0f, 0f, fit() / viewport.scale, 0f, 0f, zoomLimits)
        } else if (sideways && viewport.scale <= fit(oldw, oldh) * 1.01f) {
            viewport = framed(current)
        } else if (w != oldw && type.paged && viewport.scale <= fit(oldw) * 1.01f) {
            // Beside an open panel, or on a tablet that was turned, a page seen whole stays whole.
            viewport = viewport.moved(0f, 0f, fit() / viewport.scale, w / 2f, clearTop, zoomLimits)
        }
        look(viewport)
        if (oldw == 0) startAt?.let {
            startAt = null
            show(it, glide = false)
        }
    }

    /** All that is on a canvas, as long as it can still be read. */
    private fun overview(): Viewport? {
        val all = (editor.marks.mapNotNull { it.reach } + editor.items.map(editor::reachOf)).reduceOrNull(Bounds::plus)?.grown(40f) ?: return null
        val scale = minOf(width / (all.right - all.left), height / (all.bottom - all.top)).coerceIn(0.4f * dp, dp)
        return Viewport(scale, width / 2f - all.centerX * scale, height / 2f - all.centerY * scale)
    }

    /** Pages with margins added or taken away are shown whole again, if they were before. */
    private var paperWidth = SHEET_WIDTH
    private var paperHeight = SHEET_HEIGHT

    /** How large the widest and highest thing is that is shown whole: a page, or a spread. */
    private fun measured(): Pair<Float, Float> {
        if (!type.paged) return SHEET_WIDTH to SHEET_HEIGHT
        if (!sideways) return editor.leaves.map { it.bounds }.reduce(Bounds::plus).run { right - left } to SHEET_HEIGHT
        val shown = editor.leaves.indices.map(::spread)
        // A last page on its own takes the room of two, so that turning to it does not zoom.
        val wide = if (editor.flow == PageFlow.Pairs) 2 * editor.leaves.maxOf { it.bounds.right - it.bounds.left } + SPINE else shown.maxOf { it.right - it.left }
        return wide to shown.maxOf { it.bottom - it.top } + SHEET_GAP
    }

    private fun measurePaper() = measured().let { (w, h) ->
        paperWidth = w
        paperHeight = h
    }

    private fun fit(width: Int = this.width, height: Int = this.height): Float {
        var scale = minOf(1.5f * dp, (width - besidePaper(width.toFloat(), dp)) / paperWidth)
        if (sideways) scale = minOf(scale, (height - clearTop - clearBottom) / paperHeight)
        return scale.coerceIn(zoomLimits)
    }

    private fun refit() {
        if (!type.paged || width == 0) return
        val now = measured()
        if (now == paperWidth to paperHeight) return
        val wasWhole = viewport.scale <= fit() * 1.01f
        measurePaper()
        if (sideways) {
            if (wasWhole) look(framed(current))
            return
        }
        if (wasWhole || viewport.scale > fit()) {
            val x = width / 2f
            val y = height / 3f
            look(viewport.moved(0f, 0f, fit() / viewport.scale, x, y, zoomLimits))
        }
    }

    private fun Viewport.kept(pages: Bounds): Viewport {
        val sides = minOf(24 * dp, besidePaper(width.toFloat(), dp) / 2)
        if (!sideways) return keeping(pages, width.toFloat(), height.toFloat(), 24 * dp, sides, middle = tools.phone)
        // Room before the first and after the last, so that they too can be in the middle.
        fun beside(at: Bounds) = maxOf(0f, (width / scale - (at.right - at.left)) / 2 - sides / scale)
        val around = pages.copy(left = pages.left - beside(spread(0)), right = pages.right + beside(spread(editor.leaves.lastIndex)))
        return keeping(around, width.toFloat(), height.toFloat(), 0f, sides, middle = true)
    }

    private fun look(next: Viewport) {
        val pages = stack
        viewport = if (pages != null) next.kept(pages) else next
        trim(lastLeaf)
        redraw()
    }

    /** Wet ink is cut off at the paper's edge, as dry ink is. */
    private var lastLeaf: Leaf? = null

    private fun trim(leaf: Leaf?) {
        lastLeaf = leaf
        if (leaf == null || !type.paged || wet == null) return
        val s = viewport.toScreen(leaf.bounds)
        wet.maskPath = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(0f, 0f, wet.measuredWidth.toFloat(), wet.measuredHeight.toFloat(), Path.Direction.CW)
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

    /** Where a page is looked at when it is asked for. */
    private fun at(leaf: Leaf) = if (sideways) framed(leaf.index, viewport.scale) else viewport.copy(y = clearTop + 24 * dp - leaf.top * viewport.scale)

    fun goTo(index: Int) {
        val leaf = editor.leaves.getOrNull(index) ?: return
        glideTo(at(leaf))
    }

    /** Lays the pages out another way and stays on the page that was in view. */
    fun arrange(flow: PageFlow) {
        if (flow == editor.flow) return
        if (width == 0) return editor.arrange(flow)
        finishWriting()
        val page = current
        scroller.forceFinished(true)
        editor.arrange(flow)
        measurePaper()
        look(if (sideways) framed(page) else opening(type, null, editor.leaves[page], width.toFloat(), dp, clearTop, paperWidth))
    }

    /** Goes to a page, or to an area on it, which then lights up for a moment. */
    fun show(goal: Goal, glide: Boolean = true) {
        val leaf = editor.leaves.find { it.page.id == goal.pageId } ?: return
        val area = goal.area?.run { Bounds(left + leaf.left, top + leaf.top, right + leaf.left, bottom + leaf.top) }
        if (area == null) {
            if (glide) goTo(leaf.index) else look(at(leaf))
            return
        }
        lit = area
        litAt = SystemClock.uptimeMillis()
        reveal(area, glide)
    }

    /** How much of the page can be seen above the keyboard, if that is open. */
    private val seenHeight: Int
        get() {
            val keyboard = ViewCompat.getRootWindowInsets(this)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
            val open = freeHeight.toInt()
            if (keyboard == 0) return open
            val at = IntArray(2).also(::getLocationInWindow)
            return (rootView.height - keyboard - at[1]).coerceAtMost(open).coerceAtLeast(open / 4)
        }

    /** Brings an area into view, a little above the middle. Stays put when it is in view already. */
    fun reveal(area: Bounds, glide: Boolean = true) {
        val s = viewport.toScreen(area)
        val margin = 48 * dp
        val tall = seenHeight
        over.invalidate()
        if (s.left >= margin && s.top >= margin && s.right <= width - margin && s.bottom <= tall - margin) return
        val inWidth = s.left >= margin && s.right <= width - margin
        val to = viewport.copy(
            x = if (inWidth) viewport.x else viewport.x + width / 2f - s.centerX,
            y = viewport.y + tall * 0.4f - s.centerY,
        )
        if (glide) glideTo(to) else look(to)
    }

    private var lit: Bounds? = null
    private var litAt = 0L

    private fun glideTo(goal: Viewport) {
        val from = viewport
        val to = stack?.let { goal.kept(it) } ?: goal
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

    /** What was in use before two presses of the pen's button, and what they changed it to. */
    private var swapped: Pair<InUse, InUse>? = null
    private data class InUse(val tool: Tool, val pen: Int)

    private val pressedTwice = {
        val now = InUse(tools.tool, tools.pen)
        val wanted = tools.choices.penButtonTwice
        val next = when (wanted) {
            PenButton.Erase -> now.copy(tool = Tool.Eraser)
            PenButton.Select -> now.copy(tool = Tool.Lasso)
            PenButton.Highlight -> now.copy(tool = Tool.Highlighter)
            PenButton.Pen1, PenButton.Pen2, PenButton.Pen3 -> InUse(Tool.Pen, wanted.pen ?: now.pen)
            PenButton.Snapshot -> now.copy(tool = Tool.Snapshot)
            PenButton.Ask -> now.copy(tool = Tool.Ask)
            PenButton.Undo, PenButton.Flip, PenButton.Move, PenButton.Write -> null
        }
        // Nor while the page is hidden under the drawing suite.
        if (job == null && !readOnly && visibility == VISIBLE) when {
            next != null -> {
                val to = if (now != next) next else swapped?.takeIf { it.second == now }?.first ?: now.copy(tool = Tool.Pen)
                swapped = now to to
                if (to.tool != Tool.Lasso) editor.deselect()
                if (to.pen != now.pen) tools.choose(StrokeKind.Pen, to.pen)
                tools.tool = to.tool
            }
            wanted == PenButton.Undo -> tools.undo(editor)
            wanted == PenButton.Flip -> tools.flip?.invoke()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        claimPen()
    }

    /** Two presses of the pen's button go to this page from now on. */
    fun claimPen() {
        if (!tools.phone && grab == null) SPen.onPressTwice = pressedTwice
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        finishWriting()
        if (SPen.onPressTwice === pressedTwice) SPen.onPressTwice = null
    }

    private enum class Job { Ink, Shape, Erase, Lasso, Circle, Snap, Move, Scale, Rotate, Reflow, Rewrap, Crop, Pan, Press, Trim, Carry, Drop, Type, Tape, Wheel }

    /** What the pen's button makes of the touch under way. Null while it is not held. */
    private var button: PenButton? = null

    private var job: Job? = null
    private var pointer = -1
    private var lastX = 0f
    private var lastY = 0f
    private var startX = 0f
    private var startY = 0f
    private var live = Affine()

    /** The edges held while a picture is cropped, and what will be left of it. */
    private var edge = Hold.Edge(0, 0)
    private var cut: Bounds? = null

    /** The point that stays where it is while a corner is dragged. */
    private var anchor = Hold.Corner(0f, 0f)

    /** Live handwriting reflow while a side handle is dragged. */
    private var reflowLeft = false
    private var reflowFoot = false
    private var linedFor: Selection? = null
    private var lined = false
    private var reflowPlan: ReflowPlan? = null
    private var reflowResult: ReflowResult? = null
    private var reflowMarks: List<Mark> = emptyList()

    /** A digital table while a side handle is dragged: as it was, what it holds, and as it will be. */
    private var rewrapFrom: PlacedItem? = null
    private var rewrapValues: Digital? = null
    private var rewrapped: PlacedItem? = null
    private val tables by lazy { DigitalPainter(context) }

    /** Tells a tap from a drag. */
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var since = 0L
    private var travelled = 0f

    /** The touch began by letting go of a selection, so a mere tap leaves no dot of ink. */
    private var letGo = false
    private val loop = ArrayList<Float>()

    /** The piece is on its way, and no longer only touched. */
    private var lifted = false

    /** The piece as it was when one of its edges was taken hold of. */
    private var uncut: Piece? = null

    private var strokeId: InProgressStrokeId? = null
    private class Pending(val kind: StrokeKind, val preset: Preset, val pageId: String, val x: Float, val y: Float, val moment: Moment?, val note: String?, val ruled: Boolean) {
        var formed: Formed? = null
    }
    private val pending = mutableMapOf<InProgressStrokeId, Pending>()
    /** Waits for the pen to rest at the end of a drawing. */
    private val rest = Rest(this, dp) { shapeUp(it) }

    /** The drawing that has become a clean shape while the pen is still down. */
    private var formed: Formed? = null

    /** [mark] is missing until what the hand drew has left the wet layer, so that the two change places in one frame. */
    private inner class Formed(val from: Pending, val begun: Shape, val pen: Spot) {
        var shape = begun
        var drawn: Stroke? = null
        var moving = false
        var mark: Mark? = null
            private set

        fun form() {
            mark = drawn?.let { editor.markOf(shape.inputs(it.inputs), from.kind, from.preset, from.pageId, from.x, from.y, from.moment, note = from.note) }
            over.invalidate()
        }
    }

    private val predictor = MotionEventPredictor.newInstance(this)

    override fun onInterceptTouchEvent(event: MotionEvent) = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            claimPen()
            onUsed()
            scroller.forceFinished(true)
            // On a screen that scrolls, a stroke that starts downwards would be taken for scrolling.
            parent?.requestDisallowInterceptTouchEvent(true)
        }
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
        // The pen is a finger here.
        if (readOnly) return false
        if (event.getToolType(index).isPen()) return true
        if (event.pointerCount > 1 || SPen.isNear) return false
        val x = event.getX(index)
        val y = event.getY(index)
        if (grab != null) return pieceHeldAt(x, y) != null
        if (tools.dropper != null) return true
        // A finger moves the ruler or calipers, and one tap ends typing while two fingers still move the page.
        if (ruler?.holds(x, y, viewport, dp) == true || calipers?.hit(x, y, viewport, dp) != null || typing != null || tools.tool == Tool.Text) return false
        if (holdAt(x, y) != null) return true
        if (!tools.out || !tools.fingerWrites && tools.tool != Tool.Snapshot) return false
        // Beside the paper there is nothing to write on, so a finger moves the page there.
        val writes = tools.tool == Tool.Pen || tools.tool == Tool.Highlighter
        return !type.paged || !writes || editor.leafNear(viewport.toPageX(x), viewport.toPageY(y)).bounds.contains(viewport.toPageX(x), viewport.toPageY(y))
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
        if (grab != null) return startOnPiece(x, y)
        if (tools.dropper != null) {
            letGo = false
            button = null
            job = Job.Drop
            over.invalidate()
            return
        }
        val px = viewport.toPageX(x)
        val py = viewport.toPageY(y)
        val leaf = editor.leafNear(px, py)
        button = if (!SPen.erases(event, index) && SPen.buttonHeld(event, index)) penButton ?: tools.choices.penButton else null
        // These leave the page and what is selected as they are.
        if (button == PenButton.Move || button == PenButton.Undo || button == PenButton.Flip) {
            letGo = false
            job = if (button == PenButton.Move) Job.Pan else Job.Press
            return
        }
        val tool = if (SPen.erases(event, index)) Tool.Eraser else when (button) {
            PenButton.Erase -> Tool.Eraser
            PenButton.Select -> Tool.Lasso
            PenButton.Highlight -> Tool.Highlighter
            PenButton.Pen1, PenButton.Pen2, PenButton.Pen3 -> Tool.Pen
            PenButton.Snapshot -> Tool.Snapshot
            PenButton.Ask -> Tool.Ask
            else -> tools.tool
        }
        ringed = null
        val typed = typing != null
        if (typed) onLeaveText()
        val held = if (!cropping && (tool == Tool.Eraser || tool == Tool.Snapshot || tool == Tool.Tape)) null else holdAt(x, y)
        letGo = held == null && (editor.selection != null || typed)
        if (held == null) editor.deselect()
        if (held is Hold.Corner) anchor = held
        if (held is Hold.Edge) edge = held
        if (held is Hold.Side) reflowLeft = held.left
        reflowFoot = held == Hold.Foot
        job = if (held != null) held.job() else when (tool) {
            Tool.Pen, Tool.Highlighter -> {
                if (!type.paged || leaf.bounds.contains(px, py)) Job.Ink else return
            }
            Tool.Eraser -> Job.Erase
            Tool.Lasso -> Job.Lasso
            Tool.Ask -> Job.Circle
            Tool.Snapshot -> Job.Snap
            Tool.Text -> Job.Type
            Tool.Tape -> Job.Tape
        }
        when (job) {
            Job.Ink -> {
                requestUnbufferedDispatch(event)
                predictor.record(event)
                // Ink that is hidden the moment the pen lifts would seem lost.
                editor.coverAt(px, py)?.let { editor.peek(it.id, true) }
                val kind = if (tool == Tool.Pen) StrokeKind.Pen else StrokeKind.Highlighter
                val preset = (button?.pen?.let(tools.pens::getOrNull) ?: tools.current(kind)).run { copy(size = size * penScale()) }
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
                guide = ruler?.guide(x, y, viewport, dp, preset.size * viewport.scale) ?: guideFor(kind, x, y)
                strokeId = wet?.startStroke(event.pressed(tools.choices.pressure.share, guide, pointer), pointer, brush(kind, preset.color, preset.size, editor.inkFor(leaf.page.id, inkColor), look = preset.look), toPage)
                    ?.also { pending[it] = Pending(kind, preset, leaf.page.id, left, top, moment(), editor.noteAt(px, py)?.id, ruled = guide is OnEdge) }
                // What is guided has nothing left to straighten.
                if (tools.choices.holdShapes && guide.let { it == null || it is Steady }) rest.start(event, index)
            }
            Job.Erase -> rubTo(x, y)
            Job.Lasso, Job.Circle -> {
                if (job == Job.Circle) circled = null
                loop.clear()
                if (job == Job.Circle || !tools.choices.lassoRectangular) {
                    loop += px
                    loop += py
                }
            }
            Job.Snap, Job.Pan, Job.Press, Job.Type, Job.Tape -> Unit
            // The picture itself stays as it is until the end. What changes is drawn over it.
            Job.Crop -> {
                busy = true
                cut = editor.selection?.frame
            }
            Job.Reflow -> {
                busy = true
                val ids = editor.selection?.ids.orEmpty()
                reflowMarks = editor.marks.filter { it.row.id in ids }
                val plan = ReflowPlan.of(reflowMarks.mapNotNull { m -> m.bounds?.let { ReflowStroke(m.row.id, it) } })
                reflowPlan = plan
                reflowResult = if (reflowFoot) plan.spread(0f) else plan.originalBounds?.let { plan.layout(it.right - it.left) }
                val taken = editor.inHand
                cache.lift(taken, shown = false)
                under?.lift(taken, shown = false)
                above.lift(taken, shown = false)
            }
            Job.Rewrap -> {
                busy = true
                rewrapFrom = editor.items.find { it.id in editor.selection?.ids.orEmpty() }
                rewrapValues = rewrapFrom?.data?.let(Digital::of)
                rewrapped = null
                val taken = editor.inHand
                cache.lift(taken, shown = false)
                under?.lift(taken, shown = false)
                above.lift(taken, shown = false)
            }
            else -> {
                busy = true
                val taken = editor.inHand
                cache.lift(taken, shown = false)
                under?.lift(taken, shown = false)
                above.lift(taken)
            }
        }
        over.invalidate()
    }

    /** The part of the marked piece at this point: an edge to drag, or its middle to take it along. */
    private fun pieceHeldAt(x: Float, y: Float) = piece?.let { CropBox(Selection(emptySet(), it.area), viewport, dp).holdAt(x, y) }

    private fun startOnPiece(x: Float, y: Float) {
        lifted = false
        uncut = piece
        when (val held = pieceHeldAt(x, y)) {
            is Hold.Edge -> {
                edge = held
                job = Job.Trim
            }
            null -> {
                piece = null
                job = Job.Snap
            }
            else -> job = Job.Carry
        }
        busy = true
        over.invalidate()
    }

    /** Takes the piece along once the pen or finger that holds it has moved. */
    private fun carryTo(x: Float, y: Float) {
        val held = piece ?: return
        if (!lifted) {
            if (travelled < slop) return
            lifted = true
            grab?.lift(this, held, startX, startY)
        }
        grab?.carry(x, y)
    }

    private fun trimTo(x: Float, y: Float) {
        val from = uncut ?: return
        val v = viewport.scale
        val page = if (type.paged) from.leaf.bounds else from.area.grown(1e6f)
        piece = from.copy(area = from.area.cropped(page, edge, (x - startX) / v, (y - startY) / v, least = 32 * dp / v))
    }

    private fun moveJob(event: MotionEvent) {
        val index = event.findPointerIndex(pointer)
        if (index < 0) return
        val mx = event.getX(index)
        val my = event.getY(index)
        if (job == Job.Wheel) {
            onWheelMove?.invoke(mx, my)
            return
        }
        travelled = maxOf(travelled, hypot(mx - startX, my - startY))
        if (job == Job.Ink) {
            predictor.record(event)
            val guess = predictor.predict()
            val share = tools.choices.pressure.share
            val foreseen = guess?.takeIf { guide?.foresees != false }
            strokeId?.let { wet?.addToStroke(event.pressed(share, guide, pointer), pointer, it, foreseen?.pressed(share, guide, pointer)) }
            guess?.recycle()
            rest.move(event, index)
            if (guide is OnEdge) {
                lastX = event.getX(index)
                lastY = event.getY(index)
                over.invalidate()
            }
            return
        }
        if (job == Job.Carry) return carryTo(event.getX(index), event.getY(index))
        if (job == Job.Shape) {
            pullShape(event.getX(index), event.getY(index))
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
            Job.Trim -> trimTo(x, y)
            Job.Pan -> look(viewport.moved(x - lastX, y - lastY, 1f, x, y, zoomLimits))
            Job.Lasso, Job.Circle -> if (job == Job.Circle || !tools.choices.lassoRectangular) {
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
            Job.Crop -> if (selection != null) editor.items.find { it.id in selection.ids }?.let { item ->
                val (dx, dy) = CropBox(selection, viewport, dp).along(x - startX, y - startY)
                val v = viewport.scale
                cut = selection.frame.cropped(item.wholeOf(selection.frame), edge, dx / v, dy / v, least = 32 * dp / v)
            }
            Job.Rotate -> if (selection != null && box != null) {
                val s = viewport.toScreen(box)
                val turn = atan2(y - s.centerY, x - s.centerX) - atan2(startY - s.centerY, startX - s.centerX)
                live = Affine.rotate(settledTurn(selection.turn, turn), box.centerX, box.centerY)
            }
            Job.Reflow -> reflowPlan?.let { plan ->
                val orig = plan.originalBounds ?: return@let
                if (reflowFoot) {
                    reflowResult = plan.spread(viewport.toPageY(y) - viewport.toPageY(startY))
                    return@let
                }
                val px = viewport.toPageX(x)
                val (targetWidth, originLeft) = if (reflowLeft) {
                    val w = maxOf(plan.minWidth, orig.right - px)
                    w to (orig.right - w)
                } else {
                    maxOf(plan.minWidth, px - orig.left) to orig.left
                }
                reflowResult = plan.layout(targetWidth, originLeft, plan.originTop)
            }
            Job.Rewrap -> rewrapTo(x, y)
            else -> Unit
        }
        lastX = x
        lastY = y
        if (busy) dry.invalidate()
    }

    /** The table made as much wider as the pen has gone along its edge. Its letters stay as large as they are. */
    private fun rewrapTo(x: Float, y: Float) {
        val item = rewrapFrom ?: return
        val values = rewrapValues ?: return
        val by = item.width / tables.sizeOf(values).first
        val along = ((x - startX) * cos(item.turn) + (y - startY) * sin(item.turn)) / viewport.scale
        var width = item.width + if (reflowLeft) -along else along
        // Not off the side of the paper, unless it was there already.
        if (type.paged && item.turn == 0f) editor.leaf(item.pageId)?.let { leaf ->
            width = minOf(width, maxOf(item.width, if (reflowLeft) item.x + item.width else leaf.width - item.x))
        }
        val now = tables.rewrapped(values, width / by)
        val (wide, high) = tables.sizeOf(now)
        rewrapped = item.resized(wide * by, high * by, reflowLeft).copy(data = now.json())
    }

    private fun rubTo(x: Float, y: Float) = editor.rub(
        viewport.toPageX(lastX), viewport.toPageY(lastY), viewport.toPageX(x), viewport.toPageY(y),
        eraserRadius / viewport.scale, tools.choices.erasesParts, tools.choices.onlyHighlighter, tools.choices.eraserOnlyTape,
    )

    /** What moves the points of the stroke under way before they become ink. */
    private var guide: Guide? = null

    private fun guideFor(kind: StrokeKind, x: Float, y: Float): Guide? = when {
        kind == StrokeKind.Highlighter -> if (tools.choices.keepLevel) Level(y) else null
        tools.choices.steadiness > 0 -> Steady(x, y, tools.choices.steadiness * Steady.LONGEST * dp)
        else -> null
    }

    private fun endJob(event: MotionEvent, keep: Boolean) {
        val change = live
        val part = cut
        val reflowed = reflowResult
        cut = null
        reflowPlan = null
        reflowResult = null
        reflowMarks = emptyList()
        val still = keep && travelled < slop
        // A slow, small drag is a careful nudge.
        val tapped = still && event.eventTime - since < 350
        live = Affine()
        busy = false
        cache.drop()
        under?.drop()
        above.drop()
        rest.stop()
        val wheelTap = tapped &&
            button != null &&
            button != PenButton.Undo &&
            button != PenButton.Flip &&
            tools.choices.penFlickWheel &&
            onWheelStart != null &&
            job in setOf(Job.Ink, Job.Erase, Job.Lasso, Job.Circle, Job.Snap, Job.Pan)
        if (wheelTap) {
            strokeId?.let {
                wet?.cancelStroke(it, event)
                pending.remove(it)
                strokeId = null
            }
            if (job == Job.Erase) editor.finishRubbing(false)
            loop.clear()
            guide = null
            onWheelStart?.invoke(startX, startY)
            job = null
            pointer = -1
            redraw()
            return
        }
        // The box around a selected word takes the third tap, which must not be lost on a handle.
        val onSelection = tapped && (job == Job.Move || job == Job.Scale || job == Job.Rotate || job == Job.Reflow || job == Job.Rewrap)
        val again = onSelection && selecting && follows(startX, startY, since)
        if (onSelection && !again && editor.selection?.hasInk == true) count(startX, startY, since, event.eventTime)
        if (again) tap(startX, startY, since, event.eventTime) else when (job) {
            Job.Shape -> if (keep) saveShape() else formed = null
            Job.Ink -> strokeId?.let {
                if (keep && tapped && onOffer(viewport.toPageX(startX), viewport.toPageY(startY))) {
                    wet?.cancelStroke(it, event)
                    pending.remove(it)
                    strokeId = null
                    guide = null
                    return@let
                }
                val p = pending[it]
                val snapped = if (keep && still && !letGo && p != null && p.kind == StrokeKind.Highlighter) {
                    wordBoxAt(p.pageId, viewport.toPageX(startX), viewport.toPageY(startY), editor.marks, editor.items, editor::boundsOf)
                } else null
                val leaf = if (snapped != null && p != null) editor.leaf(p.pageId) else null
                if (snapped != null && leaf != null && p != null) {
                    wet?.cancelStroke(it, event)
                    pending.remove(it)
                    val thick = (snapped.bottom - snapped.top).coerceIn(14f, 42f)
                    val inputs = wordHighlightInputs(leaf, snapped)
                    val stroke = androidx.ink.strokes.Stroke(
                        brush(StrokeKind.Highlighter, p.preset.color, thick, editor.inkFor(p.pageId, inkColor), look = p.preset.look),
                        inputs,
                    )
                    editor.add(stroke, StrokeKind.Highlighter, p.preset.copy(size = thick), p.pageId, 0f, 0f, p.moment, p.note)
                } else if (keep && !(still && letGo)) wet?.finishStroke(event.pressed(tools.choices.pressure.share, guide, pointer, last = true), pointer, it) else {
                    wet?.cancelStroke(it, event)
                    pending.remove(it)
                }
                strokeId = null
                guide = null
            }
            Job.Wheel -> onWheelEnd?.invoke(keep)
            Job.Erase -> {
                editor.finishRubbing(keep)
                if (keep && button == null && tools.tool == Tool.Eraser && tools.choices.eraserAutoDeselect) {
                    tools.tool = tools.previousTool
                }
            }
            Job.Lasso -> {
                if (still) tap(startX, startY, since, event.eventTime) else if (keep) {
                    val c = tools.choices
                    val area = if (c.lassoRectangular) {
                        val box = viewport.run {
                            Bounds(toPageX(minOf(startX, lastX)), toPageY(minOf(startY, lastY)), toPageX(maxOf(startX, lastX)), toPageY(maxOf(startY, lastY)))
                        }
                        editor.selectRect(box, c.lassoInk, c.lassoImages, c.lassoText, c.lassoExtras)
                        box
                    } else {
                        val ring = Loop(loop.toFloatArray())
                        editor.select(ring, c.lassoInk, c.lassoImages, c.lassoText, c.lassoExtras)
                        ring.bounds
                    }
                    // Print cannot be selected, but it can become a link.
                    if (editor.selection == null) ringed = area?.takeIf { minOf(it.right - it.left, it.bottom - it.top) * viewport.scale > 12 * dp && editor.leafNear(it.centerX, it.centerY).page.pdfPage != null }
                }
                loop.clear()
            }
            Job.Circle -> {
                // A tap or a slip of the pen circles nothing.
                val ring = Loop(loop.toFloatArray())
                if (keep) circled = ring.takeIf { r -> r.bounds?.let { minOf(it.right - it.left, it.bottom - it.top) * viewport.scale > 24 * dp } == true }
                loop.clear()
                // Its menu asks what to do with the ring.
                if (circled != null) tools.tool = Tool.Ask
            }
            Job.Snap -> if (keep) {
                lastX = event.getX(event.actionIndex)
                lastY = event.getY(event.actionIndex)
                val marked = snapped()
                if (grab == null) marked?.let { (leaf, area) -> onSnapshot(leaf, area) }
                else if (still || marked == null) mark(startX, startY)
                else piece = Piece(marked.first, marked.second)
            }
            Job.Type -> if (still && !letGo) onText(viewport.toPageX(startX), viewport.toPageY(startY), null)
            Job.Tape -> {
                if (still) editor.itemAt(viewport.toPageX(startX), viewport.toPageY(startY)) { it.extra is Tape }?.let { editor.peek(it.id) }
                else if (keep) strip()?.let { editor.put(Tape(tools.choices.tapeColor), it) }
            }
            Job.Carry -> if (lifted) {
                grab?.drop(keep)
                if (keep) piece = null
            } else if (still) piece = null
            Job.Trim -> if (!keep) piece = uncut
            // A tap on a picture may be meant for something small lying on top of it.
            Job.Move -> if (tapped && editor.selection?.hasInk == false) tap(startX, startY, since, event.eventTime) else if (keep && change != Affine()) editor.place(change)
            Job.Scale, Job.Rotate -> if (keep && !tapped && change != Affine()) editor.place(change)
            Job.Reflow -> if (keep && !tapped && reflowed != null) editor.reflow(reflowed.moves)
            Job.Rewrap -> rewrapped?.let { new ->
                if (keep && !tapped) {
                    editor.changeItem(new)
                    // A table made by hand has a picture for older versions of the app.
                    if (rewrapValues?.blank == true) editor.items.find { it.id == new.id }?.let { drawForOlder(context, editor, it) }
                }
            }
            Job.Crop -> if (keep && !tapped && part != null) editor.crop(part)
            Job.Drop -> if (keep) onDrop(viewport.toPageX(lastX), viewport.toPageY(lastY)) else tools.dropper = null
            Job.Pan, Job.Press, null -> Unit
        }
        if (job == Job.Press && still) when (button) {
            PenButton.Undo -> tools.undo(editor)
            PenButton.Flip -> tools.flip?.let { flip -> post { flip() } }
            else -> Unit
        }
        job = null
        pointer = -1
        redraw()
    }

    /** The pen rests: if what it drew looks like a shape, that shape takes its place. */
    private fun shapeUp(last: MotionEvent) {
        val id = strokeId ?: return
        val from = pending[id] ?: return
        val leaf = editor.leaf(from.pageId) ?: return
        // In the measure of the stroke itself, as when it is saved.
        val v = viewport
        val points = rest.path.let { p ->
            FloatArray(p.size) {
                val (shift, start) = if (it % 2 == 0) v.x to leaf.left + from.x else v.y to leaf.top + from.y
                ((p[it] - shift) / v.scale.toDouble() - start).toFloat()
            }
        }
        val shape = shapeOf(points, 24 * dp / v.scale) ?: return
        val made = Formed(from, shape, Spot(points[points.size - 2], points[points.size - 1]))
        from.formed = made
        formed = made
        job = Job.Shape
        strokeId = null
        lastX = rest.path[rest.path.size - 2]
        lastY = rest.path[rest.path.size - 1]
        wet?.finishStroke(last.pressed(tools.choices.pressure.share), pointer, id)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    /** Until the pen is lifted it can still make the shape larger or smaller, or move the end of a line. */
    private fun pullShape(x: Float, y: Float) {
        val now = formed ?: return
        if (!now.moving) {
            // A pen that only trembles changes nothing.
            if (hypot(x - lastX, y - lastY) < slop) return
            now.moving = true
            lastX = x
            lastY = y
            return
        }
        val to = now.pen + Spot((x - lastX) / viewport.scale, (y - lastY) / viewport.scale)
        now.shape = now.begun.pulled(now.pen, to)
        now.form()
    }

    /** Marks what lies at a point, or nothing on empty paper. */
    private fun mark(x: Float, y: Float) {
        grab?.seek(this, viewport.toPageX(x), viewport.toPageY(y)) {
            // Something else may have been started while it was looked for.
            if (job != null) return@seek
            piece = it
            over.invalidate()
        }
    }

    /** The area marked so far, cut off at the edge of the page it was started on. Null while it is too small. */
    private fun snapped(): Pair<Leaf, Bounds>? {
        val leaf = editor.leafNear(viewport.toPageX(startX), viewport.toPageY(startY))
        val drawn = viewport.run {
            Bounds(toPageX(minOf(startX, lastX)), toPageY(minOf(startY, lastY)), toPageX(maxOf(startX, lastX)), toPageY(maxOf(startY, lastY)))
        }
        val area = if (!type.paged) drawn else leaf.bounds.run {
            Bounds(maxOf(left, drawn.left), maxOf(top, drawn.top), minOf(right, drawn.right), minOf(bottom, drawn.bottom))
        }
        val least = 12 * dp / viewport.scale
        return (leaf to area).takeIf { area.right - area.left > least && area.bottom - area.top > least }
    }

    /** The tape that is being drawn: a level strip, or a box for a pen that also goes down. Cut off at the edge of the page. */
    private fun strip(): Bounds? {
        val x0 = viewport.toPageX(startX)
        val y0 = viewport.toPageY(startY)
        val x1 = viewport.toPageX(lastX)
        val y1 = viewport.toPageY(lastY)
        val high = tools.choices.tapeHeight
        val box = if (abs(y1 - y0) > 1.5f * high) Bounds(minOf(x0, x1), minOf(y0, y1), maxOf(x0, x1), maxOf(y0, y1)) else Bounds(minOf(x0, x1), y0 - high / 2, maxOf(x0, x1), y0 + high / 2)
        val part = if (!type.paged) box else editor.leafNear(x0, y0).bounds.run { Bounds(maxOf(left, box.left), maxOf(top, box.top), minOf(right, box.right), minOf(bottom, box.bottom)) }
        return part.takeIf { it.right - it.left > 8 && it.bottom - it.top > 4 }
    }

    /** How many taps followed each other on one spot, and where and when the last one ended. */
    private var taps = 0
    private var tappedAt = 0L
    private var tappedX = 0f
    private var tappedY = 0f

    private fun follows(x: Float, y: Float, down: Long) =
        taps > 0 && down - tappedAt <= TAPS_APART && hypot(x - tappedX, y - tappedY) <= 24 * dp

    private fun count(x: Float, y: Float, down: Long, up: Long) {
        taps = if (follows(x, y, down)) taps + 1 else 1
        tappedAt = up
        tappedX = x
        tappedY = y
    }

    /** Whether the selection tool is in hand, or held by the pen's button. */
    private val selecting get() = tools.tool == Tool.Lasso || button == PenButton.Select

    /**
     * Selects the item under a tap, or nothing. Another tap on a text box or a table opens it. With
     * the selection tool, two taps on handwriting select its word and three its sentence.
     */
    private fun tap(x: Float, y: Float, down: Long, up: Long) {
        count(x, y, down, up)
        val c = tools.choices
        if (taps >= 2 && selecting && c.lassoInk &&
            editor.selectWritten(viewport.toPageX(x), viewport.toPageY(y), taps >= 3, type.paged, 10 * dp / viewport.scale, c.lassoExtras)
        ) return
        val item = editor.itemAt(viewport.toPageX(x), viewport.toPageY(y))
        if (item == null) editor.deselect()
        else if (editor.selection?.ids?.contains(item.id) != true) editor.selectItem(item.id)
        else if (item.data != null) onText(viewport.toPageX(x), viewport.toPageY(y), item)
    }

    /** Finished ink moves from the wet layer to the page within one frame, so it never blinks. */
    override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
        for ((id, stroke) in strokes) {
            val from = pending.remove(id) ?: continue
            from.formed?.let {
                it.drawn = stroke
                if (it === formed) it.form()
                continue
            }
            val finished = if (tools.choices.autoRefineInk && from.kind == StrokeKind.Pen && !from.ruled) {
                Stroke(stroke.brush, refineStrokeInputs(stroke.inputs))
            } else stroke
            editor.add(finished, from.kind, from.preset, from.pageId, from.x, from.y, from.moment, from.note)
            if (from.kind == StrokeKind.Pen && !from.ruled && tools.choices.scribbleDeletes) editor.deleteScribbled()
        }
        wet?.removeFinishedStrokes(strokes.keys)
    }

    /**
     * Brings ink that is still on its way over to the page now. Must run before the page is
     * taken off the screen: by then the wet layer has let go of it.
     */
    @OptIn(ExperimentalInkHandoffApi::class)
    fun finishWriting() {
        // Normally a few milliseconds; the limit only matters on a tablet that is badly stuck.
        wet?.flush(2, TimeUnit.SECONDS)
        // The pen may still be holding a shape, and nobody waits for it to lift.
        if (job == Job.Shape) {
            saveShape()
            rest.stop()
            job = null
            pointer = -1
            redraw()
        }
    }

    /** Puts the shape in the pen's hand on the page as it is now. */
    @OptIn(ExperimentalInkHandoffApi::class)
    private fun saveShape() {
        val held = formed ?: return
        formed = null
        if (held.drawn == null) {
            wet?.flush(2, TimeUnit.SECONDS)
            held.form()
        }
        val drawn = held.drawn
        val clean = held.mark
        // What the hand drew is still on its way, and lands as an ordinary line.
        if (drawn == null || clean == null) held.from.formed = null
        else held.from.run { editor.addShape(editor.markOf(drawn.inputs, kind, preset, pageId, x, y, moment, drawn, note), clean) }
    }

    /** The part of the selection's box a touch at this point takes hold of, or null when it misses. */
    private fun holdAt(x: Float, y: Float) = editor.selection?.let {
        if (cropping) CropBox(it, viewport, dp).holdAt(x, y) else SelectionBox(it, viewport, dp, lined(it)).holdAt(x, y)
    }

    private val cropping get() = editor.cropping

    /** Whether the selection is handwriting on more than one line. Asked on every frame, so it is kept. */
    private fun lined(selection: Selection): Boolean {
        if (selection !== linedFor) {
            linedFor = selection
            lined = selection.onlyInk && ReflowPlan.of(
                editor.marks.mapNotNull { m -> m.bounds?.takeIf { m.row.id in selection.ids }?.let { ReflowStroke(m.row.id, it) } },
            ).lineCount > 1
        }
        return lined
    }

    private fun Hold.job() = when (this) {
        Hold.Middle -> Job.Move
        Hold.Knob -> Job.Rotate
        is Hold.Side -> if (editor.selection?.rewraps == true) Job.Rewrap else Job.Reflow
        is Hold.Corner -> Job.Scale
        is Hold.Edge -> Job.Crop
        Hold.Foot -> Job.Reflow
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

        /** How much was zoomed in all since the first finger came down. */
        private var zoomed = 1f
        private var travelled = 0f
        private var speed: VelocityTracker? = null
        private var finger = -1

        /** They came down on the ruler, and move that instead of the page. */
        private var onRuler = false
        private var calipersHandle: Calipers.Handle? = null
        private var angle = 0f

        /** Counts the touches, so that what is found late is not given to the next one. */
        private var touch = 0

        private fun pickUp(found: Piece) {
            drop()
            piece = found
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            job = Job.Carry
            busy = true
            lifted = false
            pointer = finger
            startX = x
            startY = y
            // Shown in the hand at once, before the finger moves.
            this@PageView.travelled = slop.toFloat()
            carryTo(x, y)
            redraw()
        }

        private val rest = Runnable {
            if (!on || moved || most != 1) return@Runnable
            if (grab != null) {
                val now = touch
                grab.seek(this@PageView, viewport.toPageX(x), viewport.toPageY(y)) { if (it != null && on && !moved && most == 1 && touch == now) pickUp(it) }
                return@Runnable
            }
            if (readOnly) return@Runnable
            val item = editor.itemAt(viewport.toPageX(x), viewport.toPageY(y)) ?: return@Runnable
            drop()
            editor.selectItem(item.id)
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            // It can be dragged on without lifting the finger.
            job = Job.Move
            busy = true
            val taken = editor.inHand
            cache.lift(taken, shown = false)
            under?.lift(taken, shown = false)
            above.lift(taken)
            pointer = finger
            startX = x
            startY = y
            redraw()
        }

        fun drop() {
            on = false
            removeCallbacks(rest)
            pull = 0f
            pullFullSince = 0L
            speed?.recycle()
            speed = null
        }

        fun down(event: MotionEvent) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN || !on) {
                if (SPen.isNear && !readOnly) return
                on = true
                touch++
                most = 0
                moved = false
                travelled = 0f
                zoomed = 1f
                since = event.eventTime
                // Which page the turning starts from, and whether it was seen whole.
                turning = if (sideways && whole) current else null
                speed?.recycle()
                speed = VelocityTracker.obtain()
                finger = event.getPointerId(0)
                onRuler = ruler?.holds(event.getX(0), event.getY(0), viewport, dp) == true
                calipersHandle = if (!onRuler) calipers?.hit(event.getX(0), event.getY(0), viewport, dp) else null
                removeCallbacks(rest)
                if (event.pointerCount == 1 && !onRuler && calipersHandle == null && typing == null) postDelayed(rest, ViewConfiguration.getLongPressTimeout().toLong())
            }
            most = maxOf(most, event.pointerCount)
            measure(event, except = -1)
        }

        private var turning: Int? = null

        /** Settles on a whole page again after a swipe sideways: the next one after a flick, else the nearest. */
        private fun settle(from: Int, vx: Float, vy: Float) {
            val step = if (editor.flow == PageFlow.Pairs) 2 else 1
            val flicked = abs(vx) > abs(vy) && abs(vx) > 4 * ViewConfiguration.get(context).scaledMinimumFlingVelocity
            val to = if (!flicked) current else if (vx < 0) from + step else from - step
            glideTo(framed(to.coerceIn(0, editor.leaves.lastIndex)))
        }

        /** Remembers the middle of the fingers and how far apart they are. */
        private fun measure(event: MotionEvent, except: Int) {
            val at = (0 until event.pointerCount).filter { it != except }
            count = at.size
            if (at.isEmpty()) return
            // While reading, the hand that holds the pen may rest on the screen and must not pull the page about.
            val led = if (readOnly) at.filter { event.getToolType(it).isPen() }.ifEmpty { at } else at
            x = led.map { event.getX(it) }.average().toFloat()
            y = led.map { event.getY(it) }.average().toFloat()
            spread = led.map { hypot(event.getX(it) - x, event.getY(it) - y) }.average().toFloat()
            angle = if (led.size < 2) 0f else atan2(event.getY(led[1]) - event.getY(led[0]), event.getX(led[1]) - event.getX(led[0]))
        }

        fun move(event: MotionEvent) {
            if (!on || event.pointerCount != count) return
            if (SPen.isNear && !readOnly) return drop()
            speed?.addMovement(event)
            val (x0, y0, spread0) = Triple(x, y, spread)
            val angle0 = angle
            measure(event, except = -1)
            travelled += hypot(x - x0, y - y0) + abs(spread - spread0)
            // Turning the ruler on the spot moves neither the middle of the fingers nor the space between them.
            if (onRuler) travelled += spread * abs(atan2(sin(angle - angle0), cos(angle - angle0)))
            if (!moved && travelled < slop) return
            moved = true
            if (onRuler) {
                // The short way around, also where the angle jumps from one end of the scale to the other.
                val by = atan2(sin(angle - angle0), cos(angle - angle0))
                ruler = ruler?.moved((x - x0) / viewport.scale, (y - y0) / viewport.scale, by)
                over.invalidate()
                return
            }
            calipersHandle?.let { h ->
                calipers = calipers?.drag(h, (x - x0) / viewport.scale, (y - y0) / viewport.scale)
                over.invalidate()
                return
            }
            val rawZoom = if (count > 1 && spread0 > 1f && !tools.choices.zoomLocked) spread / spread0 else 1f
            val zoom = if (rawZoom.isFinite() && rawZoom > 0f) rawZoom else 1f
            zoomed *= zoom
            if (count == 1 && tools.choices.twoFingerPanOnly && !readOnly) return
            val asked = viewport.moved(x - x0, y - y0, zoom, x0, y0, zoomLimits)
            look(asked)
            // What the page would not follow counts as pulling. Require a deliberate pull and brief hold.
            if (canGrow) {
                val further = if (sideways) viewport.x - asked.x else viewport.y - asked.y
                val next = (pull + further / (380 * dp)).coerceIn(0f, 1f)
                pull = next
                if (next == 1f) {
                    if (pullFullSince == 0L) {
                        pullFullSince = android.os.SystemClock.uptimeMillis()
                        over.postInvalidateDelayed(700L)
                    }
                } else {
                    pullFullSince = 0L
                }
            }
        }

        fun up(event: MotionEvent, canceled: Boolean) {
            if (!on) return
            if (canceled) return drop()
            measure(event, except = event.actionIndex)
            if (count > 0) return
            speed?.computeCurrentVelocity(1000, ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat())
            val (vx, vy) = (speed?.xVelocity ?: 0f) to (speed?.yVelocity ?: 0f)
            val pulled = pullReady
            drop()
            if (onRuler || calipersHandle != null) {
                calipersHandle = null
                return
            }
            if (pulled) {
                growPage()
                return
            }
            // After a pinch the last finger's speed means nothing. Two fingers that only moved the page may let it glide,
            // since they are the way to scroll while one of them writes.
            val slides = (most == 1 && (!tools.choices.twoFingerPanOnly || readOnly)) || most == 2 && (tools.fingerWrites || tools.choices.twoFingerPanOnly) && abs(zoomed - 1) < 0.08f
            val from = turning
            if (moved && from != null && viewport.scale <= fit() * 1.02f) {
                if (slides) settle(from, vx, vy)
            } else if (moved && slides && hypot(vx, vy) > ViewConfiguration.get(context).scaledMinimumFlingVelocity) fling(vx, vy)
            if (moved || event.eventTime - since > 350) return
            if (most == 1 && grab == null && typing == null && writes && onOffer(viewport.toPageX(x), viewport.toPageY(y))) return
            when (most) {
                1 -> if (grab != null) mark(x, y) else if (typing != null) onLeaveText() else if (writes && tools.tool == Tool.Text) onText(viewport.toPageX(x), viewport.toPageY(y), null) else if (writes && tools.tool == Tool.Lasso) tap(x, y, since, event.eventTime) else if (editor.selection != null) editor.deselect() else onTap(viewport.toPageX(x), viewport.toPageY(y))
                2 -> if (writes) when (tools.choices.twoFingerTap) {
                    TwoFingerTap.Undo -> tools.undo(editor)
                    TwoFingerTap.Redo -> tools.redo(editor)
                    TwoFingerTap.LastTool -> tools.tool = tools.previousTool
                    TwoFingerTap.Lasso -> tools.tool = Tool.Lasso
                    TwoFingerTap.None -> Unit
                }
                3 -> if (writes && tools.choices.threeFingersRedo) tools.redo(editor)
            }
        }
    }

    private val fingers = Fingers()

    /** The middle of what is on screen, in the measure of the document. */
    val middle get() = viewport.toPageX(width / 2f) to viewport.toPageY(freeHeight / 2f)

    fun paste() = middle.let { (x, y) -> editor.paste(tools.clipboard, x, y) }

    // For the tutor

    /** The circled part of the page with its ring and a little around it, or nothing around it when [alone]. Null when nothing is circled. */
    suspend fun circledPicture(alone: Boolean = false): Bitmap? {
        val ring = circled ?: return null
        val box = ring.bounds ?: return null
        val area = box.grown(24f + 0.08f * maxOf(box.right - box.left, box.bottom - box.top))
        return pictureOf(this, area, most = SEEN_MOST, within = ring.takeIf { alone }).also {
            val scale = it.width / (area.right - area.left)
            over.drawRing(Canvas(it), ring.points.asList(), Viewport(scale, -area.left * scale, -area.top * scale), closed = true, width = 10f)
        }
    }

    /**
     * The whole page around [ring] with the ring on it, after the page before it when there is
     * anything on that. Of a canvas, a wide piece around the ring.
     */
    suspend fun picturesAround(ring: Loop): List<Bitmap> {
        val box = ring.bounds ?: return emptyList()
        val areas = if (type.paged) {
            val leaf = editor.leafNear(box.centerX, box.centerY)
            val before = editor.leaves.getOrNull(leaf.index - 1)?.takeIf { b -> b.page.pdfPage != null || editor.marks.any { it.row.pageId == b.page.id } }
            listOfNotNull(before, leaf).map { it.bounds }
        } else listOf(box.grown(maxOf(500f, box.right - box.left, box.bottom - box.top)))
        return areas.mapIndexed { i, area ->
            pictureOf(this, area, most = SEEN_MOST).also {
                if (i < areas.lastIndex) return@also
                val scale = it.width / (area.right - area.left)
                over.drawRing(Canvas(it), ring.points.asList(), Viewport(scale, -area.left * scale, -area.top * scale), closed = true, width = 10f)
            }
        }
    }

    /** What is on the screen now, without tools and panels. */
    suspend fun seenPicture(): Bitmap? {
        if (width == 0 || height == 0) return null
        finishWriting()
        return pictureOf(this, viewport.seen(width, height), most = SEEN_MOST)
    }

    /** Draws only [strokeIds] inside [area] onto crisp white so Gemini reads diagrams cleanly without dots or shadows. */
    fun renderSelectedInk(strokeIds: Set<String>, area: Bounds): Bitmap {
        val pad = 16f
        val box = area.grown(pad)
        val bw = (box.right - box.left).coerceAtLeast(1f)
        val bh = (box.bottom - box.top).coerceAtLeast(1f)
        val scale = (1400f / maxOf(bw, bh)).coerceIn(0.5f, 3f)
        val bmp = Bitmap.createBitmap((bw * scale).toInt().coerceAtLeast(1), (bh * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(android.graphics.Color.WHITE)
        val v = Viewport(scale, -box.left * scale, -box.top * scale)
        val painter = Painter(dp, font = font)
        for (mark in editor.marks) {
            if (mark.row.id in strokeIds) {
                val drawn = if (mark.row.color == StrokeRow.AUTO && colors.night) {
                    mark.with(mark.row, android.graphics.Color.BLACK, mark.left, mark.top)
                } else mark
                painter.stroke(canvas, drawn, drawn.at, v)
            }
        }
        return bmp
    }

    // Drawing

    private val eraserRadius get() = tools.choices.eraserSize * dp * if (tools.choices.erasesParts && tools.choices.eraserPrecision) 0.45f else 1f

    /** The paper, and all finished ink from the [cache]. */
    private inner class Dry : View(context) {
        private val painter = Painter(dp, font = font)

        override fun onDraw(canvas: Canvas) {
            painter.pdf = pdf
            // On whole pixels, or ink would be blurred. Nobody sees half a pixel while the page moves.
            val v = viewport.run { copy(x = round(x), y = round(y)) }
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
            under?.draw(canvas, v)
            cache.draw(canvas, v)
            above.draw(canvas, v, live)
            if (job == Job.Reflow) {
                val moves = reflowResult?.moves.orEmpty()
                for (mark in reflowMarks) {
                    val move = moves[mark.row.id] ?: Affine()
                    painter.stroke(canvas, mark, mark.at.then(move), v)
                }
            }
            if (job == Job.Rewrap) (rewrapped ?: rewrapFrom)?.let { painter.item(canvas, it, editor.boundsOf(it), v, colors, editor.faces) }
        }
    }

    /** The lasso, the box around a selection, and the eraser's edge. */
    private inner class Over : View(context) {
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * dp
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val painter = Painter(dp)

        /** A ring that closes as the notebook is pulled further, with a plus inside. Thickens once held long enough to add a page. */
        private fun drawPull(canvas: Canvas) {
            val ready = pullReady
            if (pull == 1f && !ready) over.postInvalidateDelayed(50L)
            val x = if (sideways) width - 24 * dp - 40 * dp * pull else width / 2f
            val y = if (sideways) (clearTop + freeHeight) / 2 else height - clearBottom - 24 * dp - 40 * dp * pull
            val r = 22 * dp
            fill.color = colors.handle
            canvas.drawCircle(x, y, r + 4 * dp, fill)
            line.strokeWidth = (if (ready) 4 else 3) * dp
            canvas.drawArc(x - r, y - r, x + r, y + r, -90f, 360 * pull, false, line)
            line.strokeWidth = (if (ready) 3.5f else 2f) * dp
            canvas.drawLine(x - 7 * dp, y, x + 7 * dp, y, line)
            canvas.drawLine(x, y - 7 * dp, x, y + 7 * dp, line)
            line.strokeWidth = 1.5f * dp
        }

        /** The thick ring for the tutor, rounded like a marker's. */
        fun drawRing(canvas: Canvas, points: List<Float>, v: Viewport, closed: Boolean, width: Float = 7 * dp) {
            if (points.size < 4) return
            // Drawn with the pen's button, the first ring comes before the menu that gives it a color.
            line.color = if (ringColor == 0) colors.accent else ringColor
            line.strokeWidth = width
            line.strokeCap = Paint.Cap.ROUND
            line.strokeJoin = Paint.Join.ROUND
            val closure = if (closed) ringClosureOf(points) else null
            canvas.drawPath(
                Path().apply {
                    moveTo(points[0] * v.scale + v.x, points[1] * v.scale + v.y)
                    for (i in 2 until points.size step 2) lineTo(points[i] * v.scale + v.x, points[i + 1] * v.scale + v.y)
                    if (closure != null) {
                        cubicTo(
                            closure.c1x * v.scale + v.x, closure.c1y * v.scale + v.y,
                            closure.c2x * v.scale + v.x, closure.c2y * v.scale + v.y,
                            points[0] * v.scale + v.x, points[1] * v.scale + v.y,
                        )
                    } else if (closed) {
                        close()
                    }
                },
                line,
            )
            line.color = colors.accent
            line.strokeWidth = 1.5f * dp
        }

        private fun drawFinds(canvas: Canvas) {
            for ((i, boxes) in finds.withIndex()) {
                fill.color = if (i == currentFind) FOUND_NOW else FOUND
                for (box in boxes) {
                    val s = viewport.toScreen(box).grown(1 * dp)
                    if (s.bottom < 0 || s.top > height) continue
                    canvas.drawRoundRect(s.left, s.top, s.right, s.bottom, 3 * dp, 3 * dp, fill)
                }
            }
            heard?.let {
                val s = viewport.toScreen(it).grown(5 * dp)
                fill.color = ColorUtils.setAlphaComponent(colors.accent, 0x2E)
                canvas.drawRoundRect(s.left, s.top, s.right, s.bottom, 8 * dp, 8 * dp, fill)
            }
            val area = lit ?: return
            val left = 1 - (SystemClock.uptimeMillis() - litAt) / 1800f
            if (left <= 0) {
                lit = null
                return
            }
            val s = viewport.toScreen(area)
            fill.color = ColorUtils.setAlphaComponent(colors.accent, (0x40 * minOf(1f, 2 * left)).toInt())
            canvas.drawRoundRect(s.left, s.top, s.right, s.bottom, 6 * dp, 6 * dp, fill)
            postInvalidateOnAnimation()
        }

        private val cutOff = ImagePainter(Pictures.of(context)) { invalidate() }

        /** The parts of a picture that are cut off, faintly, and the edges to drag. */
        private fun drawCrop(canvas: Canvas, selection: Selection, v: Viewport) {
            val item = editor.items.find { it.id in selection.ids } ?: return
            val old = v.toScreen(selection.frame)
            val new = v.toScreen(cut ?: selection.frame)
            val whole = v.toScreen(item.wholeOf(selection.frame))
            canvas.withRotation(Math.toDegrees(selection.turn.toDouble()).toFloat(), old.centerX, old.centerY) {
                withSave {
                    clipOutRect(old.left, old.top, old.right, old.bottom)
                    cutOff.drawWhole(this, item, whole, v, alpha = 0x59)
                    clipRect(new.left, new.top, new.right, new.bottom)
                    cutOff.drawWhole(this, item, whole, v, alpha = 0xFF)
                }
                withSave {
                    clipOutRect(new.left, new.top, new.right, new.bottom)
                    fill.color = ColorUtils.setAlphaComponent(colors.paper, 0xA6)
                    drawRect(old.left, old.top, old.right, old.bottom, fill)
                }
                line.color = colors.accent
                drawRect(new.left, new.top, new.right, new.bottom, line)
                line.strokeWidth = 4 * dp
                line.strokeCap = Paint.Cap.ROUND
                // Each corner has an angle and each side a bar, shorter on a small picture.
                val x = minOf(18 * dp, (new.right - new.left) / 4)
                val y = minOf(18 * dp, (new.bottom - new.top) / 4)
                for (cx in listOf(new.left, new.right)) for (cy in listOf(new.top, new.bottom)) {
                    drawLine(cx, cy, if (cx == new.left) cx + x else cx - x, cy, line)
                    drawLine(cx, cy, cx, if (cy == new.top) cy + y else cy - y, line)
                }
                for (cy in listOf(new.top, new.bottom)) drawLine(new.centerX - x / 2, cy, new.centerX + x / 2, cy, line)
                for (cx in listOf(new.left, new.right)) drawLine(cx, new.centerY - y / 2, cx, new.centerY + y / 2, line)
                line.strokeWidth = 1.5f * dp
                line.strokeCap = Paint.Cap.BUTT
            }
        }

        private fun drawPiece(canvas: Canvas, s: Bounds) {
            fill.color = ColorUtils.setAlphaComponent(colors.accent, 0x18)
            canvas.drawRect(s.left, s.top, s.right, s.bottom, fill)
            canvas.drawRect(s.left, s.top, s.right, s.bottom, line)
            fill.color = colors.accent
            for (x in listOf(s.left, s.right)) for (y in listOf(s.top, s.bottom)) canvas.drawCircle(x, y, 5 * dp, fill)
        }

        private val tapeShown = PlacedItem("", "", 0, ItemKind.Image, 0f, 0f, 0f, 0f, createdAt = 0)

        private val told = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = font
            textAlign = Paint.Align.CENTER
            textSize = 14 * dp
        }

        /** How long the line along the ruler is so far, above the pen where the hand does not hide it. */
        private fun drawLength(canvas: Canvas, from: Spot, to: Spot) {
            val length = lengthName(hypot(to.x - from.x, to.y - from.y) / viewport.scale)
            val half = told.measureText(length) / 2 + 10 * dp
            val x = to.x.coerceIn(half, maxOf(half, width - half))
            val y = maxOf(to.y - 48 * dp, 18 * dp)
            fill.color = colors.accent
            canvas.drawRoundRect(x - half, y - 14 * dp, x + half, y + 14 * dp, 8 * dp, 8 * dp, fill)
            told.color = Color.WHITE
            canvas.drawText(length, x, y + 5 * dp, told)
        }

        private val ribbon = Path()

        /** A bookmark hangs over the top edge of its page. It is no part of the paper, so exports are without it. */
        private fun drawRibbon(canvas: Canvas, leaf: Leaf, color: Int) {
            val s = viewport.toScreen(leaf.bounds)
            if (s.bottom < 0 || s.top > height) return
            val unit = minOf(viewport.scale, 1.4f * dp)
            ribbon.ribbon(s.right - 48 * unit, s.top - 4 * unit, 20 * unit, 34 * unit)
            fill.color = color
            canvas.drawPath(ribbon, fill)
        }

        private val dashes = DashPathEffect(floatArrayOf(6 * dp, 5 * dp), 0f)

        override fun onDraw(canvas: Canvas) {
            line.color = colors.accent
            drawFinds(canvas)
            if (job == Job.Snap) snapped()?.let { (_, area) ->
                val s = viewport.toScreen(area)
                fill.color = ColorUtils.setAlphaComponent(colors.accent, 0x22)
                canvas.drawRect(s.left, s.top, s.right, s.bottom, fill)
                canvas.drawRect(s.left, s.top, s.right, s.bottom, line)
            }
            piece?.let { drawPiece(canvas, viewport.toScreen(it.area)) }
            formed?.let { now ->
                val mark = now.mark ?: return@let
                canvas.withSave {
                    if (type.paged) editor.paperOf(now.from.pageId)?.let(viewport::toScreen)?.let { clipRect(it.left, it.top, it.right, it.bottom) }
                    painter.stroke(this, mark, mark.at, viewport)
                }
            }
            if (pull > 0) drawPull(canvas)
            if (job == Job.Circle) drawRing(canvas, loop, viewport, closed = false)
            circled?.let { drawRing(canvas, it.points.asList(), viewport, closed = true) }
            for (leaf in editor.leaves) {
                painter.stickyConnections(canvas, leaf, editor.items, viewport, colors)
                leaf.page.bookmark?.let { drawRibbon(canvas, leaf, it) }
            }
            ruler?.let {
                it.draw(canvas, viewport, dp, colors, font)
                (guide as? OnEdge)?.let { edge -> drawLength(canvas, edge.move(startX, startY), edge.move(lastX, lastY)) }
            }
            calipers?.draw(canvas, viewport, dp, colors, font)
            if (job == Job.Tape && hypot(lastX - startX, lastY - startY) > slop) strip()?.let {
                painter.over(canvas, tapeShown.copy(data = Tape(tools.choices.tapeColor).json()), it, emptyList(), viewport, colors)
            }
            if (job == Job.Drop) canvas.drawCircle(lastX, lastY, 14 * dp, line)
            if (job == Job.Erase) canvas.drawCircle(lastX, lastY, eraserRadius, line)
            if (job == Job.Lasso) {
                if (tools.choices.lassoRectangular) {
                    if (hypot(lastX - startX, lastY - startY) > slop) {
                        line.pathEffect = dashes
                        canvas.drawRect(minOf(startX, lastX), minOf(startY, lastY), maxOf(startX, lastX), maxOf(startY, lastY), line)
                        line.pathEffect = null
                    }
                } else if (loop.size >= 4) {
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
            }
            val selection = editor.selection ?: return
            val v = viewport
            if (cropping) {
                // While it is moved as a whole there is nothing to cut.
                if (job != Job.Move) drawCrop(canvas, selection, v)
                return
            }
            val shownSelection = if (job == Job.Rewrap) {
                rewrapped?.let { Selection(selection.ids, editor.boundsOf(it), it.turn, hasInk = false, rewraps = true) } ?: selection
            } else if (job == Job.Reflow) {
                reflowResult?.bounds?.let { Selection(selection.ids, it, hasInk = selection.hasInk, onlyInk = selection.onlyInk) } ?: selection
            } else selection
            val frame = SelectionBox(shownSelection, v, dp, if (job == Job.Reflow) (reflowResult?.lines?.size ?: 0) > 1 else lined(selection))
            val s = frame.box
            // The live change happens on the page; the box is drawn in pixels.
            val onScreen = Matrix().apply {
                setTranslate(-v.x, -v.y)
                postScale(1 / v.scale, 1 / v.scale)
                postConcat(Matrix().apply { setValues(floatArrayOf(live.a, live.b, live.c, live.d, live.e, live.f, 0f, 0f, 1f)) })
                postScale(v.scale, v.scale)
                postTranslate(v.x, v.y)
            }
            onScreen.preConcat(Matrix().apply { setRotate(Math.toDegrees(shownSelection.turn.toDouble()).toFloat(), s.centerX, s.centerY) })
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
                for ((sx, sy) in frame.sides) {
                    val hw = 3.5f * dp
                    val hh = 11f * dp
                    drawRoundRect(sx - hw, sy - hh, sx + hw, sy + hh, hw, hw, fill)
                    drawRoundRect(sx - hw, sy - hh, sx + hw, sy + hh, hw, hw, line)
                }
                frame.foot?.let { (fx, fy) ->
                    val hw = 11f * dp
                    val hh = 3.5f * dp
                    drawRoundRect(fx - hw, fy - hh, fx + hw, fy + hh, hh, hh, fill)
                    drawRoundRect(fx - hw, fy - hh, fx + hw, fy + hh, hh, hh, line)
                }
            }
        }
    }
}

/** A strip with a notch at its lower end. */
internal fun Path.ribbon(left: Float, top: Float, width: Float, height: Float) {
    rewind()
    moveTo(left, top)
    lineTo(left + width, top)
    lineTo(left + width, top + height)
    lineTo(left + width / 2, top + height - 0.4f * width)
    lineTo(left, top + height)
    close()
}

/** Pixels on the longer side of a picture for the tutor: enough to read handwriting, little to send. */
private const val SEEN_MOST = PAGE_MOST

private const val FOUND = 0x59FFCC00
private val FOUND_NOW = 0x99FF8D28.toInt()
