package io.github.pwpp08.notes.ui.page

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.ImageFiles
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.data.extra
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.digital.DigitalLook
import io.github.pwpp08.notes.digital.DigitalPainter
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.words.tr
import java.io.IOException
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Letter sizes to step through, in page units. A box that was scaled by its corners can have any other. */
private val textSizes = listOf(10f, 12f, 14f, 16f, 20f, 24f, 32f, 44f, 60f, 80f)

/** The narrowest text box, in page units. */
private const val NARROWEST = 48f

/**
 * A text box while it is typed in. What is typed is saved again and again without a step to undo,
 * so that nothing gets lost, and is one step in the end. [before] is null for a new box.
 */
class Typing(private val context: Context, val editor: PageEditor, private val before: PlacedItem?, start: PlacedItem, words: Words) {
    /** Where it is and how wide. */
    var item by mutableStateOf(start)
        private set

    /** Everything about the words but the words themselves. */
    var look by mutableStateOf(words)
    val field = TextFieldState(words.text)
    private val painter = TextPainter(ResourcesCompat.getFont(context, R.font.space_grotesk))
    private var saved = before
    private var ended = false

    val canUndo get() = field.undoState.canUndo
    val canRedo get() = field.undoState.canRedo

    /** The buttons are for the typing as long as it goes on, even when there is nothing left to take back. */
    fun undo(): Boolean = true.also { if (canUndo) field.undoState.undo() }
    fun redo(): Boolean = true.also { if (canRedo) field.undoState.redo() }

    fun widen(by: Float) {
        val old = item.width
        val most = editor.leaf(item.pageId)?.takeIf { it.page.pdfPage != null || item.x + old <= it.width }?.let { it.width - item.x } ?: 4000f
        item = item.copy(width = (old + by).coerceIn(NARROWEST, maxOf(NARROWEST, most)))
    }

    /** The box as it is now, or null while it has no words. */
    private fun now(): PlacedItem? {
        val words = look.copy(text = field.text.toString())
        if (words.text.isBlank()) return null
        return item.copy(data = words.json(), height = painter.heightOf(words, item.width), changedAt = System.currentTimeMillis())
    }

    fun save() {
        val now = now()
        if (ended || now?.copy(changedAt = 0) == saved?.copy(changedAt = 0)) return
        editor.making(saved, now)
        saved = now
    }

    fun end() {
        if (ended) return
        save()
        ended = true
        editor.made(before, saved)
        saved?.takeIf { it.data != before?.data }?.let { drawForOlder(context, editor, it) }
    }

    /** Whether the letters or the width differ, for saving in time. */
    val state get() = Triple(field.text.toString(), look, item)
}

/** Goes on when the page is closed: it only writes a file and one row. */
private val drawing = CoroutineScope(SupervisorJob() + Dispatchers.Main)

/** Versions of the app that do not know typed words or tables made by hand show their picture. It is made once a change is done. */
fun drawForOlder(context: Context, editor: PageEditor, item: PlacedItem) {
    drawing.launch {
        try {
            val bitmap = withContext(Dispatchers.Default) { drawnOnWhite(context, item) }
            val name = try { ImageFiles(context).add(bitmap).name } finally { bitmap.recycle() }
            // Unless it was changed again meanwhile.
            val now = editor.items.find { it.id == item.id }?.takeIf { it.data == item.data } ?: return@launch
            editor.making(now, now.copy(image = name, crop = null, changedAt = System.currentTimeMillis()))
        } catch (e: IOException) {
            Log.w("Typing", "No picture for older versions", e)
        }
    }
}

private fun drawnOnWhite(context: Context, item: PlacedItem): Bitmap {
    val by = 2f.coerceAtMost(2000 / maxOf(item.width, item.height))
    val bitmap = Bitmap.createBitmap((item.width * by).roundToInt().coerceAtLeast(1), (item.height * by).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.WHITE)
    val box = Bounds(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
    when (val words = item.extra) {
        is Words -> TextPainter(ResourcesCompat.getFont(context, R.font.space_grotesk))
            .draw(canvas, words, box, item.width, if (words.color == StrokeRow.AUTO) 0xFF111111.toInt() else words.color)
        else -> item.data?.let(Digital::of)?.let { DigitalPainter(context).draw(canvas, it, box, DigitalLook(night = false, Color.WHITE, 0xFFD9D9D9.toInt())) }
    }
    return bitmap
}

/** Starts typing in a box, or in a new one at a point of the document. */
fun PageView.typeAt(x: Float, y: Float, again: PlacedItem? = null): Typing {
    val old = again ?: editor.itemAt(x, y)?.takeIf { it.extra is Words }
    (old?.extra as? Words)?.let { return Typing(context, editor, old, old, it) }
    // On a canvas as large as writing looks at this zoom.
    val by = if (type.paged) 1f else resources.displayMetrics.density / viewport.scale
    val words = Words("", Words.SIZE * by, on = editor.noteAt(x, y)?.id)
    val right = if (type.paged) editor.leafNear(x, y).bounds.right - 16 else Float.MAX_VALUE
    val width = minOf(320f * by, right - x).coerceAtLeast(NARROWEST * 2 * by)
    // The cursor is where the tap was.
    val left = minOf(x - TEXT_EDGE, right - width)
    val top = y - TEXT_EDGE - words.size * 0.7f
    return Typing(context, editor, null, editor.drafted(words, Bounds(left, top, left + width, top + words.size * 1.3f + 2 * TEXT_EDGE)), words)
}

@OptIn(ExperimentalTextApi::class)
private val typedFont = FontFamily(
    listOf(TextPainter.PLAIN, TextPainter.BOLD).map { Font(R.font.space_grotesk, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) },
)

/** The field over the page, at the page's own scale, with a small row of choices above it. */
@Composable
internal fun BoxScope.TypingLayer(typing: Typing, view: PageView, tools: Tools, onEnd: () -> Unit) {
    val focus = remember(typing) { FocusRequester() }
    var high by remember(typing) { mutableStateOf(typing.item.height) }
    val v = view.viewport
    val item = typing.item
    val look = typing.look
    val box = view.editor.boundsOf(item).run { copy(bottom = top + high) }
    val s = v.toScreen(box)
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime.getBottom(density)
    DisposableEffect(typing, view) {
        view.typing = item.id
        tools.typing = typing
        onDispose {
            typing.end()
            view.typing = null
            if (tools.typing === typing) tools.typing = null
        }
    }
    LaunchedEffect(typing) {
        focus.requestFocus()
        snapshotFlow { typing.state }.collectLatest {
            delay(1_500)
            typing.save()
        }
    }
    // The keyboard may not lie over the line that is typed.
    LaunchedEffect(keyboard, high) { view.reveal(box) }
    val ink = if (look.color == StrokeRow.AUTO) colors.pageInk else androidx.compose.ui.graphics.Color(look.color)
    val blue = colors.blue
    CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
        BasicTextField(
            typing.field,
            Modifier
                .layout { measurable, limits ->
                    val placed = measurable.measure(Constraints(minWidth = item.width.toInt(), maxWidth = item.width.toInt()))
                    high = placed.height.toFloat()
                    layout(limits.minWidth, limits.minHeight) { placed.place(0, 0) }
                }
                .graphicsLayer {
                    // Around its middle, as it is drawn on the page.
                    translationX = s.centerX - size.width / 2
                    translationY = s.centerY - size.height / 2
                    scaleX = v.scale
                    scaleY = v.scale
                    rotationZ = item.turn * 180 / PI.toFloat()
                }
                .drawBehind {
                    val line = 1.5f * density.density / v.scale
                    drawRect(blue, Offset(-line, -line), Size(size.width + 2 * line, size.height + 2 * line), style = Stroke(line))
                }
                .padding(TEXT_EDGE.dp).focusRequester(focus).semantics { contentDescription = tr("Text") },
            textStyle = TextStyle(
                color = ink, fontSize = look.size.sp, fontFamily = typedFont,
                fontWeight = FontWeight(if (look.bold) TextPainter.BOLD else TextPainter.PLAIN), textMotion = TextMotion.Animated,
            ),
            cursorBrush = SolidColor(blue),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
    }
    // Its right edge makes the lines longer or shorter.
    Box(
        Modifier.graphicsLayer {
            val across = (s.right - s.left) / 2
            translationX = s.centerX + across * cos(item.turn) - size.width / 2
            translationY = s.centerY + across * sin(item.turn) - size.height / 2
        }.size(48.dp).pointerInput(typing, v.scale) {
            detectDragGestures { change, by ->
                change.consume()
                typing.widen((by.x * cos(item.turn) + by.y * sin(item.turn)) / v.scale)
            }
        }.semantics { contentDescription = tr("Change width") },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.size(16.dp).background(colors.surface, CircleShape).border(1.5.dp, blue, CircleShape)) }
    Row(
        Modifier.align(Alignment.TopStart).nextTo(s, 16.dp, view.clearTop).tray().clip(NotesShapes.control).background(colors.surface).stopTaps()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolButton(tr("Smaller text"), R.drawable.ic_minus, false, enabled = look.size > textSizes.first() + 0.01f) { textSizes.lastOrNull { it < look.size - 0.01f }?.let { typing.look = look.copy(size = it) } }
        ToolButton(tr("Larger text"), R.drawable.ic_plus, false, enabled = look.size < textSizes.last() - 0.01f) { textSizes.firstOrNull { it > look.size + 0.01f }?.let { typing.look = look.copy(size = it) } }
        ToolButton(tr("Bold"), R.drawable.ic_bold, look.bold) { typing.look = look.copy(bold = !look.bold) }
        for (color in penColors + tools.choices.penColors.colors) ColorDot(color, color == look.color, Modifier.width(40.dp)) { typing.look = look.copy(color = color) }
        ToolButton(tr("Done"), R.drawable.ic_check, false, onClick = onEnd)
    }
}
