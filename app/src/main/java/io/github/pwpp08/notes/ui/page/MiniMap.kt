package io.github.pwpp08.notes.ui.page

import android.graphics.Bitmap
import android.graphics.Canvas as BitmapCanvas
import android.graphics.Paint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.round
import kotlin.math.roundToInt

/** All ink of a canvas, and the part of it that [image] shows. */
private class Picture(val image: ImageBitmap, val area: Bounds)

/**
 * Where on the canvas the screen is. Shows while moving and fades a moment later, but stays when
 * no ink is in sight, to find the way back. A tap or drag in it moves there.
 */
@Composable
fun MiniMap(editor: PageEditor, view: PageView, modifier: Modifier) {
    var shown by remember(view) { mutableStateOf(false) }
    var held by remember(view) { mutableStateOf<Bounds?>(null) }
    LaunchedEffect(view) {
        fun lost() = view.viewport.seen(view.width, view.height).let { editor.marksIn(it).isEmpty() && editor.itemsIn(it).isEmpty() }
        // By whole pixels, because the page also settles on those when the pen comes down.
        snapshotFlow { view.viewport.run { copy(x = round(x), y = round(y)) } }.drop(1).collectLatest {
            if (editor.marks.isEmpty() && editor.items.isEmpty()) return@collectLatest
            shown = true
            delay(1500)
            snapshotFlow { held }.first { it == null }
            if (lost()) snapshotFlow { editor.version }.first { !lost() }
            shown = false
        }
    }
    val strength by animateFloatAsState(if (shown) 1f else 0f)
    var picture by remember(view) { mutableStateOf<Picture?>(null) }
    val itemColor = colors.thumb.toArgb()
    if (shown) LaunchedEffect(editor.version, itemColor) {
        val marks = editor.marks
        val items = editor.items.map(editor::reachOf)
        picture = withContext(Dispatchers.Default) { pictureOf(marks, items, itemColor) }
    }
    if (strength == 0f && !shown) return

    /** Everything drawn and everything on the screen, with a little room around it. */
    fun region(): Bounds {
        val seen = view.viewport.seen(view.width, view.height)
        val all = picture?.area?.plus(seen) ?: seen
        return all.grown(maxOf(all.right - all.left, all.bottom - all.top) * 0.03f)
    }

    /** The map as if it were a page on a small screen. */
    fun port(region: Bounds, size: Size): Viewport {
        val scale = minOf(size.width / (region.right - region.left), size.height / (region.bottom - region.top))
        return Viewport(scale, size.width / 2 - region.centerX * scale, size.height / 2 - region.centerY * scale)
    }
    val frame = colors.blue
    Canvas(
        modifier.graphicsLayer { alpha = strength }.tray().clip(NotesShapes.control).background(colors.canvas).size(208.dp, 136.dp)
            .semantics { contentDescription = tr("Map") }
            .pointerInput(view) {
                awaitEachGesture {
                    var at = awaitFirstDown()
                    // The map keeps still under the finger, however far the view goes.
                    val region = region()
                    held = region
                    val port = port(region, Size(size.width.toFloat(), size.height.toFloat()))
                    try {
                        while (at.pressed) {
                            view.centerOn(port.toPageX(at.position.x), port.toPageY(at.position.y))
                            at.consume()
                            at = awaitPointerEvent().changes.find { it.id == at.id } ?: break
                        }
                    } finally {
                        held = null
                    }
                }
            },
    ) {
        val port = port(held ?: region(), size)
        picture?.let {
            val on = port.toScreen(it.area)
            drawImage(
                it.image,
                dstOffset = IntOffset(on.left.roundToInt(), on.top.roundToInt()),
                dstSize = IntSize((on.right - on.left).roundToInt().coerceAtLeast(1), (on.bottom - on.top).roundToInt().coerceAtLeast(1)),
            )
        }
        val seen = port.toScreen(view.viewport.seen(view.width, view.height))
        // Never smaller than can be seen, when zoomed far in.
        val wide = maxOf(seen.right - seen.left, 8.dp.toPx())
        val high = maxOf(seen.bottom - seen.top, 6.dp.toPx())
        val corner = Offset(seen.centerX - wide / 2, seen.centerY - high / 2)
        val rounded = CornerRadius(2.dp.toPx())
        drawRoundRect(frame, corner, Size(wide, high), rounded, alpha = 0.12f)
        drawRoundRect(frame, corner, Size(wide, high), rounded, style = Stroke(1.5.dp.toPx()))
    }
}

private fun pictureOf(marks: List<Mark>, items: List<Bounds>, itemColor: Int): Picture? {
    val all = (marks.mapNotNull { it.reach } + items).reduceOrNull(Bounds::plus) ?: return null
    val span = maxOf(all.right - all.left, all.bottom - all.top).coerceAtLeast(1f)
    val scale = 640f / span
    fun pixels(length: Float) = (length * scale).roundToInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(pixels(all.right - all.left), pixels(all.bottom - all.top), Bitmap.Config.ARGB_8888)
    val canvas = BitmapCanvas(bitmap)
    val port = Viewport(scale, -all.left * scale, -all.top * scale)
    val paint = Paint().apply { color = itemColor }
    for (item in items) port.toScreen(item).let { canvas.drawRect(it.left, it.top, it.right, it.bottom, paint) }
    Sketch().draw(canvas, marks, port, least = 1f)
    return Picture(bitmap.asImageBitmap(), all)
}
