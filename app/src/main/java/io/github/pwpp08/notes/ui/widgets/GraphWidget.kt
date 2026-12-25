package io.github.pwpp08.notes.ui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.DocWidgets
import io.github.pwpp08.notes.data.WidgetRow
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

private const val MOST = 6

/** What the graph shows: the middle, and how many dp make one unit. */
private data class Sight(val x: Double = 0.0, val y: Double = 0.0, val unit: Double = 28.0)

/** Our own small graphing calculator. Desmos asks a monthly fee once an app has other users. */
@Composable
fun GraphWidget(widgets: DocWidgets, row: WidgetRow) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val lines = row.formulas?.split('\n').orEmpty()
    // There is always an empty line to type the next one in.
    val fields = if (lines.size < MOST && lines.lastOrNull() != "") lines + "" else lines
    val inks = listOf(colors.orange, colors.blue, colors.green, colors.red, colors.violet, colors.ink)
    val read = fields.map { text -> remember(text) { Formula.read(text) } }

    fun put(all: List<String>) = widgets.change(row.id) { it.copy(formulas = all.dropLastWhile { line -> line.isEmpty() }.joinToString("\n").ifEmpty { null }) }

    @Composable
    fun Formulas(modifier: Modifier) = Column(modifier.verticalScroll(rememberScrollState())) {
        val focus = LocalFocusManager.current
        fields.forEachIndexed { i, text ->
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(horizontal = 10.dp).size(12.dp).background(if (text.isBlank()) colors.key else inks[i], CircleShape))
                BasicTextField(
                    text, { new -> put(fields.toMutableList().also { it[i] = new.replace("\n", "") }) },
                    Modifier.weight(1f).semantics { contentDescription = tr("Formula {0}", i + 1) },
                    singleLine = true,
                    textStyle = NotesType.body.copy(color = if (text.isBlank() || read[i] != null) colors.ink else colors.red),
                    cursorBrush = SolidColor(colors.blue),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    decorationBox = { input ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (text.isEmpty()) Txt(if (i == 0) "y = sin(x)" else tr("Add another"), color = colors.ink3)
                            input()
                        }
                    },
                )
                if (text.isNotEmpty()) IconButton(
                    R.drawable.ic_x, tr("Remove formula {0}", i + 1),
                    { put(fields.filterIndexed { at, _ -> at != i }) }, tint = colors.ink3, iconSize = 16.dp,
                )
            }
        }
    }

    val curves = read.mapIndexedNotNull { i, f -> f?.let { it to inks[i] } }
    val (width, height) = maxWidth to maxHeight
    if (width > 400.dp) Row {
        Formulas(Modifier.width(width * .4f).fillMaxHeight())
        Box(Modifier.width(1.dp).fillMaxHeight().background(colors.line))
        Graph(curves, Modifier.weight(1f).fillMaxHeight())
    } else Column {
        Formulas(Modifier.fillMaxWidth().height(minOf(height * .4f, 48.dp * fields.size)))
        Box(Modifier.height(1.dp).fillMaxWidth().background(colors.line))
        Graph(curves, Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable
private fun Graph(curves: List<Pair<(Double) -> Double, Color>>, modifier: Modifier) = Box(modifier.clipToBounds()) {
    var sight by remember { mutableStateOf(Sight()) }
    val measurer = rememberTextMeasurer()
    val text = NotesType.caption.copy(color = colors.ink3, fontSize = NotesType.caption.fontSize * .8f)
    val thin = colors.line.copy(alpha = .5f)
    val grid = colors.line
    val axis = colors.ink3
    Canvas(
        Modifier.fillMaxSize().semantics { contentDescription = tr("Graph") }.pointerInput(Unit) {
            detectTransformGestures { middle, pan, zoom, _ ->
                val old = sight.unit * density
                val unit = (sight.unit * zoom).coerceIn(1e-4, 1e6)
                val new = unit * density
                // The point between the fingers stays between them.
                val px = middle.x - size.width / 2.0
                val py = middle.y - size.height / 2.0
                sight = Sight(sight.x + (px - pan.x) / old - px / new, sight.y - (py - pan.y) / old + py / new, unit)
            }
        },
    ) {
        paper(sight, thin, grid, axis, measurer, text)
        for ((f, color) in curves) curve(sight, f, color)
    }
    IconButton(R.drawable.ic_house, tr("Back to the middle"), { sight = Sight() }, Modifier.align(Alignment.TopEnd), tint = colors.ink3, iconSize = 18.dp)
}

private fun DrawScope.paper(sight: Sight, thin: Color, grid: Color, axis: Color, measurer: TextMeasurer, style: TextStyle) {
    val unit = sight.unit * density
    // Lines at 1, 2 or 5 times a power of ten, about 50dp apart.
    val rough = 50 * density / unit
    val ten = 10.0.pow(floor(log10(rough)))
    val step = ten * when {
        rough / ten < 1.5 -> 1
        rough / ten < 3.5 -> 2
        rough / ten < 7.5 -> 5
        else -> 10
    }
    val x0 = size.width / 2 - (sight.x * unit).toFloat()
    val y0 = size.height / 2 + (sight.y * unit).toFloat()
    fun lines(length: Float, zero: Float, by: Double, draw: (Long, Float) -> Unit) {
        val gap = by * unit
        for (n in ceil(-zero / gap).toLong()..floor((length - zero) / gap).toLong()) draw(n, (zero + n * gap).toFloat())
    }
    lines(size.width, x0, step / 5) { _, at -> drawLine(thin, Offset(at, 0f), Offset(at, size.height)) }
    lines(size.height, y0, step / 5) { _, at -> drawLine(thin, Offset(0f, at), Offset(size.width, at)) }
    fun label(n: Long, sign: Int) = measurer.measure(
        BigDecimal(n * step * sign).round(MathContext(6)).stripTrailingZeros().let { if (abs(it.scale()) > 6) it.toString() else it.toPlainString() }, style,
    )
    lines(size.width, x0, step) { n, at ->
        drawLine(if (n == 0L) axis else grid, Offset(at, 0f), Offset(at, size.height), 1.dp.toPx())
        if (n != 0L) label(n, 1).let {
            drawText(it, topLeft = Offset(at - it.size.width / 2, (y0 + 3.dp.toPx()).coerceIn(0f, size.height - it.size.height)))
        }
    }
    lines(size.height, y0, step) { n, at ->
        drawLine(if (n == 0L) axis else grid, Offset(0f, at), Offset(size.width, at), 1.dp.toPx())
        if (n != 0L) label(n, -1).let {
            drawText(it, topLeft = Offset((x0 - it.size.width - 4.dp.toPx()).coerceIn(2f, size.width - it.size.width), at - it.size.height / 2))
        }
    }
}

private fun DrawScope.curve(sight: Sight, f: (Double) -> Double, color: Color) {
    val unit = sight.unit * density
    val path = Path()
    var pen = false
    var last = 0f
    for (px in 0..size.width.toInt()) {
        val value = f(sight.x + (px - size.width / 2) / unit)
        val y = (size.height / 2 - (value - sight.y) * unit).coerceIn(-1e6, 1e6).toFloat()
        // A jump from far above to far below is a gap, as in tan(x) and 1/x.
        val jump = pen && (last < 0 && y > size.height || last > size.height && y < 0)
        pen = if (!value.isFinite()) false else {
            if (!pen || jump) path.moveTo(px.toFloat(), y) else path.lineTo(px.toFloat(), y)
            true
        }
        last = y
    }
    drawPath(path, color, style = Stroke(2.dp.toPx()))
}
