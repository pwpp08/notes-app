package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.roundToIntRect
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.ui.Actions
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.icon
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.ui.tint
import io.github.pwpp08.notes.words.tr

/** How much of a page's height the tabs take, in dp. */
internal const val TABS = 74f

/** Says where the tabs go. While they are not [free] to be there, they stay away. */
@Composable
internal fun Modifier.tabsOver(tools: Tools, free: Boolean): Modifier {
    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(free, place) { tools.pageAt = place?.takeIf { free && it.isAttached }?.boundsInRoot()?.roundToIntRect() }
    return onGloballyPositioned {
        place = it
        if (free) tools.pageAt = it.boundsInRoot().roundToIntRect()
    }
}

/**
 * The notes of [home] and its PDFs as tabs over the page, with [open] on the screen. A tap goes to
 * one of them; holding it shows it only for as long as the finger stays.
 */
@Composable
internal fun Switcher(home: Doc, attached: List<Doc>, open: Doc, tools: Tools, onFlip: (home: Doc, to: Doc) -> Unit, onMore: () -> Unit) {
    var peeking by remember { mutableStateOf(false) }
    val here by rememberUpdatedState(open)
    // A peek is not where the person was reading.
    LaunchedEffect(open.id, peeking) { if (open.id != home.id && !peeking) tools.openedBeside(home.id, open.id) }
    val flip = {
        val to = if (here.id != home.id) home else attached.find { it.id == tools.lastBeside(home.id) } ?: attached.first()
        onFlip(home, to)
    }
    SideEffect { tools.flip = flip }
    DisposableEffect(tools) { onDispose { tools.flip = null } }

    var corner by remember { mutableStateOf(IntOffset.Zero) }
    Box(Modifier.fillMaxSize().onPlaced { corner = it.positionInRoot().round() }) {
        val page = tools.pageAt ?: return@Box
        val beside = if (LocalRoom.current.phone) 8.dp else 90.dp
        Box(
            Modifier.offset { IntOffset(page.left, page.top) - corner }.width(with(LocalDensity.current) { page.width.toDp() })
                .padding(top = tools.clearTop.dp + 8.dp, start = beside, end = beside),
            contentAlignment = Alignment.TopCenter,
        ) {
            Row(Modifier.tray().stopTaps().clip(NotesShapes.control).background(colors.surface).horizontalScroll(rememberScrollState())) {
                for (doc in listOf(home) + attached) key(doc.id) {
                    Tab(
                        doc, if (doc.id == home.id) tr("Notes") else doc.name, tools.pageNumber(doc.id).takeIf { doc.type == DocType.Pdf },
                        on = doc.id == open.id, peeking = peeking,
                        onOpen = { if (here.id != doc.id) onFlip(home, doc) },
                        onPeek = {
                            val from = here
                            if (from.id == doc.id) null else {
                                peeking = true
                                onFlip(home, doc)
                                val back = {
                                    peeking = false
                                    onFlip(home, from)
                                }
                                back
                            }
                        },
                    )
                }
                if (!LocalRoom.current.phone) ToolButton(tr("Notes and PDF side by side"), R.drawable.ic_columns_2, false) {
                    val pdf = if (here.id != home.id) here else attached.find { it.id == tools.lastBeside(home.id) } ?: attached.first()
                    tools.readBeside(home.id, pdf)
                    tools.askedBeside = home.id
                    if (here.id != home.id) onFlip(home, home)
                }
                if (!LocalRoom.current.viewer) ToolButton(tr("Attached PDFs"), R.drawable.ic_plus, false, onClick = onMore)
            }
        }
    }
}

/** [onPeek] gives what is to happen when the finger is lifted, or null when there is nothing to look at. */
@Composable
private fun Tab(doc: Doc, name: String, page: Int?, on: Boolean, peeking: Boolean, onOpen: () -> Unit, onPeek: () -> (() -> Unit)?) {
    val open by rememberUpdatedState(onOpen)
    val peek by rememberUpdatedState(onPeek)
    val buzz = LocalHapticFeedback.current
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(on) { if (on) view.bringIntoView() }
    Row(
        Modifier.bringIntoViewRequester(view).heightIn(min = 48.dp).padding(2.dp)
            .border(1.5.dp, if (!on) Color.Transparent else if (peeking) colors.blue else colors.ink2, NotesShapes.control)
            .clip(NotesShapes.control)
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                selected = on
                onClick {
                    open()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (awaitLongPressOrCancellation(down.id) == null) {
                        // Lifted early, or moved to scroll the tabs.
                        if (currentEvent.changes.all { it.changedToUpIgnoreConsumed() }) open()
                        return@awaitEachGesture
                    }
                    val back = peek() ?: return@awaitEachGesture
                    buzz.performHapticFeedback(HapticFeedbackType.LongPress)
                    try {
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        back()
                    }
                }
            }
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(doc.type.icon(), tint = doc.type.tint(), size = 18.dp)
        Txt(name, Modifier.widthIn(max = 160.dp), if (on) NotesType.bodyStrong else NotesType.body, if (on) colors.ink else colors.ink3)
        if (page != null) Txt("$page", Modifier.background(colors.panel, NotesShapes.key).padding(horizontal = 6.dp, vertical = 1.dp), NotesType.caption, colors.ink3)
    }
}

/** Which PDFs are at hand in [home], and which could be. */
@Composable
internal fun AttachDialog(library: Library, home: Doc, attached: List<Doc>, actions: Actions, onClose: () -> Unit) = NotesDialog(tr("Attached PDFs"), onClose) {
    @Composable
    fun Line(name: String, detail: String?, icon: Int, tint: Color, onClick: (() -> Unit)?, end: @Composable () -> Unit = {}) = Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(NotesShapes.button)
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)).padding(start = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, tint = tint)
        Column(Modifier.weight(1f)) {
            Txt(name)
            if (detail != null) Txt(detail, style = NotesType.caption, color = colors.ink3)
        }
        end()
    }
    Txt(
        if (attached.isEmpty()) tr("Keep a book or a task sheet at hand in this notebook, one tap away from your notes.")
        else tr("Tap a tab to switch. Hold it to take a quick look, and let go to be back."),
        style = NotesType.caption, color = colors.ink3, maxLines = 3,
    )
    Column(Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
        for (pdf in attached) Line(pdf.name, null, pdf.type.icon(), pdf.type.tint(), null) {
            IconButton(R.drawable.ic_x, tr("Take {0} off", pdf.name), { actions.detach(home, pdf) }, tint = colors.ink3, iconSize = 18.dp)
        }
        Line(tr("New file"), tr("Saved beside this notebook"), R.drawable.ic_file_plus, colors.ink, {
            onClose()
            actions.attachFiles(home)
        })
        val others = library.recents.filter { it.type == DocType.Pdf && it !in attached }
        if (others.isNotEmpty()) Txt(tr("From your library"), Modifier.padding(top = 10.dp, bottom = 4.dp), NotesType.caption, colors.ink3)
        for (pdf in others) Line(pdf.name, library.where(pdf), pdf.type.icon(), pdf.type.tint(), { actions.attach(home, pdf) }) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(R.drawable.ic_plus, tint = colors.ink3, size = 18.dp) }
        }
    }
    if (attached.isNotEmpty()) WideButton(tr("Done"), onClose)
}
