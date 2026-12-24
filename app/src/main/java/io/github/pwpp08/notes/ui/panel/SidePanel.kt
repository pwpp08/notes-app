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

    /** On an upright phone, whether the panel takes the whole height and not just the lower part. */
    var tall by mutableStateOf(false)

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

/** A page with the panel on its left, or below it on an upright phone. */
@Composable
fun WithSidePanel(state: SidePanelState, tabs: List<PanelTab>, page: @Composable () -> Unit) {
    val room = LocalRoom.current
    if (!room.phone || !room.upright) {
        Row(Modifier.fillMaxSize()) {
            SidePanel(state, tabs, if (room.phone) Modifier.padding(start = 8.dp, top = 4.dp, bottom = 8.dp) else Modifier.padding(start = 16.dp, top = 12.dp, bottom = 16.dp))
            Box(Modifier.weight(1f)) { page() }
        }
        return
    }
    Layout(listOf(page, { SidePanel(state, tabs, Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp), below = true) })) { (under, panel), limits ->
        val all = limits.maxHeight
        val height = when {
            panel.isEmpty() -> 0
            state.tall -> all
            // The keyboard may leave less than the panel needs, and then it lies over the page.
            else -> maxOf(all * 3 / 5, 400.dp.roundToPx()).coerceAtMost(all)
        }
        val rest = maxOf(all - height, minOf(all, 200.dp.roundToPx()))
        val placed = under.map { it.measure(Constraints.fixed(limits.maxWidth, rest)) }
        val low = panel.map { it.measure(Constraints.fixed(limits.maxWidth, height)) }
        layout(limits.maxWidth, all) {
            placed.forEach { it.place(0, 0) }
            low.forEach { it.place(0, all - height) }
        }
    }
}

/** The panel itself. It takes no room at all while it is closed. */
@Composable
private fun SidePanel(state: SidePanelState, tabs: List<PanelTab>, modifier: Modifier, below: Boolean = false) {
    val tab = state.current(tabs) ?: return
    Column(
        modifier.then(if (below) Modifier.fillMaxWidth() else Modifier.atMost(tab.width)).fillMaxHeight()
            .shadow(8.dp, NotesShapes.panel).background(colors.glass)
            .stopTaps()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(R.drawable.ic_panel_left_close, "Close side panel", state::close)
            if (below) IconButton(
                if (state.tall) R.drawable.ic_minimize_2 else R.drawable.ic_maximize_2,
                if (state.tall) "Make side panel smaller" else "Make side panel larger", { state.tall = !state.tall },
            )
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
