package io.github.pwpp08.notes.cards

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.MenuButton
import io.github.pwpp08.notes.ui.MenuItem
import io.github.pwpp08.notes.ui.Tile
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch

/** One sitting: which card is up, and which grades can still be taken back. */
internal class Sitting(val store: CardStore, val deckId: String?) {
    var card by mutableStateOf<Card?>(null)
        private set
    var flipped by mutableStateOf(false)
    var given by mutableStateOf<List<Review>>(emptyList())
        private set

    var touched = time()
        private set

    /** Keeps the card that is up, unless it was deleted, paused or moved away in the meantime. */
    fun follow(study: Study) {
        val now = card?.let { study.card(it.id) }
        card = if (now == null || now.paused || !study.covers(deckId, now.deckId)) study.next(deckId, time()) else now
        if (card?.id != now?.id) flipped = false
    }

    /** Looks at another card that waits, without grading this one. */
    fun show(card: Card?) {
        if (card == null) return
        this.card = card
        flipped = false
    }

    fun grade(grade: Grade) {
        val card = card ?: return
        touched = time()
        given = given + store.grade(card, grade)
        flipped = false
        this.card = store.study.value?.next(deckId, time())
    }

    /** Takes back the last grade and shows that card again. */
    fun undo() {
        val last = given.lastOrNull() ?: return
        given = given.dropLast(1)
        store.takeBack(last)
        flipped = false
        card = store.study.value?.card(last.cardId)
    }

    fun time() = System.currentTimeMillis()
}

/** Review of one deck, or of all decks when [deckId] is null. [small] is for a widget. */
@Composable
fun ReviewPane(store: CardStore, deckId: String?, modifier: Modifier = Modifier, small: Boolean = false, onQuiz: (() -> Unit)? = null, onCards: () -> Unit) {
    val loaded by store.study.collectAsState()
    val study = loaded ?: return
    val sitting = remember(store, deckId) {
        val old = store.sittings[deckId.orEmpty()].takeIf { !small }
        // One that was left open is taken up where it was, but not the next day, nor when it was done.
        val sitting = old?.takeIf { it.card != null && study.today(it.touched) == study.today(it.time()) } ?: Sitting(store, deckId)
        if (!small) store.sittings[deckId.orEmpty()] = sitting
        sitting.also { it.follow(study) }
    }
    LaunchedEffect(study) { sitting.follow(study) }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Card?>(null) }
    var deleting by remember { mutableStateOf<Card?>(null) }

    val waiting = remember(study) { study.waiting(deckId, sitting.time()) }
    val finished = sitting.given.map { it.cardId }.distinct().count { it !in waiting }
    val total = finished + waiting.size

    @Composable
    fun Front(card: Card, modifier: Modifier) = key(card.id, study.reviewsOf(card.id).size) {
        Face(
            card, sitting.flipped, modifier,
            onFlip = { sitting.flipped = !sitting.flipped },
            onEdit = { editing = card },
            onPause = { scope.launch { store.changeCard(card.copy(paused = true)) } },
            onDelete = { deleting = card },
            onStar = { scope.launch { store.star(card, card.starredAt == null) } },
            // Which subdeck it is from, where cards of several come by.
            from = study.path(card.deckId).takeIf { card.deckId != deckId && !small },
        )
    }

    if (LocalRoom.current.phone && !small) Column(
        modifier.fillMaxSize().background(colors.app).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.padding(top = 6.dp).fillMaxWidth(), horizontalArrangement = Arrangement.End) { Tile(R.drawable.ic_x, tr("Close review"), onCards) }
        val deck = deckId?.let(study::deck)
        Txt(deck?.name ?: tr("Active decks"), Modifier.padding(top = 20.dp).semantics { heading() }, NotesType.greeting)
        Txt(if (deck == null) tr("Daily Review") else tr("Review"), color = colors.ink3)
        val card = sitting.card
        val queue = waiting.toList()
        val at = queue.indexOf(card?.id)
        Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Tile(R.drawable.ic_rotate_ccw, tr("Undo last grade"), { sitting.undo() }, enabled = sitting.given.isNotEmpty())
            if (card != null && total > 0) Row(
                Modifier.background(colors.surface, NotesShapes.control).border(1.dp, colors.line, NotesShapes.control),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                fun beside(by: Int) = queue.getOrNull(at + by)?.takeIf { at >= 0 }?.let(study::card)
                IconButton(R.drawable.ic_chevron_left, tr("Card before"), { sitting.show(beside(-1)) }, tint = if (beside(-1) == null) colors.disabled else colors.ink)
                Txt(tr("{0} of {1}", minOf(finished + maxOf(at, 0) + 1, total), total))
                IconButton(R.drawable.ic_chevron_right, tr("Card after"), { sitting.show(beside(1)) }, tint = if (beside(1) == null) colors.disabled else colors.ink)
            }
            Tile(R.drawable.ic_layout_grid, tr("All cards"), onCards)
        }
        Box(Modifier.padding(vertical = 18.dp).fillMaxWidth().height(3.dp).clip(CircleShape).background(colors.line)) {
            Box(Modifier.fillMaxWidth(if (card == null || total == 0) 1f else minOf(finished + maxOf(at, 0) + 1, total) / total.toFloat()).fillMaxHeight().background(colors.ink))
        }
        if (card == null) Box(Modifier.height(360.dp)) { Done(study, sitting.given.size, small = true, onCards) } else {
            val long = card.frontPicture != null || card.backPicture != null || maxOf(card.front.length, card.back.length) > 120
            Front(card, Modifier.height(if (long) 380.dp else 212.dp))
            val next = remember(card.id, study) { study.preview(card.id, sitting.time()) }
            // Grades would only be a guess before the answer is seen.
            if (sitting.flipped) Row(Modifier.padding(vertical = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (grade in Grade.entries) Box(
                    Modifier.weight(1f).height(48.dp).clip(NotesShapes.button).background(colors.surface).border(1.dp, grade.tint(), NotesShapes.button)
                        .clickable(role = Role.Button) { sitting.grade(grade) }
                        .semantics(mergeDescendants = true) { contentDescription = tr("{0}, back in {1}", grade.label, wait(next.getValue(grade))) },
                    contentAlignment = Alignment.Center,
                ) { Txt(grade.label, color = grade.tint()) }
            } else Box(
                Modifier.padding(vertical = 18.dp).fillMaxWidth().height(48.dp).clip(NotesShapes.button).background(colors.surface).border(1.dp, colors.line, NotesShapes.button)
                    .clickable(role = Role.Button) { sitting.flipped = true },
                contentAlignment = Alignment.Center,
            ) { Txt(tr("Show answer")) }
        }
    } else Column(modifier.fillMaxSize().background(colors.app), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                R.drawable.ic_undo_2, tr("Undo last grade"), { sitting.undo() },
                tint = if (sitting.given.isEmpty()) colors.disabled else colors.ink,
            )
            Txt(
                if (total == 0) "" else tr("{0} of {1}", minOf(finished + 1, total), total),
                Modifier.weight(1f), NotesType.body.copy(textAlign = TextAlign.Center), colors.ink2,
            )
            IconButton(R.drawable.ic_layout_grid, if (small) tr("Choose a deck") else tr("All cards"), onCards)
        }
        Box(Modifier.widthIn(max = 696.dp).fillMaxWidth().padding(horizontal = if (small) 12.dp else 24.dp).height(3.dp).clip(CircleShape).background(colors.line)) {
            Box(Modifier.fillMaxWidth(if (total == 0) 1f else finished / total.toFloat()).fillMaxHeight().background(colors.green))
        }
        val card = sitting.card
        if (card == null) {
            Done(study, sitting.given.size, small, onCards, onQuiz)
        } else {
            Column(
                Modifier.weight(1f).widthIn(max = 696.dp).fillMaxWidth().padding(if (small) 12.dp else 24.dp),
                verticalArrangement = Arrangement.spacedBy(if (small) 12.dp else 24.dp, Alignment.CenterVertically),
            ) {
                Front(card, Modifier.weight(1f, fill = false).heightIn(max = 460.dp).fillMaxHeight())
                if (sitting.flipped) {
                    val next = remember(card.id, study) { study.preview(card.id, sitting.time()) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (grade in Grade.entries) {
                            GradeButton(grade, wait(next.getValue(grade)), Modifier.weight(1f).height(if (small) 52.dp else 64.dp)) { sitting.grade(grade) }
                        }
                    }
                } else {
                    Box(
                        Modifier.fillMaxWidth().height(if (small) 52.dp else 64.dp).clip(NotesShapes.button).background(colors.surface)
                            .border(1.dp, colors.line, NotesShapes.button)
                            .clickable(role = Role.Button) { sitting.flipped = true },
                        contentAlignment = Alignment.Center,
                    ) { Txt(tr("Show answer")) }
                }
            }
        }
    }
    editing?.let { card ->
        CardDialog(store, card.deckId, card, onClose = { editing = null })
    }
    deleting?.let { card ->
        SureDialog(tr("Delete this card?"), tr("This cannot be undone. Your streak stays."), tr("Delete"), { deleting = null }) {
            deleting = null
            scope.launch { store.deleteCard(card) }
        }
    }
}

@Composable
internal fun Face(
    card: Card,
    flipped: Boolean,
    modifier: Modifier,
    onFlip: () -> Unit,
    onEdit: () -> Unit,
    onPause: () -> Unit,
    onDelete: () -> Unit,
    onStar: () -> Unit,
    from: String? = null,
) {
    val turn by animateFloatAsState(if (flipped) 180f else 0f, tween(260), label = "flip")
    val back = turn > 90f
    Column(
        modifier.fillMaxWidth()
            .graphicsLayer {
                rotationY = if (back) turn - 180f else turn
                cameraDistance = 16 * density
            }
            .shadow(8.dp, NotesShapes.panel).background(colors.surface, NotesShapes.panel)
            .clip(NotesShapes.panel).border(1.dp, colors.line, NotesShapes.panel)
            .clickable(onClickLabel = if (flipped) tr("Show the question") else tr("Show the answer"), onClick = onFlip),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(R.drawable.ic_arrow_left_right, tr("Flip"), onFlip, tint = colors.green)
            Txt((if (back) tr("Answer") else tr("Question")) + (from?.let { " \u2022 $it" } ?: ""), Modifier.weight(1f), NotesType.caption.copy(textAlign = TextAlign.Center), colors.ink3)
            MenuButton(
                { open -> IconButton(R.drawable.ic_ellipsis, tr("More"), open) },
                listOf(
                    MenuItem(tr("Edit"), R.drawable.ic_pencil, colors.ink, onEdit),
                    MenuItem(if (card.starredAt == null) tr("Star") else tr("Unstar"), R.drawable.ic_star, colors.yellow, onStar),
                    MenuItem(tr("Pause card"), R.drawable.ic_pause, colors.ink, onPause),
                    MenuItem(tr("Delete"), R.drawable.ic_trash_2, colors.red, onDelete),
                ),
            )
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val text = if (back) card.back else card.front
                val picture = if (back) card.backPicture else card.frontPicture
                if (text.isNotBlank()) CardText(text, NotesType.cardTitle.copy(textAlign = TextAlign.Center))
                if (picture != null) CardPicture(picture, Modifier.heightIn(max = 300.dp))
            }
        }
    }
}

@Composable
internal fun Grade.tint() = when (this) {
    Grade.Again -> colors.pink
    Grade.Hard -> colors.orange
    Grade.Good -> colors.yellow
    Grade.Easy -> colors.green
}

@Composable
internal fun GradeButton(grade: Grade, wait: String, modifier: Modifier, onClick: () -> Unit) {
    val tint = grade.tint()
    Column(
        modifier.clip(NotesShapes.button).background(colors.surface)
            .border(1.dp, tint, NotesShapes.button)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = tr("{0}, back in {1}", grade.label, wait) },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(tint, CircleShape))
            Txt(grade.label)
        }
        Txt(wait, style = NotesType.caption, color = colors.ink3)
    }
}

@Composable
private fun Done(study: Study, given: Int, small: Boolean, onCards: () -> Unit, onQuiz: (() -> Unit)? = null) = Column(
    Modifier.fillMaxSize().padding(if (small) 16.dp else 40.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(R.drawable.ic_calendar_check, size = 36.dp, tint = colors.green)
    Txt(tr("Done for today"), style = if (small) NotesType.brand else NotesType.greeting)
    val streak = study.streak(System.currentTimeMillis())
    Txt(
        listOfNotNull(
            if (given > 0) counted(given, "review") + tr(" this time.") else tr("Nothing is due right now."),
            if (streak > 0) tr("Your streak is {0}.", counted(streak, "day")) else null,
        ).joinToString(" "),
        style = NotesType.body.copy(textAlign = TextAlign.Center), color = colors.ink3, maxLines = 3,
    )
    Button(if (small) tr("Choose a deck") else tr("See all cards"), onCards)
    // Nothing is due, but practising is always there.
    if (onQuiz != null) Button(tr("Quiz"), onQuiz, icon = R.drawable.ic_graduation_cap)
}

internal fun counted(n: Int, what: String) = if (n == 1) tr("1 $what") else tr("{0} ${what}s", n)

/** How long until the card is back, as short as fits on a button. */
internal fun wait(s: Schedule): String {
    fun tenth(x: Double) = (Math.round(x * 10) / 10.0).toString().removeSuffix(".0")
    return when {
        s.days == 0 -> tr("{0}m", (s.due - s.reviewedAt + 30_000) / 60_000)
        s.days < 30 -> tr("{0}d", s.days)
        s.days < 365 -> tr("{0}mo", tenth(s.days / 30.4))
        else -> tr("{0}y", tenth(s.days / 365.25))
    }
}
