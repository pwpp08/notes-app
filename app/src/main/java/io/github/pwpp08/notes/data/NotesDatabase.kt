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
import io.github.pwpp08.notes.ai.Chat
import io.github.pwpp08.notes.ai.ChatMessage
import io.github.pwpp08.notes.ai.ContextFile
import io.github.pwpp08.notes.ai.LocalUpload
import io.github.pwpp08.notes.ai.TutorBlock
import io.github.pwpp08.notes.ai.TutorDao
import io.github.pwpp08.notes.ai.TutorRow
import kotlinx.coroutines.flow.Flow

@Database(
    entities = [
        Space::class, Folder::class, Doc::class, Page::class, StrokeRow::class, PlacedItem::class,
        TutorRow::class, TutorBlock::class, Chat::class, ChatMessage::class, ContextFile::class, LocalUpload::class,
    ],
    version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class NotesDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
    abstract fun ink(): InkDao
    abstract fun tutors(): TutorDao

    companion object {
        fun open(context: Context, name: String = "notes.db"): NotesDatabase =
            Room.databaseBuilder<NotesDatabase>(context, name)
                .setDriver(AndroidSQLiteDriver())
                .build()
    }
}

@Dao
interface LibraryDao {
    @Query("SELECT * FROM spaces") fun spaces(): Flow<List<Space>>
    @Query("SELECT * FROM folders") fun folders(): Flow<List<Folder>>
    @Query("SELECT * FROM docs") fun docs(): Flow<List<Doc>>
    @Query("SELECT COUNT(*) FROM spaces") suspend fun spaceCount(): Int

    @Upsert suspend fun putSpaces(rows: List<Space>)
    @Upsert suspend fun putFolders(rows: List<Folder>)
    @Upsert suspend fun putDocs(rows: List<Doc>)
    @Delete suspend fun dropSpaces(rows: List<Space>)
    @Delete suspend fun dropFolders(rows: List<Folder>)
    @Delete suspend fun dropDocs(rows: List<Doc>)

    @Transaction
    suspend fun save(rows: Rows) {
        putSpaces(rows.spaces)
        putFolders(rows.folders)
        putDocs(rows.docs)
    }

    // By the deleted document, and never "whatever has no parent": when syncing, ink may arrive before its page.
    @Query("DELETE FROM strokes WHERE pageId IN (SELECT id FROM pages WHERE docId = :docId)") suspend fun dropStrokesOf(docId: String)
    @Query("DELETE FROM items WHERE pageId IN (SELECT id FROM pages WHERE docId = :docId)") suspend fun dropItemsOf(docId: String)
    @Query("DELETE FROM pages WHERE docId = :docId") suspend fun dropPagesOf(docId: String)

    @Transaction
    suspend fun delete(rows: Rows) {
        dropSpaces(rows.spaces)
        dropFolders(rows.folders)
        dropDocs(rows.docs)
        for (doc in rows.docs) {
            dropStrokesOf(doc.id)
            dropItemsOf(doc.id)
            dropPagesOf(doc.id)
        }
    }
}
