package io.github.pwpp08.notes

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.pwpp08.notes.crash.CrashReports
import io.github.pwpp08.notes.data.ThemeChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.concurrent.thread

/** The welcome, what is said about privacy, and crash reports. Runs on a tablet and on a phone. */
@RunWith(AndroidJUnit4::class)
class FirstStartTest : TabletTest() {
    private val own by lazy { CrashReports(files.newFolder("crashes"), "0.1.1 on a test") }
    private var crashed = false
    override val crashes get() = own.takeIf { crashed }

    /** Goes through the real handler, with one below it that keeps the test alive. */
    private fun crash() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        try {
            Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
            own.watch()
            thread(name = "a test") { error("Nothing to worry about") }.join()
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
        crashed = true
    }

    @Test fun somebodyNewIsWelcomedOnce() {
        val store = show(first = true)
        assertTrue(store.isNew(store.ready()))
        shot("welcome")
        compose.onNodeWithText("What is stored and shared").performScrollTo()
        tap("What is stored and shared")
        await("On this device")
        shot("privacy")
        tap("OK")
        awaitGone("On this device")
        compose.onNodeWithContentDescription("Your name").performScrollTo()
        compose.onNodeWithContentDescription("Your name").performTextInput("Jo Smith")
        Thread.sleep(1_500) // The keyboard comes up and pushes everything on, or the tap would miss.
        compose.onNodeWithText("Start").performScrollTo()
        tap("Start")
        await("Recents")
        compose.waitUntil("the greeting", 10_000) { count(hasText(", Jo", substring = true)) > 0 }
        assertFalse(store.isNew(store.ready()))
    }

    @Test fun aCrashReportGoesNowhereByItself() {
        crash()
        show(sample(), ThemeChoice.Dark)
        await("Notely closed by itself")
        assertEquals(1, count(hasText("Nothing to worry about", substring = true)))
        shot("crash-dark")
        press("Close")
        awaitGone("Notely closed by itself")

        // Seen once, it is only in the settings, from where it can be shared or deleted.
        assertFalse(own.report.value!!.offer)
        if (tools.phone) press("Open sidebar")
        tap(if (tools.phone) "Jo Smith" else "Settings")
        await("Crash report")
        compose.onNodeWithText("Crash report").performScrollTo()
        shot("privacy-settings")
        tap("Crash report")
        var sent: Intent? = null
        val chooser = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_CHOOSER) return null
                sent = intent
                return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.addMonitor(chooser)
        try {
            tap("Share the report")
            compose.waitUntil("the choice of an app", 10_000) { sent != null }
        } finally {
            instrumentation.removeMonitor(chooser)
        }
        @Suppress("DEPRECATION")
        val text = sent!!.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue(text, text.startsWith("Notely 0.1.1 on a test") && "In a test" in text)

        tap("Crash report")
        tap("Delete the report")
        awaitGone("Crash report")
        assertNull(own.report.value)
    }
}
