package io.github.pwpp08.notes

import android.accessibilityservice.AccessibilityService
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.cards.NewCard
import io.github.pwpp08.notes.settings.Settings
import io.github.pwpp08.notes.words.Speech
import io.github.pwpp08.notes.words.Words
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LanguageTest : TabletTest() {
    @After fun backToEnglish() {
        Words.speech = Speech.English
    }

    private fun speak(speech: Speech) {
        compose.runOnUiThread { tools.choices.language = speech.tag }
        compose.waitUntil("the app to speak ${speech.itself}", 30_000) { Words.speech == speech }
        compose.waitForIdle()
    }

    @Test fun theChoiceWorksAtOnceAndIsRemembered() {
        show(sample())
        tap("Settings")
        compose.onNodeWithText("Magyar").performScrollTo().performClick()
        await("Megjelenés")
        assertEquals("nothing English left there", 0, count(hasText("Look")))
        assertEquals("hu", Settings(context.getSharedPreferences("test-tools", 0)).language)
        shot("language-settings-hu")
        compose.onAllNodes(hasText("Kezdőlap")).onFirst().performClick()
        await("Legutóbbiak")
        assertEquals("names people gave stay as they are", true, count(hasText("Power series")) > 0)
        shot("language-home-hu")
        tap("Beállítások")
        compose.onNodeWithText("Mint az eszközé").performScrollTo().performClick()
        await("Look")
    }

    /** For the eye: whether the longer words fit where the English was. */
    @Test fun everyLanguageFits() {
        show(sample())
        runBlocking { cards.addDeck("Medicine").also { cards.addCards(it.id, listOf(NewCard("heart", "cor"), NewCard("skin", "cutis"), NewCard("bone", "os"))) } }
        for (speech in Speech.entries - Speech.English) {
            val to = speech.tag
            speak(speech)
            tap(tr("Settings"))
            await(tr("Pen and gestures"))
            shot("language-settings-$to")
            compose.onNodeWithText("Français").performScrollTo()
            shot("language-choice-$to")
            compose.onNodeWithText(tr("Customize toolbar")).performScrollTo()
            shot("language-settings-below-$to")
            tap(tr("Customize toolbar"))
            await(tr("Drag tools to reorder or remove them."))
            shot("language-toolbar-$to")
            press(tr("Close"))
            // The sidebar comes first. Settings offers the same word as the page to open on.
            compose.onAllNodes(hasText(tr("Flashcards"))).onFirst().performClick()
            await(tr("Daily review"))
            shot("language-cards-$to")
            compose.onNodeWithText(tr("Quiz all decks")).performScrollTo().performClick()
            await(tr("Which cards"))
            shot("language-quiz-$to")
            tap(tr("Home"))
            await(tr("Recents"))
            shot("language-home-$to")
        }
    }

    @Test fun aPageInEveryLanguage() {
        show(sample())
        tap("Power series")
        compose.waitUntil("the page", 60_000) { count(hasContentDescription("Eraser")) > 0 }
        press("Eraser")
        for (speech in Speech.entries - Speech.English) {
            val to = speech.tag
            speak(speech)
            for ((button, inside) in listOf("Eraser" to "Erases", "More tools" to "Sticky note", "Paper" to "Desk")) {
                press(tr(button))
                await(tr(inside))
                shot("language-${button.lowercase().replace(' ', '-')}-$to")
                device.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                awaitGone(tr(inside))
            }
        }
    }
}
