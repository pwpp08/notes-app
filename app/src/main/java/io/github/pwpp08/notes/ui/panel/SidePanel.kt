package io.github.pwpp08.notes.ui.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.ToolButton
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes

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
fun WithSidePanel(state: SidePanelState, tabs: List<PanelTab>, page: @Composable () -> Unit) {
    if (LocalRoom.current.phone) Box(Modifier.fillMaxSize()) {
        page()
        PhonePanel(state, tabs)
    } else {
        val below = LocalRoom.current.panelBelow
        // One layout for both ways, so that the page is not opened anew when the tablet turns.
        Layout({
            Box { SidePanel(state, tabs, below, Modifier.padding(start = 16.dp, top = 12.dp, bottom = 16.dp, end = if (below) 16.dp else 0.dp)) }
            Box(propagateMinConstraints = true) { page() }
        }, Modifier.fillMaxSize()) { (side, rest), limits ->
            val panel = side.measure(limits.copy(minWidth = 0, minHeight = 0))
            val x = if (below) 0 else panel.width
            val y = if (below) panel.height else 0
            val sheet = rest.measure(Constraints.fixed(limits.maxWidth - x, limits.maxHeight - y))
            layout(limits.maxWidth, limits.maxHeight) {
                panel.place(0, if (below) sheet.height else 0)
                sheet.place(x, 0)
            }
        }
    }
}

/** The panel itself. It takes no room at all while it is closed. */
@Composable
private fun SidePanel(state: SidePanelState, tabs: List<PanelTab>, below: Boolean, modifier: Modifier) {
    val tab = state.current(tabs) ?: return
    Column(
        modifier.then(if (below) Modifier.low(400.dp) else Modifier.atMost(tab.width).fillMaxHeight())
            .shadow(8.dp, NotesShapes.panel).background(colors.glass)
            .stopTaps()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(R.drawable.ic_panel_left_close, "Close side panel", state::close)
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Row(Modifier.clip(NotesShapes.control).background(colors.surface).horizontalScroll(rememberScrollState())) {
                    for (t in tabs) ToolButton(t.label, t.icon, t === tab, tint = t.tint ?: colors.ink) { state.show(t.id) }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { key(tab.id) { tab.content() } }
    }
}

/** Never more than half of a narrow screen, so that there is always a page to write on. */
private fun Modifier.atMost(width: Dp) = layout { measurable, limits ->
    val w = minOf(width.roundToPx(), limits.maxWidth / 2)
    val placed = measurable.measure(Constraints(w, w, limits.minHeight, limits.maxHeight))
    layout(w, placed.height) { placed.place(0, 0) }
}

/** As wide as there is room, and never more than half as high, so that the page keeps the larger part. */
private fun Modifier.low(height: Dp) = layout { measurable, limits ->
    val placed = measurable.measure(Constraints.fixed(limits.maxWidth, minOf(height.roundToPx(), limits.maxHeight / 2)))
    layout(placed.width, placed.height) { placed.place(0, 0) }
}
