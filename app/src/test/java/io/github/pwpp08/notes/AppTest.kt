package io.github.pwpp08.notes

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.FolderColor
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.NotesDatabase
import io.github.pwpp08.notes.data.OldLibraryFile
import io.github.pwpp08.notes.data.Rows
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.NotesApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

// The Tab S9 FE is 2304 x 1440 pixels. At its usual density that is about 1280 x 800dp.
private const val LANDSCAPE = "w1280dp-h800dp-land-xhdpi"
private const val PORTRAIT = "w800dp-h1280dp-port-xhdpi"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = LANDSCAPE)
class AppTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val files = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext<Application>()
    private val oldFile by lazy { File(files.root, "library.json") }
    private val open = mutableListOf<Pair<NotesDatabase, CoroutineScope>>()

    /** Opening a second store on the same files stands in for closing and starting the app. */
    private fun store(): LibraryStore {
        closeAll()
        val db = NotesDatabase.open(context, File(files.root, "notes.db").path)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        open += db to scope
        return LibraryStore(
            context, db.library(), context.getSharedPreferences("test", Context.MODE_PRIVATE),
            OldLibraryFile(oldFile), File(files.root, "pictures"), scope,
        )
    }

    @After fun closeAll() {
        for ((db, scope) in open) {
            // A read still under way would otherwise find its database closed.
            runBlocking { scope.coroutineContext.job.cancelAndJoin() }
            db.close()
        }
        open.clear()
    }

    private fun LibraryStore.ready(): Library = runBlocking { library.first { it != null }!! }

    private fun seed(rows: Rows) {
        val db = NotesDatabase.open(context, File(files.root, "notes.db").path)
        runBlocking { db.library().save(rows) }
        db.close()
    }

    private fun sample(): Rows {
        val now = System.currentTimeMillis()
        fun folder(n: Long, id: String, parent: String?, name: String, color: FolderColor, pinned: Boolean = false) =
            Folder(id, "uni", parent, name, color, pinned, createdAt = n)
        return Rows(
            spaces = listOf(Space("my-space", "My Space", createdAt = 1), Space("uni", "University", createdAt = 2)),
            folders = listOf(
                folder(1, "y1", null, "Year 1", FolderColor.Blue),
                folder(2, "el", "y1", "Electronics 1", FolderColor.Orange, pinned = true),
                folder(3, "ma", "y1", "Engineering Mathematics", FolderColor.Green, pinned = true),
            ),
            docs = listOf(
                Doc("a", "uni", "ma", "Power series", DocType.Notebook, now - 60_000),
                Doc("b", "uni", "y1", "Mind map", DocType.Canvas, now - 7_200_000),
                Doc("c", "uni", "y1", "Untitled Canvas", DocType.Canvas, now - 172_800_000),
                Doc("d", "my-space", null, "Reading list", DocType.Notebook, now - 1_209_600_000),
                Doc("e", "my-space", null, "Old sketches", DocType.Canvas, now - 1_209_600_000, trashedAt = now - 86_400_000),
            ),
        )
    }

    private fun show(rows: Rows? = null, theme: ThemeChoice = ThemeChoice.Light): LibraryStore {
        if (rows != null) seed(rows)
        val store = store()
        store.setYou(if (rows == null) "" else "Jo Smith", theme)
        compose.setContent { NotesApp(store) }
        await("Recents")
        return store
    }

    private fun count(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().size

    private fun await(text: String) = compose.waitUntil("\"$text\" to show", 30_000) { count(hasText(text)) > 0 }

    private fun awaitGone(text: String) = compose.waitUntil("\"$text\" to go", 30_000) { count(hasText(text)) == 0 }

    /** Taps in the open dialog or menu when it has the text, since windows come in no fixed order. */
    private fun tap(text: String) {
        await(text)
        val onTop = hasText(text) and (hasAnyAncestor(isDialog()) or hasAnyAncestor(isPopup()))
        compose.onAllNodes(if (count(onTop) > 0) onTop else hasText(text)).onLast().performClick()
    }

    private fun shot(name: String, node: SemanticsNodeInteraction = compose.onRoot()) {
        val folder = File(System.getProperty("screenshots")!!).apply { mkdirs() }
        File(folder, "$name.png").outputStream().use {
            node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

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

    @Test @Config(qualifiers = PORTRAIT)
    fun portrait() {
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
        shot("create-dialog", compose.onNode(isDialog()))
        tap("Create")
        await("This page is saved. You can write on it from step 3.")

        val library = store().ready()
        assertEquals("University / Year 1 / Electronics 1", library.where(library.docs.single { it.name == "Untitled Notebook" }))
    }

    @Test fun foldersNestAndPin() {
        val store = show()
        tap("My Space")
        newFolder("Year 1")
        tap("Year 1")
        await("Nothing here yet. Tap New to add a folder or a document.")
        newFolder("Maths")
        tap("Maths")
        compose.waitUntil { compose.onAllNodesWithText("Year 1").fetchSemanticsNodes().size == 1 }
        compose.onNodeWithContentDescription("More").performClick()
        shot("folder-menu", compose.onNode(isPopup()))
        tap("Pin")
        await("Pinned")
        val (year, maths) = store.ready().folders
        assertEquals(year.id, maths.parentId)

        // The breadcrumb leads back up.
        compose.onAllNodesWithText("Year 1").onFirst().performClick()
        await("0 items")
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
        compose.onNodeWithText("Mind map").performTouchInput { longClick() }
        tap("Rename")
        compose.onNode(hasSetTextAction()).performTextReplacement("Revision map")
        tap("Save")
        await("Revision map")

        compose.onNodeWithContentDescription("More about Revision map").performClick()
        tap("Move")
        await("Move here")
        shot("move-dialog", compose.onNode(isDialog()))
        tap("My Space")
        tap("Move here")
        compose.waitUntil("the move to be saved", 30_000) { store.library.value!!.doc("b")!!.spaceId == "my-space" }

        tap("Revision map")
        await("This page is saved. You can write on it from step 3.")
        compose.onNodeWithContentDescription("More").performClick()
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
}
