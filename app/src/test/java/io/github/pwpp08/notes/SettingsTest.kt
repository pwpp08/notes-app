package io.github.pwpp08.notes

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.pwpp08.notes.settings.PenButton
import io.github.pwpp08.notes.settings.VideoApp
import io.github.pwpp08.notes.settings.Videos
import io.github.pwpp08.notes.ui.page.ORDINARY
import io.github.pwpp08.notes.ui.page.pressedBy
import io.github.pwpp08.notes.ui.theme.DarkNotesColors
import io.github.pwpp08.notes.ui.theme.LightNotesColors
import io.github.pwpp08.notes.ui.theme.darkColors
import io.github.pwpp08.notes.ui.theme.onWhitePaper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTest {
    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test fun theMiddleIsTheDesignAndTheEndIsBlack() {
        assertEquals(DarkNotesColors, darkColors(0.5f))
        darkColors(1f).run { for (ground in listOf(page, app, surface, card, paper, desk, canvas)) assertEquals(Color.Black, ground) }
        assertTrue(darkColors(0f).page.luminance() > DarkNotesColors.page.luminance())
    }

    @Test fun writingIsReadableHoweverDark() {
        for (step in 0..20) darkColors(step / 20f).run {
            for (ground in listOf(page, app, surface, card, selected, panel, glass)) for (writing in listOf(ink, ink2, ink3)) {
                assertTrue("$writing on $ground at $step", contrast(writing, ground) >= 4.5f)
            }
            assertTrue("a menu differs from the page at $step", panel != page && glass != surface)
        }
    }

    @Test fun whitePaperHasDarkInk() {
        val mixed = darkColors(1f).onWhitePaper()
        assertEquals(LightNotesColors.paper, mixed.paper)
        assertEquals(LightNotesColors.ink, mixed.pageInk)
        assertEquals(DarkNotesColors.ink, mixed.ink)
    }

    @Test fun pressureTurnsAroundTheChosenThickness() {
        for (share in listOf(0f, 0.5f, 1f, 1.6f)) assertEquals(ORDINARY, pressedBy(share, ORDINARY), 1e-6f)
        assertEquals(ORDINARY, pressedBy(0f, 1f), 1e-6f)
        assertEquals(0.7f, pressedBy(1f, 0.7f), 1e-6f)
        assertEquals(1f, pressedBy(1.6f, 1f), 0f)
    }

    @Test fun aPenButtonFromANewerVersionIsNoChoice() {
        for (button in PenButton.entries) assertEquals(button, PenButton.of(button.name))
        assertNull(PenButton.of("Juggle"))
        assertNull(PenButton.of(null))
    }

    @Test fun morpheComesFirstAndOnlyWhatIsThereIsUsed() {
        val both = setOf(Videos.MORPHE, Videos.YOUTUBE)
        assertEquals(Videos.MORPHE, Videos.appFor(VideoApp.Automatic, both::contains))
        assertEquals(Videos.YOUTUBE, Videos.appFor(VideoApp.Automatic, setOf(Videos.YOUTUBE)::contains))
        assertEquals(Videos.YOUTUBE, Videos.appFor(VideoApp.YouTube, both::contains))
        assertNull(Videos.appFor(VideoApp.Morphe, setOf(Videos.YOUTUBE)::contains))
        assertNull(Videos.appFor(VideoApp.Notes, both::contains))
    }

    @Test fun videosAreToldFromOtherPages() {
        for (url in listOf("https://m.youtube.com/watch?v=abc", "https://www.youtube.com/shorts/abc", "https://youtu.be/7q-ZhdXk3w4?t=3")) assertTrue(url, Videos.isVideo(url))
        for (url in listOf("https://m.youtube.com/", "https://m.youtube.com/results?search_query=watch", "https://example.com/?u=https://youtu.be/abc", "https://notyoutube.com/watch?v=a")) {
            assertFalse(url, Videos.isVideo(url))
        }
        assertTrue(Videos.isYouTube("https://www.youtube.com/results?search_query=a+b"))
        assertFalse(Videos.isYouTube("https://youtube.com.example.org/watch?v=a"))
    }
}
