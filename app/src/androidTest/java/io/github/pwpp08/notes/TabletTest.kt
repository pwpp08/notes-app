package io.github.pwpp08.notes

import android.app.Application
import android.app.UiAutomation
import android.content.Context
import android.graphics.Bitmap
import android.view.Display
import android.view.WindowManager
import android.hardware.display.DisplayManager
import android.graphics.Point
import android.net.Uri
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import io.github.pwpp08.notes.ai.Account
import io.github.pwpp08.notes.ai.AutoCards
import io.github.pwpp08.notes.ai.Backend
import io.github.pwpp08.notes.ai.Learning
import io.github.pwpp08.notes.ai.Tutor
import io.github.pwpp08.notes.backup.Backups
import io.github.pwpp08.notes.cards.CardStore
import io.github.pwpp08.notes.crash.CrashReports
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.FolderColor
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.NotesDatabase
import io.github.pwpp08.notes.data.OldLibraryFile
import io.github.pwpp08.notes.data.Rows
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.data.WidgetStore
import io.github.pwpp08.notes.settings.ToolbarSlots
import io.github.pwpp08.notes.settings.ToolbarTool
import io.github.pwpp08.notes.reading.ReadingDatabase
import io.github.pwpp08.notes.reading.Readings
import io.github.pwpp08.notes.reading.Recogniser
import io.github.pwpp08.notes.together.Boards
import io.github.pwpp08.notes.ui.NotesApp
import io.github.pwpp08.notes.ui.page.Tools
import io.github.pwpp08.notes.ui.page.pagePictures
import io.github.pwpp08.notes.update.Updates
import io.github.pwpp08.notes.voice.Voice
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.rules.ExternalResource
import org.junit.rules.TemporaryFolder

/** A point on the page or on the screen. */
internal typealias Spot = Pair<Float, Float>

/**
 * Makes the virtual tablet one that is upright by nature, menus and dialogs included, for all
 * tests of a run. Turning it does not last: it goes back to lying down after some seconds.
 */
internal fun standUp() {
    val screen = ApplicationProvider.getApplicationContext<Application>().getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
    fun stands() = Point().also { @Suppress("DEPRECATION") screen.getRealSize(it) }.let { it.y > it.x }
    if (stands()) return
    InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("wm size 1600x2560").close()
    for (i in 1..100) if (stands()) break else Thread.sleep(100)
    check(stands()) { "The tablet stayed on its side" }
    Thread.sleep(3_000) // The system draws its own bars anew.
}

/** Runs the whole app on a tablet, on files of its own. */
abstract class TabletTest {
    init {
        if (InstrumentationRegistry.getArguments().getString("upright") == "true") standUp()
    }

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val files = TemporaryFolder()

    /** Says in the log what a test that takes too long is busy with. */
    @get:Rule val stuck = object : ExternalResource() {
        private var watch: Thread? = null

        override fun before() {
            watch = thread(isDaemon = true) {
                try {
                    Thread.sleep(100_000)
                    // A screen that never comes to rest changes something in every frame.
                    val changed = ConcurrentHashMap<String, Int>()
                    val observer = Snapshot.registerApplyObserver { states, _ -> for (s in states) changed.merge("$s".take(200), 1, Int::plus) }
                    repeat(4) {
                        for ((busy, stack) in Thread.getAllStackTraces()) if (busy.name == "main" || stack.any { it.className.startsWith("io.github.pwpp08") }) {
                            Log.w("TestRunner", stack.take(60).joinToString("\n  ", "STUCK in ${busy.name}:\n  "))
                        }
                        Thread.sleep(2_000)
                    }
                    observer.dispose()
                    Log.w("TestRunner", changed.entries.sortedByDescending { it.value }.take(20).joinToString("\n  ", "STUCK in changes:\n  ") { "${it.value} ${it.key}" })
                } catch (_: InterruptedException) {
                    // The test ended in time.
                }
            }
        }

        override fun after() {
            watch?.interrupt()
        }
    }

    protected val context: Context = ApplicationProvider.getApplicationContext<Application>()
    protected val device: UiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
    protected val oldFile by lazy { File(files.root, "library.json") }
    protected val databaseFile by lazy { File(files.root, "notes.db") }
    protected val tools = Tools(context.getSharedPreferences("test-tools", Context.MODE_PRIVATE).apply { edit().clear().commit() }, phone = context.resources.configuration.smallestScreenWidthDp < 600).also {
        // Most tests reach for tools that the compact default keeps under More tools. Those that are about the default say so.
        it.choices.toolbarTools = ToolbarSlots(ToolbarTool.entries)
    }
    protected lateinit var ink: InkStore
    protected lateinit var tutor: Tutor
    protected lateinit var autoCards: AutoCards
    protected val tutorServer = FakeTutorServer()
    protected lateinit var voice: Voice
    protected lateinit var database: NotesDatabase
    protected lateinit var widgets: WidgetStore
    protected lateinit var cards: CardStore
    protected lateinit var readings: Readings
    protected val recogniser = FakeRecogniser()
    private var reading: ReadingDatabase? = null
    private val open = mutableListOf<Pair<NotesDatabase, CoroutineScope>>()

    /** Opening a second store on the same files stands in for closing and starting the app. */
    protected fun store(): LibraryStore {
        closeAll()
        val db = NotesDatabase.open(context, databaseFile.path)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        open += db to scope
        database = db
        ink = InkStore(db.ink(), scope)
        val account = Account(Backend("https://nowhere.invalid", "key"), File(files.root, "session.json"), scope)
        val tutor = Tutor(db.tutors(), tutorServer, account, File(files.root, "context"), scope, onForget = { autoCards.forget(it) })
        this.tutor = tutor
        widgets = WidgetStore(db.widgets(), File(files.root, "widgets"), scope)
        voice = voice(db, scope)
        cards = CardStore(db.cards(), File(files.root, "card-pictures"), scope)
        val learning = Learning(db.learning(), cards, scope)
        tutor.learner = learning::forTutor
        val reading = ReadingDatabase.open(context, File(files.root, "reading.db").path)
        this.reading = reading
        readings = Readings(reading.reading(), db.inkSource(), ink, testedRecogniser, scope, rest = 300).also { it.start() }
        val store = LibraryStore(
            context, db.library(), context.getSharedPreferences("test", Context.MODE_PRIVATE),
            OldLibraryFile(oldFile), File(files.root, "pictures"), scope,
            onDeleted = { docs -> tutor.forget(docs.map { it.id }) },
        )
        // Hardly any rest, so a test need not wait for it.
        autoCards = AutoCards(
            db.learning(), tutor, learning, cards, ink, store.library, scope,
            { doc, contents, pages -> pagePictures(context, store.pdfs, doc, contents, pages) }, rest = 500,
        ).also { it.start() }
        return store
    }

    private var upright = false

    /** The files another app shares to Notely as it opens. */
    protected var shared: List<Uri> = emptyList()

    @After fun closeAll() {
        // The screen goes first, or it would go on reading from a closed database.
        if (open.isNotEmpty()) compose.activityRule.scenario.moveToState(Lifecycle.State.DESTROYED)
        for ((db, scope) in open) {
            // A read still under way would otherwise find its database closed.
            runBlocking { scope.coroutineContext.job.cancelAndJoin() }
            db.close()
        }
        open.clear()
        reading?.close()
        reading = null
    }

    protected fun LibraryStore.ready(): Library = runBlocking { library.first { it != null }!! }

    private fun seed(rows: Rows) {
        val db = NotesDatabase.open(context, databaseFile.path)
        runBlocking { db.library().save(rows) }
        db.close()
    }

    protected fun sample(): Rows {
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

    /** [first] opens the app as somebody who never did before. */
    protected fun show(rows: Rows? = null, theme: ThemeChoice = ThemeChoice.Light, first: Boolean = false, opensOn: String = if (first) "Start" else "Recents"): LibraryStore {
        if (rows != null) seed(rows)
        if (first) context.getSharedPreferences("test", Context.MODE_PRIVATE).edit().clear().commit()
        val store = store()
        if (!first) store.setYou(if (rows == null) "" else "Jo Smith", theme)
        val backups = backups(store)
        val updates = updates(store)
        val boards = boards()
        // As MainActivity does, so that the app sees to the system's bars and the keyboard.
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            @Suppress("DEPRECATION")
            compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        compose.setContent {
            val app = @Composable { NotesApp(store, ink, widgets, cards, tools, tutor, autoCards, voice, backups, readings, updates, crashes, boards, incomingFiles = shared) }
            CompositionLocalProvider(*provided.toTypedArray()) {
                if (upright) DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(800.dp, 1200.dp)), app) else app()
            }
        }
        await(opensOn)
        return store
    }

    /** What a test puts in the place of something outside the app. */
    protected open val provided: List<ProvidedValue<*>> = emptyList()

    /** For tests of recording, which bring their own sound. */
    protected open fun voice(db: NotesDatabase, scope: CoroutineScope) =
        Voice(db.voice(), File(files.root, "recordings"), File(files.root, "recording"), scope, { error("Nothing to write it out") })

    /** What reads handwriting in this test. */
    protected open val testedRecogniser: Recogniser get() = recogniser

    /** For tests of backup and sync. */
    protected open fun backups(store: LibraryStore): Backups? = null

    /** For tests of writing together. */
    protected open fun boards(): Boards? = null

    /** For tests of crash reports. */
    protected open val crashes: CrashReports? = null

    /** For tests of updating. */
    protected open fun updates(store: LibraryStore): Updates? = null

    /** Draws the app as on an upright tablet, before it is shown. The virtual one turns itself back after some seconds. */
    protected fun turnUpright() {
        upright = true
    }

    protected fun count(matcher: SemanticsMatcher) = compose.onAllNodes(matcher).fetchSemanticsNodes().size

    protected fun await(text: String) = compose.waitUntil("\"$text\" to show", 30_000) { count(hasText(text)) > 0 }

    protected fun awaitGone(text: String) = compose.waitUntil("\"$text\" to go", 30_000) { count(hasText(text)) == 0 }

    /** Taps in the open dialog or menu when it has the text, since windows come in no fixed order. */
    protected fun tap(text: String) {
        // The sidebar of an upright tablet is folded, and has names for its pictures only.
        val folded = hasContentDescription(text) and hasClickAction()
        compose.waitUntil("\"$text\" to show", 30_000) { count(hasText(text)) > 0 || count(folded) > 0 }
        if (count(hasText(text)) == 0) return compose.onAllNodes(folded).onLast().performClick().let {}
        val onTop = hasText(text) and (hasAnyAncestor(isDialog()) or hasAnyAncestor(isPopup()))
        val node = compose.onAllNodes(if (count(onTop) > 0) onTop else hasText(text)).onLast()
        // Above the keyboard a dialog may have to be scrolled to its button.
        if (count(onTop and hasAnyAncestor(hasScrollAction())) > 0) node.performScrollTo()
        node.performClick()
    }

    /** Presses a button, which may first have to be scrolled into view: a long toolbar does not fit the screen. */
    protected fun press(button: String) {
        compose.waitUntil("the button \"$button\"", 30_000) { count(hasContentDescription(button)) > 0 }
        val node = compose.onNodeWithContentDescription(button)
        if (count(hasContentDescription(button) and hasAnyAncestor(hasScrollAction())) > 0) node.performScrollTo()
        node.performClick()
        compose.waitForIdle()
    }

    protected fun shot(name: String) {
        compose.waitForIdle()
        Thread.sleep(500) // The screen shows the last frame a moment after the app is idle.
        val folder = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        // A busy virtual tablet sometimes hands back no picture at first.
        val picture = generateSequence(0) { it + 1 }.take(5).firstNotNullOfOrNull { if (it > 0) Thread.sleep(1000); device.takeScreenshot() }
        checkNotNull(picture) { "No screenshot of $name" }
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
