package io.github.pwpp08.notes.desktop

import io.github.pwpp08.notes.ai.Account
import io.github.pwpp08.notes.ai.AccountSession
import io.github.pwpp08.notes.ai.Backend
import io.github.pwpp08.notes.cards.Grade
import io.github.pwpp08.notes.cards.Review
import io.github.pwpp08.notes.cards.Study
import io.github.pwpp08.notes.cards.StudyDays
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Rows
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.sync.Session
import io.github.pwpp08.notes.sync.SupabaseServer
import io.github.pwpp08.notes.sync.Sync
import io.github.pwpp08.notes.sync.SyncServer
import io.github.pwpp08.notes.sync.run
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.time.ZoneId

/** Everything behind the windows: the database, the account and the sync between them. */
@OptIn(FlowPreview::class)
class Notes(
    val database: Database,
    /** Holds pictures, PDFs and the like, in folders named as on the tablet. */
    val files: File,
    val account: Account?,
    session: Session,
    server: SyncServer,
    scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    val userId: StateFlow<String?> = session.userId
    val sync = Sync(database, session, server, files)

    /** The document that was opened last, whose changes may still be on their way to the database. */
    var open: OpenDoc? = null

    val library: StateFlow<Library?> = combine(database.edits, account?.person ?: MutableStateFlow(null)) { _, person -> person }.conflate().map { person ->
        database.read { db ->
            Library(
                Rows(db.rows("SELECT * FROM spaces", make = ::space), db.rows("SELECT * FROM folders", make = ::folder), db.rows("SELECT * FROM docs", make = ::doc)),
                person?.name.orEmpty(), attachments = db.rows("SELECT * FROM attachments", make = ::attachment),
            )
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    val study: StateFlow<Study?> = database.edits.map {
        database.read { db ->
            Study.of(
                db.rows("SELECT * FROM decks", make = ::deck), db.rows("SELECT * FROM cards", make = ::card),
                db.rows("SELECT * FROM reviews ORDER BY reviewedAt, id", make = ::review).filterNotNull(), StudyDays(ZoneId.systemDefault()),
            )
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    fun start(scope: CoroutineScope) = sync.start(scope, MutableStateFlow(true), database.edits.drop(1).map { })

    /** Sends what is left before the window closes, but does not hold it open for long. */
    suspend fun finish() {
        open?.finishWriting()
        if (userId.value != null) withTimeoutOrNull(4_000) { sync.run() }
    }

    suspend fun addDoc(name: String, type: DocType, spaceId: String, folderId: String?): Doc {
        val doc = Doc(newId(), spaceId, folderId, name, type, createdAt = now())
        database.write { db ->
            db.put("pages", newId(), "docId" to doc.id, "position" to 0, "createdAt" to now(), "changedAt" to now())
            db.put(
                "docs", doc.id, "spaceId" to spaceId, "folderId" to folderId, "name" to name, "type" to type.name,
                "createdAt" to doc.createdAt, "editedAt" to doc.editedAt, "changedAt" to doc.changedAt,
            )
        }
        return doc
    }

    suspend fun rename(doc: Doc, name: String) = database.write { it.run("UPDATE docs SET name = ?, changedAt = ? WHERE id = ?", name, now(), doc.id) }

    suspend fun grade(cardId: String, grade: Grade): Review = Review(newId(), cardId, grade, now()).also { r ->
        database.write { it.put("reviews", r.id, "cardId" to r.cardId, "grade" to r.grade.name, "reviewedAt" to r.reviewedAt) }
    }

    suspend fun takeBack(review: Review) = database.write { it.run("DELETE FROM reviews WHERE id = ?", review.id) }

    companion object {
        suspend fun open(folder: File, scope: CoroutineScope): Notes {
            val account = Account(Backend.Real, File(folder, "session.json").also { folder.mkdirs() }, scope)
            val session = AccountSession(account)
            return Notes(Database.open(File(folder, "notes.db")), File(folder, "files"), account, session, SupabaseServer(session), scope).also { it.start(scope) }
        }

        /** Where programs keep their things on this system. */
        fun folder(): File {
            val home = System.getProperty("user.home")
            val system = System.getProperty("os.name").lowercase()
            return when {
                "win" in system && "darwin" !in system -> File(System.getenv("APPDATA") ?: "$home/AppData/Roaming", "Notes")
                "mac" in system -> File(home, "Library/Application Support/Notes")
                else -> File(System.getenv("XDG_DATA_HOME") ?: "$home/.local/share", "notes-app")
            }
        }
    }
}
