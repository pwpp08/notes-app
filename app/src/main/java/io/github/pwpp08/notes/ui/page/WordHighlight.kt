package io.github.pwpp08.notes.ui.page

import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.StrokeInput
import androidx.ink.strokes.StrokeInputBatch
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.data.extra
import kotlin.math.hypot

/**
 * Finds the upright box of the handwritten or typed word under ([pageX], [pageY]) on [pageId],
 * so tapping a word with the highlighter snaps a clean highlight strip behind it.
 */
fun wordBoxAt(
    pageId: String,
    pageX: Float,
    pageY: Float,
    marks: List<Mark>,
    items: List<PlacedItem>,
    boundsOf: (PlacedItem) -> Bounds,
): Bounds? {
    // 1. Typed text box under the tap.
    val textItem = items.lastOrNull { item ->
        item.pageId == pageId && item.extra is Words && boundsOf(item).contains(pageX, pageY)
    }
    if (textItem != null) {
        val b = boundsOf(textItem)
        val half = 13f.coerceAtMost((b.bottom - b.top) / 2f).coerceAtLeast(8f)
        val cy = pageY.coerceIn(b.top + half, (b.bottom - half).coerceAtLeast(b.top + half))
        return Bounds(b.left, cy - half, b.right, cy + half)
    }

    // 2. Nearby handwritten pen strokes clustered into words via ReflowPlan.
    val nearby = marks.mapNotNull { m ->
        val b = m.bounds ?: return@mapNotNull null
        if (m.row.pageId == pageId && m.row.kind == StrokeKind.Pen && b.bottom >= pageY - 140f && b.top <= pageY + 140f) {
            ReflowStroke(m.row.id, b)
        } else null
    }
    if (nearby.isEmpty()) return null
    val words = ReflowPlan.of(nearby).words
    val exact = words.firstOrNull { it.bounds.grown(10f).contains(pageX, pageY) }?.bounds
    if (exact != null) return exact
    return words.minByOrNull { w ->
        val cx = pageX.coerceIn(w.bounds.left, w.bounds.right)
        val cy = pageY.coerceIn(w.bounds.top, w.bounds.bottom)
        hypot(pageX - cx, pageY - cy)
    }?.bounds?.takeIf { w ->
        val cx = pageX.coerceIn(w.left, w.right)
        val cy = pageY.coerceIn(w.top, w.bottom)
        hypot(pageX - cx, pageY - cy) <= 18f
    }
}

/** Builds a straight horizontal highlighter stroke covering [box] in [leaf]-local coordinates. */
fun wordHighlightInputs(leaf: Leaf, box: Bounds): StrokeInputBatch {
    val x1 = (box.left - 4f) - leaf.left
    val x2 = (box.right + 4f) - leaf.left
    val y = box.centerY - leaf.top
    val out = MutableStrokeInputBatch()
    out.add(InputToolType.STYLUS, x1, y, 0L, StrokeInput.NO_STROKE_UNIT_LENGTH, StrokeInput.NO_PRESSURE)
    out.add(InputToolType.STYLUS, (x1 + x2) / 2f, y, 16L, StrokeInput.NO_STROKE_UNIT_LENGTH, StrokeInput.NO_PRESSURE)
    out.add(InputToolType.STYLUS, x2, y, 32L, StrokeInput.NO_STROKE_UNIT_LENGTH, StrokeInput.NO_PRESSURE)
    return out.toImmutable()
}
