package io.github.pwpp08.notes.ai

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.pwpp08.notes.cards.QuizMode
import io.github.pwpp08.notes.data.newId
import io.github.pwpp08.notes.digital.Digital
import io.github.pwpp08.notes.scan.PaperText
import io.github.pwpp08.notes.voice.Correction
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File

/** The tutors, for whichever screen needs one. */
val LocalTutor = staticCompositionLocalOf<Tutor> { error("No tutor") }

/** A flashcard the tutor made, both sides in Markdown with LaTeX between $ signs. */
data class MadeCard(
    val front: String,
    val back: String,
    val kind: CardKind? = null,
    /** See [io.github.pwpp08.notes.cards.Card.wrong]. */
    val wrong: String? = null,
)

/** What goes along with something that was circled. */
class Around(
    /** Pictures of whole pages. The last one has the ring on it. */
    val pages: List<ByteArray> = emptyList(),
    /** Where the document is, such as "University / Maths / Power series". */
    val where: String? = null,
    /** The print around it, in a PDF. */
    val text: String? = null,
)

/** Everything to do with tutors: who there are, what is said, and which files they read. */
class Tutor(
    private val dao: TutorDao,
    private val server: TutorServer,
    val account: Account,
    private val folder: File,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    /** For whatever else belongs to a document. Called once it is deleted for good. */
    private val onForget: suspend (List<String>) -> Unit = {},
) {
    /** What is known about how the person studies, for every question. */
    var learner: suspend () -> String? = { null }

    val teachers: StateFlow<List<Teacher>> = combine(dao.tutors(), dao.blocks(), Teacher::all)
        .stateIn(scope, SharingStarted.Eagerly, Teacher.readyMade)
    val files: StateFlow<List<ContextFile>> = dao.files().stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun teacher(id: String?) = teachers.value.find { it.id == id } ?: Teacher.Plain

    private val chats = mutableMapOf<String, DocChat>()

    /** The conversation beside a document. It goes on when the panel, or the document, is closed. */
    fun chat(docId: String): DocChat = chats.getOrPut(docId) { DocChat(docId) }

    suspend fun usage(): Usage = server.usage()

    /** Tries a Gemini key of the person's own and uses it from then on. */
    suspend fun useKey(typed: String) {
        val key = OwnKey.tidy(typed) ?: throw TutorProblem(tr("That doesn't look like a Gemini key. Copy it again, all of it."))
        server.check(key)
        account.ownKey.keep(key)
    }

    /** Tries an NVIDIA key, keeps it and lets NVIDIA answer the tutor's questions from then on. */
    suspend fun useNvidiaKey(typed: String) {
        val key = OwnKey.tidy(typed) ?: throw TutorProblem(tr("That doesn't look like an NVIDIA key. Copy it again, all of it."))
        server.checkNvidia(key, account.nvidia.model.value ?: NvidiaModel.Nemotron)
        account.nvidia.keep(key)
    }

    // Building tutors

    /** A new tutor, or a copy of [from] to change. */
    suspend fun build(from: Teacher? = null): String {
        val id = newId()
        dao.putTutor(TutorRow(id, from?.name ?: tr("New tutor"), from?.face ?: "\uD83E\uDDE0", now()))
        val blocks = from?.blocks ?: listOf(
            TutorBlock("", id, BlockKind.Personality, tr("Personality"), tr("Warm, patient and calm"), 0, now()),
            TutorBlock("", id, BlockKind.Outcome, tr("Learning goals"), "", 1, now()),
        )
        dao.putBlocks(blocks.map { it.copy(id = newId(), tutorId = id, createdAt = now(), changedAt = now()) })
        teachers.first { all -> all.any { it.id == id } }
        return id
    }

    suspend fun rename(teacher: Teacher, name: String, face: String) {
        val old = dao.tutors().first().find { it.id == teacher.id } ?: return
        dao.putTutor(old.copy(name = name, face = face, changedAt = now()))
    }

    suspend fun putBlock(block: TutorBlock) = dao.putBlocks(listOf(block.copy(changedAt = now())))

    suspend fun addBlock(teacher: Teacher, kind: BlockKind, title: String, text: String) = dao.putBlocks(
        listOf(TutorBlock(newId(), teacher.id!!, kind, title, text, (teacher.blocks.maxOfOrNull { it.position } ?: -1) + 1, now())),
    )

    suspend fun dropBlock(block: TutorBlock) = dao.dropBlock(block.id)

    suspend fun delete(teacher: Teacher) {
        val id = teacher.id ?: return
        dropFilesOf(id)
        dao.dropBlocksOf(id)
        dao.dropTutor(id)
    }

    // Files

    suspend fun addFile(context: Context, from: Uri, ownerId: String) {
        val file = withContext(Dispatchers.IO) { copyIn(context, from, folder, ownerId, now()) }
        dao.putFile(file)
    }

    suspend fun dropFile(file: ContextFile) {
        dao.dropFile(file.id)
        dao.dropUpload(file.id)
        withContext(Dispatchers.IO) { File(folder, file.id).delete() }
    }

    private suspend fun dropFilesOf(ownerId: String) = dao.filesOf(listOf(ownerId)).forEach { dropFile(it) }

    /** For documents that were deleted for good. */
    suspend fun forget(docIds: List<String>) {
        for (id in docIds) {
            chats.remove(id)?.forget()
            dropFilesOf(id)
            dao.dropAllOf(id)
        }
        onForget(docIds)
    }

    private suspend fun ready(files: List<ContextFile>, onReading: (String) -> Unit): JSONArray {
        val all = JSONArray()
        // What was uploaded with one key can't be read with another.
        val with = account.ownKey.get()?.let { ":${it.tag}" }.orEmpty()
        for (file in files) {
            // An hour to spare, so a file never disappears under a question.
            val known = dao.upload(file.id + with)?.takeIf { it.expiresAt > now() + 3_600_000 }
            val uri = known?.uri ?: run {
                onReading(file.name)
                val bytes = File(folder, file.id)
                if (!bytes.exists()) throw TutorProblem(tr("\u201C{0}\u201D is not on this device yet.", file.name))
                server.upload(bytes, file.mimeType).also { dao.putUpload(LocalUpload(file.id + with, it.uri, it.expiresAt)) }.uri
            }
            all.put(JSONObject().put("uri", uri).put("mimeType", file.mimeType).put("name", file.name))
        }
        return all
    }

    // Asking

    /**
     * Makes flashcards from pictures, a text or files, and none that ask what is in [avoid].
     * Counts as one question. Empty when there is nothing in it for a card. [modes] are the
     * quiz modes the cards are for, or none for plain question and answer.
     */
    suspend fun makeCards(
        picture: ByteArray? = null, text: String? = null, files: List<ContextFile> = emptyList(),
        pages: List<ByteArray> = emptyList(), avoid: List<String> = emptyList(), modes: List<QuizMode> = emptyList(),
    ): List<MadeCard> {
        val question = JSONObject().put("action", "cards").put("files", ready(files) {})
        picture?.let { question.put("image", image(it)) }
        // Long notes are material to read, not a question.
        text?.let { question.put("context", it.take(60_000)) }
        if (pages.isNotEmpty()) question.put("pages", JSONArray(pages.map(::image)))
        if (avoid.isNotEmpty()) question.put("avoid", JSONArray(avoid))
        if (modes.isNotEmpty()) question.put("modes", JSONArray(modes.map { it.name.lowercase() }))
        learner()?.let { question.put("learner", it) }
        val answer = StringBuilder()
        server.ask(question).collect { if (it is Piece.Words) answer.append(it.text) }
        return try {
            JSONArray(answer.toString()).objects().map {
                val wrong = it.optJSONArray("wrong")?.let { all -> List(all.length()) { i -> all.getString(i).replace('\n', ' ').trim() } }
                    ?.filter { line -> line.isNotEmpty() }?.joinToString("\n")?.ifEmpty { null }
                MadeCard(it.getString("front").trim(), it.getString("back").trim(), CardKind.of(it.optString("kind")), wrong)
            }
        } catch (e: JSONException) {
            throw TutorProblem(tr("The cards came back incomplete. Try again with less material."), cause = e)
        }.filter { it.front.isNotEmpty() && it.back.isNotEmpty() }
    }

    /**
     * Asks the tutor to redraw a sketched [picture] as SVG or self-contained interactive HTML.
     * Uses the standard "explain" action so it works with both Gemini and NVIDIA without server changes.
     */
    suspend fun generateVisual(picture: ByteArray, prompt: String, context: String? = null): String {
        val question = JSONObject()
            .put("action", "explain")
            .put("image", image(picture))
            .put("question", prompt)
        context?.takeIf { it.isNotBlank() }?.let { question.put("context", it.take(12_000)) }
        val answer = StringBuilder()
        server.ask(question).collect { if (it is Piece.Words) answer.append(it.text) }
        val text = answer.toString().trim()
        if (text.isEmpty()) throw TutorProblem(tr("The diagram came back empty. Try again."))
        return text
    }

    /**
     * Generates a 3D or interactive diagram via the high-reasoning `visual3d` route.
     * If the primary call hits a quota/rate limit error, falls back to a 2-step pipeline:
     * 1) extract structured labels/parameters from the image, 2) generate the HTML/Three.js code.
     */
    suspend fun generateVisualWithFallback(
        picture: ByteArray,
        prompt: String,
        context: String? = null,
        quota: DailyQuota? = null,
    ): String {
        val primary = JSONObject()
            .put("action", "visual3d")
            .put("image", image(picture))
            .put("question", prompt)
        context?.takeIf { it.isNotBlank() }?.let { primary.put("context", it.take(12_000)) }
        try {
            val answer = StringBuilder()
            server.ask(primary).collect { if (it is Piece.Words) answer.append(it.text) }
            quota?.record()
            val text = answer.toString().trim()
            if (text.isNotEmpty()) return text
        } catch (e: TutorProblem) {
            // Only fall back when the server is busy or quota-limited; propagate sign-in/key errors.
            if (e.signIn) throw e
        }
        // Step 1: Extract exact parts, geometry, and labels from the sketch.
        val extracted = StringBuilder()
        val extractPrompt = JSONObject()
            .put("action", "explain")
            .put("image", image(picture))
            .put("question", "List every anatomical or structural part, label, connection, and relative 3D proportion visible in this sketch as concise bullet points.")
        server.ask(extractPrompt).collect { if (it is Piece.Words) extracted.append(it.text) }
        // Step 2: Generate code from the structured extraction.
        val coded = StringBuilder()
        val codePrompt = JSONObject()
            .put("action", "explain")
            .put("context", extracted.toString().take(12_000))
            .put("question", prompt)
        server.ask(codePrompt).collect { if (it is Piece.Words) coded.append(it.text) }
        val result = coded.toString().trim()
        if (result.isEmpty()) throw TutorProblem(tr("The diagram came back empty. Try again."))
        return result
    }

    /** Re-runs a prompt with `escalate = true` so the server routes to the high-reasoning Gemini model. */
    suspend fun thinkDeeper(text: String, context: String? = null, quota: DailyQuota? = null): String {
        val question = JSONObject()
            .put("action", "chat")
            .put("escalate", true)
            .put("text", text)
        context?.takeIf { it.isNotBlank() }?.let { question.put("context", it.take(12_000)) }
        val answer = StringBuilder()
        server.ask(question).collect { if (it is Piece.Words) answer.append(it.text) }
        quota?.record()
        return answer.toString().trim()
    }

    /** Sends a single text-only prompt through the tutor server and returns the full response. */
    internal suspend fun askText(text: String, context: String? = null): String {
        val question = JSONObject()
            .put("action", "chat")
            .put("text", text)
        context?.takeIf { it.isNotBlank() }?.let { question.put("context", it.take(12_000)) }
        val answer = StringBuilder()
        server.ask(question).collect { if (it is Piece.Words) answer.append(it.text) }
        return answer.toString().trim()
    }

    /**
     * Reads the table or chart in a picture. [print] is the text a PDF has at that place, which is
     * exact where the picture may be misread. Counts as one question. Null when there is none in it.
     */
    suspend fun readFigure(picture: ByteArray, print: String?): Digital? {
        val question = JSONObject().put("action", "figure").put("image", image(picture))
        print?.let { question.put("context", it.take(20_000)) }
        val answer = StringBuilder()
        server.ask(question).collect {
            if (it is Piece.Words) answer.append(it.text)
            if (it is Piece.CutOff) throw TutorProblem(tr("That is too much for one table. Take a smaller piece."))
        }
        val none = try { JSONObject(answer.toString()).optString("kind") == "none" } catch (_: JSONException) { false }
        return if (none) null else Digital.of(answer.toString())
    }

    /** Text on a sheet of paper, line by line. Counts as one question. */
    suspend fun readPaper(photo: ByteArray): List<PaperText> {
        val answer = StringBuilder()
        server.ask(JSONObject().put("action", "scan").put("image", image(photo))).collect { if (it is Piece.Words) answer.append(it.text) }
        return try {
            JSONArray(answer.toString()).objects().mapNotNull { line ->
                // Gemini measures in thousandths of the picture, and gives the top first.
                val (top, left, bottom, right) = line.getJSONArray("box").let { b -> List(4) { b.getDouble(it).toFloat() / 1000 } }
                PaperText(line.getString("text").trim(), left, top, right, bottom).takeIf { it.text.isNotEmpty() && right > left && bottom > top }
            }
        } catch (e: JSONException) {
            throw TutorProblem(tr("The page could not be read. Try again."), cause = e)
        }
    }

    /**
     * What was misheard in the [lines] of a recording. [before] was said just before them, [where]
     * is the document, and [context] what was written or printed there. Counts as one question.
     */
    suspend fun misheard(lines: List<String>, before: String, where: String?, context: String?): List<Correction> {
        val question = JSONObject().put("action", "transcript").put("lines", JSONArray(lines))
        if (before.isNotEmpty()) question.put("before", before.takeLast(4_000))
        where?.let { question.put("where", it.take(500)) }
        context?.let { question.put("context", it.take(60_000)) }
        val answer = StringBuilder()
        server.ask(question).collect { if (it is Piece.Words) answer.append(it.text) }
        return try {
            JSONArray(answer.toString()).objects().map { Correction(it.getInt("line"), it.getString("heard"), it.getString("text")) }
        } catch (e: JSONException) {
            throw TutorProblem(tr("The corrections came back incomplete. Try again."), cause = e)
        }
    }

    /** An answer on its way. */
    data class Live(val text: String = "", val reading: String? = null, val thoughtMs: Long? = null)

    @OptIn(ExperimentalCoroutinesApi::class)
    inner class DocChat(private val docId: String) {
        val chats: StateFlow<List<Chat>> = dao.chats(docId).stateIn(scope, SharingStarted.Eagerly, emptyList())

        /** Null for the newest, empty for a new one that has no words yet. */
        private val chosen = MutableStateFlow<String?>(null)

        val current: StateFlow<Chat?> = combine(chats, chosen) { all, id -> if (id == null) all.firstOrNull() else all.find { it.id == id } }
            .stateIn(scope, SharingStarted.Eagerly, null)

        val messages: Flow<List<ChatMessage>> = current.flatMapLatest { chat -> chat?.let { dao.messages(it.id) } ?: flowOf(emptyList()) }

        /** Who teaches in the next new chat. */
        private var nextTeacher by mutableStateOf<String?>(null)
        fun teacherId(chat: Chat?) = if (chat == null) nextTeacher else chat.tutorId

        var live by mutableStateOf<Live?>(null)
            private set
        var problem by mutableStateOf<TutorProblem?>(null)

        /** Draws what is on the screen now. Set by the open page. */
        var see: (suspend () -> ByteArray?)? = null

        private var job: Job? = null
        private val dropped = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        @Volatile private var forgotten = false

        fun newChat() = open("")

        fun open(id: String) {
            stop()
            problem = null
            chosen.value = id
        }

        fun delete(chat: Chat) {
            dropped += chat.id
            if (current.value?.id == chat.id) newChat()
            scope.launch { dao.dropChat(chat.id) }
        }

        fun choose(teacher: Teacher) {
            nextTeacher = teacher.id
            current.value?.let { scope.launch { dao.putChat(it.copy(tutorId = teacher.id, changedAt = now())) } }
        }

        /** What went along with the last question, in case it is asked again. */
        private var along: Pair<String, Around>? = null

        /**
         * Asks about something that was circled. [around] is gathered while the question already shows.
         * Without it the conversation stays behind too, since that can tell of what was not circled.
         */
        fun ask(action: Action, picture: ByteArray, around: suspend () -> Around? = { null }) = start { say(action, action.ask, picture, around) }

        /** Asks a typed question. The tutor also sees the open page. */
        fun ask(text: String) = start { say(null, text.trim(), null) }

        /** Asks the last question again. */
        fun retry() = start {
            val chat = current.value ?: return@start
            val all = dao.messagesNow(chat.id)
            val last = all.lastOrNull { it.mine } ?: return@start
            all.filter { !it.mine && it.createdAt >= last.createdAt }.forEach { dao.dropMessage(it.id) }
            answer(chat, all.filter { it.createdAt < last.createdAt }, last)
        }

        fun stop() {
            job?.cancel()
        }

        internal fun forget() {
            forgotten = true
            stop()
        }

        private fun start(block: suspend () -> Unit) {
            val before = job
            problem = null
            job = scope.launch {
                before?.cancelAndJoin()
                try {
                    block()
                } catch (e: TutorProblem) {
                    problem = e
                } finally {
                    live = null
                }
            }
        }

        private suspend fun say(action: Action?, text: String, picture: ByteArray?, around: suspend () -> Around? = { null }) {
            val chat = current.value?.copy(changedAt = now())
                ?: Chat(newId(), docId, nextTeacher, title = (action?.let { tr("{0}: circled notes", it.label) } ?: text).take(80), createdAt = now())
            val before = dao.messagesNow(chat.id)
            // Never at the same moment as the one before, so the order is always clear.
            val at = maxOf(now(), (before.lastOrNull()?.createdAt ?: 0) + 1)
            val message = ChatMessage(newId(), chat.id, mine = true, action, text, picture, createdAt = at)
            dao.putChat(chat)
            dao.putMessage(message)
            chosen.value = chat.id
            live = Live()
            along = around()?.let { message.id to it }
            answer(chat, before, message)
        }

        private suspend fun answer(chat: Chat, before: List<ChatMessage>, message: ChatMessage) {
            val since = now()
            live = Live()
            val teacher = teacher(chat.tutorId)
            val words = StringBuilder()
            var sources: Piece.Sources? = null
            var thought: Long? = null
            suspend fun keep() {
                if (words.isBlank() || forgotten || chat.id in dropped || !dao.hasChat(chat.id)) return
                val links = sources?.pages.orEmpty().joinToString("\n") { "- [${it.title.replace(Regex("[\\[\\]]"), "")}](${it.url})" }
                val text = words.toString().trim() + if (links.isEmpty()) "" else "\n\n**Sources**\n\n$links"
                dao.putMessage(
                    ChatMessage(newId(), chat.id, mine = false, text = text, thoughtMs = thought, searchHtml = sources?.html, createdAt = maxOf(now(), message.createdAt + 1)),
                )
            }
            try {
                val added = dao.filesOf(listOfNotNull(docId, teacher.id))
                // Said before anything goes up to Google, where added files are kept.
                if (added.isNotEmpty() && account.nvidia.now() != null) throw TutorProblem(tr("NVIDIA can't read added files. Turn it off in Settings for this question."))
                val files = ready(added) { live = Live(reading = it) }
                live = Live()
                server.ask(question(before, message, teacher, files)).collect { piece ->
                    when (piece) {
                        is Piece.Words -> {
                            if (thought == null) thought = now() - since
                            words.append(piece.text)
                        }
                        is Piece.Sources -> if (piece.pages.isNotEmpty() || piece.html != null) sources = piece
                        is Piece.CutOff -> words.append("\n\n*").append(piece.why).append("*")
                    }
                    live = Live(words.toString(), thoughtMs = thought)
                }
                keep()
            } catch (e: CancellationException) {
                withContext(NonCancellable) { keep() }
                throw e
            } catch (e: TutorProblem) {
                keep()
                throw e
            }
        }

        private suspend fun question(before: List<ChatMessage>, message: ChatMessage, teacher: Teacher, files: JSONArray): JSONObject {
            val picture = message.picture ?: if (message.action == null) withContext(Dispatchers.Main) { see?.invoke() } else null
            // The last few are enough to follow the thread, and the last two pictures.
            val alone = message.action != null && along?.first != message.id
            val recent = if (alone) emptyList() else before.takeLast(12).dropWhile { !it.mine }
            val pictured = recent.filter { it.picture != null }.takeLast(2)
            val history = JSONArray(recent.map { m ->
                val said = m.action?.let { "I circled this. ${m.text}" } ?: m.text
                JSONObject().put("role", if (m.mine) "user" else "model").put("text", said).apply {
                    if (m in pictured) put("image", image(m.picture!!))
                }
            })
            return JSONObject().put("action", message.action?.name?.lowercase() ?: "chat").put("history", history).put("files", files).apply {
                if (message.action == null) put("text", message.text)
                if (picture != null) put("image", image(picture))
                along?.takeIf { it.first == message.id }?.second?.let { around ->
                    if (around.pages.isNotEmpty()) put("pages", JSONArray(around.pages.map(::image)))
                    around.where?.let { put("where", it.take(500)) }
                    around.text?.let { put("context", it.take(60_000)) }
                }
                learner()?.let { put("learner", it) }
                if (teacher.blocks.isNotEmpty()) put("tutor", JSONObject().put("name", teacher.name).put("blocks", JSONArray(teacher.blocks.map {
                    JSONObject().put("title", it.title).put("text", it.text)
                })))
            }
        }
    }

    private fun image(webp: ByteArray) =
        JSONObject().put("mimeType", "image/webp").put("data", Base64.encodeToString(webp, Base64.NO_WRAP))
}
