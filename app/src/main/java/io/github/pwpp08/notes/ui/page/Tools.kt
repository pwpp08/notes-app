package io.github.pwpp08.notes.ui.page

import androidx.compose.runtime.Composable
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntRect
import androidx.core.content.edit
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.settings.Palette
import io.github.pwpp08.notes.settings.Settings
import io.github.pwpp08.notes.ui.panel.PanelSize
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr

enum class Tool { Pen, Highlighter, Eraser, Lasso, Ask, Snapshot, Text, Tape }

/** Where the toolbar can be. */
enum class Edge(private val said: String, private val named: String) {
    Left(english("To the left"), english("Left")), Right(english("To the right"), english("Right#edge")),
    Top(english("To the top"), english("Top")), Bottom(english("To the bottom"), english("Bottom"));
    val label get() = tr(said)

    /** Only where it is, without the way there. */
    val side get() = tr(named)

    /** True when the buttons stand one above the other. */
    val upright get() = this == Left || this == Right

    /** What the toolbar covers of a page's height, in dp. */
    val clearTop get() = if (this == Top) 74f else 0f
    val clearBottom get() = if (this == Bottom) 74f else 0f
}

/** [look] is null for the ordinary pen. */
data class Preset(val color: Int, val size: Float, val look: Look? = null) {
    override fun toString() = if (look == null) "$color,$size" else "$color,$size,${look.key}"

    companion object {
        /** Null for what cannot be read. More parts than are known here come from a newer version. */
        fun of(text: String): Preset? {
            val parts = text.split(',')
            return Preset(parts[0].toIntOrNull() ?: return null, parts.getOrNull(1)?.toFloatOrNull() ?: return null, Look.of(parts.getOrNull(2)))
        }
    }
}

val penColors = listOf(StrokeRow.AUTO, 0xFF0088FF, 0xFFFF383C, 0xFF34C759, 0xFFFF8D28, 0xFF6D5BFF, 0xFFFF2D55).map { it.toInt() }
val highlighterColors = listOf(0x66FFD60A, 0x6634C759, 0x660088FF, 0x66FF2D55, 0x66FF8D28)

/** How many pens, and how many highlighters, are ready on the toolbar. */
private const val PRESETS = 3

/** Highlighter keeps this strength whatever its color. */
const val SEE_THROUGH = 0x66 shl 24

/**
 * The pens on the toolbar. Changing a pen changes its preset, and presets last between days.
 * On a [phone] they stay away: a finger moves the page, and nothing is written.
 */
class Tools(private val settings: SharedPreferences, val phone: Boolean = false) {
    // What suits a phone does not suit a tablet, so in a backup they keep out of each other's way.
    private val fingerKey = if (phone) "phoneFingerWrites" else "fingerWrites"
    private val edgeKey = if (phone) "phoneToolbar" else "toolbar"

    /** What was chosen on the Settings screen. */
    val choices = Settings(settings).also { it.offerColorDots() }

    val panel = PanelSize(settings)

    /** Set by the open page. */
    var writing: (() -> Unit)? = null

    /** The same for the second page of a split screen. */
    var writingSplit: (() -> Unit)? = null

    /** Makes sure the newest ink is on the page and on its way to being saved. */
    fun finishWriting() {
        writing?.invoke()
        writingSplit?.invoke()
        typing?.save()
    }

    /** The text box that is being typed in on the open page. */
    var typing by mutableStateOf<Typing?>(null)

    /** Takes back what was done last, also when that is a line still on its way to the page. */
    fun undo(editor: PageEditor) {
        finishWriting()
        if (typing?.undo() != true) editor.undo()
    }

    fun redo(editor: PageEditor) {
        finishWriting()
        if (typing?.redo() != true) editor.redo()
    }

    private var activeTool by mutableStateOf(Tool.Pen)

    /** The last non-eraser tool in use, for returning to it when the eraser auto-deselects. */
    var previousTool by mutableStateOf(Tool.Pen)
        private set

    /** Pre-selected tutor action name chosen from the tool wheel before circling. */
    var pendingAskAction by mutableStateOf<String?>(null)

    /** The pen or highlighter that was in hand last, which the color dots go back to. */
    private var lastWriting = Tool.Pen

    /** What a color dot recolors: the pen or highlighter in hand, or the one that was last. */
    val dotted get() = if ((if (tool == Tool.Pen || tool == Tool.Highlighter) tool else lastWriting) == Tool.Highlighter) StrokeKind.Highlighter else StrokeKind.Pen

    var tool: Tool
        get() = activeTool
        set(value) {
            if (value == Tool.Pen || value == Tool.Highlighter) lastWriting = value
            if (value != Tool.Eraser) previousTool = value
            activeTool = value
        }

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

    /** Off by default on a tablet, so a resting hand never leaves a mark. */
    var fingerWrites by mutableStateOf(settings.getBoolean(fingerKey, phone))
        private set

    /** Whether the toolbar is there. A phone only shows what was written on a tablet. */
    val out get() = !phone

    /** Whether the tutor also gets the pages around what was circled. */
    var tellAround by mutableStateOf(settings.getBoolean("tellAround", true))
        private set

    fun tellAround(on: Boolean) {
        tellAround = on
        settings.edit { putBoolean("tellAround", on) }
    }

    /** Copied ink and items, kept while the app is open so they can go to another page. */
    var clipboard by mutableStateOf(Copied())
        private set

    /** Whether that is a snapshot, which can be put down with any tool in hand. */
    var snapped by mutableStateOf(false)
        private set

    /** When that was, to tell whether something newer was copied in another app. */
    var copiedAt = 0L
        private set

    fun copy(copied: Copied, snapshot: Boolean = false) {
        copiedAt = System.currentTimeMillis()
        clipboard = copied
        snapped = snapshot
    }

    /** Where to go in the document that opens next, or in the open one. */
    var goal by mutableStateOf<Goal?>(null)

    /** The same in every document, and remembered. */
    val edge get() = docked ?: if (phone && !sideways) Edge.Bottom else Edge.Right
    private var docked by mutableStateOf(Edge.entries.find { it.name == settings.getString(edgeKey, null) })

    /** What the toolbar covers of a page's height, in dp. */
    val clearTop get() = if (out) edge.clearTop else 0f
    val clearBottom get() = if (out) edge.clearBottom else 0f

    /** Whether the window is wider than high. Until an edge is chosen, a phone has its toolbar along the short side. */
    var sideways by mutableStateOf(false)

    fun dock(to: Edge) {
        docked = to
        settings.edit { putString(edgeKey, to.name) }
    }

    /** What the toolbar covers of the open page, in pixels from the page's corner. Empty when there is none. */
    var toolbarAt by mutableStateOf(IntRect.Zero)

    private val readers = mutableStateMapOf<String, Boolean>()

    /** Whether a document is only being read, with all that writes put away. Remembered for each one, on this device. */
    fun readingMode(doc: String): Boolean = readers[doc] ?: settings.getBoolean("read:$doc", false)

    fun readingMode(doc: String, on: Boolean) {
        readers[doc] = on
        settings.edit { if (on) putBoolean("read:$doc", true) else remove("read:$doc") }
    }

    /** How each document was moved and zoomed when it was left, by its id. Kept while the app is open. */
    val places = mutableMapOf<String, Viewport>()

    /** The page a document was left at, to show it there on its card. Null for its first page. */
    fun lastPage(doc: String): String? = settings.getString("page:$doc", null)

    /** Documents that were left with the whole width of the page in view, to open so again when the screen was turned. */
    val wholes = mutableSetOf<String>()

    /** The number of the page each document is at, or was left at. Null when that is not known. */
    fun pageNumber(doc: String): Int? = numbers[doc] ?: settings.getInt("number:$doc", 0).takeIf { it > 0 } ?: 1.takeIf { lastPage(doc) == null }
    private val numbers = mutableStateMapOf<String, Int>()

    fun turnedTo(doc: String, number: Int) {
        numbers[doc] = number
    }

    /** The PDF that was open last beside a notebook. */
    fun lastBeside(doc: String): String? = settings.getString("beside:$doc", null)

    fun openedBeside(doc: String, pdf: String) {
        if (pdf != lastBeside(doc)) settings.edit { putString("beside:$doc", pdf) }
    }

    private val hidden = mutableStateMapOf<String, Set<String>>()

    /** The PDFs of a notebook whose tabs were put away. Only on this device: they stay attached. */
    fun hiddenPdfs(doc: String): Set<String> = hidden[doc] ?: settings.getStringSet("hidden:$doc", null).orEmpty()

    fun hidePdf(doc: String, pdf: String, hide: Boolean) {
        val now = if (hide) hiddenPdfs(doc) + pdf else hiddenPdfs(doc) - pdf
        hidden[doc] = now
        settings.edit { putStringSet("hidden:$doc", now) }
        if (hide && splitPdf(doc) == pdf) split(doc, null)
    }

    private val splits = mutableStateMapOf<String, String>()

    /** The PDF that shares the screen with a notebook, or null while the screen is not split. */
    fun splitPdf(doc: String): String? = (splits[doc] ?: settings.getString("split:$doc", null))?.ifEmpty { null }

    fun split(doc: String, pdf: String?) {
        splits[doc] = pdf.orEmpty()
        settings.edit { if (pdf == null) remove("split:$doc") else putString("split:$doc", pdf) }
    }

    /** How much of a split screen the notes take. */
    var splitShare by mutableStateOf(settings.getFloat("splitShare", 0.5f))
        private set

    fun splitShare(share: Float) {
        splitShare = share.coerceIn(0.3f, 0.7f)
        settings.edit { putFloat("splitShare", splitShare) }
    }

    /** What was last read in the side panel of a document. */
    fun beside(doc: String): String? = besides[doc] ?: settings.getString("reader:$doc", null)
    private val besides = mutableStateMapOf<String, String>()

    fun readBeside(host: String, doc: Doc) {
        besides[host] = doc.id
        settings.edit { putString("reader:$host", doc.id) }
    }

    /** How documents in the side panel were moved and zoomed when they were left. A page that fills the screen has other measures. */
    private val placesBeside = mutableMapOf<String, Viewport>()
    fun placeBeside(doc: String) = placesBeside[doc]

    /** Wherever a document was read last, there it goes on. */
    fun leaveBeside(doc: String, at: Viewport, page: String?, number: Int) {
        if (page != lastPage(doc)) places -= doc
        placesBeside[doc] = at
        settings.edit {
            putString("page:$doc", page)
            putInt("number:$doc", number)
        }
        numbers[doc] = number
    }

    /** Whether a piece was ever dragged over. Until then it is explained. */
    var hasGrabbed by mutableStateOf(settings.getBoolean("hasGrabbed", false))
        private set

    fun grabbed() {
        if (hasGrabbed) return
        hasGrabbed = true
        settings.edit { putBoolean("hasGrabbed", true) }
    }

    /** Goes from the notes to the PDF that was open last beside them, or back. Null when there is none. */
    var flip by mutableStateOf<(() -> Unit)?>(null)

    /** Where the open page lies in the window, in pixels, for the tabs over it. Null when they would be in the way. */
    var pageAt by mutableStateOf<IntRect?>(null)

    fun leave(doc: String, at: Viewport, page: String?, whole: Boolean = false) {
        places[doc] = at
        if (page != lastPage(doc)) placesBeside -= doc
        if (whole) wholes += doc else wholes -= doc
        if (page != lastPage(doc)) settings.edit { putString("page:$doc", page) }
        numbers[doc]?.let { if (it != settings.getInt("number:$doc", 0)) settings.edit { putInt("number:$doc", it) } }
    }

    /** What can be undone in documents left through a card on them, for coming back. By their id. */
    val histories = mutableMapOf<String, History>()

    /** The card that has just grown into the document being opened. */
    var arriving: Growing? = null

    /**
     * What covers the whole app, such as the drawing suite. It is drawn in the app's own window,
     * because ink in a second window trails the pen.
     */
    var cover by mutableStateOf<(@Composable () -> Unit)?>(null)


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

    /** The colors that were picked for this kind of pen. */
    fun palette(kind: StrokeKind) = if (kind == StrokeKind.Pen) choices.penColors else choices.highlighterColors

    fun keep(kind: StrokeKind, palette: Palette) {
        if (kind == StrokeKind.Pen) choices.penColors = palette else choices.highlighterColors = palette
    }

    /** The pen whose color the next tap on the page chooses, or null when a tap does what it always does. */
    var dropper by mutableStateOf<StrokeKind?>(null)

    /** The color found there, for the menu of that pen to go on with. */
    var dropped by mutableStateOf<Pair<StrokeKind, Int>?>(null)

    fun letFingerWrite(on: Boolean) {
        fingerWrites = on
        save()
    }

    /** All that is chosen once for the whole app, for a backup. */
    fun chosen(): Map<String, String> = choices.save() + mapOf(fingerKey to "$fingerWrites", edgeKey to edge.name)

    fun restore(from: Map<String, String>) {
        choices.restore(from)
        from[fingerKey]?.toBooleanStrictOrNull()?.let(::letFingerWrite)
        from[edgeKey]?.let { name -> Edge.entries.find { it.name == name } }?.let(::dock)
    }

    private fun save() = settings.edit {
        putString("pens", write(pens))
        putString("highlighters", write(highlighters))
        putInt("pen", pen)
        putInt("highlighter", highlighter)
        putBoolean(fingerKey, fingerWrites)
    }

    private fun write(presets: List<Preset>) = presets.joinToString(";")

    private fun read(key: String): List<Preset>? = settings.getString(key, null)?.split(';')?.mapNotNull(Preset::of)?.takeIf { it.size == PRESETS }
}
