package io.github.pwpp08.notes

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.settings.PenButton
import io.github.pwpp08.notes.settings.Settings
import io.github.pwpp08.notes.settings.VideoApp
import io.github.pwpp08.notes.settings.Videos
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch

@RunWith(AndroidJUnit4::class)
class SettingsTest : TabletTest() {
    private val really = Videos.installed

    /** Notes what would be opened in other apps and keeps it from happening. */
    private val opened = CopyOnWriteArrayList<Intent>()
    private val watch = object : Instrumentation.ActivityMonitor() {
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            if (intent.`package` == null) return null
            opened += intent
            return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
        }
    }

    // Android fails on taking away a monitor when there never was one.
    @Before fun watchOtherApps() = InstrumentationRegistry.getInstrumentation().addMonitor(watch)

    @After fun putBack() {
        Videos.installed = really
        InstrumentationRegistry.getInstrumentation().removeMonitor(watch)
    }

    private fun choose(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun slide(to: Float) = compose.onNodeWithContentDescription("How dark the dark theme is").performScrollTo()
        .performSemanticsAction(SemanticsActions.SetProgress) { it(to) }

    @Test fun choicesWorkAtOnceAndAreRemembered() {
        Videos.installed = { _, app -> app == Videos.YOUTUBE }
        val store = show(sample())
        tap("Settings")
        await("Look")
        assertEquals("dark theme slider hidden in light mode", 0, count(hasContentDescription("How dark the dark theme is")))
        shot("settings-light")

        choose("Dark")
        compose.onNodeWithContentDescription("How dark the dark theme is").performScrollTo().performTouchInput { swipe(center, centerRight, 300) }
        compose.waitForIdle()
        assertEquals("dragged to the end", 1f, tools.choices.darkness)
        shot("settings-black")
        slide(0f)
        shot("settings-soft")
        choose("White paper in the dark theme")

        compose.onNodeWithText("Tap with two fingers").performScrollTo()
        compose.onNode(hasText("Nothing") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).performScrollTo().performClick()
        compose.waitForIdle()
        choose("While the button on the pen is held")
        compose.onNodeWithText("Any document can have its own: open it and tap Paper on the toolbar.").performScrollTo()
        shot("settings-pen-button")
        choose("Highlight")
        compose.waitUntil("the list to close", 30_000) { count(hasText("Switch PDF")) == 0 }
        choose("When the button is pressed twice")
        choose("Erase")
        compose.waitUntil("the list to close", 30_000) { count(hasText("Switch PDF")) == 0 }
        compose.onNodeWithText("Pressing harder makes new lines thicker").performScrollTo()
        shot("settings-pen-button-closed")
        compose.onNodeWithText("Videos open in YouTube. Once Morphe is installed, they open there.").performScrollTo()
        shot("settings-videos")
        choose("Morphe")
        await("Morphe is not installed, so videos play in the YouTube widget.")

        assertEquals(ThemeChoice.Dark, store.ready().theme)
        val later = Settings(context.getSharedPreferences("test-tools", Context.MODE_PRIVATE))
        assertEquals(0f, later.darkness)
        assertTrue(later.whitePaper)
        assertFalse(later.twoFingersUndo)
        assertTrue(later.threeFingersRedo)
        assertEquals(PenButton.Highlight, later.penButton)
        assertEquals(PenButton.Erase, later.penButtonTwice)
        assertEquals(VideoApp.Morphe, later.videoApp)

        compose.onAllNodes(androidx.compose.ui.test.hasText("Home")).onFirst().performClick()
        await("Recents")
        shot("home-soft")
        tap("New Notebook")
        tap("Create")
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }
        val made = store.ready().docs.single { it.name == "Untitled Notebook" }
        assertEquals(Paper.Grid, runBlocking { ink.open(made.id).pages.single().paper })
    }

    private companion object {
        /** One big button that leads to a video the way YouTube does. */
        const val PAGE = """<title>stand-in</title><body style="margin:0"><button style="width:100vw;height:100vh"
            onclick="history.pushState({}, '', '/watch?v=abc123')">A video</button></body>"""
    }

    private fun web(view: View): WebView? = view as? WebView
        ?: (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { web(group.getChildAt(it)) } }

    /** Answers for YouTube, which changes its address without loading a page. The rest is the widget's own. */
    private class StandIn(private val own: WebViewClient) : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
            WebResourceResponse("text/html", "utf-8", PAGE.byteInputStream())

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = own.shouldOverrideUrlLoading(view, request)
        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = own.doUpdateVisitedHistory(view, url, isReload)
    }

    @Test fun theSpaceToOpenOnIsChosenInSettings() {
        show(sample())
        tap("Settings")
        await("Open the app on")
        compose.onNode(hasText("University") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).performScrollTo().performClick()
        compose.waitForIdle()
        shot("settings-open-on")
        assertEquals("space:uni", Settings(context.getSharedPreferences("test-tools", Context.MODE_PRIVATE)).openOn)
    }

    @Test fun theAppStartsInTheChosenSpaceWithHomeBehindIt() {
        tools.choices.openOn = "space:uni"
        // A folder at the top of the space, which Home does not list.
        show(sample(), opensOn = "Year 1")
        assertEquals(0, count(hasText("Recents")))
        shot("opened-on-a-space")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        await("Recents")
    }

    @Test fun aTappedVideoOpensInMorpheBesideTheNotes() {
        Videos.installed = { _, app -> app == Videos.MORPHE }
        show(sample())
        tap("Mind map")
        press("All widgets")
        tap("YouTube")
        compose.waitUntil("the web view", 30_000) { compose.runOnUiThread { web(compose.activity.window.decorView) != null } }
        fun title() = compose.runOnUiThread { web(compose.activity.window.decorView)!!.title }
        compose.runOnUiThread {
            web(compose.activity.window.decorView)!!.run {
                stopLoading()
                webViewClient = StandIn(webViewClient)
                loadUrl("https://m.youtube.com/results?search_query=x")
            }
        }
        compose.waitUntil("the stand-in", 30_000) { title() == "stand-in" }
        assertEquals("opening a widget starts no other app", 0, opened.size)
        // The title is known before there is a button to tap.
        val drawn = CountDownLatch(1)
        compose.runOnUiThread {
            web(compose.activity.window.decorView)!!.postVisualStateCallback(0, object : WebView.VisualStateCallback() {
                override fun onComplete(requestId: Long) = drawn.countDown()
            })
        }
        compose.waitUntil("the button to be drawn", 30_000) { drawn.count == 0L }
        shot("video-widget-before")
        // A real tap: the web view skips pages that change their address on their own when it goes back.
        compose.onNodeWithContentDescription("YouTube widget").performTouchInput { click(center) }
        compose.waitUntil("Morphe to be asked", 30_000) { opened.size == 1 }

        val asked = opened.single()
        assertEquals(Videos.MORPHE, asked.`package`)
        assertEquals("https://m.youtube.com/watch?v=abc123", asked.dataString)
        assertTrue(asked.flags and Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT != 0)
        compose.waitUntil("the results to be back", 30_000) {
            compose.runOnUiThread { "results" in web(compose.activity.window.decorView)!!.url.orEmpty() }
        }
        compose.onNodeWithContentDescription("Open in Morphe").assertExists()
        assertEquals("going back hands nothing over", 1, opened.size)
        shot("video-widget-morphe")
    }
}
