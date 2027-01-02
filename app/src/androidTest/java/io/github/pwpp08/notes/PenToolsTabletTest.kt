package io.github.pwpp08.notes

import android.accessibilityservice.AccessibilityService
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import io.github.pwpp08.notes.settings.ToolbarSlots
import io.github.pwpp08.notes.settings.ToolbarTool
import io.github.pwpp08.notes.ui.page.MILLIMETER
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.page.Mark
import io.github.pwpp08.notes.ui.page.Preset
import io.github.pwpp08.notes.ui.page.Tool
import io.github.pwpp08.notes.ui.page.Tools
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.sin

/** The kinds of pen, colors of one's own, the eraser's choices and bookmarks. */
@RunWith(AndroidJUnit4::class)
class PenToolsTabletTest : PenTest() {
    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, steps: Int = 20) =
        List(steps + 1) { x0 + (x1 - x0) * it / steps to y0 + (y1 - y0) * it / steps }

    private fun wave(y: Float) = List(41) { 100f + 10 * it to y + 14 * sin(it * 0.4f) }

    private fun choose(change: Tools.() -> Unit) {
        compose.runOnUiThread { tools.change() }
        compose.waitForIdle()
    }

    private fun back(gone: String) {
        device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        compose.waitUntil("the menu to close", 30_000) { count(hasContentDescription(gone)) == 0 }
    }

    /** One wave of each look, thin and thick, with a color or with the paper's ink. */
    private fun looks(theme: ThemeChoice, shot: String) {
        openDoc("Mind map", theme)
        val all = listOf(null) + Look.entries
        for ((i, look) in all.withIndex()) for ((j, preset) in listOf(Preset(StrokeRow.AUTO, 4f, look), Preset(0xFF0088FF.toInt(), 9f, look)).withIndex()) {
            choose { change(StrokeKind.Pen, preset) }
            pen(wave(80f + 90 * i + 45 * j))
        }
        awaitStrokes("b", 12)
        shot(shot)
        assertEquals(all.flatMap { listOf(it, it) }, strokes("b").sortedBy { it.z }.map { Look.of(it.look) })
        for (row in strokes("b")) Mark.of(row, 0).let {
            assertEquals("one outline for each piece of ${row.look}", it.look?.broken == true, it.stroke.shape.getOutlineCount(0) > 1)
            val box = it.bounds!!
            val reach = it.reach!!
            assertTrue("${row.look} is redrawn whole", reach.left <= box.left && reach.top <= box.top && reach.right >= box.right && reach.bottom >= box.bottom)
        }
    }

    @Test fun everyKindOfPenOnLightPaper() = looks(ThemeChoice.Light, "pens-light")
    @Test fun everyKindOfPenOnDarkPaper() = looks(ThemeChoice.Dark, "pens-dark")

    @Test fun aLookStaysWithItsStroke() {
        openDoc("Mind map")
        press("Pen")
        press("Dashed line")
        shot("pen-menu")
        press("Fountain")
        assertEquals(Look.Fountain, tools.current(StrokeKind.Pen).look)
        back("Fountain")
        pen(line(200f, 300f, 300f, 300f))
        awaitStrokes("b", 1)
        press("Lasso")
        pen(List(41) { 250f + 90 * kotlin.math.cos(it * 0.157f) to 300f + 90 * sin(it * 0.157f) })
        compose.waitUntil("the menu", 30_000) { count(hasContentDescription("Copy")) > 0 }
        press("Copy")
        press("Paste")
        awaitStrokes("b", 2)
        assertEquals(listOf("fountain", "fountain"), strokes("b").map { it.look })
        press("Undo")
        press("Undo")
        awaitStrokes("b", 0)
        press("Redo")
        awaitStrokes("b", 1)
        assertEquals("fountain", strokes("b").single().look)
    }

    @Test fun shadingWithAPencilDeletesNothing() {
        openDoc("Mind map")
        val word = write("hello", 100f, 200f)
        awaitStrokes("b", word)
        choose { change(StrokeKind.Pen, Preset(StrokeRow.AUTO, 4f, Look.Pencil)) }
        scribble(94f, 198f, 212f, 228f)
        awaitStrokes("b", word + 1)
    }

    @Test fun aColorOfOnesOwnIsKept() {
        openDoc("Mind map")
        press("Pen")
        press("Add a color")
        compose.onNode(hasSetTextAction()).performTextReplacement("#4D7EA8")
        shot("color-page")
        tap("Add color")
        compose.waitUntil("the color in the menu", 30_000) { count(hasContentDescription("#4D7EA8")) > 0 }
        shot("pen-menu-own-color")
        back("#4D7EA8")
        pen(line(100f, 200f, 300f, 200f))
        awaitStrokes("b", 1)
        assertEquals(0xFF4D7EA8.toInt(), strokes("b").single().color)
        val later = Tools(context.getSharedPreferences("test-tools", 0))
        assertEquals(listOf(0xFF4D7EA8.toInt()), later.choices.penColors.colors)
    }

    @Test fun aFavoritePenComesBack() {
        openDoc("Mind map")
        press("Pen")
        press("Fountain")
        press("Thicker")
        press("Add to favorites")
        press("Pen 2")
        press("Brush")
        press("Add to favorites")
        shot("pen-menu-favorites")
        press("Fountain, 0.7 mm, Black or white")
        assertEquals(Preset(StrokeRow.AUTO, 0.7f * MILLIMETER, Look.Fountain), tools.current(StrokeKind.Pen))
        press("Remove from favorites")
        assertEquals(listOf("brush"), tools.choices.savedPenPresets.map { it.look })
        back("Add to favorites")
        compose.onNodeWithContentDescription("Pen").performTouchInput { longClick() }
        await("0.7")
        shot("pen-flyout")
        back("Thinner")
        press("Highlighter")
        press("Highlighter")
        press("Add to favorites")
        shot("highlighter-menu")
        assertTrue(tools.choices.savedPenPresets.last().highlights)
    }

    @Test fun thePenMenuInTheDark() {
        openDoc("Mind map", ThemeChoice.Dark)
        press("Pen")
        press("Pencil")
        shot("pen-menu-dark")
    }

    @Test fun anArrangedToolbarGetsTheDotsOnce() {
        val prefs = context.getSharedPreferences("test-dots", 0)
        prefs.edit().clear().putString("toolbarTools", "Pen,Lasso,Undo,Paper,MoreTools").commit()
        assertEquals("Pen,Lasso,Colors,Undo,Paper,MoreTools", Tools(prefs).choices.toolbarTools.toString())
        Tools(prefs).choices.toolbarTools = ToolbarSlots.of("Pen,Lasso,Undo,Paper,MoreTools")!!
        assertTrue("taken off, they stay off", ToolbarTool.Colors !in Tools(prefs).choices.toolbarTools.slots)
    }

    @Test fun aColorDotRecolorsWhatIsInHand() {
        tools.choices.toolbarTools = ToolbarSlots.DEFAULT
        openDoc("Mind map")
        press("Color dot 2: Blue")
        assertEquals(0xFF0088FF.toInt(), tools.current(StrokeKind.Pen).color)
        press("Highlighter")
        press("Color dot 2: Green")
        assertEquals(0x6634C759, tools.current(StrokeKind.Highlighter).color)
        assertEquals("the pen keeps its own", 0xFF0088FF.toInt(), tools.current(StrokeKind.Pen).color)
        press("Eraser")
        press("Color dot 3: Pink")
        assertEquals("back to writing", Tool.Highlighter, tools.tool)
        shot("color-dots")
        // A tap on the dot in use chooses what it holds.
        press("Color dot 3: Pink")
        await("Color of this dot")
        shot("color-dot-choice")
        press("Orange")
        assertEquals(0x66FF8D28, tools.current(StrokeKind.Highlighter).color)
        press("Color dot 3: Orange")
        back("Blue")
    }

    @Test fun theToolbarIsArrangedByDragging() {
        tools.choices.toolbarTools = ToolbarSlots.DEFAULT
        openDoc("Mind map")
        press("Move toolbar")
        tap("Customize")
        await("Customize toolbar")
        shot("customize-toolbar")
        val row = 52 * context.resources.displayMetrics.density
        fun drag(tool: String, rows: Float) {
            compose.onNodeWithContentDescription("Drag $tool").performScrollTo().performTouchInput {
                down(center)
                repeat(20) { moveBy(Offset(0f, rows * row / 20)) }
                up()
            }
            compose.waitForIdle()
        }
        fun bar() = tools.choices.toolbarTools.slots
        val before = bar().indexOf(ToolbarTool.Lasso)
        drag("Lasso", -2f)
        assertEquals(before - 2, bar().indexOf(ToolbarTool.Lasso))
        press("Remove Redo")
        assertTrue(ToolbarTool.Redo !in bar())
        press("Add Search")
        assertEquals(ToolbarTool.Search, bar().last())
        // Down past the heading is off the toolbar.
        drag("Snapshot", (bar().size - bar().indexOf(ToolbarTool.Snapshot)).toFloat())
        assertTrue(ToolbarTool.Snapshot !in bar())
        shot("customize-toolbar-changed")
        press("Close")
    }

    @Test fun theDropperTakesAColorOffThePage() {
        openDoc("Mind map")
        choose { change(StrokeKind.Pen, Preset(0xFFFF383C.toInt(), 9f)) }
        pen(line(100f, 200f, 300f, 200f))
        awaitStrokes("b", 1)
        choose { change(StrokeKind.Pen, Preset(StrokeRow.AUTO, 9f)) }
        press("Pen")
        press("Add a color")
        press("Take a color from the page")
        pen(listOf(200f to 200f, 200f to 200.5f))
        await("Add color")
        tap("Add color")
        assertEquals(0xFFFF383C.toInt(), tools.current(StrokeKind.Pen).color)
        assertEquals("nothing was drawn", 1, strokes("b").size)
    }

    @Test fun theEraserTakesOnlyWhatItTouches() {
        openDoc("Mind map")
        choose { choices.erasesParts = true }
        pen(line(100f, 200f, 400f, 200f))
        awaitStrokes("b", 1)
        val whole = strokes("b").single()
        press("Eraser")
        pen(line(250f, 150f, 250f, 250f))
        awaitStrokes("b", 2)
        shot("eraser-parts")
        val pieces = strokes("b").map { Mark.of(it, 0).bounds!! }.sortedBy { it.left }
        val reach = 9 * context.resources.displayMetrics.density / page().viewport.scale
        assertEquals(100f, pieces[0].left, 3f)
        assertEquals(250 - reach, pieces[0].right, 3f)
        assertEquals(250 + reach, pieces[1].left, 3f)
        assertEquals(400f, pieces[1].right, 3f)
        assertEquals(setOf(whole.z), strokes("b").map { it.z }.toSet())
        // Through the first piece, and over all of the second.
        pen(line(150f, 150f, 150f, 250f))
        awaitStrokes("b", 3)
        pen(line(240f, 200f, 420f, 200f))
        awaitStrokes("b", 2)
        repeat(3) { press("Undo") }
        awaitStrokes("b", 1)
        assertEquals(whole.id, strokes("b").single().id)
    }

    @Test fun onlyHighlighterIsErased() {
        openDoc("Mind map")
        pen(line(100f, 200f, 400f, 200f))
        choose { tool = Tool.Highlighter }
        pen(line(100f, 200f, 400f, 230f))
        awaitStrokes("b", 2)
        press("Eraser")
        press("Eraser")
        tap("Only highlighter")
        shot("eraser-menu")
        back("Small eraser")
        pen(line(250f, 150f, 250f, 250f))
        awaitStrokes("b", 1)
        assertEquals(StrokeKind.Pen, strokes("b").single().kind)
        press("Undo")
        awaitStrokes("b", 2)
    }

    @Test fun aLevelHighlightStaysLevelWhenZoomed() {
        openDoc("Mind map")
        choose {
            choices.keepLevel = true
            tool = Tool.Highlighter
        }
        compose.runOnUiThread { page().lookAt(page().viewport.moved(0f, 0f, 1.7f, 0f, 0f, 0.1f..20f)) }
        compose.waitForIdle()
        pen(line(100f, 200f, 300f, 260f))
        awaitStrokes("b", 1)
        val path = Mark.of(strokes("b").single(), 0).path
        val ys = path.filterIndexed { i, _ -> i % 2 == 1 }
        assertTrue("$ys", ys.max() - ys.min() < 0.1f)
        assertEquals(300f, path[path.size - 2], 2f)
    }

    @Test fun aSteadiedLineEndsWhereThePenDoes() {
        openDoc("Mind map")
        choose { choices.steadiness = 1f }
        pen(line(100f, 200f, 300f, 200f))
        awaitStrokes("b", 1)
        val box = Mark.of(strokes("b").single(), 0).bounds!!
        assertEquals(100f, box.left, 3f)
        assertEquals(300f, box.right, 3f)
    }

    @Test fun aBookmarkStaysWithItsPage() {
        openDoc("Power series")
        val editor = page().editor
        fun marks() = runBlocking { ink.open("a").pages.sortedBy { it.position }.map { it.bookmarkName } }
        compose.runOnUiThread { editor.addPage(0) }
        val second = editor.leaves[1].page.id
        press("Side panel")
        compose.runOnUiThread { editor.setBookmark(second, 0xFFFF383C.toInt(), " Limits ") }
        await("Bookmarks")
        shot("bookmark-ribbon")
        tap("Bookmarks")
        await("Limits")
        shot("bookmark-list")
        compose.waitUntil("the bookmark to be saved", 30_000) { marks() == listOf(null, "Limits") }
        compose.runOnUiThread { editor.deletePage(1) }
        compose.runOnUiThread { editor.undo() }
        compose.waitUntil("the page to be back", 30_000) { marks() == listOf(null, "Limits") }
        compose.runOnUiThread { editor.setBookmark(second, null, "Limits") }
        assertNull(editor.leaves[1].page.bookmarkName)
    }
}
