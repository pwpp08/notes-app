package io.github.pwpp08.notes

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.FolderColor
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.NotesApp
import io.github.pwpp08.notes.ui.ago
import io.github.pwpp08.notes.ui.greeting
import org.junit.Assert.assertEquals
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

    private val file by lazy { File(files.root, "library.json") }

    private fun sample(theme: ThemeChoice): Library {
        val now = System.currentTimeMillis()
        fun folder(id: String, parent: String?, name: String, color: FolderColor, pinned: Boolean = false) =
            Folder(id, "uni", parent, name, color, pinned)
        return Library(
            userName = "Jo Smith",
            theme = theme,
            spaces = listOf(Space("my-space", "My Space"), Space("uni", "University")),
            folders = listOf(
                folder("y1", null, "Year 1", FolderColor.Blue),
                folder("el", "y1", "Electronics 1", FolderColor.Orange, pinned = true),
                folder("ma", "y1", "Engineering Mathematics", FolderColor.Green, pinned = true),
            ),
            docs = listOf(
                Doc("a", "uni", "ma", "Power series", DocType.Notebook, now - 60_000),
                Doc("b", "uni", "y1", "Mind map", DocType.Canvas, now - 7_200_000),
                Doc("c", "uni", "y1", "Untitled Canvas", DocType.Canvas, now - 172_800_000),
                Doc("d", "my-space", null, "Reading list", DocType.Notebook, now - 1_209_600_000),
            ),
        )
    }

    private fun show(library: Library? = null): LibraryStore {
        val store = LibraryStore(file)
        if (library != null) store.update { library }
        compose.setContent { NotesApp(store) }
        return store
    }

    private fun shot(name: String, node: SemanticsNodeInteraction = compose.onRoot()) {
        val folder = File(System.getProperty("screenshots")!!).apply { mkdirs() }
        File(folder, "$name.png").outputStream().use {
            node.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun tourOf(theme: ThemeChoice, suffix: String) {
        show(sample(theme))
        shot("home-$suffix")
        compose.onNodeWithText("University").performClick()
        shot("space-$suffix")
        compose.onNodeWithText("Year 1").performClick()
        shot("folder-$suffix")
    }

    @Test fun tourLight() = tourOf(ThemeChoice.Light, "light")

    @Test fun tourDark() = tourOf(ThemeChoice.Dark, "dark")

    @Test @Config(qualifiers = PORTRAIT)
    fun portrait() {
        show(sample(ThemeChoice.Light))
        shot("home-portrait")
        compose.onNodeWithContentDescription("University").performClick()
        compose.onNodeWithText("Year 1").performClick()
        shot("folder-portrait")
        compose.onNodeWithContentDescription("Open sidebar").performClick()
        compose.onNodeWithText("Pinned").assertIsDisplayed()
    }

    @Test fun createDocumentAndReopen() {
        show()
        shot("home-first-run")
        compose.onNodeWithText("New Notebook").performClick()
        compose.onNodeWithText("Create Notebook").assertIsDisplayed()
        shot("create-dialog", compose.onNode(isDialog()))
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithText("This page is saved. You can write on it from step 3.").assertIsDisplayed()

        assertEquals(listOf("Untitled Notebook"), LibraryStore(file).library.docs.map { it.name })
    }

    @Test fun foldersNestAndPin() {
        val store = show()
        compose.onNodeWithText("My Space").performClick()
        newFolder("Year 1")
        compose.onNodeWithText("Year 1").performClick()
        newFolder("Maths")
        compose.onNodeWithText("Maths").performClick()
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Pin").performClick()
        compose.onNodeWithText("Pinned").assertIsDisplayed()

        val (year, maths) = store.library.folders
        assertEquals(year.id, maths.parentId)
        assertTrue(LibraryStore(file).library.folder(maths.id)!!.pinned)

        // The breadcrumb leads back up.
        compose.onAllNodesWithText("Year 1").onFirst().performClick()
        compose.onNodeWithText("0 items").assertIsDisplayed()
    }

    private fun newFolder(name: String) {
        compose.onNodeWithText("New").performClick()
        compose.onNodeWithText("Folder").performClick()
        compose.onNode(hasSetTextAction() and hasContentDescription("Name")).performTextInput(name)
        compose.onAllNodesWithText("Create").onLast().performClick()
    }

    @Test fun unreadableLibraryIsKeptAside() {
        file.writeText("not a library")
        assertEquals(1, LibraryStore(file).library.spaces.size)
        assertEquals("not a library", File(file.path + ".unreadable").readText())
    }

    @Test fun words() {
        assertEquals("Good morning, Jo", greeting(8, "Jo Smith"))
        assertEquals("Good evening", greeting(23, " "))
        assertEquals("just now", ago(30_000))
        assertEquals("3h ago", ago(3 * 3_600_000L))
        val untitled = Doc("x", "s", null, "Untitled Canvas", DocType.Canvas, 0)
        assertEquals("Untitled Canvas (2)", Library(docs = listOf(untitled)).untitled(DocType.Canvas))
    }
}
