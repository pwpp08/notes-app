package io.github.pwpp08.notes.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.cards.CardText
import io.github.pwpp08.notes.cards.DeckPicker
import io.github.pwpp08.notes.cards.KindPicker
import io.github.pwpp08.notes.cards.QuizMode
import io.github.pwpp08.notes.cards.asked
import io.github.pwpp08.notes.cards.kindOf
import io.github.pwpp08.notes.cards.LocalCards
import io.github.pwpp08.notes.cards.NewCard
import io.github.pwpp08.notes.cards.usualDeck
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.pdf.Pdfs
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Leaf
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Turns an answer, circled area, or selected PDF pages into flashcards. A new deck is named after [doc]. */
@Composable
fun MakeCardsDialog(
    tutor: Tutor,
    doc: Doc,
    text: String? = null,
    picture: ByteArray? = null,
    pages: List<ByteArray> = emptyList(),
    onClose: () -> Unit,
) = NotesDialog(tr("Make flashcards"), onClose) {
    val store = LocalCards.current
    val learning = LocalAutoCards.current.learning
    val title = doc.name
    var left by remember { mutableStateOf<List<MadeCard>>(emptyList()) }
    var made by remember { mutableStateOf<List<MadeCard>?>(null) }
    var problem by remember { mutableStateOf<TutorProblem?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf(store.lastKind) }
    var kind by remember { mutableStateOf<QuizMode?>(null) }
    LaunchedEffect(kind, attempt) {
        val wanted = kind ?: return@LaunchedEffect
        problem = null
        try {
            made = tutor.makeCards(
                picture = picture,
                text = text?.takeIf { it.isNotBlank() },
                pages = pages,
                modes = wanted.asked,
            ).ifEmpty {
                throw TutorProblem(if (wanted.asked.isEmpty()) tr("There was nothing here to make cards from.") else tr("Nothing here suits this kind of card."))
            }
        } catch (e: TutorProblem) {
            problem = e
        }
    }
    if (kind == null) {
        KindPicker(listOf(QuizMode.Mixed) + QuizMode.types, picked, wrap = true) { picked = it }
        WideButton(tr("Make cards"), {
            store.lastKind = picked
            kind = picked
        })
        return@NotesDialog
    }
    val study by store.study.collectAsState()
    val cards = made
    val decks = study?.decks
    val failed = problem
    if (failed != null) {
        Txt(failed.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, maxLines = 6)
        WideButton(tr("Try again"), { attempt++ })
        Button(tr("Choose another kind"), {
            problem = null
            kind = null
        })
        return@NotesDialog
    }
    if (cards == null || decks == null) {
        Txt(tr("Writing cards\u2026"), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.ink3)
        return@NotesDialog
    }
    var deckId by remember { mutableStateOf(store.usualDeck(decks, title)) }
    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (card in cards) Row(Modifier.fillMaxWidth().border(1.dp, colors.line, NotesShapes.control).padding(start = 14.dp, top = 2.dp, bottom = 12.dp)) {
            Column(Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CardText(card.front, NotesType.bodyStrong)
                CardText(card.back, NotesType.body)
                val made = kindOf(card.back, card.wrong)
                if (made != QuizMode.Flashcards) Txt(made.label, style = NotesType.caption, color = colors.ink3)
                card.wrong?.let { Txt(tr("Wrong: {0}", it.replace("\n", " \u00B7 ")), style = NotesType.caption, color = colors.ink3, maxLines = 6) }
            }
            IconButton(R.drawable.ic_x, tr("Leave this card out"), {
                made = cards - card
                left = left + card
            }, tint = colors.ink3, iconSize = 18.dp)
        }
    }
    DeckPicker(decks, title, deckId) { deckId = it }
    WideButton(if (cards.size == 1) tr("Add 1 card") else tr("Add {0} cards", cards.size), {
        store.work {
            val deck = deckId ?: addDeck(title).id
            lastDeck = deck
            val added = addCards(deck, cards.map { NewCard(it.front, it.back, wrong = it.wrong) })
            learning.decided(doc.id, cards.zip(added.map { it.id }), left)
        }
        onClose()
    }, cards.isNotEmpty())
}

private const val MAX_PDF_CARD_PAGES = 10

/** Picks up to 10 (possibly non-contiguous) pages from a PDF and sends them to [MakeCardsDialog]. */
@Composable
fun PdfCardsDialog(
    tutor: Tutor,
    doc: Doc,
    leaves: List<Leaf>,
    pdfs: Pdfs,
    onClose: () -> Unit,
) {
    val pdfName = doc.pdf
    var selected by remember(leaves) { mutableStateOf(leaves.firstOrNull()?.let { setOf(it.page.id) } ?: emptySet()) }
    var preparing by remember { mutableStateOf(false) }
    var prepared by remember { mutableStateOf<Pair<String?, List<ByteArray>>?>(null) }

    prepared?.let { (text, images) ->
        MakeCardsDialog(tutor, doc, text = text, picture = null, pages = images, onClose = onClose)
        return
    }

    LaunchedEffect(preparing) {
        if (!preparing) return@LaunchedEffect
        val chosen = leaves.filter { it.page.id in selected }.take(MAX_PDF_CARD_PAGES)
        val result = withContext(Dispatchers.IO) {
            val textParts = ArrayList<String>()
            val webps = ArrayList<ByteArray>()
            if (pdfName != null) {
                for (leaf in chosen) {
                    val idx = leaf.page.pdfPage ?: continue
                    pdfs.print(pdfName, idx..idx)?.takeIf { it.isNotBlank() }?.let { textParts += it }
                    pdfs.page(pdfName, idx)?.let { webps += it.webp() }
                }
            }
            val joined = textParts.joinToString("\n\n").takeIf { it.isNotBlank() }
            joined to webps
        }
        prepared = result
    }

    NotesDialog(tr("Make flashcards from pages"), onClose) {
        if (preparing) {
            Txt(tr("Reading pages\u2026"), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.ink3)
            return@NotesDialog
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Txt(tr("{0} of {1} pages selected", selected.size, leaves.size), style = NotesType.caption, color = colors.ink2)
                Txt(tr("Pick up to 10 pages"), style = NotesType.caption, color = colors.ink3)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt(
                    tr("All"),
                    Modifier.clip(NotesShapes.button).clickable(role = Role.Button) {
                        selected = leaves.take(MAX_PDF_CARD_PAGES).map { it.page.id }.toSet()
                    }.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = NotesType.caption,
                    color = colors.ink2,
                )
                Txt(
                    tr("Clear"),
                    Modifier.clip(NotesShapes.button).clickable(role = Role.Button) { selected = emptySet() }.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = NotesType.caption,
                    color = colors.ink3,
                )
            }
        }
        Column(
            Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val perRow = 6
            for (row in leaves.withIndex().chunked(perRow)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((i, leaf) in row) {
                        val id = leaf.page.id
                        val on = id in selected
                        Box(
                            Modifier.weight(1f).heightIn(min = 44.dp)
                                .clip(NotesShapes.button)
                                .background(if (on) colors.panel else colors.surface)
                                .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.button)
                                .clickable(role = Role.Checkbox) {
                                    selected = when {
                                        on -> selected - id
                                        selected.size < MAX_PDF_CARD_PAGES -> selected + id
                                        else -> selected
                                    }
                                }
                                .semantics { semanticsSelected = on },
                            contentAlignment = Alignment.Center,
                        ) {
                            Txt((i + 1).toString(), color = if (on) colors.ink else colors.ink2)
                        }
                    }
                    repeat(perRow - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
        WideButton(tr("Make flashcards"), { preparing = true }, enabled = selected.isNotEmpty())
    }
}
