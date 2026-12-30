package io.github.pwpp08.notes.ui.page

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** One drawing layer inside a document. Layer 0 ("base") is the default for unassigned ink and items. */
data class DocLayer(
    val id: String,
    val name: String,
    val visible: Boolean = true,
    val locked: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("visible", visible)
        .put("locked", locked)

    companion object {
        const val BASE_ID = "base"

        fun fromJson(o: JSONObject): DocLayer? {
            val id = o.optString("id").ifBlank { return null }
            val name = o.optString("name").ifBlank { "Layer" }
            return DocLayer(id, name, o.optBoolean("visible", true), o.optBoolean("locked", false))
        }
    }
}

/** Snapshot of a document's layer configuration and sparse element assignments. */
data class LayerData(
    val layers: List<DocLayer> = listOf(DocLayer(DocLayer.BASE_ID, "Base")),
    val activeLayerId: String = DocLayer.BASE_ID,
    /** Only stores ids assigned to a non-base layer, keeping single-layer notes empty. */
    val strokeLayers: Map<String, String> = emptyMap(),
    val itemLayers: Map<String, String> = emptyMap(),
) {
    fun encode(): String {
        val root = JSONObject()
        val arr = JSONArray()
        for (layer in layers) arr.put(layer.toJson())
        root.put("layers", arr)
        root.put("active", activeLayerId)
        if (strokeLayers.isNotEmpty()) {
            val s = JSONObject()
            for ((k, v) in strokeLayers) if (v != DocLayer.BASE_ID) s.put(k, v)
            root.put("strokes", s)
        }
        if (itemLayers.isNotEmpty()) {
            val it = JSONObject()
            for ((k, v) in itemLayers) if (v != DocLayer.BASE_ID) it.put(k, v)
            root.put("items", it)
        }
        return root.toString()
    }

    companion object {
        fun decode(raw: String): LayerData = try {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("layers")
            val layers = if (arr != null) {
                (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(DocLayer::fromJson) }
            } else emptyList()
            val safeLayers = layers.ifEmpty { listOf(DocLayer(DocLayer.BASE_ID, "Base")) }
            val active = root.optString("active").takeIf { id -> safeLayers.any { it.id == id } } ?: safeLayers.first().id
            val strokes = mutableMapOf<String, String>()
            root.optJSONObject("strokes")?.let { obj ->
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k)
                    if (v.isNotBlank() && v != DocLayer.BASE_ID && safeLayers.any { it.id == v }) strokes[k] = v
                }
            }
            val items = mutableMapOf<String, String>()
            root.optJSONObject("items")?.let { obj ->
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k)
                    if (v.isNotBlank() && v != DocLayer.BASE_ID && safeLayers.any { it.id == v }) items[k] = v
                }
            }
            LayerData(safeLayers, active, strokes, items)
        } catch (_: Exception) {
            LayerData()
        }
    }
}

/**
 * Local per-document layer state stored in `filesDir/layers/<docId>.json`.
 * Requires no database migration so older versions and sync stay untouched.
 */
class LayerStore(private val file: File?) {
    var revision by mutableIntStateOf(0)
        private set

    private var data: LayerData = file?.takeIf { it.exists() }?.let {
        runCatching { LayerData.decode(it.readText(Charsets.UTF_8)) }.getOrNull()
    } ?: LayerData()

    val layers: List<DocLayer> get() = data.layers
    val activeLayerId: String get() = data.activeLayerId
    val activeLayer: DocLayer get() = data.layers.find { it.id == data.activeLayerId } ?: data.layers.first()
    val hasCustomLayers: Boolean get() = data.layers.size > 1 || data.layers.any { !it.visible || it.locked }

    fun layerOfStroke(id: String): DocLayer {
        val layerId = data.strokeLayers[id] ?: DocLayer.BASE_ID
        return data.layers.find { it.id == layerId } ?: data.layers.first()
    }

    fun layerOfItem(id: String): DocLayer {
        val layerId = data.itemLayers[id] ?: DocLayer.BASE_ID
        return data.layers.find { it.id == layerId } ?: data.layers.first()
    }

    fun isStrokeVisible(id: String) = layerOfStroke(id).visible
    fun isStrokeLocked(id: String) = layerOfStroke(id).locked
    fun isItemVisible(id: String) = layerOfItem(id).visible
    fun isItemLocked(id: String) = layerOfItem(id).locked

    fun assignStroke(id: String, layerId: String = data.activeLayerId) {
        val current = data.strokeLayers[id] ?: DocLayer.BASE_ID
        if (current == layerId) return
        val next = data.strokeLayers.toMutableMap()
        if (layerId == DocLayer.BASE_ID) next.remove(id) else next[id] = layerId
        update(data.copy(strokeLayers = next))
    }

    fun assignItem(id: String, layerId: String = data.activeLayerId) {
        val current = data.itemLayers[id] ?: DocLayer.BASE_ID
        if (current == layerId) return
        val next = data.itemLayers.toMutableMap()
        if (layerId == DocLayer.BASE_ID) next.remove(id) else next[id] = layerId
        update(data.copy(itemLayers = next))
    }

    fun addLayer(name: String): DocLayer {
        val created = DocLayer(UUID.randomUUID().toString(), name.trim().ifEmpty { "Layer ${data.layers.size + 1}" })
        update(data.copy(layers = data.layers + created, activeLayerId = created.id))
        return created
    }

    fun selectLayer(id: String) {
        if (data.layers.none { it.id == id } || data.activeLayerId == id) return
        update(data.copy(activeLayerId = id))
    }

    fun toggleVisible(id: String) {
        val next = data.layers.map { if (it.id == id) it.copy(visible = !it.visible) else it }
        update(data.copy(layers = next))
    }

    fun toggleLocked(id: String) {
        val next = data.layers.map { if (it.id == id) it.copy(locked = !it.locked) else it }
        update(data.copy(layers = next))
    }

    fun removeLayer(id: String) {
        if (data.layers.size <= 1 || id == DocLayer.BASE_ID) return
        val remaining = data.layers.filterNot { it.id == id }
        val nextActive = if (data.activeLayerId == id) remaining.first().id else data.activeLayerId
        val nextStrokes = data.strokeLayers.filterValues { it != id }
        val nextItems = data.itemLayers.filterValues { it != id }
        update(data.copy(layers = remaining, activeLayerId = nextActive, strokeLayers = nextStrokes, itemLayers = nextItems))
    }

    private fun update(next: LayerData) {
        data = next
        revision++
        persist()
    }

    private fun persist() {
        val target = file ?: return
        runCatching {
            if (!hasCustomLayers && data.strokeLayers.isEmpty() && data.itemLayers.isEmpty()) {
                if (target.exists()) target.delete()
            } else {
                target.parentFile?.mkdirs()
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeText(data.encode(), Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(data.encode(), Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    companion object {
        fun forDoc(context: Context, docId: String): LayerStore {
            val dir = File(context.filesDir, "layers")
            return LayerStore(File(dir, "$docId.json"))
        }
    }
}
