package io.github.pwpp08.notes.data

import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import org.json.JSONException
import org.json.JSONObject

/**
 * What an item is when it is neither a picture nor a table: typed words, tape, a sticky note or a
 * link. It is kept in [PlacedItem.data] of an item of kind Image, because earlier versions of the
 * app cannot read a row of a kind they don't know. They draw its picture, or a gray box.
 */
sealed interface Extra {
    /** Things with a higher one lie on top, whenever they were put down. Ink lies between 0 and 1. */
    val layer: Int

    /** The sticky note it lies on, by its id, and goes along with. */
    val on: String? get() = null

    fun json(): String

    companion object {
        /** Null for pictures and tables, and for what a newer version put here. */
        fun of(data: String?): Extra? {
            if (data == null) return null
            synchronized(known) { if (data in known) return known[data] }
            return read(data).also { synchronized(known) { known[data] = it } }
        }

        /** It is asked for in every frame, and reading JSON takes longer than drawing. */
        private val known = object : LinkedHashMap<String, Extra?>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, Extra?>) = size > 256
        }

        private fun read(data: String): Extra? = try {
            val o = JSONObject(data)
            when (o.optString("kind")) {
                "text" -> Words(
                    o.optString("text"), o.optDouble("size", Words.SIZE.toDouble()).toFloat().takeIf { it.isFinite() && it > 0 } ?: Words.SIZE,
                    o.optBoolean("bold"), o.optInt("color", StrokeRow.AUTO), o.optString("on").ifEmpty { null },
                )
                "tape" -> Tape(
                    NoteColor.of(o.optString("color")),
                    o.optString("cardId").ifEmpty { null },
                )
                "sticky" -> Sticky(
                    NoteColor.of(o.optString("color")), o.optBoolean("folded"),
                    o.optDouble("width").toFloat().takeIf { it.isFinite() && it > 0 } ?: Sticky.SIDE,
                    o.optDouble("height").toFloat().takeIf { it.isFinite() && it > 0 } ?: Sticky.SIDE,
                    o.optJSONArray("linksTo")?.let { arr ->
                        (0 until arr.length()).mapNotNull { arr.optString(it).ifEmpty { null } }.distinct()
                    }.orEmpty(),
                )
                "link" -> Link(o.optString("on").ifEmpty { null })
                else -> null
            }
        } catch (_: JSONException) {
            null
        }
    }
}

/** Typed on the page, or on a sticky note. [size] is that of the letters in page units, and [color] as for ink. */
data class Words(val text: String, val size: Float = SIZE, val bold: Boolean = false, val color: Int = StrokeRow.AUTO, override val on: String? = null) : Extra {
    override val layer get() = if (on == null) 0 else 2
    override fun json(): String = JSONObject().put("kind", "text").put("text", text).put("size", size.toDouble()).put("bold", bold).put("color", color).apply { if (on != null) put("on", on) }.toString()

    companion object {
        const val SIZE = 20f
    }
}

/**
 * Hides what is under it until it is tapped. When [cardId] is set, tapping prompts that flashcard
 * before revealing the hidden area (active-recall mask). That it is open is not saved.
 */
data class Tape(val color: NoteColor, val cardId: String? = null) : Extra {
    override val layer get() = 3
    override fun json(): String = JSONObject().put("kind", "tape").put("color", color.key).apply {
        if (cardId != null) put("cardId", cardId)
    }.toString()
}

/**
 * Paper to write on, over the page. Its ink names it in [StrokeRow.onItem]. While it is [folded]
 * the item is a square of [FOLDED], perhaps scaled, and [width] and [height] say how large it was
 * for a square of that size. [linksTo] holds ids of other sticky notes joined by arrows.
 */
data class Sticky(
    val color: NoteColor,
    val folded: Boolean = false,
    val width: Float = SIDE,
    val height: Float = SIDE,
    val linksTo: List<String> = emptyList(),
) : Extra {
    override val layer get() = 1
    override fun json(): String = JSONObject().put("kind", "sticky").put("color", color.key).put("folded", folded).apply {
        if (folded) put("width", width.toDouble()).put("height", height.toDouble())
        if (linksTo.isNotEmpty()) {
            val arr = org.json.JSONArray()
            for (id in linksTo.distinct()) arr.put(id)
            put("linksTo", arr)
        }
    }.toString()

    companion object {
        const val SIDE = 200f
        const val FOLDED = 32f
    }
}

/** A word that leads somewhere, which is in the item's columns for where a snapshot came from. */
data class Link(override val on: String? = null) : Extra {
    override val layer get() = 2
    override fun json(): String = JSONObject().put("kind", "link").apply { if (on != null) put("on", on) }.toString()
}

/** The colors of tape and sticky notes, on light paper and on dark. Ink on a note is as dark or light as on the page. */
enum class NoteColor(val key: String, private val said: String, val light: Int, val dark: Int) {
    Yellow("yellow", english("Yellow"), 0xFFFFEB99.toInt(), 0xFF5C4E14.toInt()),
    Pink("pink", english("Pink"), 0xFFFFCCD9.toInt(), 0xFF66293B.toInt()),
    Green("green", english("Green"), 0xFFCDEFC4.toInt(), 0xFF27502A.toInt()),
    Blue("blue", english("Blue"), 0xFFC5E2FF.toInt(), 0xFF1F466B.toInt()),
    Violet("violet", english("Violet"), 0xFFDDD5FF.toInt(), 0xFF433A78.toInt());
    val label get() = tr(said)

    companion object {
        fun of(key: String?) = entries.find { it.key == key } ?: Yellow
    }
}

val PlacedItem.extra get() = if (kind == ItemKind.Image) Extra.of(data) else null

/** The typed words in the data of an item, in pieces that belong together. */
fun typedIn(data: String): List<String> = when (val extra = Extra.of(data)) {
    null -> Digital.of(data)?.run { listOf(title) + columns + rows.flatten() }.orEmpty().filter { it.isNotBlank() }
    is Words -> extra.text.lines().filter { it.isNotBlank() }
    else -> emptyList()
}

/** The same on another sticky note, or on the page. */
fun Extra.put(on: String?) = when (this) {
    is Words -> copy(on = on)
    is Link -> copy(on = on)
    else -> this
}

/** 0 lies under the ink, everything else over it. */
val PlacedItem.layer get() = extra?.layer ?: 0

/** Lowest first. */
val stacking = compareBy<PlacedItem>({ it.layer }, { it.z }, { it.id })
