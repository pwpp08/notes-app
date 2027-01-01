package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.words.tr

/**
 * The line between the two pages of a split screen, [share] of the way across, or down when they are
 * [stacked]. Dragging it gives one of them more room.
 */
@Composable
internal fun SplitDivider(stacked: Boolean, share: Float, onShare: (Float) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val now by rememberUpdatedState(share)
    val length = if (stacked) constraints.maxHeight else constraints.maxWidth
    val grip = 24.dp
    val place = if (stacked) Modifier.offset(y = maxHeight * share - grip / 2).fillMaxWidth().height(grip)
    else Modifier.offset(x = maxWidth * share - grip / 2).fillMaxHeight().width(grip)
    Box(
        place.pointerInput(stacked, length) {
            // Where the finger would have it, which can be further than it goes.
            var wanted = 0f
            detectDragGestures(onDragStart = { wanted = now }) { change, by ->
                change.consume()
                wanted += (if (stacked) by.y else by.x) / length
                onShare(wanted)
            }
        }.semantics { contentDescription = tr("Resize split screen") },
        contentAlignment = Alignment.Center,
    ) {
        Box((if (stacked) Modifier.fillMaxWidth().height(2.dp) else Modifier.fillMaxHeight().width(2.dp)).background(colors.line))
        Box(Modifier.size(if (stacked) 40.dp else 6.dp, if (stacked) 6.dp else 40.dp).background(colors.ink3, CircleShape))
    }
}
