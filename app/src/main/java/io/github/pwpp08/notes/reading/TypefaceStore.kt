package io.github.pwpp08.notes.reading

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A single pen stroke normalized inside a 0..1 square glyph box (baseline at 0.75). */
data class GlyphStroke(val points: List<Pair<Float, Float>>)

/** A hand-drawn character or multi-character syllable in the user's personal typeface. */
data class HandGlyph(
    val key: String,
    val strokes: List<GlyphStroke>,
    val advance: Float = 0.65f,
)

/**
 * Collection of hand-drawn letters, digits, accented characters and syllables.
 * Uses greedy longest-match when rendering so ligatures/syllables like "sz", "ch" or "ing"
 * are preferred over individual letters.
 */
data class PersonalTypeface(val glyphs: Map<String, HandGlyph> = emptyMap()) {
    val maxKeyLength: Int = glyphs.keys.maxOfOrNull { it.length } ?: 0

    fun toJson(): String {
        val root = JSONObject()
        val arr = JSONArray()
        for (glyph in glyphs.values.sortedBy { it.key }) {
            val obj = JSONObject()
                .put("key", glyph.key)
                .put("advance", glyph.advance.toDouble())
            val strokesArr = JSONArray()
            for (s in glyph.strokes) {
                val pts = JSONArray()
                for ((x, y) in s.points) {
                    pts.put(JSONArray().put(x.toDouble()).put(y.toDouble()))
                }
                strokesArr.put(pts)
            }
            obj.put("strokes", strokesArr)
            arr.put(obj)
        }
        root.put("glyphs", arr)
        return root.toString()
    }

    /**
     * Renders [text] starting at ([startX], [baselineY]) with nominal glyph height [size].
     * Returns polylines in document/canvas coordinates.
     */
    fun render(text: String, startX: Float, baselineY: Float, size: Float): List<List<Pair<Float, Float>>> {
        val out = ArrayList<List<Pair<Float, Float>>>()
        var cursorX = startX
        var i = 0
        val maxLen = maxKeyLength.coerceAtLeast(1)
        while (i < text.length) {
            val ch = text[i]
            if (ch == ' ') {
                cursorX += 0.42f * size
                i++
                continue
            }
            val matched = findLongest(text, i, maxLen)
            if (matched != null) {
                val (glyph, consumed) = matched
                val minX = glyph.strokes.flatMap { it.points }.minOfOrNull { it.first } ?: 0f
                for (stroke in glyph.strokes) {
                    if (stroke.points.isEmpty()) continue
                    val xs = stroke.points.map { it.first }
                    val ys = stroke.points.map { it.second }
                    val tiny = (xs.max() - xs.min()) <= 0.015f && (ys.max() - ys.min()) <= 0.015f
                    if (stroke.points.size == 1 || tiny) {
                        val cx = cursorX + ((xs.min() + xs.max()) / 2f - minX) * size
                        val cy = baselineY + ((ys.min() + ys.max()) / 2f - BASELINE_Y) * size
                        val r = (0.018f * size).coerceAtLeast(0.8f)
                        out += listOf(
                            cx - r to cy,
                            cx to cy - r,
                            cx + r to cy,
                            cx to cy + r,
                            cx - r to cy,
                        )
                    } else {
                        out += stroke.points.map { (nx, ny) ->
                            (cursorX + (nx - minX) * size) to (baselineY + (ny - BASELINE_Y) * size)
                        }
                    }
                }
                cursorX += glyph.advance * size
                i += consumed
            } else {
                cursorX += 0.45f * size
                i++
            }
        }
        return out
    }

    private fun findLongest(text: String, start: Int, maxLen: Int): Pair<HandGlyph, Int>? {
        val upper = minOf(maxLen, text.length - start)
        for (len in upper downTo 1) {
            val sub = text.substring(start, start + len)
            glyphs[sub]?.let { return it to len }
            glyphs[sub.lowercase()]?.let { return it to len }
        }
        return null
    }

    companion object {
        const val BASELINE_Y = 0.75f
        const val X_HEIGHT_Y = 0.45f
        const val CAP_HEIGHT_Y = 0.25f
        const val DESCENDER_Y = 0.92f

        fun computeAdvance(strokes: List<GlyphStroke>): Float {
            val xs = strokes.flatMap { it.points }.map { it.first }
            if (xs.isEmpty()) return 0.65f
            val span = (xs.max() - xs.min()) + 0.14f
            return span.coerceIn(0.32f, 1.4f)
        }

        fun fromJson(raw: String): PersonalTypeface = runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("glyphs") ?: return PersonalTypeface()
            val map = LinkedHashMap<String, HandGlyph>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val key = obj.optString("key").takeIf { it.isNotEmpty() } ?: continue
                val advance = obj.optDouble("advance", 0.65).toFloat().coerceIn(0.25f, 2f)
                val strokesArr = obj.optJSONArray("strokes") ?: continue
                val strokes = ArrayList<GlyphStroke>()
                for (s in 0 until strokesArr.length()) {
                    val ptsArr = strokesArr.getJSONArray(s)
                    val pts = ArrayList<Pair<Float, Float>>()
                    for (p in 0 until ptsArr.length()) {
                        val pair = ptsArr.getJSONArray(p)
                        pts += pair.getDouble(0).toFloat() to pair.getDouble(1).toFloat()
                    }
                    if (pts.isNotEmpty()) strokes += GlyphStroke(pts)
                }
                if (strokes.isNotEmpty()) map[key] = HandGlyph(key, strokes, advance)
            }
            PersonalTypeface(map)
        }.getOrElse { PersonalTypeface() }
    }
}

/** Persists the user's personal hand-drawn typeface as JSON inside [file]. */
class TypefaceStore(private val file: File) {
    private val _typeface = MutableStateFlow(load())
    val typeface: StateFlow<PersonalTypeface> = _typeface.asStateFlow()

    private fun load(): PersonalTypeface = if (file.exists()) {
        runCatching { PersonalTypeface.fromJson(file.readText()) }.getOrElse { PersonalTypeface() }
    } else PersonalTypeface()

    private fun persist(next: PersonalTypeface) {
        _typeface.value = next
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(next.toJson())
        }
    }

    fun saveGlyph(key: String, strokes: List<GlyphStroke>) {
        val cleanKey = key.trim()
        val valid = strokes.filter { it.points.isNotEmpty() }
        if (cleanKey.isEmpty() || valid.isEmpty()) return
        val glyph = HandGlyph(cleanKey, valid, PersonalTypeface.computeAdvance(valid))
        persist(PersonalTypeface(_typeface.value.glyphs + (cleanKey to glyph)))
    }

    fun deleteGlyph(key: String) {
        if (key !in _typeface.value.glyphs) return
        persist(PersonalTypeface(_typeface.value.glyphs - key))
    }

    fun clearAll() {
        persist(PersonalTypeface())
    }
}
