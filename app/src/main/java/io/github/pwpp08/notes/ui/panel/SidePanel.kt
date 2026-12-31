package io.github.pwpp08.notes.ui.panel

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.ToolButton
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.words.tr

/** Which tab of the side panel is open. Anything on the page may open or close it. */
class SidePanelState(open: String? = null, last: String? = null) {
    /** The open tab's id, or null while the panel is closed. */
    var open by mutableStateOf(open)
        private set

    private var last by mutableStateOf(last ?: open)

    fun show(id: String) {
        open = id
        last = id
    }

    fun close() {
        open = null
    }

    /** Closes the panel, or opens it on the tab that was open last. */
    fun toggle(tabs: List<PanelTab>) {
        if (current(tabs) != null) close() else (tabs.find { it.id == last } ?: tabs.firstOrNull())?.let { show(it.id) }
    }

    /** Null when the panel is closed, or when its tab is gone. */
    fun current(tabs: List<PanelTab>) = tabs.find { it.id == open }

    companion object {
        val Saver = Saver<SidePanelState, List<String>>(
            save = { listOf(it.open.orEmpty(), it.last.orEmpty()) },
            restore = { (open, last) -> SidePanelState(open.ifEmpty { null }, last.ifEmpty { null }) },
        )
    }
}

@Composable
fun rememberSidePanel() = rememberSaveable(saver = SidePanelState.Saver) { SidePanelState() }

/** One tab. Its content gets the whole panel under the row of tabs, and nothing is drawn around it. */
class PanelTab(
    val id: String,
    val label: String,
    val icon: Int,
    /** Null for the color of all other icons. */
    val tint: Color? = null,
    val width: Dp = 412.dp,
    val content: @Composable () -> Unit,
)

/** A page with the panel on its left, below it on an upright tablet, or over it on a phone. */
@Composable
fun WithSidePanel(state: SidePanelState, tabs: List<PanelTab>, size: PanelSize, page: @Composable () -> Unit) {
    if (LocalRoom.current.phone) Box(Modifier.fillMaxSize()) {
        page()
        PhonePanel(state, tabs)
    } else {
        val below = LocalRoom.current.panelBelow
        // One layout for both ways, so that the page is not opened anew when the tablet turns.
        Layout({
            Box(propagateMinConstraints = true) { page() }
            Box { SidePanel(state, tabs, size, below) }
        }, Modifier.fillMaxSize()) { (rest, side), limits ->
            val panel = side.measure(limits.copy(minWidth = 0, minHeight = 0))
            val x = if (below) 0 else panel.width
            val y = if (below) panel.height else 0
            size.under = y
            val sheet = rest.measure(Constraints.fixed(limits.maxWidth - x, limits.maxHeight - y))
            layout(limits.maxWidth, limits.maxHeight) {
                sheet.place(x, 0)
                panel.place(0, if (below) sheet.height else 0)
            }
        }
    }
}

/** How large the panel was dragged, the same in every document, and remembered. All with the space around it. */
class PanelSize(private val settings: SharedPreferences) {
    /** Below the page. */
    private var high by mutableStateOf(settings.getFloat("panelHigh", 428f).dp)
    private var broad by mutableStateOf(settings.getFloat("panelBroad", 4000f).dp)

    /** Beside the page. */
    private var wide by mutableStateOf(settings.getFloat("panelWide", 442f).dp)

    /** How many pixels at the bottom of the page the panel lies over. */
    var under by mutableIntStateOf(0)
        internal set

    /** What it is on the screen, which can be less than what was chosen, and the most it can be there. */
    private var shown = DpSize.Zero
    private var most = DpSize.Zero

    /** Its size in this much room, as long as that leaves a page to write on. */
    internal fun fit(room: DpSize, below: Boolean): DpSize {
        most = if (below) DpSize(room.width, maxOf(room.height / 2, room.height - 200.dp)) else DpSize(maxOf(room.width / 2, room.width - 380.dp), room.height)
        shown = if (below) DpSize(minOf(broad, most.width), minOf(high, most.height)) else DpSize(minOf(wide, most.width), room.height)
        return shown
    }

    internal fun drag(below: Boolean, right: Dp, up: Dp) {
        fun Dp.within(most: Dp, least: Dp) = coerceIn(minOf(least, most), most)
        // Until the next frame has drawn it, the next step goes on from here.
        shown = DpSize((shown.width + right).within(most.width, 330.dp), (shown.height + up).within(most.height, 260.dp))
        if (!below) wide = shown.width
        else {
            if (up != 0.dp) high = shown.height
            // Dragged all the way, it stays as wide as the page on any screen.
            if (right != 0.dp) broad = if (shown.width == most.width) 4000.dp else shown.width
        }
    }

    internal fun save() = settings.edit {
        putFloat("panelHigh", high.value)
        putFloat("panelBroad", broad.value)
        putFloat("panelWide", wide.value)
    }
}

/** The panel itself. It takes no room at all while it is closed. */
@Composable
private fun SidePanel(state: SidePanelState, tabs: List<PanelTab>, size: PanelSize, below: Boolean) {
    val tab = state.current(tabs) ?: return
    // Pages are as wide as their pictures.
    val sizable = below || tab.width >= 400.dp
    Box(if (sizable) Modifier.sized(size, below) else Modifier.atMost(tab.width + 8.dp)) {
        Column(
            Modifier.padding(
                start = if (below) 8.dp else 6.dp,
                top = 8.dp,
                end = if (below) 8.dp else if (sizable) 10.dp else 0.dp,
                bottom = 8.dp,
            ).fillMaxSize()
                .shadow(6.dp, NotesShapes.panel).background(colors.glass)
                .stopTaps()
                .padding(start = 6.dp, top = if (below) 16.dp else 6.dp, end = 6.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(R.drawable.ic_panel_left_close, tr("Close side panel"), state::close)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Row(Modifier.clip(NotesShapes.control).background(colors.surface).horizontalScroll(rememberScrollState())) {
                        for (t in tabs) ToolButton(t.label, t.icon, t === tab, tint = t.tint ?: colors.ink) { state.show(t.id) }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { key(tab.id) { tab.content() } }
        }
        if (below) {
            Grip(tr("Resize side panel"), Modifier.align(Alignment.TopCenter).fillMaxWidth().height(30.dp).padding(horizontal = 16.dp), size, { _, y -> size.drag(true, 0.dp, -y) }) {
                Bar(Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp).size(40.dp, 4.dp))
            }
            Grip(tr("Resize side panel sideways"), Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(26.dp).padding(vertical = 16.dp), size, { x, _ -> size.drag(true, x, 0.dp) }) {
                Bar(Modifier.align(Alignment.CenterStart).padding(start = 3.dp).size(4.dp, 40.dp))
            }
            Grip(tr("Resize side panel both ways"), Modifier.align(Alignment.TopEnd).size(36.dp, 30.dp), size, { x, y -> size.drag(true, x, -y) }) {}
        } else if (sizable) Grip(tr("Resize side panel"), Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(24.dp).padding(vertical = 16.dp), size, { x, _ -> size.drag(false, x, 0.dp) }) {
            Bar(Modifier.align(Alignment.CenterStart).padding(start = 3.dp).size(4.dp, 40.dp))
        }
    }
}

/** An edge or corner towards the page, from the space around the panel to where its content begins. Dragging it changes the panel's size. */
@Composable
private fun Grip(name: String, modifier: Modifier, size: PanelSize, onDrag: (x: Dp, y: Dp) -> Unit, mark: @Composable BoxScope.() -> Unit) {
    val drag by rememberUpdatedState(onDrag)
    Box(
        modifier.pointerInput(size) {
            detectDragGestures(onDragEnd = size::save, onDragCancel = size::save) { change, by ->
                change.consume()
                drag(by.x.toDp(), by.y.toDp())
            }
        }.semantics { contentDescription = name },
        content = mark,
    )
}

@Composable
private fun Bar(modifier: Modifier) = Box(modifier.background(colors.ink3.copy(alpha = .5f), CircleShape))

private fun Modifier.sized(size: PanelSize, below: Boolean) = layout { measurable, limits ->
    val to = size.fit(DpSize(limits.maxWidth.toDp(), limits.maxHeight.toDp()), below)
    val placed = measurable.measure(Constraints.fixed(minOf(to.width.roundToPx(), limits.maxWidth), minOf(to.height.roundToPx(), limits.maxHeight)))
    layout(placed.width, placed.height) { placed.place(0, 0) }
}

/** Never more than half of a narrow screen, so that there is always a page to write on. */
private fun Modifier.atMost(width: Dp) = layout { measurable, limits ->
    val w = minOf(width.roundToPx(), limits.maxWidth / 2)
    val placed = measurable.measure(Constraints.fixed(w, limits.maxHeight))
    layout(w, placed.height) { placed.place(0, 0) }
}
