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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/** The documents chosen in the library. While there are any, a tap chooses instead of opening. */
@Stable
class Selecting {
    var ids by mutableStateOf(emptySet<String>())
        private set
    val on get() = ids.isNotEmpty()
    fun toggle(id: String) {
        ids = if (id in ids) ids - id else ids + id
    }
    fun clear() {
        ids = emptySet()
    }
}

val LocalSelecting = compositionLocalOf<Selecting?> { null }

/** The round mark on the corner of a document while choosing. */
@Composable
fun ChoiceMark(chosen: Boolean, modifier: Modifier = Modifier) = Box(
    modifier.size(24.dp).background(if (chosen) colors.action else colors.surface.copy(alpha = 0.9f), CircleShape)
        .border(1.5.dp, if (chosen) colors.surface else colors.ink3, CircleShape),
    contentAlignment = Alignment.Center,
) { if (chosen) Icon(R.drawable.ic_check, tint = colors.onAction, size = 14.dp) }

/** How many are chosen, over the top of the library. */
@Composable
fun SelectionTop(count: Int, onClose: () -> Unit, modifier: Modifier = Modifier) = Row(
    // Takes the taps that would reach what lies under it.
    modifier.fillMaxWidth().background(colors.page).pointerInput(Unit) {}.padding(horizontal = 24.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    IconButton(R.drawable.ic_x, tr("Stop selecting"), onClose)
    Txt(tr("{0} selected", count), Modifier.semantics { heading() }, NotesType.cardTitle)
}

/**
 * What can be done with the chosen documents, floating at the bottom. One document has everything its
 * menu had, the rest of it under More. Several can be moved, starred and thrown away.
 */
@Composable
fun SelectionBar(docs: List<Doc>, library: Library, actions: Actions, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val one = docs.singleOrNull()
    val menu = one?.let { menuFor(it, library, actions) }.orEmpty()
    val starred = docs.all { it.starred }
    val move = tr("Move")
    val stars = setOf(tr("Star"), tr("Unstar"))
    val trash = tr("Move to trash")
    val exports = setOf(tr("Export"), tr("Export as PDF"))
    val export = menu.find { it.name in exports }
    val rest = menu.filter { it.name != move && it.name != trash && it.name !in stars && it !== export }
    Row(
        modifier.padding(16.dp).shadow(8.dp, NotesShapes.panel).background(colors.surface, NotesShapes.panel)
            .border(1.dp, colors.line, NotesShapes.panel).pointerInput(Unit) {}.padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BarButton(move, R.drawable.ic_folder_input) {
            actions.ask(if (one != null) Ask.Move(one) else Ask.MoveMany(docs))
            onDone()
        }
        BarButton(if (starred) tr("Unstar") else tr("Star"), if (starred) R.drawable.ic_star_filled else R.drawable.ic_star, if (starred) colors.yellow else colors.ink) {
            for (doc in docs) if (doc.starred == starred) actions.toggleStar(doc)
        }
        export?.let { item ->
            BarButton(tr("Export"), item.icon) {
                item.onClick()
                onDone()
            }
        }
        BarButton(trash, R.drawable.ic_trash_2, colors.red, tr("Delete")) {
            if (one != null) actions.trash(one) else actions.trashAll(docs)
            onDone()
        }
        if (rest.isNotEmpty()) MenuButton(
            { open -> BarButton(tr("More"), R.drawable.ic_ellipsis, onClick = open) },
            rest.map { item ->
                MenuItem(item.name, item.icon, item.tint) {
                    item.onClick()
                    onDone()
                }
            },
        )
    }
}

@Composable
private fun BarButton(
    name: String, icon: Int, tint: Color = colors.ink,
    /** A shorter word under the icon; [name] is still what is read out. */
    short: String = name,
    onClick: () -> Unit,
) = Column(
    Modifier.widthIn(min = 72.dp).heightIn(min = 56.dp).clip(NotesShapes.button)
        .clickable(onClickLabel = name, role = Role.Button, onClick = onClick).padding(horizontal = 8.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(icon, tint = tint)
    Txt(short, style = NotesType.caption, color = colors.ink2)
}
