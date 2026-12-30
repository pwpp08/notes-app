package io.github.pwpp08.notes.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.Item
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlin.math.roundToInt

/** A folder tile or sidebar row that can receive a dragged document or folder. */
data class DropTarget(
    val key: String,
    val bounds: Rect,
    val spaceId: String,
    val folderId: String?,
    val label: String,
)

/** Returns the first valid target under [pointer], rejecting blocked folders and the item's own parent. */
fun findDropTarget(
    item: Item,
    pointer: Offset,
    targets: Collection<DropTarget>,
    blockedFolderIds: Set<String>,
): DropTarget? = targets.firstOrNull { target ->
    if (!target.bounds.contains(pointer)) return@firstOrNull false
    if (target.folderId != null && target.folderId in blockedFolderIds) return@firstOrNull false
    val sameParent = when (item) {
        is Doc -> item.spaceId == target.spaceId && item.folderId == target.folderId
        is Folder -> item.spaceId == target.spaceId && item.parentId == target.folderId
        else -> true
    }
    !sameParent
}

class LibraryDragState {
    var dragging by mutableStateOf<Item?>(null)
        private set
    var pointerInRoot by mutableStateOf(Offset.Zero)
        private set
    var hoveredKey by mutableStateOf<String?>(null)
        private set

    private val targets = LinkedHashMap<String, DropTarget>()

    fun register(target: DropTarget) {
        targets[target.key] = target
    }

    fun unregister(key: String) {
        targets.remove(key)
        if (hoveredKey == key) hoveredKey = null
    }

    fun hoveredLabel(): String? = hoveredKey?.let { targets[it]?.label }

    fun start(item: Item, rootPos: Offset) {
        dragging = item
        pointerInRoot = rootPos
        hoveredKey = null
    }

    fun move(delta: Offset, blockedFolderIds: Set<String>) {
        val item = dragging ?: return
        pointerInRoot += delta
        hoveredKey = findDropTarget(item, pointerInRoot, targets.values, blockedFolderIds)?.key
    }

    fun finish(blockedFolderIds: Set<String>): DropTarget? {
        val item = dragging ?: return null
        val target = findDropTarget(item, pointerInRoot, targets.values, blockedFolderIds)
        cancel()
        return target
    }

    fun cancel() {
        dragging = null
        pointerInRoot = Offset.Zero
        hoveredKey = null
    }
}

val LocalLibraryDrag = staticCompositionLocalOf<LibraryDragState?> { null }

/** Floating card following the finger/pen while dragging a document or folder onto another folder. */
@Composable
fun DragGhostOverlay(state: LibraryDragState) {
    val item = state.dragging ?: return
    val targetLabel = state.hoveredLabel()
    val x = (state.pointerInRoot.x - 100f).roundToInt().coerceAtLeast(8)
    val y = (state.pointerInRoot.y - 72f).roundToInt().coerceAtLeast(8)
    Row(
        Modifier
            .offset { IntOffset(x, y) }
            .shadow(10.dp, NotesShapes.control)
            .alpha(0.95f)
            .widthIn(min = 140.dp, max = 260.dp)
            .background(colors.surface, NotesShapes.control)
            .border(1.5.dp, if (targetLabel != null) colors.ink2 else colors.line, NotesShapes.control)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (item) {
            is Doc -> Icon(item.type.icon(), tint = item.type.tint())
            is Folder -> FolderBadge(item)
            else -> Icon(R.drawable.ic_folder, tint = colors.ink2)
        }
        Column {
            Txt(item.name, style = NotesType.bodyStrong)
            if (targetLabel != null) {
                Txt(tr("Drop into {0}", targetLabel), style = NotesType.caption, color = colors.ink2)
            }
        }
    }
}
