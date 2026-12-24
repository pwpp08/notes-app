package io.github.pwpp08.notes.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor

/**
 * What the window has room for, whatever the keyboard covers of it. A [phone] gets the whole app too,
 * with the sidebar in a drawer, narrower edges and everything beside a page below it instead.
 */
data class Room(val phone: Boolean, val upright: Boolean, val width: Dp) {
    companion object {
        /** [width] and [height] are the window's; [sides] is what cutouts and the like take of its width. */
        fun of(width: Dp, height: Dp, sides: Dp) = Room(minOf(width, height) < 600.dp, height > width, width - sides)
    }
}

val LocalRoom = compositionLocalOf { Room(phone = false, upright = false, width = 1280.dp) }

/** The space left and right of a screen's content. */
val gutter: Dp @Composable get() = if (LocalRoom.current.phone) 16.dp else 40.dp

/** As wide as [usual] on a tablet. On a phone, as many side by side as fit when none is narrower than [least]. */
@Composable
fun cardWidth(usual: Dp = 280.dp, least: Dp = 150.dp): Dp = LocalRoom.current.let { if (it.phone) sharing(it.width - gutter * 2, least) else usual }

/** The width of each of as many cards as fit into [all] with 12dp between them. */
internal fun sharing(all: Dp, least: Dp): Dp {
    val gap = 12f
    val count = maxOf(1, ((all.value + gap) / (least.value + gap)).toInt())
    // A little less, or rounding to whole pixels could push the last one to the next line.
    return floor((all.value - gap * (count - 1)) / count - 0.25f).dp
}
