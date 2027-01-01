package io.github.pwpp08.notes

import android.app.Application
import io.github.pwpp08.notes.ai.Account
import io.github.pwpp08.notes.ai.AccountSession
import io.github.pwpp08.notes.ai.AutoCards
import io.github.pwpp08.notes.ai.Backend
import io.github.pwpp08.notes.ai.Learning
import io.github.pwpp08.notes.ai.SupabaseTutorServer
import io.github.pwpp08.notes.ai.Tutor
import io.github.pwpp08.notes.backup.Backups
import io.github.pwpp08.notes.cards.CardStore
import io.github.pwpp08.notes.crash.CrashReports
import io.github.pwpp08.notes.data.InkStore
import io.github.pwpp08.notes.data.Leftovers
import io.github.pwpp08.notes.data.LibraryStore
import io.github.pwpp08.notes.data.NotesDatabase
import io.github.pwpp08.notes.data.OldLibraryFile
import io.github.pwpp08.notes.data.Spare
import io.github.pwpp08.notes.data.WidgetStore
import io.github.pwpp08.notes.imports.Imports
import io.github.pwpp08.notes.reading.MlKitRecogniser
import io.github.pwpp08.notes.reading.ReadingDatabase
import io.github.pwpp08.notes.reading.Readings
import io.github.pwpp08.notes.sync.RoomTables
import io.github.pwpp08.notes.sync.edits
import io.github.pwpp08.notes.sync.onScreen
import io.github.pwpp08.notes.sync.syncWith
import io.github.pwpp08.notes.together.boardsWith
import io.github.pwpp08.notes.ui.page.Tools
import io.github.pwpp08.notes.update.PackageUpdater
import io.github.pwpp08.notes.update.Updates
import io.github.pwpp08.notes.ui.page.pagePictures
import io.github.pwpp08.notes.voice.ContextCorrector
import io.github.pwpp08.notes.voice.GeminiTranscriber
import io.github.pwpp08.notes.voice.Voice
import io.github.pwpp08.notes.voice.VoiceService
import io.github.pwpp08.notes.words.Words
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import java.io.File

class NotesApplication : Application() {
    /** Lives as long as the app, so turning the tablet or leaving a page never interrupts a save. */
    private val scope = MainScope()
    private val database by lazy { NotesDatabase.open(this) }
    private val settings by lazy { getSharedPreferences("settings", MODE_PRIVATE) }

    val ink by lazy { InkStore(database.ink(), scope, spare = Spare(File(noBackupFilesDir, "spare"))) }
    val readings by lazy { Readings(ReadingDatabase.open(this).reading(), database.inkSource(), ink, MlKitRecogniser(), scope) }
    val widgets by lazy { WidgetStore(database.widgets(), File(filesDir, "widgets"), scope) }
    val cards by lazy { CardStore(database.cards(), File(filesDir, "card-pictures"), scope) }
    val tools by lazy { Tools(settings, phone = resources.configuration.smallestScreenWidthDp < 600) }
    val account by lazy { Account(Backend.Real, File(noBackupFilesDir, "session.json"), scope) }
    val voice by lazy {
        Voice(
            database.voice(), File(filesDir, "recordings"), File(noBackupFilesDir, "recording"), scope, GeminiTranscriber(account),
            corrector = ContextCorrector(tutor, database.voice(), readings, store.library, store.pdfs),
            stayAwake = { VoiceService.run(this, it) },
        )
    }
    val tutor: Tutor by lazy { Tutor(database.tutors(), SupabaseTutorServer(account), account, File(filesDir, "context"), scope, onForget = { autoCards.forget(it) }).also { it.learner = learning::forTutor } }
    private val learning by lazy { Learning(database.learning(), cards, scope) }
    val autoCards: AutoCards by lazy {
        AutoCards(database.learning(), tutor, learning, cards, ink, store.library, scope, { doc, contents, pages -> pagePictures(this, store.pdfs, doc, contents, pages) })
    }
    val store by lazy {
        LibraryStore(
            context = this,
            dao = database.library(),
            settings = settings,
            oldFile = OldLibraryFile(File(filesDir, "library.json")),
            pictures = File(filesDir, "pictures"),
            scope = scope,
            onDeleted = { docs -> tutor.forget(docs.map { it.id }) },
        )
    }

    private val sync by lazy { syncWith(AccountSession(account), database, ink, widgets, filesDir) }
    val backups by lazy { Backups(this, RoomTables(database), filesDir, store, ink, widgets, settings, scope, sync, tools) }

    val boards by lazy { boardsWith(AccountSession(account), database, ink, filesDir, scope) }

    val updates: Updates by lazy { PackageUpdater.updates(this, settings, scope) }

    /** Files being taken in. A batch from another app goes on while the tablet is turned. */
    val imports by lazy { Imports(scope) }

    val crashes by lazy { CrashReports.of(this) }

    override fun onCreate() {
        super.onCreate()
        // First, so that it sees whatever goes wrong below.
        crashes.watch()
        // Before anything is said. NotesApp follows a change.
        Words.speech = tools.choices.speech
        scope.launch(Dispatchers.IO) { crashes.lookBack(this@NotesApplication) }
        readings.start()
        sync.start(scope, onScreen(), database.edits())
        autoCards.start()
        scope.launch { Leftovers(RoomTables(database), filesDir, File(noBackupFilesDir, "unused.json")).clear() }
    }
}
