package io.github.pwpp08.notes

import android.os.SystemClock
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import io.github.pwpp08.notes.style.CoverArt
import io.github.pwpp08.notes.style.CoverColor
import io.github.pwpp08.notes.style.CoverDesign
import io.github.pwpp08.notes.style.CoverLayout
import io.github.pwpp08.notes.style.TitleBacking
import io.github.pwpp08.notes.style.TitlePlace
import io.github.pwpp08.notes.style.TitleSize
import io.github.pwpp08.notes.style.CoverLettering
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.Rows
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class StyleTabletTest : TabletTest() {
    private fun doc(id: String) = runBlocking { database.library().docs().first().single { it.id == id } }
    private fun pages() = runBlocking { ink.open("a").pages }

    @Test fun designedCoversShowInTheLibrary() {
        val covers = listOf(
            CoverDesign(CoverColor.Blue, CoverLayout.Band),
            CoverDesign(CoverColor.Purple, CoverLayout.Swoosh, sticker = "📖"),
            CoverDesign(CoverColor.Rose, art = CoverArt.Blossom, title = ""),
            CoverDesign(CoverColor.Green, art = CoverArt.Loops, title = ""),
            CoverDesign(CoverColor.Teal, CoverLayout.Bound, title = "Kémia", sticker = "🧪"),
        )
        val sample = sample()
        show(Rows(sample.spaces, sample.folders, sample.docs.mapIndexed { i, d -> d.copy(cover = covers[i].encode()) }))
        shot("covers-home")
    }

    @Test fun titlesAreReadOnAnyCover() {
        val covers = listOf(
            CoverDesign(CoverColor.Yellow, CoverLayout.Band),
            CoverDesign(CoverColor.Pink, art = CoverArt.Shapes),
            CoverDesign(CoverColor.Navy, CoverLayout.Fade, lettering = CoverLettering.Book, size = TitleSize.Large),
            CoverDesign(CoverColor.Olive, art = CoverArt.Terrazzo, backing = TitleBacking.Strip, place = TitlePlace.Bottom),
            CoverDesign(CoverColor.Teal, art = CoverArt.Night, backing = TitleBacking.None, lettering = CoverLettering.Casual),
        )
        val names = listOf("Francia", "Irodalom és nyelvtan", "Kémia", "Biosz prep", "Matematika érettségi feladatgyűjtemény")
        val sample = sample()
        show(Rows(sample.spaces, sample.folders, sample.docs.mapIndexed { i, d -> d.copy(name = names[i], cover = covers[i].encode(), trashedAt = null) }))
        await("Biosz prep")
        compose.waitForIdle()
        SystemClock.sleep(1500)
        shot("covers-titles")
    }

    @Test fun theLettersOfATitleAreChosen() {
        openDoc()
        press("Paper")
        tap("Note style")
        tap("Cover")
        tap("Add cover")
        tap("Typewriter")
        tap("Large")
        tap("Bottom")
        shot("style-cover-lettering")
        tap("Apply")
        compose.waitUntil("the lettering", 30_000) {
            doc("a").cover?.let(CoverDesign::of)?.let { it.lettering == CoverLettering.Typed && it.size == TitleSize.Large && it.place == TitlePlace.Bottom } == true
        }
    }

    @Test fun documentsAreChosenAndThrownAwayTogether() {
        show(sample())
        compose.onNodeWithText("Mind map").performTouchInput { longClick() }
        await("1 selected")
        tap("Power series")
        await("2 selected")
        shot("library-selected")
        tap("Delete")
        compose.waitUntil("both to be in the trash", 30_000) { doc("a").trashedAt != null && doc("b").trashedAt != null }
        tap("Undo")
        compose.waitUntil("both to be back", 30_000) { doc("a").trashedAt == null && doc("b").trashedAt == null }
    }

    @Test fun coverPaperAndPageSettingsAreChosenInOneDialog() {
        openDoc()
        press("Paper")
        tap("Note style")
        await("Apply")
        shot("style-page-basic")
        tap("Academic")
        tap("Cornell")
        shot("style-page-academic")
        tap("Cover")
        tap("Add cover")
        shot("style-cover-text")
        tap("Illustration")
        tap("Hills")
        shot("style-cover-illustration")
        tap("Apply")
        compose.waitUntil("Cornell paper", 30_000) { pages().all { it.template == "cornell" } }
        compose.waitUntil("the cover", 30_000) { doc("a").cover?.let(CoverDesign::of)?.art == CoverArt.Hills }
        shot("style-cornell")

        press("Paper")
        tap("Note style")
        tap("Planners")
        tap("Week plan")
        tap("Apply")
        compose.waitUntil("the week plan", 30_000) { pages().all { it.template == "weekly" } }
        press("Paper")
        tap("Note style")
        await("Scrolling direction")
        tap("Cream")
        tap("2-page horizontal")
        shot("style-settings")
        tap("Apply")
        compose.waitUntil("cream paper", 30_000) { pages().all { it.paperTint == "cream" } }
        compose.waitUntil("pages side by side", 30_000) { doc("a").layout == "pairs" }
        assertEquals("the cover stays", CoverArt.Hills, doc("a").cover?.let(CoverDesign::of)?.art)
        shot("style-spread")
        press("Paper")
        tap("Note style")
        tap("Horizontal")
        tap("Apply")
        compose.waitUntil("one at a time", 30_000) { doc("a").layout == "across" }
        shot("style-across")
    }

    private fun openDoc() {
        show(sample())
        // Several pages, so that the ways of laying them out can be told apart.
        runBlocking { database.ink().putPages((0..3).map { Page("p$it", "a", position = it, createdAt = 1) }) }
        tap("Power series")
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }
        compose.waitForIdle()
        SystemClock.sleep(1500)
    }
}
