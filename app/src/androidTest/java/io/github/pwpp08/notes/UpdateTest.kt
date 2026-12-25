package io.github.pwpp08.notes

import android.content.Context
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.update.FakeInstaller
import io.github.pwpp08.notes.update.FakeSource
import io.github.pwpp08.notes.update.Updates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch

@RunWith(AndroidJUnit4::class)
class UpdateTest : TabletTest() {
    private val source = FakeSource(102).apply { notes = "Voice recordings that follow your handwriting\nA darker dark theme" }
    private val installer = FakeInstaller()

    override fun updates(store: LibraryStore) = Updates(
        101, "0.1.101", File(files.root, "updates"),
        context.getSharedPreferences("test-updates", Context.MODE_PRIVATE).apply { edit().clear().commit() },
        source, installer, { true }, CoroutineScope(Dispatchers.Default),
    ).also { it.lookNowAndThen() }

    @Test fun aNewVersionIsOfferedOnHomeAndInstalled() {
        show(sample())
        await("A new version is here")
        shot("update-light")
        tap("Later")
        awaitGone("A new version is here")

        // It stays within reach.
        tap("Settings")
        await("Check for updates")
        compose.onNodeWithText("Check for updates").performScrollTo()
        shot("update-check")
        tap("Check for updates")
        tap("Update now")
        compose.waitUntil("the file to be handed over", 30_000) { installer.handed == listOf("102.apk") }
        await("Installing\u2026 Notely closes by itself. Open it again afterwards.")
    }

    @Test fun writingIsNotInterrupted() {
        val go = CountDownLatch(1)
        source.halfway = { go.await() }
        installer.allowed = false
        show(sample(), ThemeChoice.Dark)
        tap("Power series")
        compose.waitUntil("the page", 30_000) { count(hasContentDescription("Undo")) > 0 }
        go.countDown()
        Thread.sleep(2_000)
        compose.waitForIdle()
        assertEquals(0, count(hasText("A new version is here")))
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        await("Open the setting")
        shot("update-dark")
        compose.onNodeWithContentDescription("Close").performClick()
        awaitGone("Open the setting")
    }
}
