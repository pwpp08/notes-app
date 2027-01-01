package io.github.pwpp08.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.Item
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.words.tr

/** What can be done with [item], in the same order everywhere. */
@Composable
fun menuFor(item: Item, library: Library, actions: Actions): List<MenuItem> = buildList {
    val ink = colors.ink
    if (item is Folder) {
        if (item.pinned) add(MenuItem(tr("Unpin"), R.drawable.ic_pin_off, ink) { actions.togglePin(item) })
        else add(MenuItem(tr("Pin"), R.drawable.ic_pin, ink) { actions.togglePin(item) })
        if (!LocalRoom.current.viewer) {
            add(MenuItem(tr("Toolbar & wheel"), R.drawable.ic_sliders_horizontal, ink) { actions.ask(Ask.FolderTools(item)) })
        }
    }
    if (item is Doc) {
        if (!LocalRoom.current.phone && TabList.isTabDoc(item)) {
            add(MenuItem(tr("Open in tabs"), R.drawable.ic_square_stack, ink) { actions.openInTabs(item) })
        }
        if (item.starred) add(MenuItem(tr("Unstar"), R.drawable.ic_star_filled, colors.yellow) { actions.toggleStar(item) })
        else add(MenuItem(tr("Star"), R.drawable.ic_star, ink) { actions.toggleStar(item) })
    }
    add(MenuItem(tr("Rename"), R.drawable.ic_pencil, ink) { actions.ask(Ask.Rename(item)) })
    if (item is Doc && !LocalRoom.current.viewer) add(MenuItem(tr("Edit cover"), R.drawable.ic_book, ink) { actions.ask(Ask.EditCover(item)) })
    when (item) {
        is Space -> add(MenuItem(tr("Change picture"), R.drawable.ic_image, ink) { actions.choosePicture(item) })
        is Folder, is Doc -> add(MenuItem(tr("Move"), R.drawable.ic_folder_input, ink) { actions.ask(Ask.Move(item)) })
    }
    if (item is Doc && LocalRoom.current.phone) add(MenuItem(tr("Export"), R.drawable.ic_upload, ink) { actions.ask(Ask.Export(item)) })
    else if (item is Doc && item.type.paged) add(MenuItem(tr("Export as PDF"), R.drawable.ic_file_down, ink) { actions.ask(Ask.Export(item)) })
    if (item is Doc && item.type != DocType.Pdf && !LocalRoom.current.viewer) {
        add(MenuItem(tr("Attach a PDF"), R.drawable.ic_paperclip, ink) { actions.ask(Ask.Attach(item)) })
    }
    // There is always one space, so that new documents have somewhere to go.
    if (item !is Space || library.spaces.size > 1) {
        add(MenuItem(tr("Move to trash"), R.drawable.ic_trash_2, colors.red) { actions.trash(item) })
    }
}

class MenuItem(val name: String, val icon: Int, val tint: Color, val onClick: () -> Unit)

@Composable
fun MenuButton(
    button: @Composable (() -> Unit) -> Unit,
    items: List<MenuItem>,
    place: PopupPositionProvider = BelowEnd,
) = Box {
    var open by remember { mutableStateOf(false) }
    button { open = true }
    if (open) {
        Popup(
            popupPositionProvider = place,
            onDismissRequest = { open = false },
            properties = PopupProperties(focusable = true),
        ) {
            Column(
                Modifier.padding(8.dp).shadow(8.dp, NotesShapes.toolbar).background(colors.glass)
                    .border(1.dp, colors.line, NotesShapes.toolbar).padding(6.dp).width(180.dp)
                    .clip(NotesShapes.control).background(colors.surface),
            ) {
                for (item in items) Row(
                    Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button)
                        .clickable(role = Role.Button) {
                            open = false
                            item.onClick()
                        }
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(item.icon, tint = item.tint)
                    Txt(item.name)
                }
            }
        }
    }
}

/** Opens a menu under its button, lined up on the right, and above it when there is no room below. */
private object BelowEnd : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val below = anchorBounds.bottom
        val y = if (below + popupContentSize.height <= windowSize.height) below else anchorBounds.top - popupContentSize.height
        return IntOffset(
            x.coerceIn(0, maxOf(0, windowSize.width - popupContentSize.width)),
            maxOf(0, y),
        )
    }
}
