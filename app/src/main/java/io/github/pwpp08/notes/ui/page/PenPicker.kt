package io.github.pwpp08.notes.ui.page

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.ui.HoverTip
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesColors
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/*
 * The pieces a pen is chosen with. They know nothing of [Tools] or of a page, so that whatever
 * else draws can use them: give them what is chosen, and they say what was picked.
 */

/** The pens there are drawings of. */
enum class PenArt {
    Ballpoint, Fountain, Brush, Pencil, Highlighter;

    companion object {
        /** Dashes and dots come out of the ordinary pen. */
        fun of(look: Look?) = when (look) {
            null, Look.Dashed, Look.Dotted -> Ballpoint
            Look.Fountain -> Fountain
            Look.Brush -> Brush
            Look.Pencil -> Pencil
        }
    }
}

/** A pen in a [PenRow]. [label] is read aloud, [size] in millimeters is how thick its little line is. */
data class DrawnPen(val art: PenArt, val label: String, val color: Color, val size: Float)

/** Pens standing behind an edge, the chosen one pulled out with a line from its tip. */
@Composable
internal fun PenRow(pens: List<DrawnPen>, chosen: Int, modifier: Modifier = Modifier, high: Dp = 96.dp, onChoose: (Int) -> Unit) = Column(modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().height(high).clipToBounds(), horizontalArrangement = Arrangement.SpaceEvenly) {
        pens.forEachIndexed { i, pen ->
            val on = i == chosen
            val down by animateDpAsState(if (on) 10.dp else 30.dp)
            HoverTip(pen.label, Modifier.weight(1f)) {
                Box(
                    Modifier.fillMaxSize()
                        // No ripple: the pen that comes up is the answer.
                        .clickable(remember { MutableInteractionSource() }, null, role = Role.RadioButton) { onChoose(i) }
                        .semantics {
                            contentDescription = pen.label
                            selected = on
                        },
                ) {
                    val look = colors
                    Canvas(Modifier.fillMaxSize()) {
                        translate(top = down.toPx()) { pen(pen.art, pen.color, look) }
                        if (on) line(pen.color, pen.size, down.toPx())
                    }
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
}

/** Only the tip of a pen, for where there is little room. */
@Composable
internal fun PenTip(art: PenArt, color: Color, modifier: Modifier = Modifier) {
    val look = colors
    Canvas(modifier.clipToBounds()) { scale(0.72f, Offset(size.width / 2, 0f)) { pen(art, color, look) } }
}

/** What the chosen pen writes: a small wave that starts at its tip. */
private fun DrawScope.line(color: Color, millimeters: Float, top: Float) {
    val dp = 1.dp.toPx()
    val x = size.width / 2 + 3 * dp
    val y = top - 1 * dp
    val path = Path().apply {
        moveTo(x, y)
        cubicTo(x + 8 * dp, y - 11 * dp, x + 17 * dp, y - 7 * dp, x + 11 * dp, y + 1 * dp)
        cubicTo(x + 7 * dp, y + 8 * dp, x + 17 * dp, y + 9 * dp, x + 22 * dp, y + 2 * dp)
    }
    drawPath(path, color, style = Stroke((1 + millimeters).coerceIn(1.2f, 5f) * dp, cap = StrokeCap.Round))
}

private val wood = Color(0xFFE9C79B)
private val shade = Color.Black.copy(alpha = 0.12f)

/** One pen with its tip up, in the middle and from the top down to wherever the drawing ends. */
private fun DrawScope.pen(art: PenArt, color: Color, look: NotesColors) {
    val dp = 1.dp.toPx()
    val middle = size.width / 2
    val end = size.height / dp + 10
    val barrel = look.key
    val metal = lerp(look.key, look.ink3, 0.35f)

    fun at(x: Float, y: Float) = Offset(middle + x * dp, y * dp)
    fun shape(fill: Color, draw: Path.() -> Unit) = drawPath(Path().apply(draw).apply { close() }, fill)
    fun Path.from(x: Float, y: Float) = moveTo(middle + x * dp, y * dp)
    fun Path.to(x: Float, y: Float) = lineTo(middle + x * dp, y * dp)
    fun Path.bend(x1: Float, y1: Float, x: Float, y: Float) = quadraticTo(middle + x1 * dp, y1 * dp, middle + x * dp, y * dp)
    fun block(fill: Color, half: Float, from: Float, to: Float) = drawRect(fill, at(-half, from), Size(2 * half * dp, (to - from) * dp))

    /** A round piece: flat, with one darker side. */
    fun tube(fill: Color, half: Float, from: Float, to: Float) {
        block(fill, half, from, to)
        drawRect(shade, at(half * 0.4f, from), Size(half * 0.6f * dp, (to - from) * dp))
    }

    when (art) {
        PenArt.Ballpoint -> {
            drawCircle(color, 1.8f * dp, at(0f, 2f))
            shape(metal) { from(-1.5f, 3f); to(1.5f, 3f); to(3f, 10f); to(-3f, 10f) }
            shape(barrel) { from(-3f, 10f); to(3f, 10f); to(9f, 30f); to(-9f, 30f) }
            shape(shade) { from(1.2f, 10f); to(3f, 10f); to(9f, 30f); to(3.6f, 30f) }
            tube(color, 9f, 30f, 42f)
            tube(barrel, 9f, 42f, end)
        }
        PenArt.Fountain -> {
            shape(metal) { from(0f, 0f); bend(3f, 12f, 8f, 20f); bend(8f, 27f, 5.5f, 33f); to(-5.5f, 33f); bend(-8f, 27f, -8f, 20f); bend(-3f, 12f, 0f, 0f) }
            shape(shade) { from(0f, 0f); bend(3f, 12f, 8f, 20f); bend(8f, 27f, 5.5f, 33f); to(2.5f, 33f); bend(4f, 20f, 0f, 0f) }
            drawLine(look.surface, at(0f, 3f), at(0f, 19f), 1 * dp)
            drawCircle(look.surface, 1.9f * dp, at(0f, 20f))
            tube(color, 8f, 33f, 39f)
            tube(look.ink2, 9f, 39f, end)
        }
        PenArt.Brush -> {
            shape(color) { from(1f, 0f); bend(3f, 8f, 6f, 15f); bend(8f, 22f, 6f, 29f); to(-6f, 29f); bend(-8.5f, 21f, -4.5f, 14f); bend(-1f, 8f, 1f, 0f) }
            tube(metal, 6.5f, 28f, 43f)
            block(shade, 6.5f, 32f, 33.2f)
            block(shade, 6.5f, 37f, 38.2f)
            shape(wood) { from(-6.5f, 43f); to(6.5f, 43f); bend(9f, 52f, 8f, end); to(-8f, end); bend(-9f, 52f, -6.5f, 43f) }
            shape(shade) { from(2.6f, 43f); to(6.5f, 43f); bend(9f, 52f, 8f, end); to(3.4f, end) }
        }
        PenArt.Pencil -> {
            shape(wood) { from(0f, 0f); to(9f, 31f); to(-9f, 31f) }
            shape(shade) { from(0f, 0f); to(9f, 31f); to(3.6f, 31f) }
            shape(color) { from(0f, 0f); to(2.9f, 10f); bend(0f, 12f, -2.9f, 10f) }
            // Where the sharpener met the three sides that can be seen.
            shape(color) {
                from(-9f, 31f); bend(-6.3f, 26f, -3.6f, 31f); bend(0f, 26f, 3.6f, 31f); bend(6.3f, 26f, 9f, 31f)
                to(9f, end); to(-9f, end)
            }
            drawRect(Color.White.copy(alpha = 0.25f), at(-3.6f, 30.5f), Size(7.2f * dp, end * dp))
            drawRect(shade, at(3.6f, 30.5f), Size(5.4f * dp, end * dp))
        }
        PenArt.Highlighter -> {
            shape(color) { from(-4.5f, 8f); to(4.5f, 1f); to(5f, 17f); to(-5f, 17f) }
            shape(barrel) { from(-5.5f, 16f); to(5.5f, 16f); to(7f, 26f); to(11f, 33f); to(-11f, 33f); to(-7f, 26f) }
            shape(shade) { from(2.2f, 16f); to(5.5f, 16f); to(7f, 26f); to(11f, 33f); to(4.4f, 33f); to(2.8f, 26f) }
            tube(color, 11f, 33f, 54f)
            tube(barrel, 11f, 54f, end)
        }
    }
}

/**
 * How thick a pen is, in millimeters: dragged or tapped it goes from dot to dot, minus and plus
 * take smaller steps.
 */
@Composable
internal fun ThicknessSlider(size: Float, stops: Stops, modifier: Modifier = Modifier, onChange: (Float) -> Unit) = Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    val now by rememberUpdatedState(onChange)
    val knob = 40.dp
    val place = stops.placeOf(size)
    IconButton(R.drawable.ic_minus, tr("Thinner"), { onChange(stops.step(size, thicker = false)) })
    BoxWithConstraints(
        Modifier.weight(1f).height(48.dp)
            .semantics {
                contentDescription = tr("Thickness")
                stateDescription = "${millimeters(size)} mm"
                progressBarRangeInfo = ProgressBarRangeInfo(place, 0f..1f, stops.count - 2)
                setProgress { to ->
                    now(stops.at(to))
                    true
                }
            }
            .pointerInput(stops) {
                fun at(x: Float) = stops.at((x - knob.toPx() / 2) / (this.size.width - knob.toPx()))
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Sideways only, so that the menu can still be scrolled from here.
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (drag == null) {
                        if (currentEvent.changes.all { it.changedToUp() && !it.isConsumed }) now(at(down.position.x))
                        return@awaitEachGesture
                    }
                    now(at(drag.position.x))
                    horizontalDrag(drag.id) {
                        it.consume()
                        now(at(it.position.x))
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val dot = colors.ink3.copy(alpha = 0.5f)
        Canvas(Modifier.fillMaxWidth().height(24.dp).background(colors.panel, CircleShape)) {
            val edge = knob.toPx() / 2
            for (i in 0 until stops.count) drawCircle(dot, 2.dp.toPx(), Offset(edge + (this.size.width - 2 * edge) * i / (stops.count - 1), center.y))
        }
        Box(
            Modifier.offset(x = (maxWidth - knob) * place).size(knob).background(colors.surface, CircleShape).border(1.5.dp, colors.ink2, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Txt(millimeters(size), style = NotesType.caption) }
    }
    IconButton(R.drawable.ic_plus, tr("Thicker"), { onChange(stops.step(size, thicker = true)) })
}
