package io.github.pwpp08.notes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.ink.brush.InputToolType
import androidx.ink.storage.encode
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.backup.Backups
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.InkChange
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.NotesDatabase
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.Rows
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import io.github.pwpp08.notes.data.WidgetColor
import io.github.pwpp08.notes.data.WidgetKind
import io.github.pwpp08.notes.data.WidgetStore
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.sync.FakeServer
import io.github.pwpp08.notes.sync.RoomTables
import io.github.pwpp08.notes.sync.Sync
import io.github.pwpp08.notes.sync.TestSession
import io.github.pwpp08.notes.sync.syncWith
import io.github.pwpp08.notes.ui.page.Edge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class BackupSyncTest : TabletTest() {
    private val session = TestSession(null)
    private val server = FakeServer(session)
    private lateinit var backups: Backups
    private lateinit var sync: Sync

    override fun backups(store: LibraryStore): Backups {
        sync = syncWith(session, database, ink, widgets, files.root, server)
        val settings = context.getSharedPreferences("test-backups", Context.MODE_PRIVATE).apply { edit().clear().commit() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        return Backups(context, RoomTables(database), files.root, store, ink, widgets, settings, scope, sync, tools).also { backups = it }
    }

    private fun openDialog() {
        tap("Settings")
        tap("Backup and sync")
        await("Save a backup")
    }

    private fun wave(page: String, y: Float, z: Long): StrokeRow {
        val points = MutableStrokeInputBatch()
        for (i in 0..120) points.add(InputToolType.STYLUS, 120f + i * 4, y + 16 * sin(i * 0.3f), i * 8L)
        val bytes = ByteArrayOutputStream().also { points.encode(it) }.toByteArray()
        return StrokeRow(newId(), page, z, StrokeKind.Pen, 0xFF0088FF.toInt(), 4f, Affine(), bytes, System.currentTimeMillis())
    }

    @Test fun aBackupBringsEverythingBackAndCanBeUndone() {
        val store = show(sample())
        runBlocking {
            val page = ink.open("a").pages.single()
            ink.save("a", InkChange(added = listOf(wave(page.id, 200f, 1))))
        }
        val file = Uri.fromFile(File(files.root, "Notes backup.zip"))
        compose.runOnUiThread {
            tools.choices.darkness = 0.2f
            tools.choices.videoBeside = false
            tools.dock(Edge.Bottom)
        }
        openDialog()
        backups.saveTo(file)
        await("Backup saved.")
        shot("backup-saved")

        runBlocking {
            val library = store.ready()
            store.rename(library.doc("a")!!, "Changed later")
            ink.save("a", InkChange(removed = ink.open("a").strokes))
            store.trash(library.doc("b")!!)
        }
        compose.runOnUiThread {
            tools.choices.darkness = 1f
            tools.choices.videoBeside = true
            tools.dock(Edge.Top)
        }
        backups.open(file)
        await("Restore this backup?")
        shot("backup-restore")
        tap("Restore")
        await("Your notes are back as they were in the backup.")
        fun names() = store.library.value!!.docs.map { it.name }.toSet()
        compose.waitUntil("the old names", 30_000) { "Power series" in names() && "Mind map" in names() }
        assertEquals(1, runBlocking { ink.open("a").strokes.size })

        assertEquals(0.2f, tools.choices.darkness)
        assertEquals(false, tools.choices.videoBeside)
        assertEquals(Edge.Bottom, tools.edge)

        tap("Undo the last restore")
        await("Your notes are back as they were before the restore.")
        compose.waitUntil("the newer names", 30_000) { "Changed later" in names() && "Mind map" !in names() }
        assertEquals(0, runBlocking { ink.open("a").strokes.size })
        assertEquals(1f, tools.choices.darkness)

        File(files.root, "holiday.zip").writeText("not a backup")
        backups.open(Uri.fromFile(File(files.root, "holiday.zip")))
        await("This is not a Notely backup.")
    }

    /** The other tablet is a second database on the same account. */
    @Test fun writingOnOneTabletShowsOnTheOpenPageOfTheOther() {
        session.userId.value = "jo"
        show(sample())
        tap("Power series")
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }
        runBlocking { sync.run() }

        val other = NotesDatabase.open(context, File(files.root, "other.db").path)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            runBlocking {
                val otherInk = InkStore(other.ink(), scope)
                val otherSync = syncWith(session, other, otherInk, WidgetStore(other.widgets(), files.newFolder(), scope), files.newFolder(), server)
                otherSync.run()
                assertTrue(otherSync.state.value.toString(), otherSync.state.value is Sync.State.Done)
                val doc = other.library().docs().first().single { it.id == "a" }
                val first = otherInk.open("a").pages.single()
                other.library().save(Rows(docs = listOf(doc.copy(name = "Power series, week 2"))))
                val second = Page(newId(), "a", 1, System.currentTimeMillis())
                otherInk.save("a", InkChange(pagesAdded = listOf(second), added = List(4) { wave(first.id, 200f + 70 * it, it + 1L) }))

                // Meanwhile this tablet writes too, without a connection.
                ink.save("a", InkChange(added = listOf(wave(first.id, 520f, 9))))
                otherSync.run()
                sync.run()
                assertTrue(sync.state.value.toString(), sync.state.value is Sync.State.Done)
                otherSync.run()
                assertEquals(5, otherInk.open("a").strokes.size)
                assertEquals(5, ink.open("a").strokes.size)
            }
        } finally {
            runBlocking { scope.coroutineContext.job.cancelAndJoin() }
            other.close()
        }
        press("More tools")
        press("Show header")
        await("Power series, week 2")
        compose.onNodeWithContentDescription("Side panel").performClick()
        compose.waitUntil("the page added on the other tablet", 30_000) { count(hasContentDescription("Page 2")) > 0 }
        shot("synced-page")
    }

    /** Each tablet changes something else about the same widgets, and both changes stay. */
    @Test fun widgetsOpenOnBothTabletsKeepBothChanges() {
        session.userId.value = "jo"
        show(sample())
        val list = runBlocking {
            widgets.open("b").run {
                add(WidgetKind.Todo, WidgetColor.Orange, 40f, 40f, 300f, 260f).also { addTodo(it.id).let { todo -> change(todo) { it.copy(text = "Past paper") } } }
            }.also { sync.run() }
        }
        tap("Mind map")
        await("Past paper")

        val other = NotesDatabase.open(context, File(files.root, "other.db").path)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val folder = files.newFolder()
            val otherWidgets = WidgetStore(other.widgets(), File(folder, "widgets"), scope)
            val otherSync = syncWith(session, other, InkStore(other.ink(), scope), otherWidgets, folder, server)
            runBlocking {
                otherSync.run()
                otherWidgets.open("b").run {
                    change(todos.single()) { it.copy(text = "Past paper 2023") }
                    change(list.id) { it.copy(color = WidgetColor.Green, x = 420f) }
                    val document = add(WidgetKind.Document, WidgetColor.Blue, 40f, 340f, 300f, 300f)
                    val picture = ByteArrayOutputStream()
                    Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.CYAN) }.compress(Bitmap.CompressFormat.PNG, 100, picture)
                    open(document.id, "Map.png", picture.toByteArray().inputStream())
                }
                otherSync.run()
                // The row is here before its file is.
                val (at, file) = server.files.entries.single { it.key.first == "widgets" }.toPair()
                server.files -= at
                sync.run()
                server.files[at] = file
            }
            await("Past paper 2023")
            await("This file is not on this device yet.")
            compose.onNodeWithContentDescription("Done: Past paper 2023").performClick()
            shot("synced-widgets")
            runBlocking {
                sync.run()
                otherSync.run()
                for (store in listOf(widgets, otherWidgets)) store.open("b").run {
                    assertEquals("Past paper 2023" to true, todos.single().let { it.text to it.done })
                    assertEquals(WidgetColor.Green to 420f, get(list.id)!!.let { it.color to it.x })
                }
            }
            compose.waitUntil("the file to show", 30_000) { count(hasContentDescription("Page 1")) > 0 }
        } finally {
            runBlocking { scope.coroutineContext.job.cancelAndJoin() }
            other.close()
        }
    }

    @Test fun theAccountCanBeDeletedAndTheNotesStay() {
        session.userId.value = "jo"
        val store = show(sample())
        runBlocking { sync.run() }
        openDialog()
        shot("sync-done")
        tap("Delete account")
        await("Delete your account?")
        shot("account-delete")
        server.offline = true
        tap("Delete account")
        await("The account could not be deleted. Check your connection and try again.")
        server.offline = false
        tap("Delete account")
        await("Sign in to have the same notes on all your devices.")
        assertEquals(0, count(hasText("Sync now")))
        assertEquals(5, store.ready().rows.docs.size)
    }
}
