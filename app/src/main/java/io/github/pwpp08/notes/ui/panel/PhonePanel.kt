package io.github.pwpp08.notes.ui.panel

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.Item
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.ui.FolderBadge
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalGoTo
import io.github.pwpp08.notes.ui.MenuButton
import io.github.pwpp08.notes.ui.MenuItem
import io.github.pwpp08.notes.ui.Place
import io.github.pwpp08.notes.ui.SpacePicture
import io.github.pwpp08.notes.ui.Tile
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.ago
import io.github.pwpp08.notes.ui.color
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.icon
import io.github.pwpp08.notes.ui.page.DocPicture
import io.github.pwpp08.notes.ui.page.TRAY
import io.github.pwpp08.notes.ui.page.ToolButton
import io.github.pwpp08.notes.ui.place
import io.github.pwpp08.notes.ui.stopTaps
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.ui.tint
import io.github.pwpp08.notes.words.Words
import io.github.pwpp08.notes.words.tr
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The side panel of a phone. It slides over the page and leaves the tray beside it in reach. */
@Composable
internal fun PhonePanel(state: SidePanelState, tabs: List<PanelTab>) = BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
    val tab = state.current(tabs)
    // Stays while the panel slides away.
    var shown by remember { mutableStateOf(tab?.id) }
    if (tab != null) shown = tab.id
    BackHandler(tab != null, state::close)
    val wide = (maxWidth - TRAY - 10.dp).coerceAtMost(380.dp)
    AnimatedVisibility(tab != null, enter = slideInHorizontally { -it } + fadeIn(), exit = slideOutHorizontally { -it } + fadeOut()) {
        Column(
            Modifier.padding(start = 10.dp, top = 6.dp, bottom = 10.dp).width(wide).fillMaxHeight()
                .shadow(8.dp, NotesShapes.toolbar).background(colors.glass).border(1.dp, colors.line, NotesShapes.toolbar)
                .stopTaps().padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val go = LocalGoTo.current
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Tile(R.drawable.ic_house, tr("Home"), { go(Place.HOME) })
                Box(Modifier.width(1.dp).height(24.dp).background(colors.line))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    Row(Modifier.clip(NotesShapes.control).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (t in tabs) Box(Modifier.background(colors.surface, NotesShapes.control)) {
                            ToolButton(t.label, t.icon, t.id == shown, tint = t.tint ?: colors.ink) { state.show(t.id) }
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { tabs.find { it.id == shown }?.let { key(it.id) { it.content() } } }
        }
    }
}

private val day get() = DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.SHORT).withLocale(Words.speech.locale)

/** All documents, with the open one below them. [menu] is what else can be done with it. */
@Composable
internal fun DocumentsTab(doc: Doc, library: Library, menu: List<MenuItem>, onRename: () -> Unit, onExport: () -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    // With the keyboard open, or on its side, a phone has room for the list only when all of it scrolls.
    if (maxHeight >= 460.dp) Column {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Documents(doc, library) }
        About(doc, library, menu, onRename, onExport)
    } else Column(Modifier.verticalScroll(rememberScrollState())) {
        Documents(doc, library)
        About(doc, library, menu, onRename, onExport)
    }
}

@Composable
private fun Documents(open: Doc, library: Library) {
    var text by rememberSaveable { mutableStateOf("") }
    val go = LocalGoTo.current
    BasicTextField(
        text, { text = it }, Modifier.fillMaxWidth().semantics { contentDescription = tr("Search documents") },
        singleLine = true, textStyle = NotesType.body.copy(color = colors.ink), cursorBrush = SolidColor(colors.blue),
        decorationBox = { input ->
            Row(
                Modifier.height(48.dp).background(colors.panel, NotesShapes.control).border(1.dp, colors.line, NotesShapes.control).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(R.drawable.ic_search, tint = colors.ink3, size = 18.dp)
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) Txt(tr("Search documents"), color = colors.ink3)
                    input()
                }
            }
        },
    )
    Box(Modifier.height(8.dp))

    @Composable
    fun Entry(item: Item, depth: Int) = Line(item.name, depth, item.id == open.id, { if (item.id != open.id) go(item.place()) }) { Mark(item) }
    if (text.isNotBlank()) {
        val found = library.search(text)
        for (item in found) Entry(item, 0)
        if (found.isEmpty()) Txt(tr("Nothing was found."), Modifier.padding(12.dp), color = colors.ink3)
        return
    }
    Branch(tr("Recents"), 0, true, { Icon(R.drawable.ic_clock) }) {
        for (doc in (listOf(library.doc(open.id) ?: open) + library.recents.filter { it.id != open.id }).take(4)) Entry(doc, 1)
    }

    @Composable
    fun Inside(spaceId: String, folderId: String?, depth: Int) {
        for (folder in library.foldersIn(spaceId, folderId)) key(folder.id) {
            Branch(folder.name, depth, false, { Mark(folder) }) { Inside(spaceId, folder.id, depth + 1) }
        }
        val docs = library.docsIn(spaceId, folderId)
        for (doc in docs) Entry(doc, depth)
        if (docs.isEmpty() && library.foldersIn(spaceId, folderId).isEmpty()) Txt(tr("Empty"), Modifier.padding(start = 34.dp + INDENT * depth, top = 8.dp, bottom = 8.dp), NotesType.caption, colors.ink3)
    }
    for (space in library.spaces) key(space.id) {
        Branch(space.name, 0, false, { Mark(space) }) { Inside(space.id, null, 1) }
    }
}

private val INDENT = 18.dp

@Composable
private fun Mark(item: Item) = when (item) {
    is Space -> SpacePicture(item)
    is Folder -> FolderBadge(item)
    is Doc -> Icon(item.type.icon(), tint = item.type.tint(), size = 18.dp)
}

/** Something that opens to show what is in it. */
@Composable
private fun Branch(name: String, depth: Int, open: Boolean, picture: @Composable () -> Unit, content: @Composable () -> Unit) {
    var shown by rememberSaveable { mutableStateOf(open) }
    Line(name, depth, false, { shown = !shown }, if (shown) R.drawable.ic_chevron_down else R.drawable.ic_chevron_right, picture)
    if (shown) content()
}

@Composable
private fun Line(name: String, depth: Int, on: Boolean, onClick: () -> Unit, arrow: Int? = null, picture: @Composable () -> Unit) = Row(
    Modifier.padding(start = INDENT * depth).fillMaxWidth().heightIn(min = 44.dp).clip(NotesShapes.control)
        .background(if (on) colors.surface else Color.Transparent)
        .border(1.dp, if (on) colors.line else Color.Transparent, NotesShapes.control)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics { selected = on }.padding(start = if (arrow == null) 12.dp else 6.dp, end = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (arrow != null) Icon(arrow, tint = colors.ink2, size = 14.dp)
    picture()
    Txt(name, Modifier.weight(1f), if (on) NotesType.bodyStrong else NotesType.body)
}

@Composable
private fun About(doc: Doc, library: Library, menu: List<MenuItem>, onRename: () -> Unit, onExport: () -> Unit) = Column(Modifier.padding(top = 8.dp)) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    Column(Modifier.padding(horizontal = 10.dp, vertical = 14.dp)) {
        DocPicture(doc, library, Modifier.fillMaxWidth().aspectRatio(2.3f).clip(NotesShapes.toolbar).border(1.dp, colors.line, NotesShapes.toolbar))
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(doc.type.icon(), tint = doc.type.tint(), size = 18.dp)
            Txt(doc.name, Modifier.weight(1f))
            MenuButton({ open -> IconButton(R.drawable.ic_ellipsis, tr("More about {0}", doc.name), open, tint = colors.ink3, iconSize = 18.dp) }, menu)
        }
        Txt(tr("Edited {0}", ago(System.currentTimeMillis() - doc.editedAt)), style = NotesType.caption, color = colors.ink3)
        Txt(tr("Created {0}", day.format(Instant.ofEpochMilli(doc.createdAt).atZone(ZoneId.systemDefault()))), style = NotesType.caption, color = colors.ink3)
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Wide(tr("Rename"), R.drawable.ic_pencil, Modifier.weight(1f), onRename)
            Wide(tr("Export"), R.drawable.ic_upload, Modifier.weight(1f), onExport)
        }
    }
}

@Composable
private fun Wide(name: String, icon: Int, modifier: Modifier, onClick: () -> Unit) = Row(
    modifier.height(48.dp).clip(NotesShapes.control).background(colors.surface).border(1.dp, colors.line, NotesShapes.control)
        .clickable(role = Role.Button, onClick = onClick),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, size = 16.dp)
    Txt(name)
}
