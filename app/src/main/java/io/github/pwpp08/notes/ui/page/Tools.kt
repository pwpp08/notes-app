package io.github.pwpp08.notes.ui.page

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow

enum class Tool { Pen, Highlighter, Eraser, Lasso, Snapshot }

data class Preset(val color: Int, val size: Float)

val penColors = listOf(StrokeRow.AUTO, 0xFF0088FF, 0xFFFF383C, 0xFF34C759, 0xFFFF8D28, 0xFF6D5BFF, 0xFFFF2D55).map { it.toInt() }
val highlighterColors = listOf(0x66FFD60A, 0x6634C759, 0x660088FF, 0x66FF2D55, 0x66FF8D28)
val penSizes = listOf(1.5f, 2.5f, 4f, 6f, 9f)
val highlighterSizes = listOf(12f, 18f, 26f)

/** The pens on the toolbar. Changing a pen changes its preset, and presets last between days. */
class Tools(private val settings: SharedPreferences) {
    /** Set by the open page. */
    var writing: (() -> Unit)? = null

    /** Makes sure the newest ink is on the page and on its way to being saved. */
    fun finishWriting() {
        writing?.invoke()
    }

    var tool by mutableStateOf(Tool.Pen)

    var pens by mutableStateOf(read("pens") ?: listOf(Preset(penColors[0], 2.5f), Preset(penColors[1], 2.5f), Preset(penColors[2], 2.5f)))
        private set
    var highlighters by mutableStateOf(
        read("highlighters") ?: listOf(Preset(highlighterColors[0], 18f), Preset(highlighterColors[1], 18f), Preset(highlighterColors[3], 18f)),
    )
        private set
    var pen by mutableStateOf(settings.getInt("pen", 0).coerceIn(pens.indices))
        private set
    var highlighter by mutableStateOf(settings.getInt("highlighter", 0).coerceIn(highlighters.indices))
        private set

    /** Off by default, so a resting hand never leaves a mark. For tablets without a pen. */
    var fingerWrites by mutableStateOf(settings.getBoolean("fingerWrites", false))
        private set

    /** Copied strokes, kept while the app is open so they can go to another page. */
    var clipboard by mutableStateOf<List<StrokeRow>>(emptyList())
        private set

    /** A copied piece of a page. Only the last thing copied is pasted, strokes or this. */
    var snapshot by mutableStateOf<Snapshot?>(null)
        private set

    fun copy(strokes: List<StrokeRow>) {
        clipboard = strokes
        snapshot = null
    }

    fun copy(taken: Snapshot) {
        snapshot = taken
        clipboard = emptyList()
    }

    /** Where to go in the document that opens next, or in the open one. */
    var goal by mutableStateOf<Goal?>(null)

    /** The page a document was left on, so that a textbook opens where reading stopped. */
    fun leftAt(docId: String): String? = settings.getString("at:$docId", null)

    fun leaveAt(docId: String, pageId: String) = settings.edit { putString("at:$docId", pageId) }

    fun presets(kind: StrokeKind) = if (kind == StrokeKind.Pen) pens else highlighters
    fun chosen(kind: StrokeKind) = if (kind == StrokeKind.Pen) pen else highlighter
    fun current(kind: StrokeKind) = presets(kind)[chosen(kind)]

    fun choose(kind: StrokeKind, index: Int) {
        if (kind == StrokeKind.Pen) pen = index else highlighter = index
        save()
    }

    fun change(kind: StrokeKind, preset: Preset) {
        val changed = presets(kind).toMutableList().also { it[chosen(kind)] = preset }
        if (kind == StrokeKind.Pen) pens = changed else highlighters = changed
        save()
    }

    fun letFingerWrite(on: Boolean) {
        fingerWrites = on
        save()
    }

    private fun save() = settings.edit {
        putString("pens", write(pens))
        putString("highlighters", write(highlighters))
        putInt("pen", pen)
        putInt("highlighter", highlighter)
        putBoolean("fingerWrites", fingerWrites)
    }

    private fun write(presets: List<Preset>) = presets.joinToString(";") { "${it.color},${it.size}" }

    private fun read(key: String): List<Preset>? = settings.getString(key, null)?.split(';')?.map {
        val (color, size) = it.split(',')
        Preset(color.toInt(), size.toFloat())
    }
}
