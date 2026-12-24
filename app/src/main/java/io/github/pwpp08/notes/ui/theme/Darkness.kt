package io.github.pwpp08.notes.ui.theme

import androidx.compose.ui.graphics.Color

/** How much lighter, of 255, the softest dark theme is than the design's. */
private const val LIFT = 0x1A

/**
 * The dark theme from a soft gray at 0, by way of the design's at one half, to pure black at 1.
 * What lies on a surface stays a little lighter than it, or a menu could not be told from the page.
 */
fun darkColors(darkness: Float): NotesColors {
    val soft = ((0.5f - darkness) * 2).coerceIn(0f, 1f)
    val black = ((darkness - 0.5f) * 2).coerceIn(0f, 1f)
    fun Color.lift(by: Float) = Color((red + by).coerceAtMost(1f), (green + by).coerceAtMost(1f), (blue + by).coerceAtMost(1f), alpha)
    fun Color.at(sink: Float) = lift(soft * LIFT / 255f).let { Color(it.red * (1 - black * sink), it.green * (1 - black * sink), it.blue * (1 - black * sink), alpha) }
    fun Color.ground() = at(1f)
    fun Color.raised() = at(0.3f)
    return DarkNotesColors.run {
        copy(
            page = page.ground(), app = app.ground(), surface = surface.ground(), card = card.ground(), paper = paper.ground(), desk = desk.ground(),
            thumb = thumb.raised(), selected = selected.raised(), panel = panel.raised(), glass = glass.raised(), heatEmpty = heatEmpty.raised(),
            line = line.at(0f), key = key.at(0f), grid = grid.at(0f), dot = dot.at(0f),
            // Gray writing has to stay readable on the lighter ground.
            ink3 = ink3.lift(soft * 0.13f),
            canvas = page.ground(),
        )
    }
}

/** Light paper with dark ink on it, whatever the app around it looks like. */
fun NotesColors.onWhitePaper() = LightNotesColors.let { copy(paper = it.paper, grid = it.grid, dot = it.dot, canvas = it.canvas, pageInk = it.pageInk) }
