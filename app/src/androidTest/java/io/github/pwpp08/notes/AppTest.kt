package io.github.pwpp08.notes

import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pwpp08.notes.data.Orientation
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.page.orientation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AppTest : TabletTest() {
    private fun tourOf(theme: ThemeChoice, suffix: String) {
        show(sample(), theme)
        shot("home-$suffix")
        tap("University")
        tap("Year 1")
        await("Mind map")
        shot("folder-$suffix")
        compose.onNodeWithContentDescription("Search").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("ma")
        await("University / Year 1")
        shot("search-$suffix")
        tap("Trash")
        await("Old sketches")
        shot("trash-$suffix")
    }

    @Test fun tourLight() = tourOf(ThemeChoice.Light, "light")

    @Test fun tourDark() = tourOf(ThemeChoice.Dark, "dark")

    @Test fun portrait() {
        turnUpright()
        show(sample())
        shot("home-portrait")
        compose.onNodeWithContentDescription("University").performClick()
        tap("Year 1")
        await("Mind map")
        shot("folder-portrait")
        compose.onNodeWithContentDescription("Open sidebar").performClick()
        await("Pinned")
    }

    @Test fun aNewDocumentGoesWhereChosenAndSurvivesARestart() {
        show(sample())
        shot("home-first")
        tap("New Notebook")
        await("Create Notebook")
        tap("My Space")
        tap("Electronics 1")
        await("University / Year 1 / Electronics 1")
        tap("Landscape")
        shot("create-dialog")
        tap("Create")
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }

        val library = store().ready()
        assertEquals("University / Year 1 / Electronics 1", library.where(library.docs.single { it.name == "Untitled Notebook" }))
        val page = runBlocking { ink.open(library.docs.single { it.name == "Untitled Notebook" }.id).pages.single() }
        assertEquals(Orientation.Landscape, page.orientation)
    }

    @Test fun foldersNestAndPin() {
        val store = show()
        tap("My Space")
        newFolder("Year 1")
        tap("Year 1")
        await("Nothing here yet. Tap New to add a folder or a document.")
        newFolder("Maths")
        tap("Maths")
        compose.waitUntil { compose.onAllNodesWithText("Year 1").fetchSemanticsNodes().isNotEmpty() && count(hasText("Nothing here yet. Tap New to add a folder or a document.")) > 0 }
        compose.onNodeWithContentDescription("More").performClick()
        shot("folder-menu")
        tap("Pin")
        compose.waitUntil("the pin", 30_000) { count(hasText("Pinned")) + count(hasContentDescription("Maths")) > 0 }
        val (year, maths) = store.ready().folders
        assertEquals(year.id, maths.parentId)

        // The breadcrumb leads back up.
        compose.onAllNodesWithText("Year 1").onFirst().performClick()
        await("0 items")
    }

    /** A double tap on a busy tablet: the second Back comes before the screen is drawn again. */
    @Test fun twoBacksAtOnceStopAtHome() {
        show(sample())
        tap("Trash")
        await("Old sketches")
        compose.runOnUiThread { repeat(2) { compose.activity.onBackPressedDispatcher.onBackPressed() } }
        await("New Notebook")

        tap("University")
        tap("Year 1")
        tap("Mind map")
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }
        val back = compose.onAllNodes(hasContentDescription("Back")).onFirst().fetchSemanticsNode()
        compose.runOnUiThread { repeat(5) { back.config[SemanticsActions.OnClick].action!!() } }
        compose.waitForIdle()
        await("New Notebook")
    }

    private fun newFolder(name: String) {
        tap("New")
        tap("Folder")
        compose.onNode(hasSetTextAction() and hasContentDescription("Name")).performTextInput(name)
        tap("Create")
        await(name)
    }

    @Test fun renameMoveTrashAndUndo() {
        val store = show(sample())
        // Holding a document chooses it; what can be done is in the bar at the bottom.
        compose.onNodeWithText("Mind map").performTouchInput { longClick() }
        await("1 selected")
        tap("More")
        tap("Rename")
        compose.onNode(hasSetTextAction()).performTextReplacement("Revision map")
        tap("Save")
        await("Revision map")

        compose.onNodeWithText("Revision map").performTouchInput { longClick() }
        tap("Move")
        await("Move here")
        shot("move-dialog")
        tap("My Space")
        tap("Move here")
        compose.waitUntil("the move to be saved", 30_000) { store.library.value!!.doc("b")!!.spaceId == "my-space" }

        tap("Revision map")
        compose.waitUntil("the page to open", 30_000) { count(hasContentDescription("Eraser")) > 0 }
        compose.onNodeWithContentDescription("More").performScrollTo().performClick()
        tap("Move to trash")
        // The open document closes, and Undo brings it back.
        await("Undo")
        awaitGone("Revision map")
        shot("trashed-notice")
        tap("Undo")
        await("Revision map")
    }

    @Test fun trashIsEmptiedOnlyAfterAsking() {
        val store = show(sample())
        tap("Trash")
        tap("Empty trash")
        await("Delete for good?")
        assertEquals(1, store.library.value!!.trash.size)
        tap("Delete")
        await("The trash is empty.")
        assertEquals(4, store().ready().rows.docs.size)
    }

    @Test fun whatTestBuild2SavedIsKept() {
        oldFile.writeText(
            """{"userName":"Otto","theme":"Dark","spaces":[{"id":"my-space","name":"My Space"},{"id":"s","name":"Egyetem"}],
            "folders":[{"id":"f","spaceId":"s","name":"Matek","color":"Green","pinned":true}],
            "docs":[{"id":"d","spaceId":"s","folderId":"f","name":"Jegyzet","type":"Canvas","editedAt":1000}]}""",
        )
        val library = store().ready()
        assertEquals(listOf("My Space", "Egyetem"), library.spaces.map { it.name })
        assertEquals("Egyetem / Matek", library.where(library.docs.single()))
        assertTrue(library.pinned.single().name == "Matek" && library.docs.single().editedAt == 1000L)
        assertFalse(oldFile.exists())

        val again = store().library
        val settled = runBlocking { again.first { it != null }!! }
        assertEquals("Otto" to ThemeChoice.Dark, settled.userName to settled.theme)
    }

    @Test fun anUnreadableOldLibraryIsKeptAside() {
        oldFile.writeText("not a library")
        assertEquals(listOf("My Space"), store().ready().spaces.map { it.name })
        assertEquals("not a library", File(oldFile.path + ".unreadable").readText())
    }

    @Test fun aSpaceTakesItsOwnPicture() {
        val photo = File(files.root, "photo.png")
        val wide = Bitmap.createBitmap(640, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        photo.outputStream().use { wide.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val store = store()
        val space = store.ready().spaces.single()
        runBlocking {
            assertTrue(store.setPicture(space, Uri.fromFile(photo)))
            val name = store.library.first { it!!.spaces.single().picture != null }!!.spaces.single().picture!!
            assertTrue(File(store.pictures, name).length() > 0)
            assertFalse(store.setPicture(space, Uri.fromFile(File(files.root, "missing.png"))))
        }
    }

    @Test fun aDatabaseFromTestBuild7IsUpgraded() {
        // The tables exactly as build 7 made them, from schemas/1.json.
        SQLiteDatabase.openOrCreateDatabase(databaseFile, null).use { db ->
            db.execSQL("CREATE TABLE spaces (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `picture` TEXT, `createdAt` INTEGER NOT NULL, `changedAt` INTEGER NOT NULL, `trashedAt` INTEGER, PRIMARY KEY(`id`))")
            db.execSQL("CREATE TABLE folders (`id` TEXT NOT NULL, `spaceId` TEXT NOT NULL, `parentId` TEXT, `name` TEXT NOT NULL, `color` TEXT NOT NULL, `pinned` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `changedAt` INTEGER NOT NULL, `trashedAt` INTEGER, PRIMARY KEY(`id`))")
            db.execSQL("CREATE TABLE docs (`id` TEXT NOT NULL, `spaceId` TEXT NOT NULL, `folderId` TEXT, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `editedAt` INTEGER NOT NULL, `changedAt` INTEGER NOT NULL, `trashedAt` INTEGER, PRIMARY KEY(`id`))")
            db.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            db.execSQL("INSERT INTO room_master_table VALUES(42, 'a591c7b3011c85a9687c92f093000400')")
            db.execSQL("INSERT INTO spaces VALUES('s', 'Egyetem', NULL, 1, 1, NULL)")
            db.version = 1
        }
        assertEquals(listOf("Egyetem"), store().ready().spaces.map { it.name })
        assertEquals(0, runBlocking { ink.open("d") }.strokes.size)
    }

    @Test fun theAppItselfStarts() {
        ActivityScenario.launch(MainActivity::class.java).use {
            // Its own files are new, unless it ran here before.
            compose.waitUntil("the welcome or Home", 30_000) { count(hasText("Start")) + count(hasText("New Canvas")) > 0 }
            if (count(hasText("Start")) > 0) tap("Start")
            await("New Canvas")
        }
    }
}
