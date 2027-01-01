package io.github.pwpp08.notes

import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.settings.SavedPenPreset
import io.github.pwpp08.notes.settings.ToolbarSlots
import io.github.pwpp08.notes.settings.ToolbarTool
import io.github.pwpp08.notes.ui.page.PenArt
import io.github.pwpp08.notes.ui.page.highlighterStops
import io.github.pwpp08.notes.ui.page.millimeters
import io.github.pwpp08.notes.ui.page.penStops
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The thickness slider, favorites and moving tools about, without a screen. */
class PenPickerTest {
    @Test fun everyDotIsFoundWhereItIsDrawn() {
        for (stops in listOf(penStops, highlighterStops)) for (i in 0 until stops.count) {
            val place = i / (stops.count - 1f)
            assertEquals(place, stops.placeOf(stops.at(place)), 0.001f)
        }
        assertEquals("thinner than the first", 0f, penStops.placeOf(0.1f), 0f)
        assertEquals("thicker than the last", 1f, penStops.placeOf(20f), 0f)
    }

    @Test fun everyTapOnPlusAndMinusChangesTheNumber() {
        for (stops in listOf(penStops, highlighterStops)) for (thicker in listOf(true, false)) {
            val end = if (thicker) stops.range.endInclusive else stops.range.start
            var size = if (thicker) stops.range.start else stops.range.endInclusive
            var taps = 0
            while (size != end) {
                val next = stops.step(size, thicker)
                assertTrue("$size to $next", if (thicker) next > size else next < size)
                assertTrue("$size and $next look the same", millimeters(next) != millimeters(size))
                size = next
                assertTrue("it ends", ++taps < 60)
            }
            assertEquals("and stays there", end, stops.step(end, thicker), 0f)
        }
        // What the app starts with lies between two steps.
        assertEquals(0.5f, penStops.step(0.625f, thicker = false), 0.001f)
        assertEquals(0.7f, penStops.step(0.625f, thicker = true), 0.001f)
    }

    @Test fun thicknessIsSaidShortly() {
        assertEquals(listOf("0.15", "0.3", "0.6", "3"), listOf(0.15f, 0.3f, 0.6f, 3f).map(::millimeters))
    }

    @Test fun dashesComeOutOfTheOrdinaryPen() {
        assertEquals(PenArt.Ballpoint, PenArt.of(Look.Dashed))
        assertEquals(4, (listOf(null) + Look.entries).map(PenArt::of).toSet().size)
    }

    @Test fun aFavoriteKnowsWhetherItWasNamed() {
        val plain = SavedPenPreset.unnamed(-1, 2.5f, "fountain")
        val marker = SavedPenPreset.unnamed(-1, 18f, SavedPenPreset.HIGHLIGHTER)
        val named = plain.copy(name = "Titles")
        assertEquals(listOf(plain, marker, named), SavedPenPreset.decodeList(SavedPenPreset.encodeList(listOf(plain, marker, named))))
        assertNull(plain.ownName)
        assertEquals("Titles", named.ownName)
        assertTrue(marker.highlights && !plain.highlights)
    }

    @Test fun toolsArePlacedAmongThoseThatShow() {
        val shows = { tool: ToolbarTool -> tool != ToolbarTool.Widgets }
        val bar = ToolbarSlots(listOf(ToolbarTool.Pen, ToolbarTool.Widgets, ToolbarTool.Eraser, ToolbarTool.Paper, ToolbarTool.MoreTools))
        fun seen(slots: ToolbarSlots) = slots.slots.filter(shows)
        assertEquals(listOf(ToolbarTool.Eraser, ToolbarTool.Pen, ToolbarTool.Paper, ToolbarTool.MoreTools), seen(bar.place(ToolbarTool.Pen, 1, shows)))
        assertEquals("the last place is still on the toolbar", ToolbarTool.Pen, bar.place(ToolbarTool.Pen, 3, shows).slots.last())
        assertEquals("past it is not", false, ToolbarTool.Pen in bar.place(ToolbarTool.Pen, 4, shows).slots)
        assertEquals("needed to get anywhere", bar, bar.place(ToolbarTool.Paper, 9, shows))
        assertEquals("comes in where it is dropped", ToolbarTool.Search, seen(bar.place(ToolbarTool.Search, 2, shows))[2])
        assertEquals("also at the end", ToolbarTool.Search, bar.place(ToolbarTool.Search, 4, shows).slots.last())
        assertEquals("stays out", bar, bar.place(ToolbarTool.Search, 5, shows))
        assertTrue("what does not show is not lost", ToolbarTool.Widgets in bar.place(ToolbarTool.Pen, 2, shows).slots)
        for (tool in bar.slots.filter(shows)) assertEquals("$tool stays", bar.slots, bar.place(tool, seen(bar).indexOf(tool), shows).slots.let { if (seen(ToolbarSlots(it)) == seen(bar)) bar.slots else it })
    }
}
