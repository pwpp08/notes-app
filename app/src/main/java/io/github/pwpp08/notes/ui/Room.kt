package io.github.pwpp08.notes.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor

/**
 * What the window has room for, whatever the keyboard covers of it. As small as a [phone]'s, it has
 * the sidebar in a drawer, its lists in one column, and documents that fill the screen.
 *
 * A real phone is a [viewer] as well: for reading, organizing and studying what was made on a tablet.
 * A small window on a tablet is not, and keeps every tool.
 */
data class Room(val phone: Boolean, val upright: Boolean, val width: Dp, val viewer: Boolean = false) {
    /** An upright tablet has its side panel below the page, which then stays as wide as it was. */
    val panelBelow get() = upright && !phone
    /** An 8"–9" tablet or split-screen window. */
    val compact get() = !phone && width < 840.dp
    /** A 12.4"–14.6" tablet. */
    val wide get() = !phone && width >= 1100.dp

    companion object {
        /** [width] and [height] are the window's; [sides] is what cutouts and the like take of its width. */
        fun of(width: Dp, height: Dp, sides: Dp) = Room(minOf(width, height) < 600.dp, height > width, width - sides)
    }
}

val LocalRoom = compositionLocalOf { Room(phone = false, upright = false, width = 1280.dp) }

/** The space left and right of a screen's content. */
val gutter: Dp @Composable get() = if (LocalRoom.current.phone) 24.dp else 40.dp

/** As wide as [usual] on a tablet. On a phone or compact tablet, as many side by side as fit when none is narrower than [least]. */
@Composable
fun cardWidth(usual: Dp = 280.dp, least: Dp = 280.dp): Dp = LocalRoom.current.let {
    when {
        it.phone -> sharing(it.width - gutter * 2, least)
        it.compact -> sharing(it.width - gutter * 2, 220.dp)
        it.wide && usual == 280.dp -> minOf(300.dp, usual + 20.dp)
        else -> usual
    }
}

/** The width of each of as many cards as fit into [all] with 12dp between them. */
internal fun sharing(all: Dp, least: Dp): Dp {
    val gap = 12f
    val count = maxOf(1, ((all.value + gap) / (least.value + gap)).toInt())
    // A little less, or rounding to whole pixels could push the last one to the next line.
    return floor((all.value - gap * (count - 1)) / count - 0.25f).dp
}
