package io.github.pwpp08.notes.settings

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.edit
import io.github.pwpp08.notes.cards.QuizMode
import io.github.pwpp08.notes.cards.Scope
import io.github.pwpp08.notes.data.NoteColor
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.words.Speech
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** What the pen does while its button is held, and what two quick presses above the page change to. */
enum class PenButton(private val said: String) {
    Erase(english("Erase")), Select(english("Select")), Highlight(english("Highlight")),
    Pen1(english("Pen 1")), Pen2(english("Pen 2")), Pen3(english("Pen 3")),
    Snapshot(english("Snapshot")), Ask(english("Ask tutor")), Move(english("Move page")),
    Undo(english("Undo")),

    /** Between the notes and the PDF that goes with them, where there is one. */
    Flip(english("Switch PDF")),
    Write(english("Nothing"));
    val label get() = tr(said)

    /** Which of the pens on the toolbar writes while the button is held. */
    val pen get() = when (this) {
        Pen1 -> 0
        Pen2 -> 1
        Pen3 -> 2
        else -> null
    }

    companion object {
        /** Null for none, and for one that only a newer version knows. */
        fun of(name: String?) = entries.find { it.name == name }
    }
}

/** Where an effective toolbar or toolwheel configuration comes from. */
sealed interface OverrideSource {
    data object App : OverrideSource
    data class Folder(val folderId: String) : OverrideSource
    data object Doc : OverrideSource
}

/** Tools that can be placed on the floating page toolbar. */
enum class ToolbarTool(private val said: String) {
    Widgets(english("Add widget")),
    Paper(english("Paper")),
    Pen(english("Pen")),
    Highlighter(english("Highlighter")),
    Eraser(english("Eraser")),
    Lasso(english("Lasso")),
    Snapshot(english("Snapshot")),
    Image(english("Image")),
    Attach(english("Attach")),
    Undo(english("Undo")),
    Redo(english("Redo")),
    Ask(english("Ask tutor")),
    Record(english("Record")),
    Search(english("Search")),
    ScanPaper(english("Scan paper")),
    AttachPdf(english("Attach a PDF")),
    AddNotebook(english("Add notebook")),
    WriteTogether(english("Write together")),
    MoreTools(english("More tools")),
    SidePanel(english("Side panel")),
    DocMore(english("More")),
    Home(english("Home")),
    Back(english("Back")),

    /** Three dots that recolor the pen or highlighter in hand. Last, so that it joins a full toolbar at the end. */
    Colors(english("Color dots"));
    val label get() = tr(said)
}

/** Ordered customizable items shown on the floating page toolbar. */
data class ToolbarSlots(val slots: List<ToolbarTool>) {
    override fun toString() = slots.joinToString(",") { it.name }

    fun toggle(tool: ToolbarTool): ToolbarSlots = when {
        // Without these two the paper menu and the way out of the document could not be reached.
        tool in REQUIRED -> this
        tool in slots && slots.size > MIN -> ToolbarSlots(slots - tool)
        tool !in slots && slots.size < MAX -> ToolbarSlots(slots + tool)
        else -> this
    }

    fun move(tool: ToolbarTool, by: Int): ToolbarSlots {
        val index = slots.indexOf(tool)
        val target = index + by
        if (index < 0 || target !in slots.indices) return this
        return moveTo(tool, target)
    }

    fun moveTo(tool: ToolbarTool, target: Int): ToolbarSlots {
        val index = slots.indexOf(tool)
        if (index < 0 || target !in slots.indices || index == target) return this
        val copy = slots.toMutableList()
        copy.removeAt(index)
        copy.add(target, tool)
        return ToolbarSlots(copy)
    }

    /**
     * Puts a tool at a place among those that [shows] lets through, which is how a person sees them.
     * Any place past the last one takes it off the toolbar. Gives back the same when that cannot be.
     */
    fun place(tool: ToolbarTool, at: Int, shows: (ToolbarTool) -> Boolean = { true }): ToolbarSlots {
        val others = slots.filter { shows(it) && it != tool }
        val on = tool in slots
        // The place after the last one is still on the toolbar for a tool that comes to it.
        if (at > others.size || at < 0) return if (on) toggle(tool) else this
        val rest = slots - tool
        val next = others.getOrNull(at)?.let(rest::indexOf) ?: others.lastOrNull()?.let { rest.indexOf(it) + 1 } ?: rest.size
        return ToolbarSlots(rest.take(next) + tool + rest.drop(next))
    }

    /** With the color dots beside the pens they belong to, or at the end where there are none. */
    fun withColorDots(): ToolbarSlots {
        val pens = setOf(ToolbarTool.Pen, ToolbarTool.Highlighter, ToolbarTool.Eraser, ToolbarTool.Lasso)
        val at = slots.indexOfLast { it in pens }.let { if (it < 0) slots.size else it + 1 }
        return ToolbarSlots(slots.take(at) + ToolbarTool.Colors + slots.drop(at))
    }

    companion object {
        const val MIN = 3
        val MAX = ToolbarTool.entries.size
        val REQUIRED = setOf(ToolbarTool.Paper, ToolbarTool.MoreTools)
        val DEFAULT = ToolbarSlots(
            listOf(
                ToolbarTool.Pen,
                ToolbarTool.Highlighter,
                ToolbarTool.Eraser,
                ToolbarTool.Lasso,
                ToolbarTool.Colors,
                ToolbarTool.Undo,
                ToolbarTool.Redo,
                ToolbarTool.Attach,
                ToolbarTool.MoreTools,
                ToolbarTool.Snapshot,
                ToolbarTool.SidePanel,
                ToolbarTool.Paper,
                ToolbarTool.DocMore,
            ),
        )

        fun of(text: String): ToolbarSlots? = text.split(',')
            .mapNotNull { name -> ToolbarTool.entries.find { it.name == name.trim() } }
            .distinct()
            .let { chosen -> chosen + REQUIRED.filter { it !in chosen } }
            .take(MAX)
            .takeIf { it.size >= MIN }
            ?.let(::ToolbarSlots)
    }
}

/** Tools available in the pen-button tool wheel. */
enum class WheelTool(private val said: String) {
    Pen1(english("Pen 1")),
    Pen2(english("Pen 2")),
    Pen3(english("Pen 3")),
    Highlighter(english("Highlighter")),
    Eraser(english("Eraser")),
    Lasso(english("Lasso")),
    Ask(english("Ask tutor")),
    Snapshot(english("Snapshot")),
    Text(english("Text")),
    Ruler(english("Ruler")),
    Calipers(english("Calipers")),
    Undo(english("Undo"));
    val label get() = tr(said)
}

/** Ordered customizable slots shown on the tool wheel. */
data class ToolWheelSlots(val slots: List<WheelTool>) {
    override fun toString() = slots.joinToString(",") { it.name }

    fun toggle(tool: WheelTool): ToolWheelSlots = when {
        tool in slots && slots.size > MIN -> ToolWheelSlots(slots - tool)
        tool !in slots && slots.size < MAX -> ToolWheelSlots(slots + tool)
        else -> this
    }

    fun move(tool: WheelTool, by: Int): ToolWheelSlots {
        val index = slots.indexOf(tool)
        val target = index + by
        if (index < 0 || target !in slots.indices) return this
        return moveTo(tool, target)
    }

    fun moveTo(tool: WheelTool, target: Int): ToolWheelSlots {
        val index = slots.indexOf(tool)
        if (index < 0 || target !in slots.indices || index == target) return this
        val copy = slots.toMutableList()
        copy.removeAt(index)
        copy.add(target, tool)
        return ToolWheelSlots(copy)
    }

    fun replace(old: WheelTool, with: WheelTool): ToolWheelSlots {
        val index = slots.indexOf(old)
        if (index < 0 || with in slots) return this
        val copy = slots.toMutableList()
        copy[index] = with
        return ToolWheelSlots(copy)
    }

    companion object {
        const val MIN = 3
        val MAX = WheelTool.entries.size
        val DEFAULT = ToolWheelSlots(
            listOf(WheelTool.Pen1, WheelTool.Highlighter, WheelTool.Eraser, WheelTool.Lasso, WheelTool.Ask, WheelTool.Undo),
        )

        fun of(text: String): ToolWheelSlots? = text.split(',')
            .mapNotNull { name -> WheelTool.entries.find { it.name == name.trim() } }
            .distinct()
            .take(MAX)
            .takeIf { it.size >= MIN }
            ?.let(::ToolWheelSlots)
    }
}

/** How much harder pressing thickens a line, as a share of what the pen does by itself. */
enum class Pressure(private val said: String, val share: Float) { Off(english("Off"), 0f), Light(english("Light#pressure"), 0.5f), Normal(english("Normal"), 1f), Strong(english("Strong"), 1.6f); val label get() = tr(said) }

/** The kinds of question that take turns in a mixed quiz. */
data class QuizTypes(val all: Set<QuizMode>) {
    override fun toString() = all.joinToString(",") { it.name }

    companion object {
        /** Null when none is left that this version knows. */
        fun of(text: String) = text.split(',').mapNotNull { name -> QuizMode.types.find { it.name == name } }.toSet().takeIf { it.isNotEmpty() }?.let(::QuizTypes)
    }
}

/** What the three color dots on the toolbar hold. */
data class QuickColors(val colors: List<Int>) {
    fun with(at: Int, color: Int) = QuickColors(colors.mapIndexed { i, old -> if (i == at) color else old })
    override fun toString() = colors.joinToString(",")

    companion object {
        const val COUNT = 3

        /** Null for anything but three colors. */
        fun of(text: String) = text.split(',').mapNotNull { it.trim().toIntOrNull() }.takeIf { it.size == COUNT }?.let(::QuickColors)
    }
}

/** Colors a person picked for themselves, in the order they were added. */
data class Palette(val colors: List<Int> = emptyList()) {
    val isFull get() = colors.size >= MOST

    operator fun plus(color: Int) = if (color in colors || isFull) this else Palette(colors + color)
    operator fun minus(color: Int) = Palette(colors - color)
    override fun toString() = colors.joinToString(",")

    companion object {
        const val MOST = 12
        fun of(text: String) = Palette(text.split(',').mapNotNull { it.trim().toIntOrNull() }.distinct().take(MOST))
    }
}

/** Which app plays a video that is tapped. */
enum class VideoApp(private val said: String) { Automatic(english("Automatic")), Morphe("Morphe"), YouTube("YouTube"), Notes(english("In Notely")); val label get() = tr(said) }

/** Sort order remembered per folder or space. */
enum class FolderSort(private val said: String) {
    EditedDesc(english("Newest first")),
    EditedAsc(english("Oldest first")),
    NameAsc(english("Name A–Z")),
    NameDesc(english("Name Z–A")),
    CreatedDesc(english("Created newest"));
    val label get() = tr(said)

    companion object {
        fun of(name: String?) = entries.find { it.name == name } ?: EditedDesc
    }
}

/** What a quick two-finger tap on the page does. */
enum class TwoFingerTap(private val said: String) {
    Undo(english("Undo")),
    Redo(english("Redo")),
    LastTool(english("Last tool")),
    Lasso(english("Lasso")),
    None(english("Nothing"));
    val label get() = tr(said)

    companion object {
        fun of(name: String?) = entries.find { it.name == name }
    }
}

/** A favorite pen or highlighter. [name] tells it from the others; whoever did not give it one sees what it is instead. */
data class SavedPenPreset(
    val name: String,
    val color: Int,
    val size: Float,
    val look: String? = null,
) {
    val highlights get() = look == HIGHLIGHTER

    /** Null when nobody named it. */
    val ownName get() = name.takeIf { it != unnamed(color, size, look).name }

    fun encode(): String = listOf(
        name.replace("|", " ").replace(";", " ").trim(),
        color.toString(),
        size.toString(),
        look.orEmpty(),
    ).joinToString("|")

    companion object {
        const val MOST = 12

        /** Stands where the look of a pen does. */
        const val HIGHLIGHTER = "highlighter"

        fun unnamed(color: Int, size: Float, look: String?) = SavedPenPreset("${look ?: "pen"} $size $color", color, size, look)

        fun decode(raw: String): SavedPenPreset? {
            val parts = raw.split('|')
            if (parts.size < 3) return null
            val name = parts[0].trim().ifEmpty { return null }
            val color = parts[1].toIntOrNull() ?: return null
            val size = parts[2].toFloatOrNull()?.takeIf { it.isFinite() && it in 0.2f..30f } ?: return null
            val look = parts.getOrNull(3)?.ifBlank { null }
            return SavedPenPreset(name, color, size, look)
        }

        fun decodeList(raw: String): List<SavedPenPreset> =
            raw.split(';').mapNotNull(::decode).take(MOST)

        fun encodeList(list: List<SavedPenPreset>): String =
            list.take(MOST).joinToString(";") { it.encode() }
    }
}

/**
 * What the person has chosen on the Settings screen and in the menus of the pens. Screens that read a choice are drawn again
 * when it changes. A new choice takes one line here and a row in SettingsScreen; it is then
 * remembered and goes along in backups.
 */
class Settings(private val saved: SharedPreferences) {
    private val all = mutableListOf<Choice<*>>()

    /** From 0, a soft gray, to 1, pure black. The design's own dark theme is in the middle. */
    var darkness by choice("darkness", 0.5f) { it.toFloatOrNull()?.takeIf { level -> level in 0f..1f } }

    /** Keeps the paper white, with dark ink, while the app around it is dark. */
    var whitePaper by switch("whitePaper", false)

    /** The tag of a [Speech], or empty to speak what the device speaks. */
    var language by choice("language", "") { it }
    val speech get() = Speech.of(language) ?: Speech.ofDevice()

    /** The page the app starts on, as `ui.Place` writes it. `startTrail` says what happens when it is gone. */
    var openOn by choice("openOn", "home") { it }

    var scribbleDeletes by switch("scribbleDeletes", true)

    /** Whether a drawing becomes a clean shape when the pen rests at its end. */
    var holdShapes by switch("holdShapes", true)
    /** What a quick two-finger tap does. Defaults to Undo (or Nothing if the legacy switch was turned off). */
    var twoFingerTap by choice(
        "twoFingerTap",
        if (saved.all["twoFingersUndo"]?.toString()?.toBooleanStrictOrNull() == false) TwoFingerTap.None else TwoFingerTap.Undo,
        TwoFingerTap::of,
    )
    private var legacyTwoFingersUndo by switch("twoFingersUndo", true)
    var twoFingersUndo: Boolean
        get() = twoFingerTap == TwoFingerTap.Undo
        set(on) {
            legacyTwoFingersUndo = on
            twoFingerTap = if (on) TwoFingerTap.Undo else TwoFingerTap.None
        }
    var threeFingersRedo by switch("threeFingersRedo", true)
    /** Locks the current zoom level so pinches do not accidentally zoom in or out. */
    var zoomLocked by switch("zoomLocked", false)
    /** When on, one finger does not pan the canvas; only two fingers pan/zoom. */
    var twoFingerPanOnly by switch("twoFingerPanOnly", false)
    /** Named pen presets saved from the pen menu, encoded as semicolon-separated entries. */
    var savedPenPresetsRaw by choice("savedPenPresets", "") { it }
    val savedPenPresets: List<SavedPenPreset> get() = SavedPenPreset.decodeList(savedPenPresetsRaw)
    fun savePenPreset(preset: SavedPenPreset) {
        val next = (savedPenPresets.filterNot { it.name.equals(preset.name, ignoreCase = true) } + preset).takeLast(SavedPenPreset.MOST)
        savedPenPresetsRaw = SavedPenPreset.encodeList(next)
    }
    /** An empty name takes the given one away again. One that another has already is not taken. */
    fun renamePenPreset(old: String, to: String) {
        val all = savedPenPresets
        val preset = all.find { it.name == old } ?: return
        val clean = to.replace('|', ' ').replace(';', ' ').trim()
        val next = if (clean.isEmpty()) SavedPenPreset.unnamed(preset.color, preset.size, preset.look) else preset.copy(name = clean)
        if (all.any { it !== preset && it.name.equals(next.name, ignoreCase = true) }) return
        savedPenPresetsRaw = SavedPenPreset.encodeList(all.map { if (it === preset) next else it })
    }
    fun removePenPreset(name: String) {
        savedPenPresetsRaw = SavedPenPreset.encodeList(savedPenPresets.filterNot { it.name == name })
    }

    /** Per-folder or per-space sort order stored under `sort:<key>`. */
    private var sortTick by mutableStateOf(0)
    fun sortFor(key: String): FolderSort {
        sortTick // subscribe callers in Compose
        return FolderSort.of(saved.getString("sort:$key", null))
    }
    fun setSort(key: String, sort: FolderSort) {
        saved.edit { putString("sort:$key", sort.name) }
        sortTick++
    }
    /** For every document that has no choice of its own, which is `Doc.penButton`. */
    var penButton by choice("penButton", PenButton.Erase, PenButton::of)
    /** Nothing until someone asks for it, since the button is easily pressed by accident. */
    var penButtonTwice by choice("penButtonTwice", PenButton.Write, PenButton::of)
    var penFlickWheel by switch("penFlickWheel", true)
    /** Vertical fraction (0..1) and optional side ("left"/"right") for the edge widget flyout bar. */
    var widgetStripTop by choice("widgetStripTop", 0f) { it.toFloatOrNull()?.takeIf { f -> f in 0f..1f } }
    var widgetStripSide by choice("widgetStripSide", "") { it }
    var toolbarTools by choice("toolbarTools", ToolbarSlots.DEFAULT, ToolbarSlots::of)
    var wheelTools by choice("wheelTools", ToolWheelSlots.DEFAULT, ToolWheelSlots::of)

    /**
     * The color dots came later. A toolbar that was arranged before gets them once; taken off
     * again, they stay off. Asked for when the app starts.
     */
    fun offerColorDots() {
        if (saved.getBoolean("offeredColorDots", false)) return
        val arranged = saved.getString("toolbarTools", null)?.let(ToolbarSlots::of)
        if (arranged != null && ToolbarTool.Colors !in arranged.slots) toolbarTools = arranged.withColorDots()
        saved.edit { putBoolean("offeredColorDots", true) }
    }

    /** Local per-folder and per-document overrides for toolbar and flick-up toolwheel slots. */
    private var toolOverrideTick by mutableStateOf(0)

    fun toolbarForFolder(folderId: String): ToolbarSlots? {
        toolOverrideTick
        return saved.getString("toolbarFolder:$folderId", null)?.let(ToolbarSlots::of)
    }

    fun setToolbarForFolder(folderId: String, slots: ToolbarSlots?) {
        saved.edit { if (slots == null) remove("toolbarFolder:$folderId") else putString("toolbarFolder:$folderId", slots.toString()) }
        toolOverrideTick++
    }

    fun toolbarForDoc(docId: String): ToolbarSlots? {
        toolOverrideTick
        return saved.getString("toolbarDoc:$docId", null)?.let(ToolbarSlots::of)
    }

    fun setToolbarForDoc(docId: String, slots: ToolbarSlots?) {
        saved.edit { if (slots == null) remove("toolbarDoc:$docId") else putString("toolbarDoc:$docId", slots.toString()) }
        toolOverrideTick++
    }

    fun wheelForFolder(folderId: String): ToolWheelSlots? {
        toolOverrideTick
        return saved.getString("wheelFolder:$folderId", null)?.let(ToolWheelSlots::of)
    }

    fun setWheelForFolder(folderId: String, slots: ToolWheelSlots?) {
        saved.edit { if (slots == null) remove("wheelFolder:$folderId") else putString("wheelFolder:$folderId", slots.toString()) }
        toolOverrideTick++
    }

    fun wheelForDoc(docId: String): ToolWheelSlots? {
        toolOverrideTick
        return saved.getString("wheelDoc:$docId", null)?.let(ToolWheelSlots::of)
    }

    fun setWheelForDoc(docId: String, slots: ToolWheelSlots?) {
        saved.edit { if (slots == null) remove("wheelDoc:$docId") else putString("wheelDoc:$docId", slots.toString()) }
        toolOverrideTick++
    }

    /** Resolves effective toolbar slots walking [docId] → nearest folder in [folderChain] → App default. */
    fun resolveToolbar(docId: String, folderChain: List<String>): Pair<ToolbarSlots, OverrideSource> {
        toolbarForDoc(docId)?.let { return it to OverrideSource.Doc }
        return resolveFolderToolbar(folderChain)
    }

    /** Resolves effective toolbar slots across [folderChain] (nearest first) → App default. */
    fun resolveFolderToolbar(folderChain: List<String>): Pair<ToolbarSlots, OverrideSource> {
        for (folderId in folderChain) {
            toolbarForFolder(folderId)?.let { return it to OverrideSource.Folder(folderId) }
        }
        return toolbarTools to OverrideSource.App
    }

    /** Resolves effective flick-up wheel slots walking [docId] → nearest folder in [folderChain] → App default. */
    fun resolveWheel(docId: String, folderChain: List<String>): Pair<ToolWheelSlots, OverrideSource> {
        wheelForDoc(docId)?.let { return it to OverrideSource.Doc }
        return resolveFolderWheel(folderChain)
    }

    /** Resolves effective flick-up wheel slots across [folderChain] (nearest first) → App default. */
    fun resolveFolderWheel(folderChain: List<String>): Pair<ToolWheelSlots, OverrideSource> {
        for (folderId in folderChain) {
            wheelForFolder(folderId)?.let { return it to OverrideSource.Folder(folderId) }
        }
        return wheelTools to OverrideSource.App
    }

    var pressure by choice("pressure", Pressure.Normal) { name -> Pressure.entries.find { it.name == name } }

    /** Their own colors, beside those that every pen and highlighter offers. */
    var penColors by choice("penColors", Palette(), Palette::of)
    var highlighterColors by choice("highlighterColors", Palette(), Palette::of)

    /** The dots on the toolbar: black or white, blue and red for the pen, yellow, green and pink for the highlighter. */
    var quickPenColors by choice("quickPenColors", QuickColors(listOf(StrokeRow.AUTO, 0xFF0088FF.toInt(), 0xFFFF383C.toInt())), QuickColors::of)
    var quickHighlighterColors by choice("quickHighlighterColors", QuickColors(listOf(0x66FFD60A, 0x6634C759, 0x66FF2D55)), QuickColors::of)

    /** Keeps highlighter at the height where it came down. */
    var keepLevel by switch("keepLevel", false)

    /** How much a shaky hand is smoothed, from 0 for not at all to 1. */
    var steadiness by choice("steadiness", 0f) { it.toFloatOrNull()?.takeIf { much -> much in 0f..1f } }

    /** Whether the eraser takes only what it touches, instead of whole strokes. */
    var erasesParts by switch("erasesParts", false)
    var onlyHighlighter by switch("onlyHighlighter", false)
    var eraserPrecision by switch("eraserPrecision", false)
    var eraserOnlyTape by switch("eraserOnlyTape", false)
    var eraserAutoDeselect by switch("eraserAutoDeselect", false)

    /** How far the eraser reaches around the pen, in dp. */
    var eraserSize by choice("eraserSize", 9f) { it.toFloatOrNull()?.takeIf { size -> size in 2f..60f } }

    /** What the lasso catches, and whether it draws a rectangle instead of a free loop. */
    var lassoRectangular by switch("lassoRectangular", false)
    var lassoInk by switch("lassoInk", true)
    var lassoImages by switch("lassoImages", true)
    var lassoText by switch("lassoText", true)
    var lassoExtras by switch("lassoExtras", true)

    /** The color of new tape and new sticky notes, and how high a strip of tape is, in page units. */
    var tapeColor by choice("tapeColor", NoteColor.Yellow) { name -> NoteColor.entries.find { it.name == name } }
    var tapeHeight by choice("tapeHeight", 30f) { it.toFloatOrNull()?.takeIf { high -> high in 5f..200f } }

    /** Whether the answer to a written sum is shown behind it. */
    var solvesSums by switch("solvesSums", true)
    var autoRefineInk by switch("autoRefineInk", false)
    var spellcheckInk by switch("spellcheckInk", false)
    var autocompleteInk by switch("autocompleteInk", false)

    /** The paper a new notebook starts with. */
    var paper by choice("newPaper", Paper.Grid) { name -> Paper.entries.find { it.name == name } }

    var videoApp by choice("videoApp", VideoApp.Automatic) { name -> VideoApp.entries.find { it.name == name } }

    /** Whether another app's video is asked to open next to the notes instead of over them. */
    var videoBeside by switch("videoBeside", true)

    /** How a quiz asks, of which cards, and which kinds take turns when mixed. */
    var quizMode by choice("quizMode", QuizMode.Mixed) { name -> QuizMode.entries.find { it.name == name } }
    var quizScope by choice("quizScope", Scope.Due) { name -> Scope.entries.find { it.name == name } }
    /** True or false is left out until asked for, since a true statement shows the answer. */
    var quizTypes by choice("quizTypes", QuizTypes(QuizMode.types.toSet() - QuizMode.TrueFalse), QuizTypes::of)

    /** Whether the options of a question wait until they are asked for. */
    var hideOptions by switch("hideOptions", true)
    var allowSpellingMistakes by switch("allowSpellingMistakes", true)
    /** The most wrong letters in one typed answer. Short words are allowed fewer. */
    var spellingSlips by choice("spellingSlips", 2) { it.toIntOrNull()?.takeIf { slips -> slips in 1..3 } }

    /** After how many cards a quiz says how it is going, or 0 for never. */
    var quizPause by choice("quizPause", 5) { it.toIntOrNull()?.takeIf { cards -> cards >= 0 } }
    /** Questions in a practice test, or 0 for every card. */
    var testLength by choice("testLength", 20) { it.toIntOrNull()?.takeIf { cards -> cards >= 0 } }

    /** Every choice as text, for a backup. */
    fun save(): Map<String, String> = all.associate { it.key to it.text }

    /** Takes over the choices of a backup. What it does not know stays as it is. */
    fun restore(from: Map<String, String>) {
        for (choice in all) from[choice.key]?.let(choice::take)
        if ("twoFingerTap" !in from && "twoFingersUndo" in from) {
            twoFingerTap = if (legacyTwoFingersUndo) TwoFingerTap.Undo else TwoFingerTap.None
        }
    }

    private fun switch(key: String, usual: Boolean) = choice(key, usual) { it.toBooleanStrictOrNull() }

    private fun <T : Any> choice(key: String, usual: T, read: (String) -> T?) = Choice(key, usual, read).also { all += it }

    private inner class Choice<T : Any>(val key: String, usual: T, private val read: (String) -> T?) : ReadWriteProperty<Any?, T> {
        private var value by mutableStateOf(saved.all[key]?.toString()?.let(read) ?: usual)
        val text get() = value.let { if (it is Enum<*>) it.name else it.toString() }

        fun take(text: String) {
            put(read(text) ?: return)
        }

        private fun put(next: T) {
            value = next
            saved.edit { if (next is Boolean) putBoolean(key, next) else putString(key, text) }
        }

        override fun getValue(thisRef: Any?, property: KProperty<*>) = value
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) = put(value)
    }
}

val LocalSettings = staticCompositionLocalOf<Settings> { error("No settings") }
