package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.settings.SavedPenPreset
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.Slider
import io.github.pwpp08.notes.ui.Toggle
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** "#4D7EA8", with or without its sign, as a solid color. Null for anything else. */
fun colorOf(code: String): Int? = code.trim().removePrefix("#").takeIf { it.length == 6 && it.all { c -> c in '0'..'9' || c.lowercaseChar() in 'a'..'f' } }
    ?.toInt(16)?.or(0xFF shl 24)

fun codeOf(color: Int): String = "#" + (color and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')

/** So dark or so light that it cannot be seen on one of the two papers. */
fun vanishes(color: Int): Boolean = listOf(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF).let { it.max() < 0x30 || it.min() > 0xE4 }

/** A color as hue in degrees, and saturation and brightness from 0 to 1. */
data class Hsv(val hue: Float, val saturation: Float, val value: Float) {
    fun argb(): Int {
        fun part(n: Int): Int {
            val k = (n + hue / 60) % 6
            return ((value - value * saturation * minOf(k, 4 - k).coerceIn(0f, 1f)) * 255 + 0.5f).toInt()
        }
        return (0xFF shl 24) or (part(5) shl 16) or (part(3) shl 8) or part(1)
    }

    companion object {
        fun of(color: Int): Hsv {
            val r = (color shr 16 and 0xFF) / 255f
            val g = (color shr 8 and 0xFF) / 255f
            val b = (color and 0xFF) / 255f
            val most = maxOf(r, g, b)
            val span = most - minOf(r, g, b)
            val hue = when {
                span == 0f -> 0f
                most == r -> ((g - b) / span).mod(6f)
                most == g -> (b - r) / span + 2
                else -> (r - g) / span + 4
            }
            return Hsv(hue * 60, if (most == 0f) 0f else span / most, most)
        }
    }
}

/** A tray of the toolbar that is as high as its content, or scrolls. */
@Composable
internal fun ToolTray(wide: Dp = 292.dp, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.padding(8.dp).tray().width(wide).clip(NotesShapes.control).background(colors.surface)
        .verticalScroll(rememberScrollState()).padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    content = content,
)

@Composable
internal fun Caption(text: String) = Txt(text, style = NotesType.caption, color = colors.ink3)

/** One of several choices beside each other, in a frame. */
@Composable
internal fun Pick(label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit, content: @Composable () -> Unit) = Box(
    modifier.height(48.dp).clip(NotesShapes.button)
        .background(if (on) colors.panel else colors.surface)
        .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.button)
        .clickable(role = Role.RadioButton, onClick = onClick)
        .semantics {
            contentDescription = label
            selected = on
        },
    contentAlignment = Alignment.Center,
) { content() }

/** A short line as this pen draws it, roughly. */
@Composable
private fun Sample(color: Color, size: Float, look: Look?, modifier: Modifier = Modifier) = Canvas(modifier.fillMaxWidth().height(20.dp).padding(horizontal = 14.dp)) {
    val thick = size.dp.toPx().coerceIn(0.6.dp.toPx(), 20.dp.toPx())
    val y = this.size.height / 2
    val gaps = when (look) {
        Look.Dashed -> PathEffect.dashPathEffect(floatArrayOf(2.5f * thick, 2.5f * thick))
        Look.Dotted -> PathEffect.dashPathEffect(floatArrayOf(0.01f, 2 * thick))
        else -> null
    }
    drawLine(color, Offset(thick / 2, y), Offset(this.size.width - thick / 2, y), thick, StrokeCap.Round, gaps)
}

/** The kinds of pen that stand in a row. Dashes and dots are ways the first one draws. */
private val penKinds = listOf(null, Look.Fountain, Look.Brush, Look.Pencil)

private fun nameOf(look: Look?) = if (look == null || look.broken) tr("Pen") else look.label

/** The kinds of pen, or the highlighters that are ready, drawn with their tips up. */
@Composable
private fun Pens(kind: StrokeKind, tools: Tools, high: Dp) {
    val current = tools.current(kind)
    val millimeters = current.size / MILLIMETER
    if (kind == StrokeKind.Pen) {
        val color = current.color.shown()
        PenRow(penKinds.map { DrawnPen(PenArt.of(it), nameOf(it), color, millimeters) }, penKinds.indexOfFirst { PenArt.of(it) == PenArt.of(current.look) }, high = high) { i ->
            // Tapping the pen that is out keeps its dashes.
            if (PenArt.of(penKinds[i]) != PenArt.of(current.look)) tools.change(kind, current.copy(look = penKinds[i]))
        }
    } else {
        val ready = tools.presets(kind).mapIndexed { i, it -> DrawnPen(PenArt.Highlighter, "${tr("Highlighter")} ${i + 1}", it.color.shown(), it.size / MILLIMETER) }
        PenRow(ready, tools.chosen(kind), high = high) { tools.choose(kind, it) }
    }
}

@Composable
private fun Thickness(kind: StrokeKind, tools: Tools) {
    val current = tools.current(kind)
    ThicknessSlider(current.size / MILLIMETER, if (kind == StrokeKind.Pen) penStops else highlighterStops) {
        tools.change(kind, current.copy(size = it * MILLIMETER))
    }
}

/** What can be changed about the pen in hand, which of the presets that is, and the favorites it can become. */
@Composable
internal fun PenMenu(label: String, kind: StrokeKind, tools: Tools, onDropper: () -> Unit) = ToolTray(wide = 340.dp) {
    val dropped = remember { tools.dropped?.takeIf { it.first == kind }?.second.also { tools.dropped = null } }
    var picking by remember { mutableStateOf(dropped != null) }
    if (picking) {
        ColorPage(kind, dropped ?: tools.current(kind).color, tools, onDropper) { picking = false }
        return@ToolTray
    }
    val pen = kind == StrokeKind.Pen
    val current = tools.current(kind)
    fun change(to: Preset) = tools.change(kind, to)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Txt(if (pen) nameOf(current.look) else label, Modifier.weight(1f), NotesType.bodyStrong)
        Star(kind, tools)
    }
    Pens(kind, tools, 96.dp)
    if (pen) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tools.presets(kind).forEachIndexed { i, preset ->
            Pick("$label ${i + 1}", i == tools.chosen(kind), Modifier.weight(1f), { tools.choose(kind, i) }) { Sample(preset.color.shown(), preset.size, preset.look) }
        }
    }
    Favorites(kind, tools)
    var exact by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Caption(tr("Thickness")) }
        Box(
            Modifier.heightIn(min = 32.dp).clip(NotesShapes.button).clickable(role = Role.Button) { exact = !exact }
                .semantics { contentDescription = tr("Type the thickness") }.padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) { Caption("${millimeters(current.size / MILLIMETER)} mm") }
    }
    Thickness(kind, tools)
    if (exact) {
        var typed by remember(current.size) { mutableStateOf("%.2f".format(Locale.ROOT, current.size / MILLIMETER)) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) {
                Field(tr("Thickness (mm)"), typed, "0.50") { typed = it }
            }
            Button(tr("Apply"), {
                val mm = typed.replace(',', '.').toFloatOrNull()
                if (mm != null && mm.isFinite()) {
                    change(current.copy(size = mm.coerceIn(if (pen) 0.1f else 1f, 7.5f) * MILLIMETER))
                    exact = false
                }
            })
        }
    }
    // A stroke has one look, so there is no dashed brush.
    if (pen && PenArt.of(current.look) == PenArt.Ballpoint) {
        Caption(tr("Line"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (look in listOf(null, Look.Dashed, Look.Dotted)) {
                Pick(tr("{0} line", look?.label ?: tr("Solid")), current.look == look, Modifier.weight(1f), { change(current.copy(look = look)) }) { Sample(colors.ink, 3f, look) }
            }
        }
    }
    Caption(tr("Color"))
    Row {
        for (color in if (pen) penColors else highlighterColors) {
            ColorDot(color, color == current.color, Modifier.weight(1f)) { change(current.copy(color = color)) }
        }
    }
    YourColors(kind, tools) { picking = true }
    if (pen) {
        Caption(tr("Steadier lines"))
        Slider(tr("Steadier lines"), tools.choices.steadiness) { tools.choices.steadiness = if (it < 0.04f) 0f else it }
    } else Toggle(tr("Keep level"), tools.choices.keepLevel) { tools.choices.keepLevel = it }
    Toggle(tr("Write with a finger"), tools.fingerWrites, onChange = tools::letFingerWrite)
}

private fun SavedPenPreset.fits(kind: StrokeKind, preset: Preset) =
    highlights == (kind == StrokeKind.Highlighter) && color == preset.color && size == preset.size && Look.of(look) == preset.look

/** Keeps the pen in hand as a favorite, or lets go of it. */
@Composable
private fun Star(kind: StrokeKind, tools: Tools) {
    val current = tools.current(kind)
    val all = tools.choices.savedPenPresets
    val kept = all.find { it.fits(kind, current) }
    when {
        kept != null -> IconButton(R.drawable.ic_star_filled, tr("Remove from favorites"), { tools.choices.removePenPreset(kept.name) })
        // A new one would push out the oldest.
        all.size < SavedPenPreset.MOST -> IconButton(R.drawable.ic_star, tr("Add to favorites"), {
            tools.choices.savePenPreset(SavedPenPreset.unnamed(current.color, current.size, if (kind == StrokeKind.Highlighter) SavedPenPreset.HIGHLIGHTER else current.look?.key))
        })
        else -> Caption(tr("Favorites are full"))
    }
}

/** The pens that were kept, as their tips. Holding one offers to name or remove it. */
@Composable
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
private fun Favorites(kind: StrokeKind, tools: Tools) {
    val all = tools.choices.savedPenPresets.filter { it.highlights == (kind == StrokeKind.Highlighter) }
    if (all.isEmpty()) return
    val current = tools.current(kind)
    var held by remember { mutableStateOf<String?>(null) }
    Caption(tr("Favorites"))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (saved in all) {
            val look = Look.of(saved.look)
            val on = saved.fits(kind, current)
            val millimeters = "${millimeters(saved.size / MILLIMETER)} mm"
            val name = saved.ownName ?: "${if (saved.highlights) tr("Highlighter") else look?.label ?: tr("Pen")}, $millimeters, ${nameOf(saved.color)}"
            Column(
                Modifier.width(58.dp).clip(NotesShapes.button)
                    .background(if (on) colors.panel else colors.surface)
                    .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.button)
                    .combinedClickable(role = Role.RadioButton, onLongClickLabel = tr("Change"), onLongClick = { held = saved.name }) {
                        held = null
                        tools.change(kind, Preset(saved.color, saved.size, look))
                    }
                    .semantics(mergeDescendants = true) {
                        contentDescription = name
                        selected = on
                    }
                    .padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PenTip(if (saved.highlights) PenArt.Highlighter else PenArt.of(look), saved.color.shown(), Modifier.fillMaxWidth().height(32.dp))
                Caption(saved.ownName ?: millimeters)
            }
        }
    }
    all.find { it.name == held }?.let { saved ->
        var name by remember(saved.name) { mutableStateOf(saved.ownName.orEmpty()) }
        Field(tr("Name"), name, tr("e.g. Red 0.5mm dashed")) { name = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(tr("Save"), {
                tools.choices.renamePenPreset(saved.name, name)
                held = null
            })
            Button(tr("Remove"), {
                tools.choices.removePenPreset(saved.name)
                held = null
            }, icon = R.drawable.ic_trash_2)
        }
    }
}

/** The colors the person picked. Holding one offers to remove it. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun YourColors(kind: StrokeKind, tools: Tools, onPick: () -> Unit) {
    val palette = tools.palette(kind)
    val current = tools.current(kind)
    var held by remember { mutableStateOf<Int?>(null) }
    Caption(tr("Your colors"))
    FlowRow {
        for (color in palette.colors) {
            ColorDot(color, color == current.color, Modifier.width(38.dp), onHold = { held = color }) {
                held = null
                tools.change(kind, current.copy(color = color))
            }
        }
        if (!palette.isFull) Box(
            Modifier.size(38.dp, 48.dp).clip(NotesShapes.button).clickable(role = Role.Button, onClick = onPick).semantics { contentDescription = tr("Add a color") },
            contentAlignment = Alignment.Center,
        ) {
            val line = colors.ink3
            Canvas(Modifier.size(24.dp)) {
                drawCircle(line, size.width / 2 - 1.dp.toPx(), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))))
            }
            Icon(R.drawable.ic_plus, tint = line, size = 14.dp)
        }
    }
    held?.takeIf { it in palette.colors }?.let { color ->
        Button(tr("Remove {0}", codeOf(color)), {
            tools.keep(kind, palette - color)
            held = null
        }, icon = R.drawable.ic_trash_2)
    }
}

/** Picks any color: from a wheel, by its code, or off the page. */
@Composable
private fun ColorPage(kind: StrokeKind, start: Int, tools: Tools, onDropper: () -> Unit, onBack: () -> Unit) {
    var now by remember { mutableStateOf(Hsv.of(if (start == StrokeRow.AUTO) 0xFF4D7EA8.toInt() else start)) }
    var code by remember { mutableStateOf(codeOf(now.argb())) }
    fun turn(to: Hsv) {
        now = to
        code = codeOf(to.argb())
    }
    fun take(color: Int, keep: Boolean) {
        val fit = if (kind == StrokeKind.Highlighter) (color and 0xFFFFFF) or SEE_THROUGH else color
        if (keep) tools.keep(kind, tools.palette(kind) + fit)
        tools.change(kind, tools.current(kind).copy(color = fit))
        onBack()
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(R.drawable.ic_arrow_left, tr("Back"), onBack)
        Txt(tr("Your color"), Modifier.weight(1f), NotesType.bodyStrong)
        IconButton(R.drawable.ic_pipette, tr("Take a color from the page"), onDropper)
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Wheel(now, ::turn) }
    Caption(tr("Brightness"))
    Slider(tr("Brightness"), now.value) { turn(now.copy(value = it)) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(tr("Code"), code, "#4D7EA8") { text ->
                code = text.take(9)
                colorOf(text)?.let { now = Hsv.of(it) }
            }
        }
        Box(Modifier.size(48.dp).background(Color(now.argb()), NotesShapes.button).border(1.dp, colors.line, NotesShapes.button))
    }
    // The fixed one is dark on light paper and light on dark, and a picked one is not.
    if (kind == StrokeKind.Pen && vanishes(now.argb())) {
        Txt(tr("This cannot be seen on every paper."), style = NotesType.caption, color = colors.ink3, maxLines = 2)
        Button(tr("Use black or white"), { take(StrokeRow.AUTO, keep = false) })
    }
    WideButton(tr("Add color"), { take(now.argb(), keep = true) }, enabled = colorOf(code) != null)
}

/** All hues around and all strengths from the middle outwards. */
@Composable
internal fun Wheel(color: Hsv, onChange: (Hsv) -> Unit) {
    val now by rememberUpdatedState(color)
    val change by rememberUpdatedState(onChange)
    Canvas(
        Modifier.size(200.dp).semantics {
            contentDescription = tr("Color wheel")
            stateDescription = codeOf(color.argb())
        }.pointerInput(Unit) {
            fun to(at: Offset) {
                val x = at.x - size.width / 2f
                val y = at.y - size.height / 2f
                change(now.copy(hue = (atan2(y, x) * 180 / PI.toFloat()).mod(360f), saturation = (hypot(x, y) / (size.width / 2f)).coerceAtMost(1f)))
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                to(down.position)
                drag(down.id) {
                    it.consume()
                    to(it.position)
                }
            }
        },
    ) {
        val far = size.width / 2
        drawCircle(Brush.sweepGradient(List(13) { Color(Hsv(it * 30f % 360, 1f, 1f).argb()) }), far)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), radius = far), far)
        drawCircle(Color.Black.copy(alpha = 1 - color.value), far)
        val turn = color.hue * PI.toFloat() / 180
        val at = center + Offset(cos(turn), sin(turn)) * (color.saturation * (far - 8.dp.toPx()))
        drawCircle(Color.White, 10.dp.toPx(), at)
        drawCircle(Color(color.argb()), 8.dp.toPx(), at)
        drawCircle(Color.Black.copy(alpha = 0.4f), 10.dp.toPx(), at, style = Stroke(1.dp.toPx()))
    }
}

private val colorNames get() = mapOf(
    StrokeRow.AUTO to tr("Black or white"), 0x0088FF to tr("Blue"), 0xFF383C to tr("Red"), 0x34C759 to tr("Green"),
    0xFF8D28 to tr("Orange"), 0x6D5BFF to tr("Violet"), 0xFF2D55 to tr("Pink"), 0xFFD60A to tr("Yellow"),
)

/** What a color is called, or its code when it has no name here. */
internal fun nameOf(color: Int) = if (color == StrokeRow.AUTO) tr("Black or white") else colorNames[color and 0xFFFFFF]?.takeIf { color and 0xFFFFFF != 0 } ?: codeOf(color)

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun ColorDot(color: Int, on: Boolean, modifier: Modifier = Modifier, onHold: (() -> Unit)? = null, onClick: () -> Unit) = Box(
    modifier.height(48.dp).clip(NotesShapes.button)
        .combinedClickable(role = Role.RadioButton, onLongClickLabel = if (onHold != null) tr("Remove") else null, onLongClick = onHold, onClick = onClick)
        .semantics {
            contentDescription = nameOf(color)
            selected = on
        },
    contentAlignment = Alignment.Center,
) {
    if (on) Box(Modifier.size(32.dp).border(1.5.dp, colors.ink2, CircleShape))
    Box(Modifier.size(24.dp).background(color.shown(), CircleShape))
}

/** What the eraser can be told to leave, and how far it reaches in dp. */
val eraserSizes = listOf(5f, 9f, 16f)

@Composable
internal fun EraserMenu(tools: Tools, onClearPage: () -> Unit, onClose: () -> Unit) {
    val choices = tools.choices
    ToolTray {
        Caption(tr("Erases"))
        Choices(listOf(false, true), choices.erasesParts, { choices.erasesParts = it }) { Txt(if (it) tr("What it touches") else tr("Whole strokes"), style = NotesType.caption) }
        if (choices.erasesParts) Toggle(tr("Precision"), choices.eraserPrecision) { choices.eraserPrecision = it }
        Caption(tr("Size"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((size, name) in eraserSizes zip listOf(tr("Small"), tr("Medium"), tr("Large"))) {
                Pick(tr("{0} eraser", name), choices.eraserSize == size, Modifier.weight(1f), { choices.eraserSize = size }) {
                    Box(Modifier.size((2 * size).dp).border(1.5.dp, colors.ink2, CircleShape))
                }
            }
        }
        Toggle(tr("Only highlighter"), choices.onlyHighlighter) {
            choices.onlyHighlighter = it
            if (it) choices.eraserOnlyTape = false
        }
        Toggle(tr("Only tape"), choices.eraserOnlyTape) {
            choices.eraserOnlyTape = it
            if (it) choices.onlyHighlighter = false
        }
        Toggle(tr("Auto-deselect"), choices.eraserAutoDeselect) { choices.eraserAutoDeselect = it }
        Row(
            Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button).background(colors.surface)
                .border(1.dp, colors.red, NotesShapes.button)
                .clickable(role = Role.Button) {
                    onClearPage()
                    onClose()
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(R.drawable.ic_trash_2, tint = colors.red, size = 16.dp)
            Txt(tr("Clear page"), color = colors.red)
        }
    }
}

/** The eraser on the toolbar. A second tap opens its menu. A small badge says when only highlighter or tape is erased. */
@Composable
internal fun EraserTool(tools: Tools, onPick: (Tool) -> Unit, onClearPage: () -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    var quick by remember { mutableStateOf(false) }
    val on = tools.tool == Tool.Eraser
    val choices = tools.choices
    val badge = when {
        choices.onlyHighlighter -> R.drawable.ic_highlighter to tr("Only highlighter")
        choices.eraserOnlyTape -> R.drawable.ic_bandage to tr("Only tape")
        else -> null
    }
    Box(if (badge != null) Modifier.semantics { stateDescription = badge.second } else Modifier) {
        ToolButton(tr("Eraser"), R.drawable.ic_eraser, on, onLongClick = {
            if (!on) onPick(Tool.Eraser)
            quick = true
        }) { if (on) open = true else onPick(Tool.Eraser) }
        if (badge != null) Icon(badge.first, size = 12.dp, modifier = Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp).size(12.dp))
    }
    if (quick) EraserFlyout(tools) { quick = false }
    if (open) Popup(towardsPage(), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        EraserMenu(tools, onClearPage) { open = false }
    }
}

@Composable
internal fun LassoMenu(tools: Tools) {
    val choices = tools.choices
    ToolTray {
        Caption(tr("Selection"))
        Choices(listOf(false, true), choices.lassoRectangular, { choices.lassoRectangular = it }) {
            Txt(if (it) tr("Rectangle") else tr("Freehand"), style = NotesType.caption)
        }
        Caption(tr("Include"))
        Toggle(tr("Handwriting"), choices.lassoInk) { choices.lassoInk = it }
        Toggle(tr("Images"), choices.lassoImages) { choices.lassoImages = it }
        Toggle(tr("Text boxes"), choices.lassoText) { choices.lassoText = it }
        Toggle(tr("Notes & tape"), choices.lassoExtras) { choices.lassoExtras = it }
    }
}

/** The lasso on the toolbar. A second tap opens its menu for selection shape and filters. */
@Composable
internal fun LassoTool(tools: Tools, onPick: (Tool) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    val on = tools.tool == Tool.Lasso
    var quick by remember { mutableStateOf(false) }
    ToolButton(tr("Lasso"), R.drawable.ic_lasso, on, onLongClick = {
        if (!on) onPick(Tool.Lasso)
        quick = true
    }) { if (on) open = true else onPick(Tool.Lasso) }
    if (quick) LassoFlyout(tools) { quick = false }
    if (open) Popup(towardsPage(), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        LassoMenu(tools)
    }
}

/** The few things that are changed most, in a strip beside the button that was held. The rest is a second tap away. */
@Composable
internal fun Flyout(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    Popup(towardsPage(), onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier.padding(8.dp).tray().width(276.dp).clip(NotesShapes.control).background(colors.surface).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content,
        )
    }

/** The pens, four colors and the thickness, for a pen or the highlighter. */
@Composable
internal fun PenFlyout(kind: StrokeKind, tools: Tools, onMore: () -> Unit, onClose: () -> Unit) = Flyout(onClose) {
    val current = tools.current(kind)
    Pens(kind, tools, 76.dp)
    Row(verticalAlignment = Alignment.CenterVertically) {
        val shown = (listOf(current.color) + tools.palette(kind).colors + if (kind == StrokeKind.Pen) penColors else highlighterColors).distinct().take(4)
        for (color in shown) ColorDot(color, color == current.color, Modifier.weight(1f)) { tools.change(kind, current.copy(color = color)) }
        IconButton(R.drawable.ic_ellipsis, tr("More"), onMore)
    }
    Thickness(kind, tools)
}

/** How far the eraser reaches, and whether it takes whole strokes. */
@Composable
internal fun EraserFlyout(tools: Tools, onClose: () -> Unit) = Flyout(onClose) {
    val choices = tools.choices
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        for ((size, name) in eraserSizes zip listOf(tr("Small"), tr("Medium"), tr("Large"))) {
            Pick(tr("{0} eraser", name), choices.eraserSize == size, Modifier.width(56.dp), { choices.eraserSize = size }) {
                Box(Modifier.size((2 * size).dp).border(1.5.dp, colors.ink2, CircleShape))
            }
        }
    }
    Choices(listOf(false, true), choices.erasesParts, { choices.erasesParts = it }) { Txt(if (it) tr("What it touches") else tr("Whole strokes"), style = NotesType.caption) }
    val mode = when {
        choices.onlyHighlighter -> 1
        choices.eraserOnlyTape -> 2
        else -> 0
    }
    Choices(listOf(0, 1, 2), mode, { picked ->
        choices.onlyHighlighter = picked == 1
        choices.eraserOnlyTape = picked == 2
    }) { which ->
        Txt(
            when (which) {
                1 -> tr("Only highlighter")
                2 -> tr("Only tape")
                else -> tr("All")
            },
            style = NotesType.caption,
        )
    }
}

/** Freehand or rectangle. */
@Composable
internal fun LassoFlyout(tools: Tools, onClose: () -> Unit) = Flyout(onClose) {
    val choices = tools.choices
    Choices(listOf(false, true), choices.lassoRectangular, { choices.lassoRectangular = it }) {
        Txt(if (it) tr("Rectangle") else tr("Freehand"), style = NotesType.caption)
    }
}
