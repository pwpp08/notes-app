package io.github.pwpp08.notes.cards

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.createBitmap
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.awaitHere
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Tile
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.draw.DrawTool
import io.github.pwpp08.notes.ui.draw.DrawingData
import io.github.pwpp08.notes.ui.draw.DrawingPad
import io.github.pwpp08.notes.ui.draw.PadLine
import io.github.pwpp08.notes.ui.draw.drawLines
import io.github.pwpp08.notes.ui.draw.drawingIn
import io.github.pwpp08.notes.ui.draw.withDrawing
import io.github.pwpp08.notes.ui.page.Grain
import io.github.pwpp08.notes.ui.page.Tools
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color as ComposeColor

/*
 * A side of a card written with the pen is a picture like any other, `<id>.ink.png`, with what the
 * pen did kept inside it as in a drawing. So it needs no column of its own, is synced, backed up
 * and exported with the card, and can be opened and written on again.
 */

/**
 * One side being written. Whoever asks for it keeps [start] and what [onDraft] gives, so that a
 * turned tablet loses nothing. [onDone] gets the new picture's name, or null when nothing is left.
 */
class Writing(
    val title: String,
    /** The picture that is written on again, or null. */
    val picture: String?,
    val draft: ByteArray?,
    val onDraft: (ByteArray) -> Unit,
    val onDone: (String?) -> Unit,
    val onCancel: () -> Unit,
)

/** Pixels for each unit of the paper in the picture, and the most on one side. */
private const val DETAIL = 2f
private const val MOST = 1600f

/** The most the card and its paper take: room for a few lines, not the whole tablet. */
private val WIDE = 680.dp
private val HIGH = 340.dp

private const val PEN = 3.5f
private const val ERASER = 28f

private val inks = listOf(Color.BLACK, 0xFF1F5FD6.toInt(), 0xFFC62828.toInt())

/** What was written inside a card picture, or null for a photo or ink that was circled on a page. */
internal fun writtenIn(file: File): DrawingData? = try {
    drawingIn(file.readBytes())?.let(DrawingData::of)
} catch (_: IOException) {
    null
}

/** The [part] of the paper as a picture with a clear background. Null when no ink is left on it. */
private fun pictureOf(lines: List<PadLine>, part: android.graphics.RectF): Bitmap? {
    val scale = minOf(DETAIL, MOST / maxOf(part.width(), part.height()))
    val picture = createBitmap((part.width() * scale).roundToInt().coerceAtLeast(1), (part.height() * scale).roundToInt().coerceAtLeast(1))
    drawLines(Canvas(picture), CanvasStrokeRenderer.create(Grain), lines, Matrix().apply { setTranslate(-part.left, -part.top); postScale(scale, scale) })
    val row = IntArray(picture.width)
    val inked = (0 until picture.height).any { y ->
        picture.getPixels(row, 0, picture.width, 0, y, picture.width, 1)
        row.any { it ushr 24 != 0 }
    }
    return picture.takeIf { inked }
}

/**
 * The paper for one side of a card, laid over the app. Not a dialog: in a window of its own
 * ink trails the pen. So it belongs at the root of the app, and dialogs step aside for it.
 */
@Composable
fun HandwritingSheet(store: CardStore, writing: Writing, tools: Tools) {
    val scope = rememberCoroutineScope()
    /** What the paper starts with. Wrapped, so that "still being read" and "blank" differ. */
    val start by produceState<Start?>(null) {
        value = withContext(Dispatchers.IO) {
            Start(
                writing.draft?.let(DrawingData::of)
                    ?: writing.picture?.let { writtenIn(File(store.pictures, it).apply { awaitHere() }) },
            )
        }
    }
    var pad by remember { mutableStateOf<DrawingPad?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var color by remember { mutableIntStateOf(inks.first()) }
    var rubbing by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf(false) }
    // A turned tablet brings a draft along, which counts as a change.
    val changed = version > 0 || writing.draft != null

    fun cancel() {
        if (changed) asking = true else writing.onCancel()
    }

    fun done() {
        val from = pad ?: return writing.onCancel()
        if (saving) return
        from.finishDrawing()
        if (version == 0 && writing.draft == null) return writing.onCancel()
        saving = true
        trouble = false
        val part = from.inked()
        val lines = from.lines.toList()
        val data = from.data()
        scope.launch {
            try {
                val name = part?.let {
                    withContext(Dispatchers.Default) {
                        pictureOf(lines, it)?.let { picture ->
                            val png = ByteArrayOutputStream().also { out -> if (!picture.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IOException("Not written") }
                            withDrawing(png.toByteArray(), data.bytes())
                        }
                    }
                }?.let { store.addPicture(it, inkPictureName(newId())) }
                writing.onDone(name)
            } catch (e: IOException) {
                Log.e("Handwriting", "The side could not be saved", e)
                saving = false
                trouble = true
            }
        }
    }

    // Android's back button keeps what was written.
    BackHandler(onBack = ::done)
    // A card in the middle, with the app dimmed behind it.
    Box(Modifier.fillMaxSize().background(ComposeColor.Black.copy(alpha = 0.4f)).stopTaps().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = WIDE).fillMaxWidth().background(colors.page, NotesShapes.panel).border(1.dp, colors.line, NotesShapes.panel).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconButton(R.drawable.ic_x, tr("Discard handwriting"), ::cancel)
                Txt(writing.title, Modifier.weight(1f).semantics { heading() }, NotesType.cardTitle)
                Button(if (saving) tr("Saving\u2026") else tr("Done"), ::done, primary = true)
            }
            if (trouble) Txt(tr("The handwriting could not be saved. It is still here."), Modifier.padding(top = 8.dp), color = colors.ink2, maxLines = 2)
            Box(
                Modifier.weight(1f, fill = false).padding(vertical = 12.dp).heightIn(max = HIGH).fillMaxSize()
                    .clip(NotesShapes.panel).background(ComposeColor.White).border(1.dp, colors.line, NotesShapes.panel).testTag(HANDWRITING_SHEET),
            ) {
                start?.let { begin ->
                    AndroidView(
                        factory = {
                            DrawingPad(it, begin.data) {
                                version++
                                pad?.data()?.let { now -> writing.onDraft(now.bytes()) }
                            }.also { made -> pad = made }
                        },
                        // Android would take a line that starts at the edge of the screen for going back.
                        modifier = Modifier.fillMaxSize().then(if (tools.fingerWrites) Modifier.systemGestureExclusion() else Modifier),
                        update = {
                            it.tool = if (rubbing) DrawTool.Eraser else DrawTool.Pen
                            it.color = color
                            it.size = if (rubbing) ERASER else PEN
                            it.fingerDraws = tools.fingerWrites
                            it.pressureShare = tools.choices.pressure.share
                        },
                    )
                }
            }
            Row(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val names = listOf(tr("Black"), tr("Blue"), tr("Red"))
                for ((i, ink) in inks.withIndex()) {
                    val on = !rubbing && color == ink
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.RadioButton) {
                            color = ink
                            rubbing = false
                        }.semantics {
                            contentDescription = names[i]
                            selected = on
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(34.dp).border(2.dp, if (on) colors.ink else ComposeColor.Transparent, CircleShape).padding(5.dp).background(ComposeColor(ink), CircleShape).border(1.dp, colors.line, CircleShape))
                    }
                }
                // A version is read, so that the buttons follow what can be taken back.
                Tile(R.drawable.ic_eraser, tr("Eraser"), { rubbing = !rubbing }, on = rubbing)
                Tile(R.drawable.ic_undo_2, tr("Undo"), { pad?.undo() }, enabled = version >= 0 && pad?.canUndo == true)
                Tile(R.drawable.ic_redo_2, tr("Redo"), { pad?.redo() }, enabled = version >= 0 && pad?.canRedo == true)
                Tile(R.drawable.ic_hand, tr("Write with a finger"), { tools.letFingerWrite(!tools.fingerWrites) }, on = tools.fingerWrites)
            }
        }
    }
    if (asking) NotesDialog(tr("Discard changes?"), { asking = false }) {
        WideButton(tr("Discard"), writing.onCancel)
    }
}

private class Start(val data: DrawingData?)

const val HANDWRITING_SHEET = "handwriting sheet"
