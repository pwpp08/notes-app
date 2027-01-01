package io.github.pwpp08.notes.ui.draw

import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.systemGestureExclusion
import androidx.activity.compose.BackHandler
import android.content.Context
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.content.edit
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.StoredImage
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Slider
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Hsv
import io.github.pwpp08.notes.ui.page.Tools
import io.github.pwpp08.notes.ui.page.Wheel
import io.github.pwpp08.notes.ui.page.codeOf
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.ln
import kotlin.math.pow

/** What a finished drawing is: its picture, and the part of the paper that shows in it. Null for an empty one. */
class Drawn(val image: StoredImage, val data: DrawingData)

private val paints get() = listOf(
    0x111111 to tr("Black"), 0xFF383C to tr("Red"), 0xFF8D28 to tr("Orange"), 0xFFD60A to tr("Yellow"), 0x34C759 to tr("Green"), 0x00C7BE to tr("Turquoise"),
    0x0088FF to tr("Blue"), 0x1F3A93 to tr("Navy"), 0x6D5BFF to tr("Violet"), 0xFF2D55 to tr("Pink"), 0x8B5A2B to tr("Brown"), 0x9A9AA0 to tr("Gray"),
)

/** What tests find the suite by, since the page under it has buttons of the same names. */
const val DRAWING_SUITE = "drawing suite"

/** Writes drafts one after another, and outlives the screen, so that the last one is never cut off. */
private val writing = CoroutineScope(Dispatchers.IO.limitedParallelism(1))

/** What was in hand last, kept between drawings. */
private class Hand(context: Context) {
    private val kept = context.getSharedPreferences("drawing", Context.MODE_PRIVATE)

    var tool by mutableStateOf(DrawTool.of(kept.getString("tool", DrawTool.Pencil.key)!!))
        private set
    var color by mutableIntStateOf(kept.getInt("color", 0xFF111111.toInt()))
        private set
    private var sizes by mutableStateOf(DrawTool.entries.associateWith { kept.getFloat("size-${it.key}", it.size).coerceIn(it.sizes) })
    val size get() = sizes.getValue(tool)

    fun take(next: DrawTool) {
        tool = next
        kept.edit { putString("tool", next.key) }
    }

    fun paint(next: Int) {
        color = next
        kept.edit { putInt("color", next) }
    }

    fun resize(next: Float) {
        sizes = sizes + (tool to next)
        kept.edit { putFloat("size-${tool.key}", next) }
    }
}

/**
 * The drawing suite: a sheet of its own over the whole screen, with brushes and colors above,
 * thickness at the side, and eraser, undo and redo below. [start] is the drawing that is opened
 * again, and [key] names its draft. [onDone] puts the picture on the page.
 */
@Composable
fun DrawingScreen(key: String, start: DrawingData?, tools: Tools, onNotice: (String) -> Unit, onDone: suspend (Drawn?) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hand = remember { Hand(context) }
    val draft = remember(key) { Draft(context, key) }
    val left = remember(key) { draft.read() }
    var pad by remember { mutableStateOf<DrawingPad?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var changed by remember { mutableStateOf(left != null) }
    var asking by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun close() {
        writing.launch { draft.drop() }
        onClose()
    }

    fun done() {
        val from = pad ?: return
        if (saving) return
        from.finishDrawing()
        if (!changed) return close()
        saving = true
        scope.launch {
            try {
                val part = from.inked()
                val lines = from.lines.toList()
                val data = from.data()
                val drawn = part?.let {
                    val shown = DrawingData(data.wide, data.high, it.left, it.top, it.width(), it.height(), data.lines)
                    withContext(Dispatchers.Default) { Drawn(ImageFiles.addDrawing(context, pictureOfDrawing(lines, it), shown), shown) }
                }
                onDone(drawn)
                close()
            } catch (e: IOException) {
                Log.e("Drawing", "The drawing could not be saved", e)
                saving = false
                onNotice(tr("The drawing could not be saved. It is still here."))
            }
        }
    }

    // Android's back button keeps the drawing: nothing is thrown away without being asked.
    BackHandler(onBack = ::done)
    // Not a dialog: in a window of its own, over the page's, ink trails the pen.
    Box(Modifier.fillMaxSize().background(colors.page).stopTaps().safeDrawingPadding().testTag(DRAWING_SUITE)) {
        Box(Modifier.fillMaxSize().background(Color.White)) {
            AndroidView(
                factory = {
                    DrawingPad(it, left ?: start) {
                        changed = true
                        version++
                        val now = pad?.data() ?: return@DrawingPad
                        writing.launch { draft.write(now) }
                    }.also { made -> pad = made }
                },
                // Android would take a line that starts at the edge of the screen for going back.
                modifier = Modifier.fillMaxSize().then(if (tools.fingerWrites) Modifier.systemGestureExclusion() else Modifier),
                update = {
                    it.tool = hand.tool
                    it.color = hand.color
                    it.size = hand.size
                    it.fingerDraws = tools.fingerWrites
                    it.pressureShare = tools.choices.pressure.share
                },
            )
            Row(
                Modifier.align(Alignment.TopCenter).padding(12.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Brushes(hand)
                Colors(hand)
            }
            Sizes(hand, Modifier.align(Alignment.CenterEnd).padding(end = 8.dp).width(48.dp).fillMaxHeight(0.62f))
            Row(
                Modifier.align(Alignment.BottomCenter).padding(16.dp).tray().padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // A version is read, so that the buttons follow what can be taken back.
                val canUndo = version >= 0 && pad?.canUndo == true
                val canRedo = version >= 0 && pad?.canRedo == true
                Key(tr("Eraser"), R.drawable.ic_eraser, on = hand.tool == DrawTool.Eraser) {
                    hand.take(if (hand.tool == DrawTool.Eraser) DrawTool.Pencil else DrawTool.Eraser)
                }
                Key(tr("Undo"), R.drawable.ic_undo_2, enabled = canUndo) { pad?.undo() }
                Key(tr("Redo"), R.drawable.ic_redo_2, enabled = canRedo) { pad?.redo() }
            }
            Box(Modifier.align(Alignment.BottomStart).padding(16.dp).tray().padding(4.dp)) {
                Key(tr("Discard drawing"), R.drawable.ic_x) { if (changed) asking = true else close() }
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(16.dp).tray().padding(4.dp)) {
                Button(if (saving) tr("Saving\u2026") else tr("Done"), ::done, primary = true)
            }
        }
        if (asking) NotesDialog(if (start == null) tr("Discard drawing?") else tr("Discard changes?"), { asking = false }) {
            WideButton(tr("Discard"), ::close)
        }
    }
}

@Composable
private fun Modifier.tray() = background(colors.glass, NotesShapes.toolbar).border(1.dp, colors.line, NotesShapes.toolbar).stopTaps()

@Composable
private fun Key(name: String, icon: Int, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) = Box(
    Modifier.size(48.dp).clip(NotesShapes.control).background(if (on) colors.panel else Color.Transparent)
        .border(1.5.dp, if (on) colors.ink2 else Color.Transparent, NotesShapes.control)
        .clickable(enabled, role = Role.Button, onClick = onClick)
        .semantics {
            contentDescription = name
            selected = on
        },
    contentAlignment = Alignment.Center,
) { Icon(icon, tint = if (enabled) colors.ink else colors.disabled) }

/** The tools stand in a row, and the one in hand stands higher. */
@Composable
private fun Brushes(hand: Hand) = Row(Modifier.height(96.dp).tray().padding(horizontal = 8.dp).clip(NotesShapes.control)) {
    for (tool in DrawTool.entries - DrawTool.Eraser) {
        val on = tool == hand.tool
        Box(
            Modifier.width(44.dp).fillMaxHeight().clickable(role = Role.RadioButton) { hand.take(tool) }.semantics {
                contentDescription = tool.label
                selected = on
            },
        ) { PenPicture(tool, Color(hand.color), Modifier.offset(y = if (on) 6.dp else 22.dp).size(40.dp, 90.dp).align(Alignment.TopCenter)) }
    }
}

@Composable
private fun Colors(hand: Hand) = Box {
    var picking by remember { mutableStateOf(false) }
    Row(Modifier.height(96.dp).tray().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column {
            for (row in paints.chunked(6)) Row {
                for ((rgb, name) in row) {
                    val color = rgb or (0xFF shl 24)
                    Dot(name, color == hand.color, { hand.paint(color) }) { Box(Modifier.size(28.dp).background(Color(color), CircleShape).border(1.dp, colors.line, CircleShape)) }
                }
            }
        }
        val own = paints.none { (it.first or (0xFF shl 24)) == hand.color }
        Dot(tr("Your color"), own, { picking = true }) {
            Box(
                Modifier.size(28.dp).background(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)), CircleShape),
                contentAlignment = Alignment.Center,
            ) { if (own) Box(Modifier.size(16.dp).background(Color(hand.color), CircleShape)) }
        }
    }
    if (picking) Popup(onDismissRequest = { picking = false }, properties = PopupProperties(focusable = true)) {
        var now by remember { mutableStateOf(Hsv.of(hand.color)) }
        fun turn(to: Hsv) {
            now = to
            hand.paint(to.argb())
        }
        Column(
            Modifier.padding(top = 100.dp).tray().padding(12.dp).width(220.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Wheel(now, ::turn)
            Slider(tr("Brightness"), now.value) { turn(now.copy(value = it)) }
            Txt(codeOf(now.argb()), style = NotesType.caption, color = colors.ink3)
        }
    }
}

@Composable
private fun Dot(name: String, on: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) = Box(
    Modifier.size(40.dp).clip(NotesShapes.button).clickable(role = Role.RadioButton, onClick = onClick).semantics {
        contentDescription = name
        selected = on
    },
    contentAlignment = Alignment.Center,
) {
    if (on) Box(Modifier.size(36.dp).border(2.dp, colors.ink2, CircleShape))
    content()
}

/**
 * A scale of ticks with the thickest at the top. A finger or the pen slides along it, and beside
 * it shows how thick that is. Thin ones get more room than thick ones.
 */
@Composable
private fun Sizes(hand: Hand, modifier: Modifier) {
    val range = hand.tool.sizes
    val share = ln(hand.size / range.start) / ln(range.endInclusive / range.start)
    fun sizeAt(at: Float) = range.start * (range.endInclusive / range.start).pow(at.coerceIn(0f, 1f))
    val resize by rememberUpdatedState { at: Float -> hand.resize(sizeAt(at)) }
    var held by remember { mutableStateOf(false) }
    val line = colors.ink3
    val mark = colors.ink
    val back = colors.glass
    val dot = if (hand.tool == DrawTool.Eraser) colors.ink3 else Color(hand.color)
    var high by remember { mutableFloatStateOf(0f) }
    Canvas(
        modifier.semantics {
            contentDescription = tr("Thickness")
            progressBarRangeInfo = ProgressBarRangeInfo(share, 0f..1f)
            setProgress {
                resize(it)
                true
            }
        }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                held = true
                fun to(y: Float) = resize(1 - (y - 12.dp.toPx()) / (size.height - 24.dp.toPx()))
                to(down.position.y)
                drag(down.id) {
                    it.consume()
                    to(it.position.y)
                }
                held = false
            }
        },
    ) {
        high = size.height
        val top = 12.dp.toPx()
        val long = size.height - 2 * top
        drawRoundRect(back, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width / 2))
        for (i in 0..40) {
            val y = top + long * i / 40
            val wide = (22 - 14 * i / 40f).dp.toPx()
            drawLine(line.copy(alpha = 0.6f), Offset(center.x - wide / 2, y), Offset(center.x + wide / 2, y), 1.dp.toPx())
        }
        val y = top + long * (1 - share)
        drawLine(mark, Offset(6.dp.toPx(), y), Offset(size.width - 6.dp.toPx(), y), 4.dp.toPx(), StrokeCap.Round)
        if (held) {
            val across = (hand.size * density / 2).coerceAtMost(60.dp.toPx())
            drawCircle(dot, across, Offset(-across - 12.dp.toPx(), y))
        }
    }
}
