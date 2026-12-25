package io.github.pwpp08.notes.cards

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ai.AutoCardsDialog
import io.github.pwpp08.notes.ai.LocalAutoCards
import io.github.pwpp08.notes.ai.Verdict
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.Gap
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.MenuButton
import io.github.pwpp08.notes.ui.MenuItem
import io.github.pwpp08.notes.ui.NameDialog
import io.github.pwpp08.notes.ui.TitleRow
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.cardWidth
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.gutter
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.Words
import io.github.pwpp08.notes.words.Speech
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Where the flashcards live in the app, as text for the trail. */
object CardPlace {
    const val HOME = "flashcards"
    const val REVIEW_ALL = "review:"
    fun deck(id: String) = "deck:$id"
    fun review(deckId: String) = "review:$deckId"

    /** Choosing how to study, a quiz and a practice test. Without a deck they are about all of them. */
    fun study(deckId: String?) = "study:${deckId.orEmpty()}"
    fun quiz(deckId: String?, test: Boolean) = (if (test) "test:" else "quiz:") + deckId.orEmpty()

    /** Has a phone's whole screen to itself. */
    fun whole(place: String) = listOf("review:", "quiz:", "test:").any(place::startsWith)

    fun holds(place: String) = place == HOME || place.startsWith("deck:") || place.startsWith("study:") || whole(place)
    fun deckId(place: String) = place.substringAfter(':', "").ifEmpty { null }
}

@Composable
fun CardsScreen(place: String, onOpen: (String) -> Unit) {
    val store = LocalCards.current
    val loaded by store.study.collectAsState()
    val study = loaded ?: return
    val deckId = CardPlace.deckId(place)
    val deck = deckId?.let(study::deck)
    when {
        // Of a deck that was deleted there is nothing left to study.
        deckId != null && deck == null -> Overview(store, study, onOpen)
        place.startsWith("quiz:") || place.startsWith("test:") -> {
            val quiz = store.quizzes[place]
            if (quiz == null) StudyScreen(store, study, deck, onOpen)
            else QuizPane(store, study, quiz, { onOpen(CardPlace.study(deck?.id)) }) { again -> store.quizzes[place] = again }
        }
        place.startsWith("study:") -> StudyScreen(store, study, deck, onOpen)
        place == CardPlace.REVIEW_ALL -> ReviewPane(store, null) { onOpen(CardPlace.HOME) }
        place.startsWith("review:") && deck != null -> ReviewPane(store, deck.id) { onOpen(CardPlace.deck(deck.id)) }
        deck != null -> DeckScreen(store, study, deck, onOpen)
        else -> Overview(store, study, onOpen)
    }
}

/** The time, kept fresh, so cards that fall due while the screen is open are counted. */
@Composable
private fun minutes(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Overview(store: CardStore, study: Study, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val now = maxOf(minutes(), remember(study) { System.currentTimeMillis() })
    var naming by rememberSaveable { mutableStateOf(false) }
    var fromGizmo by rememberSaveable { mutableStateOf(false) }
    var added by rememberSaveable { mutableStateOf<String?>(null) }
    val anki = rememberAnki(store)

    @Composable
    fun DeckButtons() {
        MenuButton(
            { open -> Button(tr("Import"), open, icon = R.drawable.ic_download) },
            listOf(
                MenuItem(tr("From Anki"), R.drawable.ic_square_stack, colors.blue, anki.import),
                MenuItem(tr("From Gizmo"), R.drawable.ic_square_stack, colors.green) { fromGizmo = true },
            ),
        )
        Gap(width = 8.dp)
        Button(tr("New deck"), { naming = true }, icon = R.drawable.ic_plus, primary = study.decks.isEmpty())
    }
    val phone = LocalRoom.current.phone
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        Column(Modifier.fillMaxSize().verticalScroll(store.scrolls.getOrPut(CardPlace.HOME) { ScrollState(0) }).padding(horizontal = gutter)) {
            Row(Modifier.padding(top = 30.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(tr("Flashcards"), Modifier.weight(1f).semantics { heading() }, NotesType.pageTitle)
                if (wide) DeckButtons()
            }
            if (!wide && !phone) Row(Modifier.padding(bottom = 8.dp)) { DeckButtons() }
            Line()
            Gap(height = if (phone) 24.dp else 32.dp)
            if (wide) {
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    DailyReview(study, now, onOpen, Modifier.weight(2f).fillMaxHeight())
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Streak(study, now, Modifier.fillMaxWidth().weight(1f))
                        Today(study, now, Modifier.fillMaxWidth().weight(1f))
                    }
                }
            } else if (phone) Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                DailyReview(study, now, onOpen, Modifier.fillMaxWidth())
                if (study.decks.isEmpty()) Row { DeckButtons() }
                Streak(study, now, Modifier.fillMaxWidth())
                Today(study, now, Modifier.fillMaxWidth())
                Retention(study, now, Modifier.fillMaxWidth())
            } else {
                DailyReview(study, now, onOpen, Modifier.fillMaxWidth())
                Gap(height = 16.dp)
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Streak(study, now, Modifier.weight(1f).fillMaxHeight())
                    Today(study, now, Modifier.weight(1f).fillMaxHeight())
                }
            }
            Suggested()
            Gap(height = 16.dp)
            Activity(study, now)
            if (study.decks.isNotEmpty()) {
                Row(Modifier.padding(top = 24.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(tr("Decks"), Modifier.weight(1f).semantics { heading() }, NotesType.cardTitle)
                    Button(tr("Quiz all decks"), { onOpen(CardPlace.study(null)) }, icon = R.drawable.ic_graduation_cap)
                }
                if (phone && !wide) Row(Modifier.padding(bottom = 12.dp)) { DeckButtons() }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) { for (deck in study.decks) DeckCard(study, deck, now) { onOpen(CardPlace.deck(deck.id)) } }
            }
            Gap(height = 40.dp)
        }
    }
    if (naming) NameDialog(tr("Create Deck"), "", tr("Create"), { naming = false }) { name ->
        naming = false
        scope.launch { onOpen(CardPlace.deck(store.addDeck(name).id)) }
    }
    if (fromGizmo) GizmoDialog(store, { fromGizmo = false }) { added = it }
    added?.let { MessageDialog(tr("Flashcards"), it, tr("OK")) { added = null } }
    anki.Messages()
}

/** Cards the tutor made from notes that wait for a decision, by document. */
@Composable
private fun Suggested() {
    val auto = LocalAutoCards.current
    val all by auto.learning.suggestions.collectAsState()
    val waiting = all.filter { it.verdict == Verdict.Waiting }.groupBy { it.docId }.mapNotNull { (id, cards) -> auto.doc(id)?.let { it to cards.size } }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    if (waiting.isNotEmpty()) {
        Gap(height = 16.dp)
        Panel(Modifier.fillMaxWidth()) {
            Txt(tr("New from your notes"), Modifier.semantics { heading() }, NotesType.cardTitle)
            for ((doc, cards) in waiting) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Txt(doc.name, style = NotesType.bodyStrong)
                    Txt(tr("{0} to keep or drop", counted(cards, "card")), style = NotesType.caption, color = colors.ink3)
                }
                Button(tr("Look"), { open = doc.id })
            }
        }
    }
    open?.let(auto::doc)?.let { AutoCardsDialog(it) { open = null } }
}

@Composable
internal fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))

@Composable
private fun Panel(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.background(colors.surface, NotesShapes.card).border(1.dp, colors.line, NotesShapes.card).padding(if (LocalRoom.current.phone) 16.dp else 24.dp),
    content = content,
)

@Composable
private fun DailyReview(study: Study, now: Long, onOpen: (String) -> Unit, modifier: Modifier) = Panel(modifier) {
    val phone = LocalRoom.current.phone
    val todo = remember(study, now) { study.decks.map { it to study.todo(it.id, now) }.filter { it.second.total > 0 } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(tr("Daily review"), Modifier.semantics { heading() }, NotesType.cardTitle)
            Txt(
                when {
                    todo.isNotEmpty() -> tr("Get your revision in today")
                    study.decks.isEmpty() -> tr("Make a deck or import one to begin")
                    else -> tr("All done for today")
                },
                style = NotesType.caption, color = colors.ink3, maxLines = 2,
            )
        }
        if (todo.isNotEmpty() && !phone) {
            Button(tr("Start"), { onOpen(CardPlace.REVIEW_ALL) }, icon = R.drawable.ic_play, primary = true)
        }
    }
    if (phone) {
        if (todo.isNotEmpty()) Row(
            Modifier.padding(top = 12.dp, bottom = 6.dp).fillMaxWidth().height(48.dp).clip(NotesShapes.button).background(colors.action)
                .clickable(role = Role.Button) { onOpen(CardPlace.REVIEW_ALL) },
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(R.drawable.ic_play, tint = colors.onAction, size = 16.dp)
            Txt(tr("Start"), color = colors.onAction)
        }
        for ((deck, left) in todo) Row(
            Modifier.padding(top = 8.dp).fillMaxWidth().clip(NotesShapes.toolbar).border(1.dp, colors.line, NotesShapes.toolbar)
                .clickable(onClickLabel = tr("Review"), role = Role.Button) { onOpen(CardPlace.review(deck.id)) }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Txt(deck.name, style = NotesType.bodyStrong)
                Txt(tr("{0} to study \u2022 {1} new", left.total, left.new), style = NotesType.caption, color = colors.ink3)
            }
            Txt("${left.total}", style = NotesType.bodyStrong)
            Txt(tr(" due"))
        }
        return@Panel
    }
    for ((deck, left) in todo) Row(
        Modifier.padding(top = 8.dp).fillMaxWidth().border(1.dp, colors.line, NotesShapes.control)
            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Txt(deck.name, style = NotesType.bodyStrong)
            Txt(tr("{0} to study \u2022 {1} new", left.total, left.new), style = NotesType.caption, color = colors.ink3)
        }
        Txt(tr("{0} due", left.due), style = NotesType.bodyStrong)
        Button(tr("Review"), { onOpen(CardPlace.review(deck.id)) })
    }
}

@Composable
private fun Streak(study: Study, now: Long, modifier: Modifier) = Panel(modifier) {
    val streak = study.streak(now)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(R.drawable.ic_flame, tint = colors.orange)
        Txt(tr("Streak"), color = colors.ink3)
    }
    Txt(tr("{0}d", streak), Modifier.semantics { contentDescription = counted(streak, "day") }, NotesType.pageTitle)
    Txt(
        when {
            study.reviewsOn(study.today(now)) > 0 -> tr("Safe for today")
            streak > 0 -> tr("Keep today alive")
            else -> tr("Review a card to start")
        },
        style = NotesType.caption, color = colors.ink3, maxLines = 2,
    )
}

@Composable
private fun Today(study: Study, now: Long, modifier: Modifier) = Panel(modifier) {
    val left = remember(study, now) { study.todo(null, now) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (LocalRoom.current.phone) Icon(R.drawable.ic_book, tint = colors.blue) else Icon(R.drawable.ic_calendar_check, tint = colors.green)
        Txt(if (LocalRoom.current.phone) tr("Studied") else tr("Today"), color = colors.ink3)
    }
    Txt("${study.reviewsOn(study.today(now))}", style = NotesType.pageTitle)
    Txt(if (left.total == 0) tr("Reviews done") else tr("Reviews done, {0} left", counted(left.total, "card")), style = NotesType.caption, color = colors.ink3, maxLines = 2)
}

/** How well cards are remembered, on a phone only so far. */
@Composable
private fun Retention(study: Study, now: Long, modifier: Modifier) = Panel(modifier) {
    val share = remember(study, now) { study.retention(now) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(R.drawable.ic_shield_check, tint = colors.green)
        Txt(tr("Retention"), color = colors.ink3)
    }
    Txt(share?.let { "$it%" } ?: "\u2013", style = NotesType.pageTitle)
    Txt(if (share == null) tr("Shows once cards come back another day") else tr("Cards you still knew, last 30 days"), style = NotesType.caption, color = colors.ink3, maxLines = 2)
}

/** A square for every day, a column for every week, this week on the right. */
@Composable
private fun Activity(study: Study, now: Long) = Panel(Modifier.fillMaxWidth()) {
    Txt(tr("Activity"), Modifier.semantics { heading() }, NotesType.cardTitle)
    Gap(height = 16.dp)
    val today = study.today(now)
    // Monday is the first row.
    val weekday = LocalDate.ofEpochDay(today).dayOfWeek.value - 1
    var picked by remember { mutableStateOf<Long?>(null) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = 18.dp
        val gap = 4.dp
        val weeks = ((maxWidth + gap) / (cell + gap)).toInt().coerceIn(1, 53)
        fun day(column: Int, row: Int) = (today - weekday + row - 7L * (weeks - 1 - column)).takeIf { it <= today }
        val reviews = remember(study, today, weeks) { (0 until weeks * 7L).sumOf { study.reviewsOn(today - it) } }
        val tones = listOf(colors.heatEmpty) + listOf(.35f, .55f, .8f, 1f).map { colors.green.copy(alpha = it).compositeOver(colors.surface) }
        val edge = colors.ink2
        val chosen = picked
        Column {
            Canvas(
                Modifier.width((cell + gap) * weeks - gap).height((cell + gap) * 7 - gap)
                    .semantics { contentDescription = tr("{0} in the last {1}", counted(reviews, "card review"), counted(weeks, "week")) }
                    .pointerInput(weeks, today) {
                        detectTapGestures { at ->
                            val step = (cell + gap).toPx()
                            val day = day((at.x / step).toInt().coerceIn(0, weeks - 1), (at.y / step).toInt().coerceIn(0, 6))
                            picked = if (day == picked) null else day
                        }
                    },
            ) {
                val side = cell.toPx()
                val step = (cell + gap).toPx()
                for (column in 0 until weeks) for (row in 0..6) {
                    val day = day(column, row) ?: continue
                    val tone = when (study.reviewsOn(day)) {
                        0 -> 0
                        in 1..9 -> 1
                        in 10..29 -> 2
                        in 30..59 -> 3
                        else -> 4
                    }
                    val at = Offset(column * step, row * step)
                    drawRoundRect(tones[tone], at, Size(side, side), CornerRadius(4.dp.toPx()))
                    if (day == chosen) {
                        drawRoundRect(
                            edge, at, Size(side, side), CornerRadius(4.dp.toPx()),
                            androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()),
                        )
                    }
                }
            }
            Txt(
                if (chosen == null) tr("Card reviews in the last {0}: {1}", counted(weeks, "week"), reviews)
                else tr("{0} on {1}", counted(study.reviewsOn(chosen), "review"), LocalDate.ofEpochDay(chosen).format(dayName)),
                Modifier.padding(top = 12.dp), NotesType.caption, colors.ink3,
            )
        }
    }
}

private val dayName get() = DateTimeFormatter.ofPattern(if (Words.speech == Speech.Hungarian) "MMMM d., EEEE" else "EEEE d MMMM", Words.speech.locale)

@Composable
private fun DeckCard(study: Study, deck: Deck, now: Long, onClick: () -> Unit) = Row(
    Modifier.width(cardWidth(least = 280.dp)).clip(NotesShapes.card).background(colors.card).border(1.dp, colors.line, NotesShapes.card)
        .clickable(role = Role.Button, onClick = onClick).padding(16.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val left = remember(study, now) { study.todo(deck.id, now) }
    Icon(R.drawable.ic_square_stack, tint = colors.green)
    Column(Modifier.weight(1f)) {
        Txt(deck.name)
        Txt(
            counted(study.cardsIn(deck.id).size, "card") + if (left.total > 0) tr(" \u2022 {0} to study", left.total) else "",
            style = NotesType.caption, color = colors.ink3,
        )
    }
}

@Composable
private fun DeckScreen(store: CardStore, study: Study, deck: Deck, onOpen: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val now = maxOf(minutes(), remember(study) { System.currentTimeMillis() })
    val cards = study.cardsIn(deck.id)
    val left = remember(study, now) { study.todo(deck.id, now) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    val anki = rememberAnki(store)

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = gutter), store.lists.getOrPut(deck.id) { LazyListState() }) {
        item {
            TitleRow({
                Column {
                    Txt(deck.name, Modifier.semantics { heading() }, NotesType.pageTitle)
                    Txt(
                        tr("{0} \u2022 {1} due \u2022 {2} new today", counted(cards.size, "card"), left.due, left.new),
                        style = NotesType.caption, color = colors.ink3,
                    )
                }
            }) {
                Button(tr("Add card"), { adding = true }, icon = R.drawable.ic_plus, primary = left.total == 0)
                Gap(width = 8.dp)
                if (left.total > 0) {
                    Button(tr("Review"), { onOpen(CardPlace.review(deck.id)) }, icon = R.drawable.ic_play, primary = true)
                    Gap(width = 8.dp)
                }
                if (cards.isNotEmpty()) {
                    Button(tr("Quiz"), { onOpen(CardPlace.study(deck.id)) }, icon = R.drawable.ic_graduation_cap)
                    Gap(width = 8.dp)
                }
                MenuButton(
                    { open -> Button(null, open, icon = R.drawable.ic_ellipsis, label = tr("More")) },
                    buildList {
                        add(MenuItem(tr("Rename"), R.drawable.ic_pencil, colors.ink) { asking = "name" })
                        add(MenuItem(tr("New per day"), R.drawable.ic_sliders_horizontal, colors.ink) { asking = "new" })
                        if (cards.isNotEmpty()) {
                            add(MenuItem(tr("Export to Anki"), R.drawable.ic_upload, colors.ink) { anki.export(deck) })
                        }
                        add(MenuItem(tr("Delete deck"), R.drawable.ic_trash_2, colors.red) { asking = "delete" })
                    },
                )
            }
            Line()
            if (cards.size > 8) {
                Gap(height = 20.dp)
                Field(tr("Search"), search, tr("Search {0} cards", cards.size)) { search = it }
                Gap(height = 8.dp)
            }
        }
        val shown = if (search.isBlank()) cards else cards.filter {
            it.front.contains(search.trim(), ignoreCase = true) || it.back.contains(search.trim(), ignoreCase = true)
        }
        items(shown, key = { it.id }) { card ->
            CardRow(card, study.schedule(card.id), now, { scope.launch { store.star(card, card.starredAt == null) } }) { editing = card.id }
        }
        if (shown.isEmpty()) item {
            Txt(
                if (cards.isEmpty()) tr("No cards yet. Tap Add card, or circle something in your notes with the lasso and pick Flashcard.")
                else tr("No card has \u201C{0}\u201D on it.", search.trim()),
                Modifier.fillMaxWidth().padding(vertical = 80.dp),
                NotesType.body.copy(textAlign = TextAlign.Center), colors.ink3, maxLines = 3,
            )
        }
        item { Gap(height = 40.dp) }
    }

    if (adding) CardDialog(store, deck.id, null) { adding = false }
    editing?.let(study::card)?.let { card -> CardDialog(store, deck.id, card) { editing = null } }
    val close = { asking = null }
    when (asking) {
        "name" -> NameDialog(tr("Rename"), deck.name, tr("Save"), close) { name ->
            close()
            scope.launch { store.changeDeck(deck.copy(name = name)) }
        }
        "new" -> NewPerDayDialog(deck, close) { n ->
            close()
            scope.launch { store.changeDeck(deck.copy(newPerDay = n)) }
        }
        "delete" -> SureDialog(
            tr("Delete this deck?"),
            tr("This deletes \u201C{0}\u201D and its {1}. It cannot be undone. Your streak stays.", deck.name, counted(cards.size, "card")),
            tr("Delete"), close,
        ) {
            close()
            onOpen(CardPlace.HOME)
            store.work { deleteDeck(deck) }
        }
    }
    anki.Messages()
}

@Composable
private fun CardRow(card: Card, schedule: Schedule?, now: Long, onStar: () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(NotesShapes.control)
            .clickable(onClickLabel = tr("Edit"), role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        (card.frontPicture ?: card.backPicture)?.let { CardPicture(it, Modifier.width(56.dp).heightIn(max = 48.dp)) }
        Column(Modifier.weight(1f)) {
            Txt(oneLine(card.front).ifEmpty { tr("Picture") }, style = NotesType.body.copy(fontWeight = FontWeight(500)))
            Txt(oneLine(card.back).ifEmpty { tr("Picture") }, style = NotesType.caption, color = colors.ink3)
        }
        Txt(
            when {
                card.paused -> tr("Paused")
                schedule == null -> tr("New#card")
                schedule.due <= now -> tr("Due")
                schedule.days == 0 -> tr("Today")
                else -> tr("In {0}", counted(((schedule.due - now + DAY - 1) / DAY).toInt(), "day"))
            },
            style = NotesType.caption, color = colors.ink3,
        )
        Star(card, onStar)
    }
    Line()
}

@Composable
internal fun Star(card: Card, onStar: () -> Unit) =
    if (card.starredAt == null) IconButton(R.drawable.ic_star, tr("Star"), onStar, tint = colors.ink3) else IconButton(R.drawable.ic_star_filled, tr("Unstar"), onStar, tint = colors.yellow)

private const val DAY = 86_400_000L

/** Import and export with the system's own file picker, and what came of it. */
class Anki internal constructor(val import: () -> Unit, val export: (Deck) -> Unit, val Messages: @Composable () -> Unit)

@Composable
private fun rememberAnki(store: CardStore): Anki {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf<String?>(null) }
    fun work(what: suspend () -> String) {
        busy = true
        scope.launch {
            message = try {
                what()
            } catch (e: AnkiProblem) {
                e.message
            } finally {
                busy = false
            }
        }
    }
    // Android does not know Anki's file type, so every file can be picked and the wrong ones are turned down.
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { from: Uri? ->
        if (from != null) work { store.importAnki(context, from).summary() }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { to: Uri? ->
        val deck = leaving?.let { id -> store.study.value?.deck(id) }
        if (to != null && deck != null) work {
            store.exportAnki(context, deck, to)
            tr("\u201C{0}\u201D is saved. Open the file in Anki to import it.", deck.name)
        }
    }
    return Anki(
        import = { open.launch(arrayOf("*/*")) },
        export = { deck ->
            leaving = deck.id
            save.launch(deck.name.replace(Regex("[\\\\/:*?\"<>|]"), " ").trim().ifEmpty { tr("Deck") } + ".apkg")
        },
        Messages = {
            if (busy) MessageDialog("Anki", tr("Working on the cards. A large deck can take a minute."), null) {}
            else message?.let { MessageDialog("Anki", it, tr("OK")) { message = null } }
        },
    )
}
