package io.github.pwpp08.notes.voice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.data.ItemKind
import io.github.pwpp08.notes.data.PlacedItem
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.PLAYER_BUTTON
import io.github.pwpp08.notes.ui.page.PLAYER_HEIGHT
import io.github.pwpp08.notes.ui.page.PLAYER_LINE
import io.github.pwpp08.notes.ui.page.PLAYER_TEXT
import io.github.pwpp08.notes.ui.page.PLAYER_WIDTH
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.words.tr
import kotlin.math.PI
import kotlin.math.roundToInt

/** How far a player keeps from the ink around it, in page units. */
private const val APART = 12f

/**
 * The first free place for a player beside what was written while it recorded: above the first
 * [word], or else right of it, or else under it. Null when it is crowded there or off the paper.
 */
internal fun besides(word: Bounds, paper: Bounds?, taken: (Bounds) -> Boolean): Bounds? {
    fun at(x: Float, y: Float) = Bounds(x, y, x + PLAYER_WIDTH, y + PLAYER_HEIGHT)
    // Ink close to the right edge would push it off the paper.
    val left = if (paper == null) word.left else minOf(word.left, paper.right - PLAYER_WIDTH - APART).coerceAtLeast(paper.left)
    val above = List(3) { at(left, word.top - (it + 1) * (PLAYER_HEIGHT + APART)) }
    val right = List(4) { at(word.right + APART + it * 80f, word.centerY - PLAYER_HEIGHT / 2) }
    val under = List(12) { at(left, word.bottom + APART + it * PLAYER_HEIGHT / 2) }
    return (above.take(1) + right + above.drop(1) + under).firstOrNull { box ->
        (paper == null || box.left >= paper.left && box.top >= paper.top && box.right <= paper.right && box.bottom <= paper.bottom) && !taken(box)
    }
}

/** Puts a small player of a recording beside the first thing written during it, or in the middle of the screen, and brings it into view. */
fun PageEditor.placePlayer(recording: Recording, view: PageView): PlacedItem {
    fun taken(box: Bounds) = itemsIn(box).isNotEmpty() || marksIn(box).any { mark -> mark.reach?.touches(box) == true }
    val first = marks.filter { it.row.recording == recording.id && it.row.recordedAt != null && it.reach != null }.minByOrNull { it.row.recordedAt!! }
    val written = first?.let { leaf(it.row.pageId) }
    val place = if (written == null) null else {
        val word = marksIn(first.reach!!.grown(500f)).filter { it.row.recording == recording.id && it.row.pageId == first.row.pageId && it.reach != null }
            .let { near -> wordOf(first.written, near.map { it.written }) }.map { it.box }.reduce(Bounds::plus)
        besides(word, written.bounds.takeIf { view.type.paged }, ::taken)
    }
    val v = view.viewport
    val leaf = written?.takeIf { place != null } ?: leafNear(v.toPageX(view.width / 2f), v.toPageY(view.freeHeight / 2f))
    val box = place ?: run {
        val x = v.toPageX(view.width / 2f) - PLAYER_WIDTH / 2
        val y = v.toPageY(view.freeHeight / 2f) - PLAYER_HEIGHT / 2
        val free = List(8) { y + it * (PLAYER_HEIGHT + APART) }.map { Bounds(x, it, x + PLAYER_WIDTH, it + PLAYER_HEIGHT) }
        free.firstOrNull { !taken(it) } ?: free[0]
    }
    return addItem(leaf) { page, z ->
        PlacedItem(
            newId(), page, z, ItemKind.Document, box.left - leaf.left, box.top - leaf.top, PLAYER_WIDTH, PLAYER_HEIGHT,
            recording = recording.id, createdAt = System.currentTimeMillis(),
        )
    }.also { view.reveal(box) }
}

/** What can be pressed and what moves on the small players of the page. The page itself draws the rest, so that ink can go over them. */
@Composable
fun PagePlayers(editor: PageEditor, view: PageView, listening: Listening) {
    // What is selected may be on its way elsewhere.
    if (editor.selection != null) return
    val least = with(LocalDensity.current) { 24.dp.toPx() }
    for (item in editor.items) {
        val id = item.recording ?: continue
        val face = editor.faces[id] ?: continue
        if (face.gone != null) continue
        key(item.id) {
            val large by remember(view, item.width, least) { derivedStateOf { item.width / PLAYER_WIDTH * PLAYER_BUTTON * 2 * view.viewport.scale >= least } }
            if (large) PagePlayer(item, editor.boundsOf(item), face.name, view, listening) { listening.toggle(id) }
        }
    }
}

@Composable
private fun PagePlayer(item: PlacedItem, box: Bounds, name: String, view: PageView, listening: Listening, onPress: () -> Unit) {
    val player = listening.player
    val open = player.recording?.takeIf { it.id == item.recording }
    val playing = open != null && player.playing
    val ink = colors.pageInk
    val back = colors.surface
    Box(
        Modifier.layout { measurable, limits ->
            val s = view.viewport.toScreen(box)
            val content = measurable.measure(Constraints.fixed((s.right - s.left).roundToInt(), (s.bottom - s.top).roundToInt()))
            layout(limits.maxWidth, limits.maxHeight) { content.place(s.left.roundToInt(), s.top.roundToInt()) }
        }.graphicsLayer { rotationZ = item.turn * 180 / PI.toFloat() },
    ) {
        if (open != null) Canvas(Modifier.fillMaxSize()) {
            val unit = size.width / PLAYER_WIDTH
            if (playing) {
                val middle = Offset(PLAYER_HEIGHT / 2 * unit, size.height / 2)
                drawCircle(ink, PLAYER_BUTTON * unit, middle)
                for (x in listOf(-6.5f, 2.5f)) drawRect(back, middle + Offset(x * unit, -7 * unit), Size(4 * unit, 14 * unit))
            }
            val part = (player.position.toFloat() / maxOf(1, open.length ?: 1)).coerceIn(0f, 1f)
            val left = PLAYER_TEXT * unit
            val at = Offset(left + (size.width - 16 * unit - left) * part, PLAYER_LINE * unit)
            drawLine(ink, Offset(left, at.y), at, 3 * unit, StrokeCap.Round)
            drawCircle(ink, 5 * unit, at)
        }
        Box(
            Modifier.layout { measurable, limits ->
                // The button is as wide as the card is high, so that it is easy to hit.
                val button = measurable.measure(Constraints.fixed(limits.maxHeight, limits.maxHeight))
                layout(button.width, button.height) { button.place(0, 0) }
            }.clip(CircleShape).clickable(role = Role.Button, onClick = onPress)
                .semantics { contentDescription = if (playing) tr("Pause {0}", name) else tr("Play {0}", name) },
        )
    }
}
