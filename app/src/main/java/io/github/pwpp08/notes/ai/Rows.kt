package io.github.pwpp08.notes.ai

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import io.github.pwpp08.notes.words.english
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.flow.Flow

/** A tutor somebody built. How it teaches is in its [TutorBlock]s. */
@Entity(tableName = "tutors")
data class TutorRow(
    @PrimaryKey val id: String,
    val name: String,
    /** An emoji. */
    val face: String,
    val createdAt: Long,
    val changedAt: Long = createdAt,
)

enum class BlockKind(private val said: String) { Personality(english("Personality")), Custom(english("Custom")), Outcome(english("Outcome")); val label get() = tr(said) }

/** One thing about how a tutor teaches. */
@Entity(tableName = "tutor_blocks", indices = [Index("tutorId")])
data class TutorBlock(
    @PrimaryKey val id: String,
    val tutorId: String,
    val kind: BlockKind,
    val title: String,
    val text: String,
    val position: Int,
    val createdAt: Long,
    val changedAt: Long = createdAt,
)

@Entity(tableName = "chats", indices = [Index("docId")])
data class Chat(
    @PrimaryKey val id: String,
    val docId: String,
    /** A built tutor's id, a ready-made one's, or null for the plain tutor. */
    val tutorId: String? = null,
    val title: String,
    val createdAt: Long,
    val changedAt: Long = createdAt,
)

@Entity(tableName = "chat_messages", indices = [Index("chatId")])
class ChatMessage(
    @PrimaryKey val id: String,
    val chatId: String,
    /** True for what the student asked. */
    val mine: Boolean,
    /** Set when something was circled. */
    val action: Action? = null,
    val text: String,
    /** What was circled, as a small WebP. */
    val picture: ByteArray? = null,
    val thoughtMs: Long? = null,
    /** Google's search suggestions, which must be shown with an answer that used its search. */
    val searchHtml: String? = null,
    val createdAt: Long,
    val changedAt: Long = createdAt,
)

/** A file that a document or a tutor brings to every question. Its bytes are in filesDir/context, named by [id]. */
@Entity(tableName = "context_files", indices = [Index("ownerId")])
data class ContextFile(
    @PrimaryKey val id: String,
    /** A document's or a tutor's id. */
    val ownerId: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    val createdAt: Long,
    val changedAt: Long = createdAt,
)

/** Where Gemini keeps a file for now. It forgets files after two days, so this is only a note of this tablet's. */
@Entity(tableName = "local_uploads")
/** [fileId] is the file's id, with ":" and the tag of the person's own key behind it if that was used. */
data class LocalUpload(@PrimaryKey val fileId: String, val uri: String, val expiresAt: Long)

@Dao
interface TutorDao {
    @Query("SELECT * FROM tutors ORDER BY createdAt, id") fun tutors(): Flow<List<TutorRow>>
    @Query("SELECT * FROM tutor_blocks ORDER BY position, id") fun blocks(): Flow<List<TutorBlock>>
    @Upsert suspend fun putTutor(row: TutorRow)
    @Upsert suspend fun putBlocks(rows: List<TutorBlock>)
    @Query("DELETE FROM tutors WHERE id = :id") suspend fun dropTutor(id: String)
    @Query("DELETE FROM tutor_blocks WHERE id = :id") suspend fun dropBlock(id: String)
    @Query("DELETE FROM tutor_blocks WHERE tutorId = :tutorId") suspend fun dropBlocksOf(tutorId: String)

    @Query("SELECT * FROM chats WHERE docId = :docId ORDER BY changedAt DESC, id") fun chats(docId: String): Flow<List<Chat>>
    @Query("SELECT * FROM chat_messages WHERE chatId = :chatId ORDER BY createdAt, id") fun messages(chatId: String): Flow<List<ChatMessage>>
    @Query("SELECT * FROM chat_messages WHERE chatId = :chatId ORDER BY createdAt, id") suspend fun messagesNow(chatId: String): List<ChatMessage>
    @Upsert suspend fun putChat(chat: Chat)
    @Upsert suspend fun putMessage(message: ChatMessage)
    @Query("DELETE FROM chat_messages WHERE id = :id") suspend fun dropMessage(id: String)
    @Query("DELETE FROM chat_messages WHERE chatId = :chatId") suspend fun dropMessagesOf(chatId: String)
    @Query("SELECT EXISTS(SELECT 1 FROM chats WHERE id = :id)") suspend fun hasChat(id: String): Boolean
    @Query("DELETE FROM chats WHERE id = :id") suspend fun dropChatRow(id: String)

    @Transaction
    suspend fun dropChat(id: String) {
        dropMessagesOf(id)
        dropChatRow(id)
    }

    @Query("SELECT * FROM context_files ORDER BY createdAt, id") fun files(): Flow<List<ContextFile>>
    @Query("SELECT * FROM context_files WHERE ownerId IN (:owners) ORDER BY createdAt, id") suspend fun filesOf(owners: List<String>): List<ContextFile>
    @Upsert suspend fun putFile(file: ContextFile)
    @Query("DELETE FROM context_files WHERE id = :id") suspend fun dropFile(id: String)

    @Query("SELECT * FROM local_uploads WHERE fileId = :fileId") suspend fun upload(fileId: String): LocalUpload?
    @Upsert suspend fun putUpload(upload: LocalUpload)
    @Query("DELETE FROM local_uploads WHERE fileId = :fileId OR fileId LIKE :fileId || ':%'") suspend fun dropUpload(fileId: String)

    @Query("DELETE FROM chat_messages WHERE chatId IN (SELECT id FROM chats WHERE docId = :docId)") suspend fun dropMessagesIn(docId: String)
    @Query("DELETE FROM chats WHERE docId = :docId") suspend fun dropChatsIn(docId: String)

    /** For a document that is deleted for good. */
    @Transaction
    suspend fun dropAllOf(docId: String) {
        dropMessagesIn(docId)
        dropChatsIn(docId)
    }
}
