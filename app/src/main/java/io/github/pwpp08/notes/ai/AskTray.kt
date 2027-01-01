package io.github.pwpp08.notes.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.SwitchMark
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Loop
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.Tools
import io.github.pwpp08.notes.ui.page.tray
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch

/** Next, Find, Explain and Check, beside the toolbar while the tutor tool is in hand. [onSend] gets the ring as well, to look around it. */
@Composable
fun AskTray(
    view: PageView,
    tools: Tools,
    onSend: (Action, ByteArray, Loop) -> Unit,
    modifier: Modifier = Modifier,
    onMakeCards: ((ByteArray) -> Unit)? = null,
    onRestyle: ((ByteArray) -> Unit)? = null,
) {
    var action by rememberSaveable { mutableStateOf(Action.Next) }
    LaunchedEffect(tools.pendingAskAction) {
        val wanted = tools.pendingAskAction ?: return@LaunchedEffect
        Action.entries.find { it.name == wanted }?.let { action = it }
        tools.pendingAskAction = null
    }
    val ring = action.tint.toArgb()
    LaunchedEffect(view, ring) { view.ringColor = ring }
    // The ring goes with the tool.
    DisposableEffect(view) { onDispose { view.clearCircled() } }
    val phone = LocalRoom.current.phone
    Column(
        modifier.tray().width(if (phone) 292.dp else 164.dp).stopTaps(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(Modifier.clip(NotesShapes.control).background(colors.surface).padding(4.dp)) {
            // Lower on a phone, or it would hide what is to be circled.
            for (row in Action.entries.chunked(if (phone) 2 else 1)) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { for (a in row) Row(
                Modifier.weight(1f).height(48.dp).clip(NotesShapes.button).background(if (a == action) a.soft else colors.surface)
                    .clickable(role = Role.RadioButton) { action = a }
                    .semantics { selected = a == action }
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(a.icon, tint = a.tint)
                Txt(a.label)
            } }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(NotesShapes.control)
                .toggleable(tools.tellAround, role = Role.Switch, onValueChange = tools::tellAround).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(tr("Send whole page"), Modifier.weight(1f), NotesType.caption, maxLines = 2)
            SwitchMark(tools.tellAround)
        }
        val ready = view.circled != null
        val scope = rememberCoroutineScope()
        var sending by remember { mutableStateOf(false) }
        Box(
            Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.control).background(if (ready) colors.action else colors.disabled)
                .clickable(ready && !sending, role = Role.Button) {
                    sending = true
                    scope.launch {
                        try {
                            val ring = view.circled ?: return@launch
                            view.circledPicture(alone = !tools.tellAround)?.let { onSend(action, it.webp(), ring) }
                        } finally {
                            sending = false
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) { Txt(if (ready) tr("Send {0}", action.label) else tr("Circle first"), color = if (ready) colors.onAction else colors.onDisabled) }
        if (onMakeCards != null && ready) {
            Box(
                Modifier.fillMaxWidth().height(44.dp).clip(NotesShapes.control)
                    .background(colors.surface)
                    .border(1.dp, colors.line, NotesShapes.control)
                    .clickable(!sending, role = Role.Button) {
                        sending = true
                        scope.launch {
                            try {
                                view.circledPicture(alone = !tools.tellAround)?.let { onMakeCards(it.webp()) }
                            } finally {
                                sending = false
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { Txt(tr("Make flashcards"), style = NotesType.caption, color = colors.ink) }
        }
        if (onRestyle != null && ready) {
            Box(
                Modifier.fillMaxWidth().height(44.dp).clip(NotesShapes.control)
                    .background(colors.surface)
                    .border(1.dp, colors.line, NotesShapes.control)
                    .clickable(!sending, role = Role.Button) {
                        sending = true
                        scope.launch {
                            try {
                                view.circledPicture(alone = !tools.tellAround)?.let { onRestyle(it.webp()) }
                            } finally {
                                sending = false
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { Txt(tr("Restyle diagram"), style = NotesType.caption, color = colors.ink) }
        }
    }
}
