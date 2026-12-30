package io.github.pwpp08.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/** Pure helpers for managing open notebook, PDF, canvas, folder and space tabs. */
object TabList {
    fun isTabPlace(place: String): Boolean =
        place.startsWith("doc:") || place.startsWith("space:") || place.startsWith("folder:")

    fun open(tabs: List<String>, place: String): List<String> =
        if (!isTabPlace(place) || place in tabs) tabs else tabs + place

    /**
     * Removes [closing] from [tabs]. If [closing] was the [current] tab, returns the next place
     * to navigate to (previous tab, next tab, or [Place.HOME]); otherwise returns null.
     */
    fun close(tabs: List<String>, closing: String, current: String): Pair<List<String>, String?> {
        val index = tabs.indexOf(closing)
        if (index < 0) return tabs to null
        val remaining = tabs.filterIndexed { i, _ -> i != index }
        if (closing != current) return remaining to null
        val next = remaining.getOrNull((index - 1).coerceAtLeast(0)) ?: Place.HOME
        return remaining to next
    }

    fun prune(tabs: List<String>, exists: (String) -> Boolean): List<String> =
        tabs.filter(exists)
}

private val tabShape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)

@Composable
fun OpenTabBar(
    library: Library,
    tabs: List<String>,
    current: String,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onNewTab: () -> Unit,
) = Column(Modifier.fillMaxWidth().background(colors.app)) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .horizontalScroll(rememberScrollState())
            .padding(start = 8.dp, end = 8.dp, top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        for (place in tabs) {
            val active = place == current
            val doc = place.takeIf { it.startsWith("doc:") }?.removePrefix("doc:")?.let(library::doc)
            val folder = place.takeIf { it.startsWith("folder:") }?.removePrefix("folder:")?.let(library::folder)
            val space = place.takeIf { it.startsWith("space:") }?.removePrefix("space:")?.let(library::space)
            val title = doc?.name ?: folder?.name ?: space?.name ?: continue
            Row(
                Modifier
                    .fillMaxHeight()
                    .widthIn(min = 112.dp, max = 204.dp)
                    .clip(tabShape)
                    .background(if (active) colors.surface else Color.Transparent)
                    .border(1.dp, if (active) colors.line else Color.Transparent, tabShape)
                    .clickable(role = Role.Tab) { onSelect(place) }
                    .semantics { selected = active }
                    .padding(start = 10.dp, end = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    doc != null -> Icon(doc.type.icon(), tint = doc.type.tint(), size = 14.dp)
                    folder != null -> FolderBadge(folder)
                    space != null -> SpacePicture(space)
                }
                Txt(
                    title,
                    Modifier.weight(1f, fill = false),
                    style = if (active) NotesType.bodyStrong else NotesType.body,
                    color = if (active) colors.ink else colors.ink3,
                )
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { onClose(place) }
                        .semantics { contentDescription = tr("Close {0}", title) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(R.drawable.ic_x, tint = colors.ink3, size = 14.dp)
                }
            }
        }
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onNewTab)
                .semantics { contentDescription = tr("New tab") },
            contentAlignment = Alignment.Center,
        ) {
            Icon(R.drawable.ic_plus, tint = colors.ink2, size = 16.dp)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
}
