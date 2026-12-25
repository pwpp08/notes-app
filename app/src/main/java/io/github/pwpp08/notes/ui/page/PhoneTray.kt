package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.widgets.WidgetHost
import io.github.pwpp08.notes.ui.widgets.WidgetTools
import io.github.pwpp08.notes.words.tr

/** How much of the right side the tray takes, for what lies beside it. */
val TRAY = 78.dp

/** All that floats over a document on a small screen instead of the toolbar: its widgets and the side panel. */
@Composable
internal fun PhoneTray(host: WidgetHost?, panelOpen: Boolean, onPanel: () -> Unit, modifier: Modifier) =
    CompositionLocalProvider(LocalEdge provides Edge.Right) {
        Column(modifier.padding(10.dp).tray().stopTaps(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            host?.let { White { WidgetTools(it) } }
            White { ToolButton(tr("Side panel"), if (panelOpen) R.drawable.ic_panel_left_close else R.drawable.ic_panel_left_open, panelOpen, onClick = onPanel) }
        }
    }

@Composable
private fun White(content: @Composable () -> Unit) = Box(Modifier.background(colors.surface, NotesShapes.control)) { content() }
