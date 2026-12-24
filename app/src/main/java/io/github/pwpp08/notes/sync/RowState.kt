package io.github.pwpp08.notes.sync

import org.json.JSONObject
import java.util.Base64

/**
 * One row and when each part of it last changed. Merging gives the same result in any order
 * and any number of times, so tablets that have seen the same changes always agree.
 *
 * [born] is when the row was last added and [dead] when it was last deleted; it exists while
 * [born] is the later. Editing a row on one tablet does not bring it back after it was
 * deleted for good on another, but undoing the delete does.
 */
class RowState(
    val table: String,
    val id: String,
    val born: Long,
    val dead: Long,
    val data: Map<String, Any?>,
    /** Only for columns changed since [born]. */
    val at: Map<String, Long>,
    /** The server's number for this version, or 0 for a row it has never seen. */
    val rev: Long = 0,
) {
    val exists get() = born > dead

    private fun changed(column: String) = maxOf(born, at[column] ?: 0)

    val latest get() = maxOf(born, dead, at.values.maxOrNull() ?: 0)

    fun merge(other: RowState): RowState {
        val born = maxOf(born, other.born)
        val dead = maxOf(dead, other.dead)
        val data = mutableMapOf<String, Any?>()
        val at = mutableMapOf<String, Long>()
        if (born > dead) for (column in this.data.keys + other.data.keys) {
            val mine = when {
                column !in other.data -> true
                column !in this.data -> false
                changed(column) != other.changed(column) -> changed(column) > other.changed(column)
                // Changed in the same millisecond. Which one wins matters less than all tablets choosing alike.
                else -> plain(this.data[column]) >= plain(other.data[column])
            }
            val from = if (mine) this else other
            data[column] = from.data[column]
            from.changed(column).let { if (it > born) at[column] = it }
        }
        return RowState(table, id, born, dead, data, at, maxOf(rev, other.rev))
    }

    fun sameAs(other: RowState) = born == other.born && dead == other.dead && (!exists ||
        data.keys == other.data.keys && data.keys.all { changed(it) == other.changed(it) && plain(data[it]) == plain(other.data[it]) })

    fun toJson(): JSONObject = JSONObject().put("tbl", table).put("id", id).put("rev", rev).put("born", born).put("dead", dead)
        .put("data", if (exists) data.toJson() else JSONObject())
        .put("at", JSONObject().also { if (exists) at.forEach { (column, time) -> it.put(column, time) } })

    companion object {
        fun of(json: JSONObject): RowState {
            val at = json.getJSONObject("at")
            return RowState(
                json.getString("tbl"), json.getString("id"), json.getLong("born"), json.getLong("dead"),
                json.getJSONObject("data").toValues(), at.keys().asSequence().associateWith { at.getLong(it) }, json.getLong("rev"),
            )
        }
    }
}

/** Numbers alike whether they came from the database or through JSON, where 1.0 may be written as 1. */
internal fun plain(value: Any?): String = when (value) {
    null -> ""
    is ByteArray -> "b" + Base64.getEncoder().encodeToString(value)
    is Number -> "n" + value.toDouble().let { d -> if (d == Math.rint(d) && Math.abs(d) < 9e15) value.toLong().toString() else d.toString() }
    else -> "t$value"
}

internal fun Map<String, Any?>.toJson() = JSONObject().also { json ->
    for ((column, value) in this) json.put(
        column,
        when (value) {
            null -> JSONObject.NULL
            is ByteArray -> JSONObject().put("b64", Base64.getEncoder().encodeToString(value))
            else -> value
        },
    )
}

internal fun JSONObject.toValues(): Map<String, Any?> = keys().asSequence().associateWith { column ->
    when (val value = get(column)) {
        JSONObject.NULL -> null
        is JSONObject -> Base64.getDecoder().decode(value.getString("b64"))
        is String, is Long, is Double -> value
        is Int -> value.toLong()
        is Number -> value.toDouble()
        else -> throw IllegalArgumentException("$column holds a ${value::class}")
    }
}
