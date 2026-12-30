package io.github.pwpp08.notes.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.cards.CardPlace
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

@Composable
fun Sidebar(
    library: Library,
    place: String,
    currentSpaceId: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
    onJump: (String) -> Unit,
    onNewDocument: () -> Unit,
    onNewSpace: () -> Unit,
    onYou: () -> Unit,
) {
    val viewer = LocalRoom.current.viewer
    val pinned = library.pinned
    val onPinned = pinned.any { place == Place.folder(it.id) }
    Column(
        Modifier.fillMaxHeight().background(colors.app)
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
            )
            .width(if (expanded) 304.dp else 72.dp)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (expanded) {
                Txt("Notely", Modifier.weight(1f).padding(start = 10.dp), NotesType.brand)
                IconButton(R.drawable.ic_panel_left_close, tr("Close sidebar"), onToggle)
            } else {
                IconButton(R.drawable.ic_panel_left_open, tr("Open sidebar"), onToggle)
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            @Composable
            fun Go(name: String, icon: Int, to: String) =
                NavRow(name, expanded, place == to, { onJump(to) }) { Icon(icon, tint = it) }

            Go(tr("Home"), R.drawable.ic_house, Place.HOME)
            if (!viewer) Go(tr("AI Tutors"), R.drawable.ic_git_branch, Place.TUTORS)
            NavRow(tr("Flashcards"), expanded, CardPlace.holds(place), { onJump(Place.FLASHCARDS) }) {
                Icon(R.drawable.ic_gallery_vertical_end, tint = it)
            }
            if (!viewer) NavRow(tr("New Document"), expanded, false, onNewDocument) { Icon(R.drawable.ic_plus, tint = it) }

            if (pinned.isNotEmpty()) {
                Section(tr("Pinned"), expanded)
                for (folder in pinned) {
                    val to = Place.folder(folder.id)
                    NavRow(
                        folder.name, expanded, place == to, { onJump(to) }, R.drawable.ic_pin,
                        dropKey = "sidebar-folder:${folder.id}",
                        dropSpaceId = folder.spaceId,
                        dropFolderId = folder.id,
                    ) {
                        FolderBadge(folder)
                    }
                }
            }

            Section(tr("Spaces"), expanded) {
                IconButton(R.drawable.ic_plus, tr("New space"), onNewSpace, tint = colors.ink3, iconSize = 16.dp)
            }
            for (space in library.spaces) {
                NavRow(
                    space.name, expanded, space.id == currentSpaceId && !onPinned,
                    { onJump(Place.space(space.id)) },
                    dropKey = "sidebar-space:${space.id}",
                    dropSpaceId = space.id,
                    dropFolderId = null,
                ) { SpacePicture(space) }
            }
        }
        NavRow(tr("Trash"), expanded, place == Place.TRASH, { onJump(Place.TRASH) }) {
            Icon(R.drawable.ic_trash_2, tint = it)
        }
        You(library.userName, expanded, place == Place.SETTINGS, onYou)
    }
}

@Composable
private fun NavRow(
    name: String,
    expanded: Boolean,
    on: Boolean,
    onClick: () -> Unit,
    end: Int? = null,
    dropKey: String? = null,
    dropSpaceId: String? = null,
    dropFolderId: String? = null,
    picture: @Composable (Color) -> Unit,
) {
    val drag = LocalLibraryDrag.current
    val hovered = dropKey != null && drag?.hoveredKey == dropKey
    val rowBg by animateColorAsState(if (hovered) colors.panel else if (on) colors.selected else Color.Transparent, label = "navDropBg")
    val rowBorder by animateColorAsState(if (hovered) colors.ink2 else if (on) colors.line else Color.Transparent, label = "navDropBorder")
    if (dropKey != null) DisposableEffect(drag, dropKey) { onDispose { drag?.unregister(dropKey) } }
    val dropModifier = if (dropKey != null && dropSpaceId != null) {
        Modifier.onGloballyPositioned { coords ->
            drag?.register(DropTarget(dropKey, coords.boundsInRoot(), dropSpaceId, dropFolderId, name))
        }
    } else Modifier
    Row(
        // 40dp drawn, as in the design. Rows touch, so there is no gap to miss between them.
        Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(NotesShapes.control)
            .then(dropModifier)
            .background(rowBg)
            .border(if (hovered) 1.5.dp else 1.dp, rowBorder, NotesShapes.control)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                selected = on
                if (!expanded) contentDescription = name
            }
            .padding(horizontal = 10.dp),
        horizontalArrangement = if (expanded) Arrangement.spacedBy(10.dp) else Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        picture(if (on) colors.ink else colors.ink2)
        if (expanded) {
            Txt(
                name, Modifier.weight(1f),
                if (on) NotesType.bodyStrong else NotesType.body,
                if (on) colors.ink else colors.ink2,
            )
            if (end != null) Icon(end, tint = colors.ink3, size = 14.dp)
        }
    }
}

@Composable
private fun Section(name: String, expanded: Boolean, action: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp),
    horizontalArrangement = if (expanded) Arrangement.SpaceBetween else Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically,
) {
    if (expanded) Txt(name, Modifier.padding(start = 10.dp), NotesType.caption, colors.ink3)
    action()
}

@Composable
private fun You(name: String, expanded: Boolean, on: Boolean, onClick: () -> Unit) = Row(
    Modifier.clip(NotesShapes.control).background(if (on) colors.selected else Color.Transparent)
        .clickable(role = Role.Button, onClick = onClick)
        .semantics { selected = on }
        .padding(horizontal = if (expanded) 10.dp else 6.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val shown = name.ifBlank { tr("You") }
    Box(
        Modifier.size(36.dp).background(colors.avatar, CircleShape)
            .semantics { if (!expanded) contentDescription = tr("Settings") },
        contentAlignment = Alignment.Center,
    ) { Txt(initials(shown), style = NotesType.caption, color = Color.White) }
    if (expanded) {
        Column(Modifier.weight(1f)) {
            Txt(shown)
            Txt(tr("Settings"), style = NotesType.caption, color = colors.ink3)
        }
        Icon(R.drawable.ic_sliders_horizontal, tint = colors.ink3, size = 16.dp)
    }
}

internal fun initials(name: String) =
    name.trim().split(Regex("\\s+")).take(2).joinToString("") { it.take(1).uppercase() }
