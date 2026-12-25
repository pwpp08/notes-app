package io.github.pwpp08.notes.ui.widgets

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.WidgetRow
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Hold
import io.github.pwpp08.notes.ui.page.cropped
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Which edge of the frame is held at [x], [y], its middle, or null for beside it. [reach] is half of a finger. */
internal fun Bounds.holdAt(x: Float, y: Float, reach: Float): Hold? {
    fun side(at: Float, from: Float, to: Float): Int? {
        // In a small frame the middle can still be held.
        val inner = minOf(reach, (to - from) / 3)
        return if (at < from - reach || at > to + reach) null else if (at < from + inner) -1 else if (at > to - inner) 1 else 0
    }
    val sx = side(x, left, right) ?: return null
    val sy = side(y, top, bottom) ?: return null
    return if (sx == 0 && sy == 0) Hold.Middle else Hold.Edge(sx, sy)
}

/** This frame moved by [dx] and [dy], without leaving [all]. */
internal fun Bounds.movedIn(all: Bounds, dx: Float, dy: Float): Bounds {
    val x = dx.coerceIn(all.left - left, all.right - right)
    val y = dy.coerceIn(all.top - top, all.bottom - bottom)
    return Bounds(left + x, top + y, right + x, bottom + y)
}

/** A frame over a widget. What is in it goes on the page as a picture. */
@Composable
internal fun SnapshotFrame(host: WidgetHost, row: WidgetRow) {
    var frame by remember { mutableStateOf<Bounds?>(null) }
    var all by remember { mutableStateOf<Bounds?>(null) }
    var inWindow by remember { mutableStateOf<Offset?>(null) }
    /** The frame itself is gone from the screen for the moment it takes to copy what lies under it. */
    var taking by remember { mutableStateOf(false) }
    val activity = LocalActivity.current
    val latest by rememberUpdatedState(row)
    BackHandler { host.framing = null }

    LaunchedEffect(taking) {
        if (!taking) return@LaunchedEffect
        // Two frames: one draws without it, and the next one means that this was shown.
        repeat(3) { withFrameNanos {} }
        val at = inWindow
        val part = frame
        val picture = if (at != null && part != null) activity?.copyOf(
            Rect((at.x + part.left).roundToInt(), (at.y + part.top).roundToInt(), (at.x + part.right).roundToInt(), (at.y + part.bottom).roundToInt()),
        ) else null
        host.framing = null
        host.onSnapshot(picture, latest)
    }

    val accent = row.color.color()
    Box(
        Modifier.fillMaxSize().onGloballyPositioned {
            val seen = it.boundsInWindow()
            inWindow = Offset(seen.left, seen.top)
            val now = Bounds(0f, 0f, it.size.width.toFloat(), it.size.height.toFloat())
            // Starts anew when the widget changes its size.
            if (now != all && now.right > 0 && now.bottom > 0) {
                all = now
                frame = Bounds(now.right * .1f, now.bottom * .15f, now.right * .9f, now.bottom * .7f)
            }
        }.pointerInput(Unit) {
            var hold: Hold? = null
            var from: Offset? = null
            detectDragGestures(
                onDragStart = { at ->
                    hold = frame?.holdAt(at.x, at.y, 24.dp.toPx())
                    from = at.takeIf { hold == null }
                },
            ) { change, by ->
                change.consume()
                val whole = all ?: return@detectDragGestures
                val now = frame ?: return@detectDragGestures
                val least = 32.dp.toPx()
                val start = from
                frame = when (val held = hold) {
                    is Hold.Edge -> now.cropped(whole, held, by.x, by.y, least)
                    Hold.Middle -> now.movedIn(whole, by.x, by.y)
                    // Beside the frame a new one is drawn.
                    else -> if (start == null) now else drawn(start, change.position, whole, least)
                }
            }
        }.semantics { contentDescription = tr("Frame for the snapshot") },
    ) {
        val part = frame
        if (part != null && !taking) {
            Canvas(Modifier.fillMaxSize()) {
                val shade = Color.Black.copy(alpha = .35f)
                drawRect(shade, Offset.Zero, Size(size.width, part.top))
                drawRect(shade, Offset(0f, part.bottom), Size(size.width, size.height - part.bottom))
                drawRect(shade, Offset(0f, part.top), Size(part.left, part.bottom - part.top))
                drawRect(shade, Offset(part.right, part.top), Size(size.width - part.right, part.bottom - part.top))
                val round = CornerRadius(2.dp.toPx())
                drawRoundRect(accent, Offset(part.left, part.top), Size(part.right - part.left, part.bottom - part.top), round, Stroke(2.dp.toPx()))
                for (x in listOf(part.left, part.right)) for (y in listOf(part.top, part.bottom)) {
                    drawCircle(Color.White, 6.dp.toPx(), Offset(x, y))
                    drawCircle(accent, 6.dp.toPx(), Offset(x, y), style = Stroke(2.dp.toPx()))
                }
            }
            Row(Modifier.align(Alignment.BottomCenter).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(tr("Cancel"), { host.framing = null })
                Button(tr("Put on page"), { taking = true }, icon = R.drawable.ic_image_plus, primary = true)
            }
        }
    }
}

/** The frame between two points, inside [all] and no smaller than [least]. */
internal fun drawn(from: Offset, to: Offset, all: Bounds, least: Float): Bounds {
    val left = minOf(from.x, to.x).coerceIn(all.left, maxOf(all.left, all.right - least))
    val top = minOf(from.y, to.y).coerceIn(all.top, maxOf(all.top, all.bottom - least))
    return Bounds(
        left, top,
        maxOf(from.x, to.x).coerceIn(minOf(left + least, all.right), all.right),
        maxOf(from.y, to.y).coerceIn(minOf(top + least, all.bottom), all.bottom),
    )
}

/**
 * What the screen shows in [part] of the window. Copied from the screen, because a web page and
 * the videos in it are drawn by Android's graphics chip and leave a hole when drawn again.
 */
private suspend fun Activity.copyOf(part: Rect): Bitmap? {
    val view = window?.peekDecorView() ?: return null
    if (!part.intersect(0, 0, view.width, view.height) || part.isEmpty) return null
    val picture = Bitmap.createBitmap(part.width(), part.height(), Bitmap.Config.ARGB_8888)
    val done = suspendCancellableCoroutine { waiting ->
        try {
            PixelCopy.request(window, part, picture, { waiting.resume(it == PixelCopy.SUCCESS) }, Handler(Looper.getMainLooper()))
        } catch (_: IllegalArgumentException) {
            // The window has nothing to copy from, such as while the app is being left.
            waiting.resume(false)
        }
    }
    return picture.takeIf { done }
}
