package io.github.pwpp08.notes.style

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.graphics.withClip
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.sin

/** The two colors a cover is made of: a strong one and a pale one that goes with it. */
enum class CoverColor(val key: String, private val said: String, val strong: Int, val soft: Int) {
    Blue("blue", english("Blue"), 0xFF1D4FC4.toInt(), 0xFFECE6E4.toInt()),
    Sky("sky", english("Sky"), 0xFF2A7FB8.toInt(), 0xFFDCE6F2.toInt()),
    Purple("purple", english("Purple"), 0xFF4B2E83.toInt(), 0xFFEBD5E0.toInt()),
    Rose("rose", english("Rose"), 0xFFC83B64.toInt(), 0xFFF6DDD9.toInt()),
    Red("red", english("Red"), 0xFFD13A4A.toInt(), 0xFFF9E0DC.toInt()),
    Orange("orange", english("Orange"), 0xFFC96A14.toInt(), 0xFFF9E3C8.toInt()),
    Yellow("yellow", english("Yellow"), 0xFFB98A00.toInt(), 0xFFFBEDB8.toInt()),
    Green("green", english("Green"), 0xFF248A3D.toInt(), 0xFFDDEFD9.toInt()),
    Teal("teal", english("Teal"), 0xFF0E9C8A.toInt(), 0xFFD3F0EA.toInt()),
    Slate("slate", english("Slate"), 0xFF475569.toInt(), 0xFFE2E6EC.toInt());

    val label get() = tr(said)

    companion object {
        fun of(key: String?) = entries.find { it.key == key } ?: Blue
    }
}

/** How a cover with a title is divided up. */
enum class CoverLayout(val key: String, private val said: String) {
    Bound("bound", english("Bound")), Plain("plain", english("Plain cover")), Stitched("stitched", english("Stitched")),
    Band("band", english("Band")), Swoosh("swoosh", english("Swoosh")), Block("block", english("Block")),
    Rule("rule", english("Rule")), Split("split", english("Split"));

    val label get() = tr(said)
}

/** A picture over the whole cover: a pattern that repeats, or one drawing. */
enum class CoverArt(val key: String, private val said: String, val repeats: Boolean) {
    Blossom("blossom", english("Blossom"), true), Loops("loops", english("Loops"), true), Dots("dots", english("Polka dots"), true),
    Stripes("stripes", english("Stripes"), true), Checks("checks", english("Checks"), true), Waves("waves", english("Waves"), true),
    Arches("arches", english("Arches"), true), Confetti("confetti", english("Confetti"), true),
    Hills("hills", english("Hills"), false), Sunrise("sunrise", english("Sunrise"), false), Night("night", english("Night"), false),
    Sea("sea", english("Sea"), false), Plant("plant", english("Plant"), false), Books("books", english("Books"), false);

    val label get() = tr(said)
}

/** What can be stuck on a cover. Emoji, so the device draws them. */
val coverStickers = listOf("📖", "✏️", "⭐", "❤️", "📌", "💡", "🧪", "🧬", "➗", "📐", "🌍", "🏛️", "🎵", "🎨", "⚽", "💻", "🌱", "☕", "🐱", "🤕")

/**
 * The look of a document's cover, as kept in [io.github.pwpp08.notes.data.Doc.cover].
 * [title] null means the document's own name, and "" none at all.
 */
data class CoverDesign(
    val color: CoverColor = CoverColor.Blue,
    val layout: CoverLayout = CoverLayout.Bound,
    val art: CoverArt? = null,
    val title: String? = null,
    val sticker: String? = null,
) {
    fun encode(): String = JSONObject().put("color", color.key).put("layout", layout.key).apply {
        art?.let { put("art", it.key) }
        title?.let { put("title", it) }
        sticker?.let { put("sticker", it) }
    }.toString()

    companion object {
        /** Also reads the plain color names that covers were first saved as. */
        fun of(saved: String): CoverDesign {
            if (!saved.startsWith("{")) return CoverDesign(CoverColor.of(saved))
            return try {
                val o = JSONObject(saved)
                CoverDesign(
                    CoverColor.of(o.optString("color")),
                    CoverLayout.entries.find { it.key == o.optString("layout") } ?: CoverLayout.Bound,
                    CoverArt.entries.find { it.key == o.optString("art") },
                    if (o.has("title")) o.optString("title") else null,
                    o.optString("sticker").ifEmpty { null },
                )
            } catch (_: JSONException) {
                CoverDesign()
            }
        }
    }
}

private const val WHITE = -1
private const val DARK_WORDS = 0xFF333338.toInt()

/** Draws a cover [w] wide and [h] high, with its corners already cut by the caller. */
fun drawCover(canvas: Canvas, w: Float, h: Float, design: CoverDesign, name: String, font: Typeface?) {
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val strong = design.color.strong
    val soft = design.color.soft
    fun box(l: Float, t: Float, r: Float, b: Float, color: Int) {
        fill.color = color
        canvas.drawRect(l * w, t * h, r * w, b * h, fill)
    }
    canvas.withClip(0f, 0f, w, h) {
        val art = design.art
        // Where the title goes and in which color.
        var at = 0.68f
        var ink = strong
        if (art != null) art(canvas, w, h, art, strong, soft) else when (design.layout) {
            CoverLayout.Bound -> {
                box(0f, 0f, 1f, 1f, strong)
                ink = WHITE
                at = 0.16f
            }
            CoverLayout.Plain -> {
                box(0f, 0f, 1f, 1f, soft)
                at = 0.5f
            }
            CoverLayout.Stitched -> {
                box(0f, 0f, 1f, 1f, soft)
                fill.color = strong
                var y = 0.05f
                while (y < 1f) {
                    canvas.drawCircle(0.09f * w, y * h, 0.014f * w, fill)
                    y += 0.06f
                }
            }
            CoverLayout.Band -> {
                box(0f, 0f, 1f, 1f, soft)
                box(0f, 0f, 1f, 0.34f, strong)
            }
            CoverLayout.Swoosh -> {
                box(0f, 0f, 1f, 1f, soft)
                box(0f, 0f, 1f, 0.34f, strong)
                swoosh(canvas, w, h, soft)
            }
            CoverLayout.Block -> {
                box(0f, 0f, 1f, 1f, soft)
                box(0.3f, 0f, 1f, 0.34f, strong)
            }
            CoverLayout.Rule -> {
                box(0f, 0f, 1f, 1f, soft)
                box(0.72f, 0f, 0.745f, 0.34f, strong)
                box(0f, 0.34f, 1f, 0.348f, strong)
            }
            CoverLayout.Split -> {
                box(0f, 0f, 1f, 1f, soft)
                box(0f, 0f, 0.09f, 1f, strong)
                ink = strong
                at = 0.5f
            }
        }
        // The spine every cover has.
        box(0f, 0f, 0.055f, 1f, 0x22000000)
        title(canvas, w, h, design.title ?: name, at, ink, if (art != null) soft else null, font)
        design.sticker?.let { sticker(canvas, w, h, it, fill) }
    }
}

private fun title(canvas: Canvas, w: Float, h: Float, words: String, at: Float, color: Int, chip: Int?, font: Typeface?) {
    if (words.isBlank()) return
    val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font
        textSize = w * 0.105f
        this.color = color
    }
    val room = w * 0.78f
    var shown = words.trim().uppercase()
    text.letterSpacing = 0.18f
    if (text.measureText(shown) > room) {
        // A long name is read better as written, and closer together.
        shown = words.trim()
        text.letterSpacing = 0f
        shown = TextUtils.ellipsize(shown, text, room, TextUtils.TruncateAt.END).toString()
    }
    val y = at * h
    if (chip != null) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = chip }
        canvas.drawRoundRect(0.1f * w, y - text.textSize * 1.3f, 0.18f * w + text.measureText(shown), y + text.textSize * 0.6f, w * 0.04f, w * 0.04f, fill)
        if (color == WHITE) text.color = DARK_WORDS
    }
    canvas.drawText(shown, 0.14f * w, y, text)
}

private fun sticker(canvas: Canvas, w: Float, h: Float, sticker: String, fill: Paint) {
    val high = w * 0.22f
    val top = 0.07f * h
    fill.color = WHITE
    canvas.drawRoundRect(RectF(w * 0.62f, top, w + high, top + high), high / 2, high / 2, fill)
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = high * 0.6f
        textAlign = Paint.Align.CENTER
        color = DARK_WORDS
    }
    canvas.drawText(sticker, w * 0.79f, top + high / 2 - (text.ascent() + text.descent()) / 2, text)
}

/** Two broad pale ribbons across the top band. */
private fun swoosh(canvas: Canvas, w: Float, h: Float, color: Int) {
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = w * 0.2f
        this.color = color
    }
    canvas.withClip(0f, 0f, w, h * 0.34f) {
        drawPath(Path().apply {
            moveTo(-0.1f * w, 0.14f * h)
            cubicTo(0.3f * w, 0.02f * h, 0.45f * w, 0.14f * h, 0.34f * w, 0.45f * h)
        }, line)
        drawPath(Path().apply {
            moveTo(0.62f * w, 0.45f * h)
            cubicTo(0.7f * w, 0.2f * h, 0.82f * w, 0.08f * h, 1.1f * w, 0.02f * h)
        }, line)
    }
}

private fun art(canvas: Canvas, w: Float, h: Float, art: CoverArt, strong: Int, soft: Int) {
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    fun ground(color: Int) {
        fill.color = color
        canvas.drawRect(0f, 0f, w, h, fill)
    }
    fun dot(x: Float, y: Float, r: Float, color: Int) {
        fill.color = color
        canvas.drawCircle(x * w, y * h, r * w, fill)
    }
    fun shape(color: Int, vararg points: Float) {
        fill.color = color
        canvas.drawPath(Path().apply {
            moveTo(points[0] * w, points[1] * h)
            for (i in 2 until points.size step 2) lineTo(points[i] * w, points[i + 1] * h)
            close()
        }, fill)
    }
    // The same scatter every time: a cover may not change between one look and the next.
    // Mixed well, or two salts of one number give points that lie on a line.
    fun scattered(i: Int, salt: Int): Float {
        var n = i * 374761393 + salt * 668265263
        n = (n xor (n ushr 13)) * 1274126177
        return ((n xor (n ushr 16)) and 0xFFFF) / 65536f
    }
    when (art) {
        CoverArt.Blossom -> {
            ground(soft)
            for (row in 0..6) for (column in 0..4) {
                val i = row * 5 + column
                val x = (column + 0.2f + 0.6f * scattered(i, 1)) / 4.6f
                val y = (row + 0.2f + 0.6f * scattered(i, 2)) / 6.4f
                if (i % 2 == 0) {
                    for (petal in 0..4) {
                        val a = petal * 1.2566f + i
                        dot(x + 0.045f * cos(a), y + 0.045f * sin(a) * w / h, 0.032f, WHITE)
                    }
                    dot(x, y, 0.022f, strong)
                } else {
                    line.color = strong
                    line.strokeWidth = 0.035f * w
                    canvas.drawLine(x * w, y * h, x * w + 0.05f * w * cos(i.toFloat()), y * h + 0.05f * w * sin(i.toFloat()), line)
                }
            }
        }
        CoverArt.Loops -> {
            ground(soft)
            line.color = strong
            line.strokeWidth = 0.13f * w
            for (row in 0..4) for (column in 0..2) {
                val x = column * 0.42f * w + (row % 2) * 0.2f * w
                val y = row * 0.25f * h
                canvas.drawArc(x, y, x + 0.28f * w, y + 0.28f * w, ((row + column) % 4) * 90f, 220f, false, line)
            }
        }
        CoverArt.Dots -> {
            ground(strong)
            for (row in 0..9) for (column in 0..5) dot((column + (row % 2) * 0.5f) / 5f, row / 9f, 0.045f, soft)
        }
        CoverArt.Stripes -> {
            ground(soft)
            line.color = strong
            line.strokeWidth = 0.08f * w
            line.strokeCap = Paint.Cap.BUTT
            var x = -h
            while (x < w) {
                canvas.drawLine(x, h, x + h, 0f, line)
                x += 0.24f * w
            }
        }
        CoverArt.Checks -> {
            ground(soft)
            fill.color = strong and 0x00FFFFFF or 0x66000000
            val step = w / 5
            var x = 0f
            while (x < w) {
                canvas.drawRect(x, 0f, x + step / 2, h, fill)
                x += step
            }
            var y = 0f
            while (y < h) {
                canvas.drawRect(0f, y, w, y + step / 2, fill)
                y += step
            }
        }
        CoverArt.Waves -> {
            ground(soft)
            line.color = strong
            line.strokeWidth = 0.04f * w
            for (row in 0..9) {
                val y = (row + 0.5f) / 10 * h
                val wave = Path().apply {
                    moveTo(-0.1f * w, y)
                    for (i in 0..5) rQuadTo(0.125f * w, if (i % 2 == 0) -0.1f * w else 0.1f * w, 0.25f * w, 0f)
                }
                canvas.drawPath(wave, line)
            }
        }
        CoverArt.Arches -> {
            ground(strong)
            line.color = soft
            line.strokeWidth = 0.035f * w
            for (row in 0..5) for (column in 0..2) for (ring in 1..3) {
                val x = (column + (row % 2) * 0.5f) * 0.44f * w
                val y = row * 0.19f * h + 0.1f * h
                val r = ring * 0.065f * w
                canvas.drawArc(x - r, y - r, x + r, y + r, 180f, 180f, false, line)
            }
        }
        CoverArt.Confetti -> {
            ground(soft)
            val colors = intArrayOf(strong, 0xFFE5A000.toInt(), 0xFF2FAF77.toInt(), 0xFFE0566F.toInt())
            line.strokeWidth = 0.03f * w
            for (i in 0..59) {
                val x = scattered(i, 3) * w
                val y = scattered(i, 4) * h
                val a = scattered(i, 5) * 6.28f
                line.color = colors[i % colors.size]
                canvas.drawLine(x, y, x + 0.06f * w * cos(a), y + 0.06f * w * sin(a), line)
            }
        }
        CoverArt.Hills -> {
            ground(soft)
            dot(0.72f, 0.2f, 0.12f, 0xFFF2B43C.toInt())
            shape(strong and 0x00FFFFFF or 0x88000000.toInt(), 0f, 0.62f, 0.35f, 0.34f, 0.7f, 0.62f, 1f, 0.46f, 1f, 1f, 0f, 1f)
            shape(strong, 0f, 0.8f, 0.55f, 0.5f, 1f, 0.76f, 1f, 1f, 0f, 1f)
        }
        CoverArt.Sunrise -> {
            ground(soft)
            for ((i, r) in listOf(0.52f, 0.4f, 0.28f).withIndex()) dot(0.5f, 0.62f, r, intArrayOf(0xFFF7CF7A.toInt(), 0xFFF2A04E.toInt(), 0xFFE5674B.toInt())[i])
            shape(strong, 0f, 0.62f, 1f, 0.62f, 1f, 1f, 0f, 1f)
        }
        CoverArt.Night -> {
            ground(strong)
            for (i in 0..44) dot(scattered(i, 6), scattered(i, 7) * 0.7f, 0.006f + 0.008f * scattered(i, 8), soft)
            dot(0.68f, 0.22f, 0.15f, soft)
            dot(0.76f, 0.18f, 0.13f, strong)
            shape(0x55000000, 0f, 0.78f, 0.25f, 0.68f, 0.5f, 0.8f, 0.8f, 0.66f, 1f, 0.76f, 1f, 1f, 0f, 1f)
        }
        CoverArt.Sea -> {
            ground(soft)
            dot(0.28f, 0.24f, 0.1f, 0xFFF2B43C.toInt())
            shape(DARK_WORDS, 0.6f, 0.52f, 0.6f, 0.3f, 0.76f, 0.52f)
            shape(WHITE, 0.58f, 0.52f, 0.58f, 0.34f, 0.46f, 0.52f)
            shape(0xFF8A4B32.toInt(), 0.42f, 0.54f, 0.82f, 0.54f, 0.74f, 0.6f, 0.5f, 0.6f)
            fill.color = strong
            canvas.drawRect(0f, 0.6f * h, w, h, fill)
            line.color = soft
            line.strokeWidth = 0.022f * w
            for (i in 0..8) {
                val x = scattered(i, 9) * 0.8f * w
                val y = (0.66f + 0.036f * i) * h
                canvas.drawLine(x, y, x + 0.16f * w, y, line)
            }
        }
        CoverArt.Plant -> {
            ground(soft)
            line.color = 0xFF2F7D4F.toInt()
            line.strokeWidth = 0.025f * w
            canvas.drawLine(0.5f * w, 0.7f * h, 0.5f * w, 0.28f * h, line)
            fill.color = 0xFF3E9C62.toInt()
            for ((i, y) in listOf(0.28f, 0.38f, 0.48f, 0.58f).withIndex()) for (side in intArrayOf(-1, 1)) {
                canvas.save()
                canvas.rotate(side * -32f, 0.5f * w, (y + 0.06f) * h)
                val from = 0.5f * w
                val to = from + side * (0.16f + 0.035f * i) * w
                canvas.drawOval(minOf(from, to), (y + 0.02f) * h, maxOf(from, to), (y + 0.02f) * h + 0.1f * w, fill)
                canvas.restore()
            }
            shape(strong, 0.32f, 0.68f, 0.68f, 0.68f, 0.62f, 0.86f, 0.38f, 0.86f)
        }
        CoverArt.Books -> {
            ground(soft)
            val spines = intArrayOf(strong, 0xFFE0566F.toInt(), 0xFF2FAF77.toInt(), 0xFFE5A000.toInt(), strong, 0xFF6D5BFF.toInt())
            var x = 0.12f
            for ((i, color) in spines.withIndex()) {
                val wide = 0.1f + 0.04f * scattered(i, 10)
                val top = 0.3f + 0.16f * scattered(i, 11)
                shape(color, x, top, x + wide, top, x + wide, 0.72f, x, 0.72f)
                shape(WHITE, x, top + 0.06f, x + wide, top + 0.06f, x + wide, top + 0.08f, x, top + 0.08f)
                x += wide + 0.012f
            }
            shape(DARK_WORDS, 0.08f, 0.72f, 0.92f, 0.72f, 0.92f, 0.74f, 0.08f, 0.74f)
        }
    }
}
