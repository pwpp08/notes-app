package io.github.pwpp08.notes.pdf

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONObject

/** Links a note item back to the exact PDF document, page, and bounding box it came from. */
data class PdfAnchor(
    val itemId: String,
    val pdfDocId: String,
    val pageIndex: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("itemId", itemId)
        .put("pdfDocId", pdfDocId)
        .put("pageIndex", pageIndex)
        .put("left", left.toDouble())
        .put("top", top.toDouble())
        .put("right", right.toDouble())
        .put("bottom", bottom.toDouble())

    companion object {
        fun fromJson(obj: JSONObject): PdfAnchor = PdfAnchor(
            itemId = obj.getString("itemId"),
            pdfDocId = obj.getString("pdfDocId"),
            pageIndex = obj.getInt("pageIndex"),
            left = obj.getDouble("left").toFloat(),
            top = obj.getDouble("top").toFloat(),
            right = obj.getDouble("right").toFloat(),
            bottom = obj.getDouble("bottom").toFloat(),
        )
    }
}

/** Local store for bidirectional PDF-to-note anchors (no database migration needed). */
class PdfAnchorStore(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("pdf_anchors", Context.MODE_PRIVATE))

    fun save(anchor: PdfAnchor) {
        prefs.edit { putString(anchor.itemId, anchor.toJson().toString()) }
    }

    fun get(itemId: String): PdfAnchor? = try {
        prefs.getString(itemId, null)?.let { PdfAnchor.fromJson(JSONObject(it)) }
    } catch (_: Exception) {
        null
    }

    fun remove(itemId: String) {
        prefs.edit { remove(itemId) }
    }

    fun anchorsForPdf(pdfDocId: String): List<PdfAnchor> = prefs.all.values
        .mapNotNull { value ->
            try {
                (value as? String)?.let { PdfAnchor.fromJson(JSONObject(it)) }
            } catch (_: Exception) {
                null
            }
        }
        .filter { it.pdfDocId == pdfDocId }
}
