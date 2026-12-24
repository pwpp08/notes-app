package io.github.pwpp08.notes.ui.panel

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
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
fun WithSidePanel(state: SidePanelState, tabs: List<PanelTab>, size: PanelSize, page: @Composable () -> Unit) {
    if (LocalRoom.current.phone) Box(Modifier.fillMaxSize()) {
        page()
        PhonePanel(state, tabs)
    } else {
        val below = LocalRoom.current.panelBelow
        // One layout for both ways, so that the page is not opened anew when the tablet turns.
        Layout({
            Box { SidePanel(state, tabs, size, below) }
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

/** How large the panel was dragged, the same in every document, and remembered. */
class PanelSize(private val settings: SharedPreferences) {
    /** Below the page, with the space around it. */
    var high by mutableStateOf(settings.getFloat("panelHigh", 428f).dp)

    /** Beside the page, with the space around it. */
    var wide by mutableStateOf(settings.getFloat("panelWide", 442f).dp)

    /** What it is on the screen, which can be less than what was chosen, and the most it can be there. */
    internal var shown = 0.dp
    internal var most = 0.dp

    internal fun drag(below: Boolean, by: Dp) {
        val to = (shown + by).coerceIn(minOf(LEAST, most), most)
        // Until the next frame has drawn it, the next step goes on from here.
        shown = to
        if (below) high = to else wide = to
    }

    internal fun save() = settings.edit {
        putFloat("panelHigh", high.value)
        putFloat("panelWide", wide.value)
    }
}

private val LEAST = 260.dp

/** The panel itself. It takes no room at all while it is closed. */
@Composable
private fun SidePanel(state: SidePanelState, tabs: List<PanelTab>, size: PanelSize, below: Boolean) {
    val tab = state.current(tabs) ?: return
    // Pages are as wide as their pictures.
    val sizable = below || tab.width >= 400.dp
    Box(if (sizable) Modifier.sized(size, below) else Modifier.atMost(tab.width + 16.dp)) {
        Column(
            Modifier.padding(start = 16.dp, top = 12.dp, end = if (below) 16.dp else if (sizable) 14.dp else 0.dp, bottom = 16.dp).fillMaxSize()
                .shadow(8.dp, NotesShapes.panel).background(colors.glass)
                .stopTaps()
                .padding(start = 10.dp, top = if (below) 18.dp else 10.dp, end = 10.dp, bottom = 10.dp),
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
        if (sizable) Grip(size, below, Modifier.align(if (below) Alignment.TopCenter else Alignment.CenterEnd))
    }
}

/** The edge towards the page. Dragging it makes the panel larger or smaller. */
@Composable
private fun Grip(size: PanelSize, below: Boolean, modifier: Modifier) = Box(
    // From the space beside the panel to where its content begins.
    (if (below) modifier.fillMaxWidth().height(30.dp).padding(horizontal = 16.dp) else modifier.fillMaxHeight().width(24.dp).padding(vertical = 16.dp))
        .pointerInput(size, below) {
            if (below) detectVerticalDragGestures(onDragEnd = size::save, onDragCancel = size::save) { change, by ->
                change.consume()
                size.drag(true, -by.toDp())
            } else detectHorizontalDragGestures(onDragEnd = size::save, onDragCancel = size::save) { change, by ->
                change.consume()
                size.drag(false, by.toDp())
            }
        }
        .semantics { contentDescription = "Resize side panel" },
) {
    val bar = if (below) Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp).size(40.dp, 4.dp) else Modifier.align(Alignment.CenterStart).padding(start = 3.dp).size(4.dp, 40.dp)
    Box(bar.background(colors.ink3.copy(alpha = .5f), CircleShape))
}

/** As large as it was dragged, as long as that leaves a page to write on. */
private fun Modifier.sized(size: PanelSize, below: Boolean) = layout { measurable, limits ->
    val room = if (below) limits.maxHeight else limits.maxWidth
    size.most = maxOf(room / 2, room - (if (below) 200.dp else 380.dp).roundToPx()).toDp()
    size.shown = minOf(if (below) size.high else size.wide, size.most)
    val length = size.shown.roundToPx()
    val placed = measurable.measure(if (below) Constraints.fixed(limits.maxWidth, length) else Constraints.fixed(length, limits.maxHeight))
    layout(placed.width, placed.height) { placed.place(0, 0) }
}

/** Never more than half of a narrow screen, so that there is always a page to write on. */
private fun Modifier.atMost(width: Dp) = layout { measurable, limits ->
    val w = minOf(width.roundToPx(), limits.maxWidth / 2)
    val placed = measurable.measure(Constraints.fixed(w, limits.maxHeight))
    layout(w, placed.height) { placed.place(0, 0) }
}
