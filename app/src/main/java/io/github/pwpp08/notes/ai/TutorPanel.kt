package io.github.pwpp08.notes.ai

import android.graphics.BitmapFactory
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalGoTo
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Place
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch

private const val MAX_FILES = 10

/** The chat beside a page. It fills the room it is given and draws no frame. */
@Composable
fun TutorPanel(doc: Doc, tutor: Tutor, modifier: Modifier = Modifier) = BoxWithConstraints(modifier) {
    // On a phone on its side, or above the keyboard of a tablet, the conversation needs all the height there is.
    Chat(doc, tutor, low = maxHeight < 300.dp)
}

@Composable
private fun Chat(doc: Doc, tutor: Tutor, low: Boolean) = Column(Modifier.fillMaxSize()) {
    val talk = remember(tutor, doc.id) { tutor.chat(doc.id) }
    val chat by talk.current.collectAsState()
    val messages by remember(talk) { talk.messages }.collectAsState(emptyList())
    val teachers by tutor.teachers.collectAsState()
    val person by tutor.account.person.collectAsState()
    val teacher = teachers.find { it.id == talk.teacherId(chat) } ?: Teacher.Plain
    var showing by rememberSaveable { mutableStateOf<String?>(null) }
    var cardsFrom by remember(talk) { mutableStateOf<ChatMessage?>(null) }

    Header(tutor, talk, doc, teacher, teachers, onFiles = { showing = "files" }, onChats = { showing = "chats" })
    val list = rememberLazyListState()
    val live = talk.live
    val problem = talk.problem
    val count = messages.size + (if (live != null) 1 else 0) + (if (problem != null) 1 else 0)
    // Below the page the panel is low, so the warning moves to the end of the conversation.
    val within = LocalRoom.current.panelBelow && count > 0
    LaunchedEffect(count) { if (count > 0) list.animateScrollToItem(maxOf(0, count - 1)) }
    var deeperFrom by remember { mutableStateOf<ChatMessage?>(null) }
    deeperFrom?.let { msg ->
        val ctx = LocalContext.current
        val quota = remember(ctx) { DailyQuota(ctx) }
        var deeperText by remember(msg.id) { mutableStateOf<String?>(null) }
        var deeperError by remember(msg.id) { mutableStateOf<String?>(null) }
        LaunchedEffect(msg.id) {
            try {
                deeperText = tutor.thinkDeeper(
                    text = "Re-examine and explain more deeply with step-by-step reasoning: ${msg.text.take(4000)}",
                    context = doc.name,
                    quota = quota,
                )
            } catch (e: TutorProblem) {
                deeperError = e.message
            }
        }
        NotesDialog(tr("Think deeper"), { deeperFrom = null }) {
            Txt(
                tr("{0} / {1} high-reasoning credits left today (resets midnight PT)", quota.remaining(), quota.limit),
                style = NotesType.caption,
                color = colors.ink3,
            )
            val err = deeperError
            val ans = deeperText
            when {
                err != null -> Txt(err, maxLines = 6)
                ans == null -> Txt(tr("Thinking deeper\u2026"), color = colors.ink3)
                else -> SelectionContainer {
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                        RichText(ans)
                    }
                }
            }
        }
    }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        when {
            count > 0 -> LazyColumn(
                Modifier.fillMaxWidth(),
                state = list,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(messages, key = { it.id }) { message ->
                    if (message.mine) Mine(message) else Answer(
                        message,
                        last = live == null && message.id == messages.last().id,
                        onCards = { cardsFrom = message },
                        onRetry = talk::retry,
                        onThinkDeeper = { deeperFrom = message },
                    )
                }
                if (live != null) item("live") { Arriving(live) }
                if (problem != null) item("problem") { Problem(problem, onSignIn = { showing = "account" }, onRetry = talk::retry) }
                if (within) item("around") { Warning() }
            }
            person == null -> Hello(tr("Sign in to ask"), tr("Your tutor reads what you circle and answers here.")) {
                Button(tr("Sign in"), { showing = "account" }, primary = true)
            }
            else -> Hello(tr("Circle something"), tr("Pick the tutor tool, draw a ring around a step and choose Next, Find, Explain or Check. Or ask below.")) {}
        }
    }
    Input(busy = live != null, onSend = talk::ask, onStop = talk::stop, onAdd = { showing = "files" })
    if (!low && !within) Warning()

    cardsFrom?.let { answer ->
        val question = messages.getOrNull(messages.indexOfFirst { it.id == answer.id } - 1)
        MakeCardsDialog(tutor, doc, answer.text, question?.picture) { cardsFrom = null }
    }
    when (showing) {
        "account" -> AccountDialog(tutor) { showing = null }
        "files" -> FilesDialog(tutor, doc.id, tr("What {0} reads", teacher.name), tr("Slides, tutorials and solutions for this document. Every answer takes them into account.")) { showing = null }
        "chats" -> ChatsDialog(talk) { showing = null }
    }
}

@Composable
private fun Header(
    tutor: Tutor, talk: Tutor.DocChat, doc: Doc, teacher: Teacher, teachers: List<Teacher>,
    onFiles: () -> Unit, onChats: () -> Unit,
) = Row(verticalAlignment = Alignment.CenterVertically) {
    val files by tutor.files.collectAsState()
    val count = files.count { it.ownerId == doc.id || (teacher.id != null && it.ownerId == teacher.id) }
    IconButton(R.drawable.ic_menu, tr("Conversations"), onChats)
    Box(Modifier.weight(1f)) {
        var open by remember { mutableStateOf(false) }
        Row(
            Modifier.heightIn(min = 48.dp).clip(NotesShapes.control)
                .clickable(onClickLabel = tr("Choose a tutor"), role = Role.Button) { open = true }.padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(teacher.face)
            Txt(teacher.name, Modifier.weight(1f, fill = false))
            Icon(R.drawable.ic_chevron_down, tint = colors.ink3, size = 16.dp)
        }
        val goTo = LocalGoTo.current
        if (open) NotesDialog(tr("Choose a tutor"), { open = false }) {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                for (t in teachers) Row(
                    Modifier.fillMaxWidth().clip(NotesShapes.control).background(if (t.id == teacher.id) colors.panel else Color.Transparent)
                        .clickable(role = Role.RadioButton) {
                            talk.choose(t)
                            open = false
                        }.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Txt(t.face, style = NotesType.brand)
                    Column(Modifier.weight(1f)) {
                        Txt(t.name, style = NotesType.bodyStrong)
                        Txt(t.about, style = NotesType.caption, color = colors.ink3)
                    }
                }
            }
            WideButton(tr("Build your own"), {
                open = false
                goTo(Place.TUTORS)
            })
        }
    }
    Row(
        Modifier.heightIn(min = 48.dp).clip(NotesShapes.control).clickable(role = Role.Button, onClick = onFiles)
            .semantics(mergeDescendants = true) { contentDescription = if (count == 1) tr("1 context file") else tr("{0} context files", count) }
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt("$count")
        Icon(R.drawable.ic_file_text)
    }
    IconButton(R.drawable.ic_square_pen, tr("New conversation"), talk::newChat)
}

@Composable
private fun Warning() = Txt(
    if (LocalTutor.current.account.nvidia.model.collectAsState().value == null) tr("AI can make mistakes. It sees the open page.")
    else tr("NVIDIA answers and records what it gets. No names on the page."),
    Modifier.fillMaxWidth().padding(top = 8.dp),
    NotesType.caption.copy(textAlign = TextAlign.Center), colors.ink3, maxLines = 2,
)

@Composable
private fun Hello(title: String, text: String, more: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = if (LocalRoom.current.phone) 8.dp else 48.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    if (!LocalRoom.current.phone) Icon(R.drawable.ic_graduation_cap, size = 32.dp, tint = colors.ink2)
    Txt(title, Modifier.padding(top = 4.dp), NotesType.cardTitle)
    Txt(text, style = NotesType.body.copy(textAlign = TextAlign.Center), color = colors.ink3, maxLines = 6)
    more()
}

@Composable
private fun Mine(message: ChatMessage) = Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
    val action = message.action
    if (action == null) {
        Box(Modifier.padding(start = 40.dp).background(colors.bubble, RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
            SelectionContainer { Txt(message.text, style = ReadingType, color = Color.White, maxLines = Int.MAX_VALUE) }
        }
        return@Box
    }
    Row(
        Modifier.widthIn(max = 300.dp).fillMaxWidth().clip(NotesShapes.control).background(colors.surface).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val picture = remember(message.id) { message.picture?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
        Box(Modifier.size(68.dp).clip(NotesShapes.key).background(action.soft), contentAlignment = Alignment.Center) {
            if (picture == null) Icon(action.icon, tint = action.tint)
            else Image(picture, tr("What you circled"), Modifier.padding(4.dp).clip(NotesShapes.key).size(60.dp), contentScale = ContentScale.Crop)
        }
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(action.icon, tint = action.tint, size = 16.dp)
                Txt(action.label, style = NotesType.bodyStrong)
            }
            Txt(message.text, style = NotesType.caption, color = colors.ink3, maxLines = 2)
        }
    }
}

private fun thought(ms: Long) = tr("Thought for {0}s", "%.1f".format(ms / 1000f))

@Composable
private fun Answer(
    message: ChatMessage,
    last: Boolean,
    onCards: () -> Unit,
    onRetry: () -> Unit,
    onThinkDeeper: (() -> Unit)? = null,
) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    message.thoughtMs?.let { Txt(thought(it), style = NotesType.caption, color = colors.ink3) }
    SelectionContainer { RichText(message.text) }
    message.searchHtml?.let { SearchSuggestions(it) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val clipboard = LocalClipboard.current
        val scope = rememberCoroutineScope()
        IconButton(R.drawable.ic_copy, tr("Copy"), {
            scope.launch { clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("Answer", message.text))) }
        }, tint = colors.ink3, iconSize = 18.dp)
        IconButton(R.drawable.ic_gallery_vertical_end, tr("Make flashcards"), onCards, tint = colors.ink3, iconSize = 18.dp)
        if (last) IconButton(R.drawable.ic_rotate_cw, tr("Try again"), onRetry, tint = colors.ink3, iconSize = 18.dp)
        if (onThinkDeeper != null) {
            Box(
                Modifier.padding(start = 6.dp).clip(NotesShapes.button)
                    .background(colors.panel)
                    .border(1.dp, colors.line, NotesShapes.button)
                    .clickable(role = Role.Button, onClick = onThinkDeeper)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Txt(tr("Think deeper"), style = NotesType.caption, color = colors.ink2)
            }
        }
    }
}

@Composable
private fun Arriving(live: Tutor.Live) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val status = when {
        live.reading != null -> tr("Reading {0}\u2026", live.reading)
        live.thoughtMs == null -> tr("Thinking\u2026")
        else -> thought(live.thoughtMs)
    }
    Txt(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, NotesType.caption, colors.ink3)
    if (live.text.isNotEmpty()) RichText(live.text, live = true)
}

@Composable
private fun Problem(problem: TutorProblem, onSignIn: () -> Unit, onRetry: () -> Unit) = Column(
    Modifier.fillMaxWidth().border(1.dp, colors.line, NotesShapes.control).background(colors.surface, NotesShapes.control)
        .semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
) {
    Txt(problem.message, maxLines = 6)
    if (problem.signIn) Button(tr("Sign in"), onSignIn) else Button(tr("Try again"), onRetry, icon = R.drawable.ic_rotate_cw)
}

@Composable
private fun Input(busy: Boolean, onSend: (String) -> Unit, onStop: () -> Unit, onAdd: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Row(
        Modifier.fillMaxWidth().clip(NotesShapes.control).background(colors.surface),
        verticalAlignment = Alignment.Bottom,
    ) {
        IconButton(R.drawable.ic_plus, tr("Add a context file"), onAdd)
        BasicTextField(
            value = text,
            // The server takes 4000 characters.
            onValueChange = { text = it.take(4000) },
            modifier = Modifier.weight(1f).semantics { contentDescription = tr("Ask anything") },
            maxLines = 6,
            textStyle = NotesType.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.blue),
            decorationBox = { input ->
                Box(Modifier.heightIn(min = 48.dp).padding(vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
                    if (text.isEmpty()) Txt(tr("Ask anything\u2026"), color = colors.ink3)
                    input()
                }
            },
        )
        val ready = busy || text.isNotBlank()
        Box(
            Modifier.size(48.dp).clip(NotesShapes.control).clickable(ready, role = Role.Button) {
                if (busy) onStop() else {
                    onSend(text)
                    text = ""
                }
            },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(34.dp).background(if (ready) colors.action else colors.disabled, NotesShapes.button), contentAlignment = Alignment.Center) {
                Icon(
                    if (busy) R.drawable.ic_square else R.drawable.ic_arrow_up, if (busy) tr("Stop") else tr("Send"),
                    if (ready) colors.onAction else colors.onDisabled, 18.dp,
                )
            }
        }
    }
}

@Composable
private fun ChatsDialog(talk: Tutor.DocChat, onClose: () -> Unit) = NotesDialog(tr("Conversations"), onClose) {
    val chats by talk.chats.collectAsState()
    val current by talk.current.collectAsState()
    if (chats.isEmpty()) Txt(tr("Nothing asked about this document yet."), color = colors.ink3, maxLines = 2)
    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
        for (chat in chats) Row(
            Modifier.fillMaxWidth().clip(NotesShapes.control).background(if (chat.id == current?.id) colors.panel else Color.Transparent)
                .clickable(role = Role.Button) {
                    talk.open(chat.id)
                    onClose()
                }.padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Txt(chat.title)
                Txt(DateUtils.getRelativeTimeSpanString(chat.changedAt).toString(), style = NotesType.caption, color = colors.ink3)
            }
            IconButton(R.drawable.ic_trash_2, tr("Delete {0}", chat.title), { talk.delete(chat) }, tint = colors.ink3)
        }
    }
    WideButton(tr("New conversation"), {
        talk.newChat()
        onClose()
    })
}

/** The files that a document or a tutor brings along. */
@Composable
fun FilesDialog(tutor: Tutor, ownerId: String, title: String, text: String, onClose: () -> Unit) = NotesDialog(title, onClose) {
    val all by tutor.files.collectAsState()
    val files = all.filter { it.ownerId == ownerId }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var problem by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { chosen ->
        if (chosen.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            adding = true
            problem = null
            for (uri in chosen.take(MAX_FILES - files.size)) try {
                tutor.addFile(context, uri, ownerId)
            } catch (e: TutorProblem) {
                problem = e.message
            }
            if (chosen.size > MAX_FILES - files.size) problem = tr("Only {0} files fit here, so some were left out.", MAX_FILES)
            adding = false
        }
    }
    Txt(text, color = colors.ink3, maxLines = 4)
    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
        for (file in files) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(R.drawable.ic_file_text, tint = colors.orange)
            Txt(file.name, Modifier.weight(1f).padding(horizontal = 12.dp))
            IconButton(R.drawable.ic_x, tr("Remove {0}", file.name), { scope.launch { tutor.dropFile(file) } }, tint = colors.ink3)
        }
    }
    problem?.let { Txt(it, color = colors.red, maxLines = 3) }
    WideButton(if (adding) tr("Adding\u2026") else tr("Add file"), { pick.launch(contextTypes) }, enabled = !adding && files.size < MAX_FILES)
    Txt(tr("PDF, picture, text, Word or PowerPoint, up to 20 MB."), style = NotesType.caption, color = colors.ink3, maxLines = 2)
}
