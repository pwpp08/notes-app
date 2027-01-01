package io.github.pwpp08.notes.voice

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ai.AccountDialog
import io.github.pwpp08.notes.ai.LocalTutor
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.MenuButton
import io.github.pwpp08.notes.ui.MenuItem
import io.github.pwpp08.notes.ui.NameDialog
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/**
 * The recordings made in [docs], and what was said in the one that is open. The first is the
 * document itself or its notebook, the others are the PDFs attached to it.
 */
@Composable
fun RecordingsPanel(docs: List<Doc>, listening: Listening, onRecord: () -> Unit) {
    val voice = listening.voice
    val ids = docs.map { it.id }
    val all by remember(voice, ids) { voice.recordingsIn(ids) }.collectAsState(null)
    var shown by rememberSaveable { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf<Recording?>(null) }
    var deleting by remember { mutableStateOf<Recording?>(null) }
    val list = all ?: return
    // A tap on ink opens its recording here too.
    val played = listening.player.recording?.id
    LaunchedEffect(played) { if (played != null) shown = played }
    LaunchedEffect(listening.look) {
        listening.look?.let { shown = it }
        listening.look = null
    }

    val open = list.find { it.id == shown }
    if (open == null) Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(list.asReversed(), key = { it.id }) { recording ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(NotesShapes.control)
                        .clickable(role = Role.Button) { shown = recording.id }.padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(R.drawable.ic_audio_lines, tint = if (recording.id == voice.live?.recording?.id) colors.red else colors.ink)
                    Column(Modifier.weight(1f)) {
                        Txt(recording.label())
                        // Which PDF it was made in; without a name it was the notes.
                        val where = docs.drop(1).find { it.id == recording.docId }?.name
                        Txt(listOfNotNull(recording.detail(voice), where).joinToString(" \u00B7 "), style = NotesType.caption, color = colors.ink3)
                    }
                    Menu(recording, listening, { naming = recording }) { deleting = recording }
                }
            }
            if (list.isEmpty()) item {
                Column(
                    Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Txt(tr("No recordings yet"), style = NotesType.cardTitle)
                    Txt(
                        tr("Record while you write. Afterwards, tap a word on the page to hear what was said when you wrote it."),
                        style = NotesType.body.copy(textAlign = TextAlign.Center), color = colors.ink3, maxLines = 5,
                    )
                }
            }
        }
        if (voice.live == null) Box(Modifier.fillMaxWidth().padding(8.dp)) { WideButton(tr("Record"), onRecord) }
    } else Column(Modifier.fillMaxSize()) {
        val found by remember(voice, open.id) { voice.words(open.id) }.collectAsState(null)
        var asHeard by rememberSaveable(open.id) { mutableStateOf(false) }
        val words = remember(found, asHeard) { if (asHeard) found?.asHeard() else found }
        val more = buildList {
            if (found.isNullOrEmpty() || voice.writing[open.id] is Voice.Writing.Busy) return@buildList
            add(MenuItem(tr("Correct text"), R.drawable.ic_sparkles, colors.ink) { voice.correct(open) })
            if (found.orEmpty().any { it.heard != null }) add(
                if (asHeard) MenuItem(tr("Show corrected"), R.drawable.ic_check, colors.ink) { asHeard = false }
                else MenuItem(tr("Show as heard"), R.drawable.ic_audio_lines, colors.ink) { asHeard = true },
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(R.drawable.ic_arrow_left, tr("All recordings"), { shown = null })
            Column(Modifier.weight(1f)) {
                Txt(open.label(), style = NotesType.bodyStrong)
                Txt(open.detail(voice), style = NotesType.caption, color = colors.ink3)
            }
            if (open.file != null && voice.live == null && played != open.id) IconButton(R.drawable.ic_play, tr("Play recording"), { listening.open(open) })
            Menu(open, listening, { naming = open }, more) { deleting = open }
        }
        Said(open, words, listening, Modifier.weight(1f).fillMaxWidth())
    }

    naming?.let { recording ->
        NameDialog(tr("Rename"), recording.label(), tr("Save"), { naming = null }) {
            voice.rename(recording, it)
            naming = null
        }
    }
    deleting?.let { recording ->
        NotesDialog(tr("Delete recording?"), { deleting = null }) {
            Txt(tr("This deletes the sound and its text for good. What you wrote stays."), color = colors.ink2, maxLines = 4)
            WideButton(tr("Delete"), {
                if (listening.player.recording?.id == recording.id) listening.player.close()
                shown = null
                voice.delete(recording)
                deleting = null
            })
        }
    }
}

/** Its name, or else when it was made. */
internal fun Recording.title(context: Context) =
    name ?: DateUtils.formatDateTime(context, createdAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)

@Composable
private fun Recording.label() = title(LocalContext.current)

private fun Recording.detail(voice: Voice) = when {
    length != null -> clock(length)
    id == voice.live?.recording?.id -> tr("Recording now")
    else -> tr("Not saved yet, or still on its way to this device")
}

@Composable
private fun Menu(recording: Recording, listening: Listening, onRename: () -> Unit, more: List<MenuItem> = emptyList(), onDelete: () -> Unit) {
    if (recording.id == listening.voice.live?.recording?.id) return
    MenuButton(
        { IconButton(R.drawable.ic_ellipsis, tr("More for {0}", recording.label()), it) },
        more + listOf(
            MenuItem(if (listening.placed(recording) == null) tr("Put on page") else tr("Show on page"), R.drawable.ic_pin, colors.ink) { listening.place(recording) },
            MenuItem(tr("Rename"), R.drawable.ic_pencil, colors.ink, onRename),
            MenuItem(tr("Delete"), R.drawable.ic_trash_2, colors.red, onDelete),
        ),
    )
}

/** What was said, or the way to get it. A tap on a word plays from there. */
@Composable
private fun Said(recording: Recording, found: List<Word>?, listening: Listening, modifier: Modifier) {
    val voice = listening.voice
    val passages = remember(found) { found?.let(Passage::of) }
    val player = listening.player
    val mine = player.recording?.id == recording.id
    val now by remember(passages, mine) {
        derivedStateOf { if (mine) passages?.indexOfLast { it.start <= player.position } ?: -1 else -1 }
    }
    val list = rememberLazyListState()
    LaunchedEffect(now, player.playing) { if (now >= 0 && player.playing && !list.isScrollInProgress) list.animateScrollToItem(maxOf(0, now - 1)) }
    Column(modifier) {
        if (passages != null) LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), list,
            contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (passages.isEmpty()) item { Txt(tr("No speech was found."), color = colors.ink3) }
            itemsIndexed(passages) { i, passage ->
                Said(passage, if (i == now) player.position else null) { word -> listening.open(recording, word.start) }
            }
        }
        Write(recording, voice, any = passages != null)
    }
}

@Composable
private fun Said(passage: Passage, at: Long?, onWord: (Word) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Txt(clock(passage.start), style = NotesType.caption, color = colors.ink3)
    var laidOut by remember(passage) { mutableStateOf<TextLayoutResult?>(null) }
    val said = if (at == null) -1 else passage.saidAt(at)
    val mark = colors.blueSoft
    val text = remember(passage, said, mark) {
        if (said < 0) AnnotatedString(passage.text) else buildAnnotatedString {
            append(passage.text)
            val from = passage.offsets[said]
            addStyle(SpanStyle(background = mark), from, from + passage.words[said].text.length)
        }
    }
    BasicText(
        text,
        Modifier.fillMaxWidth().pointerInput(passage) {
            detectTapGestures { tap -> laidOut?.let { onWord(passage.wordAt(it.getOffsetForPosition(tap))) } }
        },
        NotesType.body.copy(color = colors.ink),
        onTextLayout = { laidOut = it },
    )
}

/** The button that has the recording written out, and how that is going. */
@Composable
private fun Write(recording: Recording, voice: Voice, any: Boolean) {
    val file = recording.file ?: return
    if (!Voice.canBeWritten(file)) {
        Txt(tr("Only recordings made here and M4A files can be turned into text."), Modifier.padding(12.dp), style = NotesType.caption, color = colors.ink3, maxLines = 3)
        return
    }
    val writing = voice.writing[recording.id]
    val done by remember(voice, recording.id) { voice.isWritten(recording) }.collectAsState(true)
    if (done && writing == null) return
    var signingIn by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (writing) {
            is Voice.Writing.Busy -> Txt(
                if (writing.correcting) tr("Correcting misheard words\u2026") + if (writing.parts > 1) tr(" Part {0} of {1}.", writing.part, writing.parts) else ""
                else if (writing.parts > 1) tr("Writing down part {0} of {1}\u2026", writing.part, writing.parts) else tr("Writing it down\u2026 This takes a minute."),
                color = colors.ink2, maxLines = 2,
            )
            is Voice.Writing.Unchecked -> {
                Txt(tr("The text was not checked for misheard words. {0}", writing.problem), color = colors.ink2, maxLines = 5)
                if (writing.signIn) Button(tr("Sign in"), { signingIn = true })
                WideButton(tr("Correct text"), { voice.correct(recording, writing.stretches) })
            }
            else -> {
                if (writing is Voice.Writing.Failed) Txt(writing.problem, color = colors.red, maxLines = 4)
                if (writing is Voice.Writing.Failed && writing.signIn) Button(tr("Sign in"), { signingIn = true })
                WideButton(if (any) tr("Transcribe the rest") else tr("Transcribe"), { voice.transcribe(recording) })
                Txt(
                    tr("This sends the recording to Google, which turns it into text. What is on the pages you wrote on meanwhile goes along, to correct misheard words."),
                    style = NotesType.caption, color = colors.ink3, maxLines = 5,
                )
            }
        }
    }
    if (signingIn) AccountDialog(LocalTutor.current) { signingIn = false }
}
