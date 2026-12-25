package io.github.pwpp08.notes.ui.page

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import androidx.core.graphics.withTranslation
import io.github.pwpp08.notes.data.Words

/** Room between the edge of a text box and its letters, in page units. */
const val TEXT_EDGE = 6f

/**
 * Draws what was typed on a page. The lines are broken in the measure of the page and the canvas
 * is scaled, so they break at the same word at every zoom, on every tablet and in a PDF.
 */
class TextPainter(private val font: Typeface?) {
    private data class Shape(val text: String, val size: Float, val bold: Boolean, val width: Int)

    private val laid = LruCache<Shape, StaticLayout>(32)

    private fun layout(words: Words, width: Float): StaticLayout {
        val key = Shape(words.text, words.size, words.bold, (width - 2 * TEXT_EDGE).toInt().coerceAtLeast(1))
        laid[key]?.let { return it }
        return StaticLayout.Builder.obtain(words.text, 0, words.text.length, paint(words), key.width)
            .setIncludePad(false).setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .build().also { laid.put(key, it) }
    }

    /** Letters as wide at every scale as they are here. */
    private fun paint(words: Words) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
        typeface = font
        textSize = words.size
        hinting = Paint.HINTING_OFF
        fontVariationSettings = "'wght' ${if (words.bold) BOLD else PLAIN}"
    }

    /** How high a box of this [width] has to be. */
    fun heightOf(words: Words, width: Float) = layout(words, width).height + 2 * TEXT_EDGE

    /** How wide a box has to be so that no line is broken. */
    fun widthOf(words: Words): Float = kotlin.math.ceil(words.text.split('\n').maxOf { Layout.getDesiredWidth(it, paint(words)) }) + 2 * TEXT_EDGE + 1

    /** Into [box], in the pixels of a canvas that may already be turned, for one that is [width] page units wide. */
    fun draw(canvas: Canvas, words: Words, box: Bounds, width: Float, color: Int) {
        val layout = layout(words, width)
        val by = (box.right - box.left) / width
        canvas.withTranslation(box.left, box.top) {
            scale(by, by)
            translate(TEXT_EDGE, TEXT_EDGE)
            layout.paint.color = color
            layout.draw(this)
        }
    }

    companion object {
        const val PLAIN = 400
        const val BOLD = 700
    }
}
