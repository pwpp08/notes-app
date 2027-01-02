package io.github.pwpp08.notes.data

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Delete
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import androidx.room3.Upsert
import androidx.sqlite.driver.AndroidSQLiteDriver
import io.github.pwpp08.notes.ai.AutoCardsRow
import io.github.pwpp08.notes.ai.Chat
import io.github.pwpp08.notes.ai.ChatMessage
import io.github.pwpp08.notes.ai.ContextFile
import io.github.pwpp08.notes.ai.HabitRow
import io.github.pwpp08.notes.ai.LearningDao
import io.github.pwpp08.notes.ai.LocalUpload
import io.github.pwpp08.notes.ai.Suggestion
import io.github.pwpp08.notes.ai.TutorBlock
import io.github.pwpp08.notes.ai.TutorDao
import io.github.pwpp08.notes.ai.TutorRow
import io.github.pwpp08.notes.cards.Card
import io.github.pwpp08.notes.cards.CardDao
import io.github.pwpp08.notes.cards.Deck
import io.github.pwpp08.notes.cards.Review
import io.github.pwpp08.notes.sync.ChangeLog
import io.github.pwpp08.notes.voice.Recording
import io.github.pwpp08.notes.voice.Transcript
import io.github.pwpp08.notes.voice.VoiceDao
import kotlinx.coroutines.flow.Flow

@Database(
    entities = [
        Space::class, Folder::class, Doc::class, Page::class, StrokeRow::class, PlacedItem::class,
        WidgetRow::class, Todo::class, Deck::class, Card::class, Review::class,
        TutorRow::class, TutorBlock::class, Chat::class, ChatMessage::class, ContextFile::class, LocalUpload::class,
        Recording::class, Transcript::class,
        Suggestion::class, HabitRow::class, AutoCardsRow::class, Attachment::class,
    ],
    version = 20,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6), AutoMigration(from = 6, to = 7), AutoMigration(from = 7, to = 8), AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10), AutoMigration(from = 10, to = 11), AutoMigration(from = 11, to = 12),
        AutoMigration(from = 12, to = 13), AutoMigration(from = 13, to = 14), AutoMigration(from = 14, to = 15),
        AutoMigration(from = 15, to = 16), AutoMigration(from = 16, to = 17), AutoMigration(from = 17, to = 18), AutoMigration(from = 18, to = 19),
        AutoMigration(from = 19, to = 20),
    ],
)
abstract class NotesDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
    abstract fun ink(): InkDao
    abstract fun tutors(): TutorDao
    abstract fun widgets(): WidgetDao
    abstract fun cards(): CardDao
    abstract fun voice(): VoiceDao
    abstract fun inkSource(): InkSource
    abstract fun learning(): LearningDao

    companion object {
        fun open(context: Context, name: String = "notes.db"): NotesDatabase =
            Room.databaseBuilder<NotesDatabase>(context, name)
                .setDriver(AndroidSQLiteDriver())
                .addCallback(ChangeLog)
                .build()
    }
}

@Dao
interface LibraryDao {
    @Query("SELECT * FROM spaces") fun spaces(): Flow<List<Space>>
    @Query("SELECT * FROM folders") fun folders(): Flow<List<Folder>>
    @Query("SELECT * FROM docs") fun docs(): Flow<List<Doc>>
    @Query("SELECT * FROM attachments") fun attachments(): Flow<List<Attachment>>
    @Query("SELECT COUNT(*) FROM spaces") suspend fun spaceCount(): Int

    @Upsert suspend fun putSpaces(rows: List<Space>)
    @Upsert suspend fun putFolders(rows: List<Folder>)
    @Upsert suspend fun putDocs(rows: List<Doc>)
    @Delete suspend fun dropSpaces(rows: List<Space>)
    @Delete suspend fun dropFolders(rows: List<Folder>)
    @Delete suspend fun dropDocs(rows: List<Doc>)

    @Upsert suspend fun putAttachments(rows: List<Attachment>)
    @Query("DELETE FROM attachments WHERE docId = :docId AND pdfId = :pdfId") suspend fun dropAttachment(docId: String, pdfId: String)
    @Query("DELETE FROM attachments WHERE docId = :docId OR pdfId = :docId") suspend fun dropAttachmentsOf(docId: String)

    @Transaction
    suspend fun save(rows: Rows) {
        putSpaces(rows.spaces)
        putFolders(rows.folders)
        putDocs(rows.docs)
    }

    @Upsert suspend fun putPages(pages: List<Page>)

    /** A document that starts out with pages. Both or neither are saved. */
    @Transaction
    suspend fun save(doc: Doc, pages: List<Page>) {
        putPages(pages)
        putDocs(listOf(doc))
    }

    @Upsert suspend fun putStrokes(rows: List<StrokeRow>)
    @Upsert suspend fun putItems(rows: List<PlacedItem>)

    /** The same with what is on the pages. */
    @Transaction
    suspend fun save(doc: Doc, pages: List<Page>, strokes: List<StrokeRow>, items: List<PlacedItem>) {
        putStrokes(strokes)
        putItems(items)
        save(doc, pages)
    }

    // By the deleted document, and never "whatever has no parent": when syncing, ink may arrive before its page.
    @Query("DELETE FROM strokes WHERE pageId IN (SELECT id FROM pages WHERE docId = :docId)") suspend fun dropStrokesOf(docId: String)
    @Query("DELETE FROM items WHERE pageId IN (SELECT id FROM pages WHERE docId = :docId)") suspend fun dropItemsOf(docId: String)
    @Query("DELETE FROM pages WHERE docId = :docId") suspend fun dropPagesOf(docId: String)
    @Query("DELETE FROM todos WHERE widgetId IN (SELECT id FROM widgets WHERE docId = :docId)") suspend fun dropTodosOf(docId: String)
    @Query("DELETE FROM widgets WHERE docId = :docId") suspend fun dropWidgetsOf(docId: String)

    @Query("DELETE FROM transcripts WHERE recordingId IN (SELECT id FROM recordings WHERE docId = :docId)") suspend fun dropTranscriptsOf(docId: String)
    @Query("DELETE FROM recordings WHERE docId = :docId") suspend fun dropRecordingsOf(docId: String)

    @Transaction
    suspend fun delete(rows: Rows) {
        dropSpaces(rows.spaces)
        dropFolders(rows.folders)
        dropDocs(rows.docs)
        for (doc in rows.docs) {
            dropStrokesOf(doc.id)
            dropItemsOf(doc.id)
            dropPagesOf(doc.id)
            dropTodosOf(doc.id)
            dropWidgetsOf(doc.id)
            dropTranscriptsOf(doc.id)
            dropRecordingsOf(doc.id)
            dropAttachmentsOf(doc.id)
        }
    }
}
