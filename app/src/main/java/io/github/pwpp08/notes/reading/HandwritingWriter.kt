package io.github.pwpp08.notes.reading

import android.content.Context
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.StrokeInput
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.Words
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Leaf
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.Preset
import io.github.pwpp08.notes.ui.page.TEXT_EDGE
import io.github.pwpp08.notes.ui.page.drawForOlder
import java.io.File

/**
 * Writes [text] onto [leaf] at ([x], [baselineY]) using the user's drawn [PersonalTypeface]
 * when available, falling back to clean typed [Words] otherwise. Optionally removes
 * [replaceStrokeIds] in the same undoable step. Returns true if written as handwriting strokes.
 */
fun writeInHandOrTyped(
    context: Context,
    editor: PageEditor,
    leaf: Leaf,
    text: String,
    x: Float,
    baselineY: Float,
    size: Float,
    color: Int,
    thickness: Float = 2.5f,
    replaceStrokeIds: Set<String> = emptySet(),
    onItem: String? = null,
): Boolean {
    val store = TypefaceStore(File(context.filesDir, "personal_typeface.json"))
    val typeface = store.typeface.value
    val polylines = if (typeface.glyphs.isNotEmpty()) {
        typeface.render(text, x, baselineY, size).filter { it.size >= 2 }
    } else emptyList()

    if (polylines.isNotEmpty()) {
        val preset = Preset(color, thickness)
        val marks = polylines.map { pts ->
            val batch = MutableStrokeInputBatch()
            var t = 0L
            for ((px, py) in pts) {
                batch.add(
                    InputToolType.STYLUS,
                    px - leaf.left,
                    py - leaf.top,
                    t,
                    StrokeInput.NO_STROKE_UNIT_LENGTH,
                    StrokeInput.NO_PRESSURE,
                )
                t += 8L
            }
            editor.markOf(batch.toImmutable(), StrokeKind.Pen, preset, leaf.page.id, 0f, 0f, null, note = onItem)
        }
        editor.replaceStrokes(replaceStrokeIds, marks)
        return true
    }

    if (replaceStrokeIds.isNotEmpty()) editor.replaceStrokes(replaceStrokeIds, emptyList())
    val words = Words(text, size, color = color, on = onItem)
    val high = size * 1.3f + 2 * TEXT_EDGE
    val width = size * 0.65f * text.length + size
    val left = x - TEXT_EDGE
    val top = baselineY - size * 0.9f - TEXT_EDGE
    drawForOlder(context, editor, editor.put(words, Bounds(left, top, left + width + 2 * TEXT_EDGE, top + high)))
    return false
}
