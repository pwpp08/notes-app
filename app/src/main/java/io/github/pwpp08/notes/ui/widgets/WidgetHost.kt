package io.github.pwpp08.notes.ui.widgets

import android.graphics.Bitmap
import android.media.RingtoneManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.cards.FlashcardWidget
import io.github.pwpp08.notes.cards.LocalCards
import io.github.pwpp08.notes.data.DocWidgets
import io.github.pwpp08.notes.data.WidgetColor
import io.github.pwpp08.notes.data.WidgetKind
import io.github.pwpp08.notes.data.WidgetRow
import io.github.pwpp08.notes.data.WidgetStore
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.panel.PanelTab
import io.github.pwpp08.notes.ui.panel.SidePanelState
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter

/** What sets the kinds of widgets apart, apart from what is in them. Sizes are in dp. */
class WidgetLook(
    val name: String,
    val about: String,
    val icon: Int,
    val color: WidgetColor,
    val width: Float,
    val height: Float,
    val minWidth: Float,
    val minHeight: Float,
)

val WidgetKind.look get() = looks.getValue(this)

private val looks get() = mapOf(
    WidgetKind.Timer to WidgetLook(tr("Timer"), tr("Focus and rest in turns"), R.drawable.ic_timer, WidgetColor.Blue, 216f, 264f, 200f, 220f),
    WidgetKind.Todo to WidgetLook(tr("To-do"), tr("A short list to tick off"), R.drawable.ic_list_todo, WidgetColor.Orange, 300f, 260f, 220f, 180f),
    WidgetKind.Calculator to WidgetLook(tr("Calculator"), tr("Simple or scientific"), R.drawable.ic_calculator, WidgetColor.Orange, 300f, 520f, 260f, 380f),
    WidgetKind.Browser to WidgetLook(tr("Browser"), tr("Any website"), R.drawable.ic_globe, WidgetColor.Blue, 420f, 480f, 300f, 260f),
    WidgetKind.YouTube to WidgetLook("YouTube", tr("Watch while you write"), R.drawable.ic_square_play, WidgetColor.Red, 440f, 440f, 300f, 280f),
    WidgetKind.Document to WidgetLook(tr("Document"), tr("A PDF or picture to look at"), R.drawable.ic_file_text, WidgetColor.Green, 420f, 520f, 260f, 260f),
    WidgetKind.Graph to WidgetLook(tr("Graph"), tr("Draw functions of x"), R.drawable.ic_chart_spline, WidgetColor.Green, 440f, 360f, 280f, 300f),
    WidgetKind.Flashcards to WidgetLook(tr("Flashcards"), tr("Review beside your notes"), R.drawable.ic_gallery_vertical_end, WidgetColor.Green, 400f, 440f, 300f, 320f),
)

@Composable
fun WidgetColor.color(): Color = when (this) {
    WidgetColor.Blue -> colors.blue
    WidgetColor.Green -> colors.green
    WidgetColor.Orange -> colors.orange
    WidgetColor.Red -> colors.red
}

@Composable
fun WidgetColor.soft(): Color = when (this) {
    WidgetColor.Blue -> colors.blueSoft
    WidgetColor.Green -> colors.greenSoft
    WidgetColor.Orange -> colors.orangeSoft
    WidgetColor.Red -> colors.pinkSoft
}

val WidgetRow.name get() = title?.takeIf { it.isNotBlank() } ?: kind.look.name

val WidgetRow.frame get() = Frame(x, y, width, height)

private val WidgetKind.web get() = this == WidgetKind.Browser || this == WidgetKind.YouTube

/** The widgets of the open document and where each of them is on screen. */
class WidgetHost(val widgets: DocWidgets, val side: SidePanelState) {
    /** The kinds that can be had here. A phone leaves the rest to the tablet, where they stay as they are. */
    var kinds: List<WidgetKind> = WidgetKind.entries

    /** All widgets of the document that can be shown here. */
    val rows get() = widgets.rows.filter { it.kind in kinds }

    /** The one that fills the whole page for now. */
    var expanded by mutableStateOf<String?>(null)

    /** Where the ones in mini size are, for as long as the document stays open. */
    val minis = mutableStateMapOf<String, Frame>()

    /** The one that was opened last, which grows out of its side of the screen. */
    var opened: String? = null
        private set

    /** Sums under way last as long as the document stays open. */
    private val calculators = mutableMapOf<String, Calculator>()
    fun calculator(id: String) = calculators.getOrPut(id) { Calculator() }

    /** Movable, so that a video plays on while its widget goes into the side panel. */
    private val contents = mutableMapOf<String, @Composable () -> Unit>()
    fun content(id: String) = contents.getOrPut(id) {
        movableContentOf {
            widgets[id]?.let {
                Box(Modifier.fillMaxSize()) {
                    WidgetContent(this@WidgetHost, it)
                    if (framing == id) SnapshotFrame(this@WidgetHost, it)
                }
            }
        }
    }

    /** The one that a snapshot is being taken of. */
    var framing by mutableStateOf<String?>(null)

    /** Takes a snapshot to the page, or null when it could not be taken. */
    var onSnapshot: (Bitmap?, WidgetRow) -> Unit = { _, _ -> }

    /** Shows the frame that says which part of a widget goes on the page. */
    fun frame(id: String) {
        // Whatever lies over it would be in the picture too.
        widgets.toFront(id)
        framing = id
    }

    /** The room for floating widgets in dp, set by the layer that draws them. */
    var area = 800f to 600f

    /** Whether widgets can be put away at the sides and made mini, which is for the tablet only. */
    var windows = true

    /** On a phone a widget takes most of the width. */
    var phone = false

    fun add(kind: WidgetKind) {
        val look = kind.look
        expanded = null
        val (areaWidth, areaHeight) = area
        val at = if (phone) {
            val width = (areaWidth - 2 * Frame.EDGE).coerceIn(look.minWidth, 360f)
            val height = minOf(maxOf(look.height, 440f), areaHeight - 2 * Frame.EDGE)
            val lower = 32f * floating.count { it.id !in minis }
            Frame(Frame.EDGE, (areaHeight - height) / 2 + lower, width, height).within(areaWidth, areaHeight)
        } else Frame.free(look.width, look.height, floating.map { minis[it.id] ?: it.frame }, areaWidth, areaHeight)
        opened = widgets.add(kind, look.color, at.x, at.y, at.width, at.height).id
    }

    /** Opens a URL directly in a new Browser web widget on the current document. */
    fun openUrl(url: String) {
        val kind = WidgetKind.Browser
        val look = kind.look
        expanded = null
        val (areaWidth, areaHeight) = area
        val at = if (phone) {
            val width = (areaWidth - 2 * Frame.EDGE).coerceIn(look.minWidth, 360f)
            val height = minOf(maxOf(look.height, 440f), areaHeight - 2 * Frame.EDGE)
            val lower = 32f * floating.count { it.id !in minis }
            Frame(Frame.EDGE, (areaHeight - height) / 2 + lower, width, height).within(areaWidth, areaHeight)
        } else Frame.free(look.width, look.height, floating.map { minis[it.id] ?: it.frame }, areaWidth, areaHeight)
        val created = widgets.add(kind, look.color, at.x, at.y, at.width, at.height)
        widgets.change(created.id) { it.copy(url = url) }
        opened = created.id
    }

    /** From the strip at the edge: the widget of this kind that is there already, or else a new one. */
    fun open(kind: WidgetKind) {
        val row = widgets.rows.filter { it.kind == kind }.maxWithOrNull(compareBy({ !visible(it) }, { it.z })) ?: return add(kind)
        if (!visible(row)) toggle(row) else if (!row.docked) {
            grow(row.id)
            widgets.toFront(row.id)
        }
    }

    /** Back from mini size. */
    fun grow(id: String) {
        minis -= id
    }

    /** Off the page, on the side it was dragged over. */
    fun putAway(id: String, left: Boolean) {
        val row = widgets[id] ?: return
        val x = if (left) Frame.EDGE else area.first - row.width - Frame.EDGE
        if (row.kind.web) resting += id
        forget(id)
        widgets.change(id) { it.copy(x = x, shown = false) }
    }

    private fun forget(id: String) {
        if (expanded == id) expanded = null
        minis -= id
        if (framing == id) framing = null
        if (opened == id) opened = null
    }

    /** Off the page for now, but not docked. */
    val away get() = rows.filter { !it.shown && !it.docked }

    /** Websites that were put away since the document was opened. They stay loaded, and stand still. */
    private val resting = mutableStateSetOf<String>()
    val rested get() = away.filter { it.id in resting }

    /** Whether removing it would lose something that was typed in. */
    fun holdsWork(row: WidgetRow) = widgets.todosOf(row.id).isNotEmpty() || !row.formulas.isNullOrBlank()

    val floating get() = rows.filter { it.shown && !it.docked }

    private fun tab(id: String) = "widget:$id"
    fun visible(row: WidgetRow) = if (row.docked) side.open == tab(row.id) else row.shown

    fun toggle(row: WidgetRow) {
        when {
            row.docked -> if (visible(row)) side.close() else side.show(tab(row.id))
            row.shown -> {
                if (row.kind.web) resting += row.id
                forget(row.id)
                widgets.change(row.id) { it.copy(shown = false) }
            }
            else -> {
                opened = row.id
                widgets.change(row.id) { it.copy(shown = true) }
                widgets.toFront(row.id)
            }
        }
    }

    fun dock(id: String) {
        forget(id)
        widgets.change(id) { it.copy(docked = true, shown = true) }
        side.show(tab(id))
    }

    fun undock(id: String) {
        if (side.open == tab(id)) side.close()
        widgets.change(id) { it.copy(docked = false, shown = true) }
        widgets.toFront(id)
    }

    fun remove(id: String) {
        forget(id)
        resting -= id
        if (side.open == tab(id)) side.close()
        widgets.remove(id)
        contents -= id
        calculators -= id
    }

    /** Docked widgets, as tabs for the side panel. */
    @Composable
    fun tabs(): List<PanelTab> = rows.filter { it.docked }.map { row ->
        PanelTab(tab(row.id), row.name, row.kind.look.icon, row.color.color()) { DockedWidget(this, row) }
    }
}

/** The widgets of a phone. */
val simpleWidgets = listOf(WidgetKind.Timer, WidgetKind.Todo, WidgetKind.Calculator)

/** Null for the moment it takes to read them. */
@Composable
fun rememberWidgets(docId: String, store: WidgetStore, side: SidePanelState): WidgetHost? {
    val host by produceState<WidgetHost?>(null, docId, store) {
        val before = store.arrived.value
        val widgets = store.open(docId)
        value = WidgetHost(widgets, side)
        // The host stays, since a new one would load every web page again.
        store.arrived.filter { it != before }.collect { widgets.reload() }
    }
    host?.let { Timers(it) }
    return host
}

/** Rings when a turn is over, whether or not its timer is in sight. */
@Composable
private fun Timers(host: WidgetHost) {
    val context = LocalContext.current
    for (row in host.widgets.rows) if (row.startedAt != null) key(row.id) {
        LaunchedEffect(row.startedAt, row.turn, row.focusMinutes) {
            while (true) {
                val now = host.widgets.now()
                val timer = Pomodoro(host.widgets[row.id] ?: return@LaunchedEffect)
                val left = timer.left(now)
                if (left == 0L) break
                delay(left)
            }
            // The other tablet has the same timer, and may have gone on to the next turn already.
            host.widgets.change(row.id) { if (it.turn == row.turn && it.startedAt == row.startedAt) Pomodoro(it).next() else it }
            RingtoneManager.getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play()
        }
    }
}

@Composable
private fun WidgetContent(host: WidgetHost, row: WidgetRow) = when (row.kind) {
    WidgetKind.Timer -> TimerWidget(host.widgets, row)
    WidgetKind.Todo -> TodoWidget(host.widgets, row)
    WidgetKind.Calculator -> CalculatorWidget(host.calculator(row.id), row)
    WidgetKind.Browser, WidgetKind.YouTube -> WebWidget(host.widgets, row)
    WidgetKind.Document -> DocumentWidget(host.widgets, row)
    WidgetKind.Graph -> GraphWidget(host.widgets, row)
    WidgetKind.Flashcards -> FlashcardWidget(LocalCards.current, row.deckId) { deck -> host.widgets.change(row.id) { it.copy(deckId = deck) } }
}
