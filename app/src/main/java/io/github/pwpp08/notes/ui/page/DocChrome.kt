package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.words.tr

/**
 * What an open document needs from the app around it. A notebook or canvas hides the sidebar, tabs
 * and header so that only the toolbar is left, and [BackButton] in the corner.
 */
class DocChrome(
    val showHeader: Boolean,
    /** Null where the header is never there, as on a phone. */
    val onToggleHeader: (() -> Unit)?,
    val onBack: (() -> Unit)?,
    /** Names where Back leads, when it is a document that this one was opened from. */
    val backLabel: String?,
    val onHome: () -> Unit,
)

internal val LocalDocChrome = compositionLocalOf<DocChrome?> { null }

/** The way out of a document whose header is hidden, in the upper left corner whatever the zoom. */
@Composable
internal fun BackButton(chrome: DocChrome, tools: Tools) = Box(
    Modifier.offset { backAt(tools.toolbarAt, tools.edge.upright) }.tray().stopTaps().clip(NotesShapes.control).background(colors.surface),
) {
    ToolButton(chrome.backLabel ?: tr("Back"), R.drawable.ic_arrow_left, false, onClick = chrome.onBack ?: chrome.onHome)
}

/** The corner, or beside a [toolbar] so long that it reaches into it. */
internal fun Density.backAt(toolbar: IntRect, upright: Boolean): IntOffset {
    val edge = 16.dp.roundToPx()
    val gap = 8.dp.roundToPx()
    // A button of 48dp in its tray.
    val end = edge + 58.dp.roundToPx() + gap
    return when {
        toolbar.isEmpty || toolbar.left >= end || toolbar.top >= end -> IntOffset(edge, edge)
        upright -> IntOffset(toolbar.right + gap, edge)
        else -> IntOffset(edge, toolbar.bottom + gap)
    }
}
