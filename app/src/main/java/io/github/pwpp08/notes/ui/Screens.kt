package io.github.pwpp08.notes.ui

import io.github.pwpp08.notes.style.CoverPicture
import io.github.pwpp08.notes.style.CoverDesign
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import io.github.pwpp08.notes.style.COVER_RATIO
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ai.LocalTutor
import io.github.pwpp08.notes.ai.TutorsScreen
import io.github.pwpp08.notes.cards.CardPlace
import io.github.pwpp08.notes.cards.CardsScreen
import io.github.pwpp08.notes.cards.LocalCards
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.Item
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.pdf.FirstPage
import io.github.pwpp08.notes.reading.Language
import io.github.pwpp08.notes.reading.LocalReadings
import io.github.pwpp08.notes.reading.NoteFind
import io.github.pwpp08.notes.reading.changes
import io.github.pwpp08.notes.reading.hurdle
import io.github.pwpp08.notes.settings.FolderSort
import io.github.pwpp08.notes.settings.LocalSettings
import io.github.pwpp08.notes.together.LocalBoards
import io.github.pwpp08.notes.ui.page.DocPicture
import io.github.pwpp08.notes.ui.page.Goal
import io.github.pwpp08.notes.ui.theme.NotesColors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.inSentence
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.delay
import java.time.LocalTime

/** [from] is the document this one was opened from, if it was. [onMenu] opens the sidebar where there is no room to show it. */
@Composable
fun Screen(
    library: Library, place: String, from: Doc?, actions: Actions, onMenu: (() -> Unit)?,
    settings: @Composable () -> Unit, writingTest: @Composable () -> Unit,
    typefaceStudio: @Composable () -> Unit = {},
    showDocHeader: Boolean = false,
    onBack: (() -> Unit)? = null,
    page: @Composable (Doc, home: Doc?) -> Unit,
) {
    val folder = library.folder(place.removePrefix("folder:"))
    val space = library.space(folder?.spaceId ?: place.removePrefix("space:"))
    val doc = library.doc(place.removePrefix("doc:"))
    val phone = LocalRoom.current.phone
    val home = doc?.let { library.homeOf(it, from) }
    Column(Modifier.fillMaxSize()) {
        // Notebooks and canvases open distraction-free with only the floating toolbar; TopBar shows when toggled back.
        if (!phone && (doc == null || showDocHeader)) TopBar(library, place, space, folder, doc, from.takeIf { home == null || home == doc }, actions, onBack)
        else if (doc == null && !CardPlace.whole(place)) PhoneBar(place, actions, onMenu ?: {}, onBack)
        if (phone) when (place) {
            Place.SETTINGS -> tr("Settings")
            Place.SEARCH -> tr("Search")
            Place.WRITING_TEST -> tr("Handwriting test")
            Place.TYPEFACE_STUDIO -> tr("Personal typeface")
            else -> null
        }?.let { Box(Modifier.padding(horizontal = gutter)) { PageTitle(it) } }
        when {
            place == Place.HOME -> Home(library, actions)
            place == Place.RECENTS -> Recents(library, actions)
            place == Place.SEARCH -> Search(library, actions)
            place == Place.TRASH -> Trash(library, actions)
            place == Place.WRITING_TEST -> writingTest()
            place == Place.TYPEFACE_STUDIO -> typefaceStudio()
            place == Place.SETTINGS -> settings()
            place == Place.TUTORS ->
                TutorsScreen(LocalTutor.current)
            CardPlace.holds(place) -> CardsScreen(place, actions::open)
            doc != null -> page(doc, home)
            space != null ->
                Contents(library, space, folder, actions)
            else -> Empty(R.drawable.ic_folder, tr("Not found"), tr("This item is no longer in your library."))
        }
    }
}

private fun isSettingsPage(place: String) =
    place == Place.SETTINGS || place == Place.WRITING_TEST || place == Place.TYPEFACE_STUDIO

@Composable
private fun TopBar(
    library: Library,
    place: String,
    space: Space?,
    folder: Folder?,
    doc: Doc?,
    from: Doc?,
    actions: Actions,
    onBack: (() -> Unit)? = null,
) = Row(
    Modifier.fillMaxWidth().padding(start = 32.dp, end = 26.dp, top = 12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val crumbs = buildList<Crumb> {
        val home = library.space(doc?.spaceId ?: "") ?: space
        when (place) {
            Place.HOME -> add(Crumb(tr("Home"), place) { Icon(R.drawable.ic_house) })
            Place.RECENTS -> add(Crumb(tr("Recents"), place) { Icon(R.drawable.ic_clock) })
            Place.SEARCH -> add(Crumb(tr("Search"), place) { Icon(R.drawable.ic_search) })
            Place.WRITING_TEST -> add(Crumb(tr("Handwriting test"), place) { Icon(R.drawable.ic_pencil) })
            Place.TYPEFACE_STUDIO -> add(Crumb(tr("Personal typeface"), place) { Icon(R.drawable.ic_type) })
            Place.TRASH -> add(Crumb(tr("Trash"), place) { Icon(R.drawable.ic_trash_2) })
            Place.SETTINGS -> add(Crumb(tr("Settings"), place) { Icon(R.drawable.ic_sliders_horizontal) })
            Place.TUTORS -> add(Crumb(tr("AI Tutors"), place) { Icon(R.drawable.ic_git_branch) })
        }
        if (CardPlace.holds(place)) {
            add(Crumb(tr("Flashcards"), Place.FLASHCARDS) { Icon(R.drawable.ic_gallery_vertical_end) })
            val study by LocalCards.current.study.collectAsState()
            val deck = CardPlace.deckId(place)?.let { study?.deck(it) }
            if (deck != null) add(Crumb(deck.name, CardPlace.deck(deck.id)) { Icon(R.drawable.ic_square_stack, tint = colors.green) })
            if (place.startsWith("review:")) add(Crumb(tr("Review"), place) { Icon(R.drawable.ic_play, size = 16.dp) })
            else if (place.startsWith("study:") || CardPlace.whole(place)) add(Crumb(tr("Quiz"), CardPlace.study(deck?.id)) { Icon(R.drawable.ic_graduation_cap, size = 16.dp) })
        }
        if (home != null) {
            add(Crumb(home.name, Place.space(home.id)) { SpacePicture(home) })
            for (f in library.path(doc?.folderId ?: folder?.id)) {
                add(Crumb(f.name, Place.folder(f.id)) { FolderBadge(f) })
            }
        }
        if (doc != null) add(Crumb(doc.name, place) { Icon(doc.type.icon(), tint = doc.type.tint()) })
    }
    if (doc != null && from != null) {
        Button(tr("Back to {0}", from.name), { actions.open(Place.doc(from.id)) }, Modifier.widthIn(max = 280.dp), R.drawable.ic_arrow_left)
        Gap(width = 8.dp)
    } else if (doc == null && onBack != null && isSettingsPage(place)) {
        IconButton(R.drawable.ic_arrow_left, tr("Back"), onBack)
        Gap(width = 4.dp)
    }
    // Deep folders scroll sideways, starting at the end so the current place is always in view.
    val along = rememberScrollState(Int.MAX_VALUE)
    LaunchedEffect(place, along.maxValue) { along.animateScrollTo(along.maxValue) }
    Row(
        Modifier.weight(1f).horizontalScroll(along),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        crumbs.forEachIndexed { i, crumb ->
            val last = i == crumbs.lastIndex
            if (i > 0) Txt("/", color = colors.ink3)
            Row(
                Modifier.heightIn(min = 48.dp).clip(NotesShapes.button)
                    .clickable(!last, role = Role.Button) { actions.openCrumb(crumb.to) }
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                crumb.picture()
                Txt(crumb.name, color = if (last) colors.ink else colors.ink2)
            }
        }
    }
    if (doc != null) {
        MenuButton({ open -> IconButton(R.drawable.ic_ellipsis, tr("More"), open) }, menuFor(doc, library, actions))
    }
    if (place != Place.SEARCH) IconButton(R.drawable.ic_search, tr("Search"), { actions.open(Place.SEARCH) })
}

/** The top of a phone's screens. Back leads up one folder. */
@Composable
private fun PhoneBar(place: String, actions: Actions, onMenu: () -> Unit, onBack: (() -> Unit)? = null) = Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 6.dp)) {
    if (onBack != null && isSettingsPage(place)) Tile(R.drawable.ic_arrow_left, tr("Back"), onBack)
    else Tile(R.drawable.ic_panel_left_open, tr("Open sidebar"), onMenu)
    Box(Modifier.weight(1f))
    if (place != Place.HOME) Tile(R.drawable.ic_house, tr("Home"), { actions.open(Place.HOME) })
    if (place != Place.SEARCH) Tile(R.drawable.ic_search, tr("Search"), { actions.open(Place.SEARCH) })
}

private class Crumb(val name: String, val to: String, val picture: @Composable () -> Unit)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Home(library: Library, actions: Actions) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 40.dp)) {
    val room = LocalRoom.current
    val phone = room.phone
    Column(
        Modifier.fillMaxWidth().padding(vertical = if (phone) 28.dp else 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(R.drawable.ic_sparkles, size = 36.dp)
        Txt(
            greeting(LocalTime.now().hour, library.userName),
            Modifier.padding(top = 18.dp, start = gutter, end = gutter).semantics { heading() },
            NotesType.greeting.copy(textAlign = TextAlign.Center), maxLines = 2,
        )
    }
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = gutter),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        maxItemsInEachRow = if (phone) 2 else if (room.upright || room.compact) 3 else 5,
    ) {
        val card = Modifier.weight(1f)
        // Names do not fit beside their pictures on a phone, a narrow tablet, or one that stands up.
        val tall = phone || room.upright || room.compact
        if (room.viewer) NewCard(tr("Flashcards"), R.drawable.ic_gallery_vertical_end, colors.green, card, tall) { actions.open(Place.FLASHCARDS) }
        else {
            NewCard(tr("New Canvas"), R.drawable.ic_square_pen, colors.blue, card, tall) { actions.newDocument(DocType.Canvas) }
            NewCard(tr("New Notebook"), R.drawable.ic_notebook_pen, colors.green, card, tall) { actions.newDocument(DocType.Notebook) }
        }
        if (library.spaces.isNotEmpty()) {
            NewCard(tr("New Folder"), R.drawable.ic_folder, colors.ink, card, tall) { actions.ask(Ask.NewFolder(library.spaces.first().id, null)) }
        }
        NewCard(tr("Import file"), R.drawable.ic_book_open, colors.orange, card, tall) {
            actions.importFiles()
        }
        NewCard(tr("Scan paper"), R.drawable.ic_scan, colors.violet, card, tall) { actions.scanPaper() }
    }
    if (LocalBoards.current != null) Row(
        Modifier.padding(start = gutter - 8.dp, top = 12.dp).heightIn(min = 48.dp).clip(NotesShapes.control)
            .clickable(role = Role.Button) { actions.ask(Ask.Join) }.padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(R.drawable.ic_users, tint = colors.ink2)
        Txt(tr("Join a shared page"), color = colors.ink2)
    }
    val hasStarred = library.starred.isNotEmpty()
    var onlyStarred by rememberSaveable { mutableStateOf(false) }
    val showStarred = onlyStarred && hasStarred
    Row(
        Modifier.fillMaxWidth().padding(start = gutter, end = gutter, top = if (phone) 24.dp else 40.dp).heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(R.drawable.ic_clock, tint = colors.ink2)
        Txt(tr("Recents"), Modifier.weight(1f).semantics { heading() }, color = colors.ink2)
        if (hasStarred) StarredChip(showStarred) { onlyStarred = !showStarred }
        if (library.docs.isNotEmpty()) Box(
            Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { actions.open(Place.RECENTS) },
            contentAlignment = Alignment.Center,
        ) { Txt(tr("View all"), style = NotesType.caption, color = colors.ink3) }
    }
    Box(Modifier.padding(horizontal = gutter).fillMaxWidth().height(1.dp).background(colors.line))
    val shown = if (showStarred) library.starred else library.recents
    if (library.docs.isEmpty()) {
        Txt(
            tr("Documents you open will show up here."),
            Modifier.fillMaxWidth().padding(40.dp),
            NotesType.body.copy(textAlign = TextAlign.Center), colors.ink3,
        )
    } else if (phone) Cards(shown.take(6), library, actions, Modifier.padding(horizontal = gutter, vertical = 20.dp))
    else {
        Row(
            Modifier.padding(top = 20.dp).horizontalScroll(rememberScrollState()).padding(horizontal = gutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            for (doc in shown.take(12)) DocCard(doc, library, actions)
        }
    }
    val topFolders = library.folders.filter { it.parentId == null }.sortedBy { it.name.lowercase() }
    if (topFolders.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().padding(start = gutter, end = gutter, top = if (phone) 24.dp else 36.dp).heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(R.drawable.ic_folder, tint = colors.ink2)
            Txt(tr("Folders"), Modifier.weight(1f).semantics { heading() }, color = colors.ink2)
        }
        Box(Modifier.padding(horizontal = gutter).fillMaxWidth().height(1.dp).background(colors.line))
        if (phone) FlowRow(
            Modifier.padding(horizontal = gutter, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) { for (f in topFolders) FolderTile(f, library, actions) }
        else Row(
            Modifier.padding(top = 20.dp).horizontalScroll(rememberScrollState()).padding(horizontal = gutter),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) { for (f in topFolders) FolderTile(f, library, actions) }
    }
}

@Composable
private fun StarredChip(on: Boolean, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick)
        .semantics { selected = on },
    contentAlignment = Alignment.Center,
) {
    Row(
        Modifier.height(32.dp)
            .background(if (on) colors.panel else colors.surface, NotesShapes.chip)
            .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.chip)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (on) R.drawable.ic_star_filled else R.drawable.ic_star, tint = if (on) colors.yellow else colors.ink3, size = 14.dp)
        Txt(tr("Starred"), style = NotesType.caption, color = if (on) colors.ink else colors.ink2)
    }
}

internal fun greeting(hour: Int, name: String): String {
    val time = when (hour) {
        in 5..11 -> tr("Good morning")
        in 12..17 -> tr("Good afternoon")
        else -> tr("Good evening")
    }
    return if (name.isBlank()) time else "$time, ${name.trim().substringBefore(' ')}"
}

@Composable
private fun NewCard(name: String, icon: Int, tint: Color, modifier: Modifier, tall: Boolean, onClick: () -> Unit) = if (tall) Column(
    modifier.height(100.dp).clip(NotesShapes.card).background(colors.card)
        .border(1.dp, colors.line, NotesShapes.card)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(icon, tint = tint)
    Txt(name, style = (if (LocalRoom.current.phone) NotesType.caption else NotesType.body).copy(textAlign = TextAlign.Center), maxLines = 2)
} else Row(
    modifier.height(100.dp).clip(NotesShapes.card).background(colors.card)
        .border(1.dp, colors.line, NotesShapes.card)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, tint = tint)
    Txt(name)
}

@Composable
private fun DocCard(doc: Doc, library: Library, actions: Actions, width: Dp = docWidth()) {
    val drag = LocalLibraryDrag.current
    val haptic = LocalHapticFeedback.current
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val lifted = drag?.dragging?.id == doc.id
    MenuButton(
        { openMenu ->
            Column(
                Modifier.width(width)
                    .alpha(if (lifted) 0.45f else 1f)
                    .clip(NotesShapes.doc)
                    .background(colors.card)
                    .border(1.dp, colors.line, NotesShapes.doc)
                    .onGloballyPositioned { coords = it }
                    .clickable(role = Role.Button) { actions.open(Place.doc(doc.id)) }
                    .pointerInput(doc.id, library, drag) {
                        if (drag == null) return@pointerInput
                        var moved = Offset.Zero
                        detectDragGesturesAfterLongPress(
                            onDragStart = { start ->
                                val root = coords?.localToRoot(start) ?: start
                                moved = Offset.Zero
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                drag.start(doc, root)
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                moved += amount
                                drag.move(amount, library.blockedFor(doc))
                            },
                            onDragEnd = {
                                val target = drag.finish(library.blockedFor(doc))
                                if (target != null) actions.move(doc, target.spaceId, target.folderId)
                                else if (moved.getDistance() < 12f) openMenu()
                            },
                            onDragCancel = { drag.cancel() },
                        )
                    },
            ) {
                Thumbnail(doc, library)
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
                Row(
                    Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt(doc.name)
                        // The card is narrow, so the kind of document stands beside the date and not the name.
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(doc.type.icon(), tint = doc.type.tint(), size = 12.dp)
                            Txt(
                                tr("Edited {0}", ago(System.currentTimeMillis() - doc.editedAt)),
                                style = NotesType.caption, color = colors.ink3,
                            )
                        }
                    }
                    IconButton(R.drawable.ic_ellipsis, tr("More about {0}", doc.name), openMenu, tint = colors.ink3, iconSize = 16.dp)
                }
            }
        },
        menuFor(doc, library, actions),
    )
}

@Composable
private fun Thumbnail(doc: Doc, library: Library) {
    val phone = LocalRoom.current.phone
    val height = if (phone) 192.dp else 208.dp
    val cover = doc.cover
    Box(
        Modifier.fillMaxWidth().height(height)
            .background(if (doc.type == DocType.Canvas && cover == null) colors.canvas else colors.thumb),
        contentAlignment = if (phone && cover == null) Alignment.BottomCenter else Alignment.Center,
    ) {
        if (cover != null) {
            CoverPicture(CoverDesign.of(cover), doc.name, Modifier.padding(vertical = 8.dp).fillMaxHeight())
        } else if (phone) {
            // A page lies on its desk, a canvas has no edges.
            DocPicture(doc, library, if (doc.type == DocType.Canvas) Modifier.fillMaxSize() else Modifier.padding(top = 20.dp).fillMaxWidth(.76f).fillMaxHeight())
        } else {
            // A notebook and a PDF stand upright, as they would on a shelf. A canvas has no edges.
            val sheet = Modifier.padding(vertical = 8.dp).fillMaxHeight().aspectRatio(COVER_RATIO)
            when (doc.type) {
                DocType.Canvas -> Box(Modifier.fillMaxSize().dots(colors.dot))
                DocType.Notebook -> Box(sheet.background(colors.paper).squares(colors.grid))
                DocType.Pdf -> FirstPage(doc.pdf, sheet.clipToBounds())
            }
        }
        if (doc.starred) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp)
                    .background(colors.surface.copy(alpha = 0.92f), CircleShape)
                    .border(1.dp, colors.line, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(R.drawable.ic_star_filled, tr("Starred"), colors.yellow, 14.dp)
            }
        }
    }
}

private fun Modifier.dots(color: Color) = drawBehind {
    val step = 12.dp.toPx()
    var y = step / 2
    while (y < size.height) {
        var x = step / 2
        while (x < size.width) {
            drawCircle(color, 0.75.dp.toPx(), Offset(x, y))
            x += step
        }
        y += step
    }
}

private fun Modifier.squares(color: Color) = drawBehind {
    val step = 12.dp.toPx()
    val line = 1.dp.toPx()
    var x = 0f
    while (x < size.width) {
        drawRect(color, Offset(x, 0f), Size(line, size.height))
        x += step
    }
    var y = 0f
    while (y < size.height) {
        drawRect(color, Offset(0f, y), Size(size.width, line))
        y += step
    }
}

internal fun ago(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 1 -> tr("just now")
        minutes < 60 -> tr("{0}m ago", minutes)
        minutes < 60 * 24 -> tr("{0}h ago", minutes / 60)
        minutes < 60 * 24 * 7 -> tr("{0}d ago", minutes / (60 * 24))
        else -> tr("{0}w ago", minutes / (60 * 24 * 7))
    }
}

internal fun DocType.icon() = when (this) {
    DocType.Canvas -> R.drawable.ic_square_pen
    DocType.Notebook -> R.drawable.ic_notebook_pen
    DocType.Pdf -> R.drawable.ic_book_open
}

@Composable
internal fun DocType.tint() = tint(colors)

internal fun DocType.tint(colors: NotesColors) = when (this) {
    DocType.Canvas -> colors.blue
    DocType.Notebook -> colors.green
    DocType.Pdf -> colors.orange
}

/** Narrow enough that a card is taller than it is wide, like a notebook. Two side by side on a phone. */
@Composable
private fun docWidth(): Dp = LocalRoom.current.let { if (it.phone) sharing(it.width - gutter * 2, 140.dp) else 168.dp }

/** Documents side by side, as many as fit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Cards(docs: List<Doc>, library: Library, actions: Actions, modifier: Modifier) = FlowRow(
    modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
) { for (doc in docs) DocCard(doc, library, actions) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Recents(library: Library, actions: Actions) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = gutter)) {
        PageTitle(tr("Recents"))
        FlowRow(
            Modifier.padding(bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            for (doc in library.recents) DocCard(doc, library, actions)
        }
    }

@Composable
private fun Search(library: Library, actions: Actions) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = gutter)) {
        var text by rememberSaveable { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        Gap(height = 24.dp)
        Field(tr("Search for"), text, tr("Search names and notes"), Modifier.focusRequester(focus)) { text = it }
        Gap(height = 12.dp)
        val found = remember(library, text) { library.search(text) }
        for (item in found) ItemRow(item, library.where(item), { actions.open(item.place()) })
        val written = writtenIn(library, text)
        if (written.isNotEmpty()) {
            Txt(tr("In your notes"), Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp), NotesType.caption, colors.ink3)
            for (hit in written) WrittenRow(hit, library) { actions.show(Goal(hit.doc.id, hit.find.pageId, hit.find.area)) }
        }
        if (found.isEmpty() && written.isEmpty() && text.isNotBlank()) Quiet(tr("Nothing was found for \u201C{0}\u201D.", text.trim()))
        val readings = LocalReadings.current
        for (language in Language.entries) readings.hurdle(language)?.let { Quiet(tr("{0} Until then, handwriting in it is not searched.", it)) }
    }

/** A line of handwriting with the words that are searched for. [more] counts the other places in the same document. */
private class Written(val doc: Doc, val find: NoteFind, val more: Int)

/** One line for each document, the latest first. */
@Composable
private fun writtenIn(library: Library, text: String): List<Written> {
    val readings = LocalReadings.current
    val changes = readings.changes()
    return produceState(emptyList<Written>(), library, text, changes) {
        delay(150)
        val finds = readings?.search(text).orEmpty().groupBy { it.docId }
        value = library.recents.mapNotNull { doc -> finds[doc.id]?.let { Written(doc, it.first(), it.size - 1) } }.take(50)
    }.value
}

@Composable
private fun WrittenRow(hit: Written, library: Library, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(NotesShapes.control)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(hit.doc.type.icon(), tint = hit.doc.type.tint())
    Column(Modifier.weight(1f)) {
        Txt(hit.find.line)
        val more = if (hit.more == 0) "" else tr(", {0} more", hit.more)
        Txt(tr("{0} in {1}", hit.doc.name, library.where(hit.doc)) + more, style = NotesType.caption, color = colors.ink3)
    }
}

@Composable
private fun Trash(library: Library, actions: Actions) =
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = gutter)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { PageTitle(tr("Trash")) }
            if (library.trash.isNotEmpty()) {
                Button(tr("Empty trash"), { actions.ask(Ask.DeleteForever(library.trash)) }, icon = R.drawable.ic_trash_2)
            }
        }
        if (library.trash.isEmpty()) Quiet(tr("The trash is empty."))
        for (item in library.trash) {
            val since = tr("Moved to the trash {0}", ago(System.currentTimeMillis() - (item.trashedAt ?: 0)))
            ItemRow(item, since, null) {
                Button(tr("Restore"), { actions.restore(item) }, icon = R.drawable.ic_archive_restore)
                IconButton(
                    R.drawable.ic_trash_2, tr("Delete {0} for good", item.name),
                    { actions.ask(Ask.DeleteForever(listOf(item))) }, tint = colors.red,
                )
            }
        }
    }

@Composable
private fun ItemRow(item: Item, detail: String, onClick: (() -> Unit)?, end: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(NotesShapes.control)
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (item) {
            is Space -> SpacePicture(item)
            is Folder -> FolderBadge(item)
            is Doc -> Icon(item.type.icon(), tint = item.type.tint())
        }
        Column(Modifier.weight(1f)) {
            Txt(item.name)
            Txt(detail, style = NotesType.caption, color = colors.ink3)
        }
        end()
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
}

@Composable
private fun Quiet(text: String) = Txt(
    text, Modifier.fillMaxWidth().padding(vertical = 80.dp),
    NotesType.body.copy(textAlign = TextAlign.Center), colors.ink3, maxLines = 2,
)

@Composable
private fun PageTitle(name: String) =
    Txt(name, Modifier.padding(top = 30.dp, bottom = 12.dp).semantics { heading() }, NotesType.pageTitle)

private class Tab(val name: String, val icon: Int, val folders: Boolean, val type: DocType?)

private val tabs = listOf(
    Tab(tr("All Items"), R.drawable.ic_layout_grid, true, null),
    Tab(tr("Folders"), R.drawable.ic_folder_minus, true, null),
    Tab(tr("Canvases"), R.drawable.ic_square_pen, false, DocType.Canvas),
    Tab(tr("Notebooks"), R.drawable.ic_notebook_pen, false, DocType.Notebook),
    Tab(tr("PDFs"), R.drawable.ic_book_open, false, DocType.Pdf),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Contents(
    library: Library,
    space: Space,
    folder: Folder?,
    actions: Actions,
) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = gutter)) {
    val settings = LocalSettings.current
    val sortKey = folder?.id ?: "space:${space.id}"
    val sort = settings.sortFor(sortKey)
    val folders = library.foldersIn(space.id, folder?.id).let { list ->
        when (sort) {
            FolderSort.NameAsc -> list.sortedBy { it.name.lowercase() }
            FolderSort.NameDesc -> list.sortedByDescending { it.name.lowercase() }
            FolderSort.EditedAsc -> list.sortedBy { it.createdAt }
            FolderSort.EditedDesc, FolderSort.CreatedDesc -> list.sortedByDescending { it.createdAt }
        }
    }
    val docs = library.docsIn(space.id, folder?.id).let { list ->
        when (sort) {
            FolderSort.EditedDesc -> list.sortedByDescending { it.editedAt }
            FolderSort.EditedAsc -> list.sortedBy { it.editedAt }
            FolderSort.NameAsc -> list.sortedBy { it.name.lowercase() }
            FolderSort.NameDesc -> list.sortedByDescending { it.name.lowercase() }
            FolderSort.CreatedDesc -> list.sortedByDescending { it.createdAt }
        }
    }
    // As in the original, the filters appear once there is more than folders to filter.
    val shownTabs = if (docs.isEmpty()) tabs.take(1) else tabs
    var chosen by rememberSaveable(space.id, folder?.id) { mutableIntStateOf(0) }
    val tab = shownTabs.getOrElse(chosen) { tabs[0] }
    val hasStarred = docs.any { it.starred }
    var onlyStarred by rememberSaveable(space.id, folder?.id) { mutableStateOf(false) }
    val showStarred = onlyStarred && hasStarred

    PageTitle(folder?.name ?: space.name)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            // An upright tablet has room for the names alone.
            val slim = LocalRoom.current.run { upright && !phone }
            for ((i, t) in shownTabs.withIndex()) TabLabel(t, t === tab && !showStarred, slim) {
                chosen = i
                onlyStarred = false
            }
            if (hasStarred) StarredChip(showStarred) { onlyStarred = !showStarred }
        }
        MenuButton(
            { open -> Button(if (LocalRoom.current.phone) null else sort.label, open, icon = R.drawable.ic_sliders_horizontal, label = tr("Sort")) },
            FolderSort.entries.map { option ->
                MenuItem(option.label, if (option == sort) R.drawable.ic_check else R.drawable.ic_sliders_horizontal, if (option == sort) colors.ink else colors.ink3) {
                    settings.setSort(sortKey, option)
                }
            },
        )
        Gap(width = 8.dp)
        MenuButton(
            { open -> Button(tr("New"), open, icon = R.drawable.ic_plus, primary = true) },
            buildList {
                add(MenuItem(tr("Folder"), R.drawable.ic_folder, colors.ink) { actions.ask(Ask.NewFolder(space.id, folder?.id)) })
                if (!LocalRoom.current.viewer) {
                    add(MenuItem(tr("Quick note"), R.drawable.ic_notebook_pen, colors.green) { actions.quickNote() })
                    add(MenuItem(tr("Quick record"), R.drawable.ic_mic, colors.red) { actions.quickRecord() })
                    add(MenuItem(tr("Canvas"), R.drawable.ic_square_pen, colors.blue) { actions.newDocument(DocType.Canvas) })
                    add(MenuItem(tr("Notebook"), R.drawable.ic_notebook_pen, colors.green) { actions.newDocument(DocType.Notebook) })
                }
                add(MenuItem(tr("Import file"), R.drawable.ic_book_open, colors.orange) { actions.importFiles() })
                add(MenuItem(tr("Scan paper"), R.drawable.ic_scan, colors.violet) { actions.scanPaper() })
                if (LocalBoards.current != null) add(MenuItem(tr("Join a shared page"), R.drawable.ic_users, colors.blue) { actions.ask(Ask.Join) })
            },
        )
        Gap(width = 8.dp)
        MenuButton(
            { open -> Button(null, open, icon = R.drawable.ic_ellipsis, label = tr("More")) },
            menuFor(folder ?: space, library, actions),
        )
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))

    val shownFolders = if (tab.folders && !showStarred) folders else emptyList()
    val shownDocs = when {
        showStarred -> docs.filter { it.starred }
        tab === tabs[0] -> docs
        else -> docs.filter { it.type == tab.type }
    }
    if (shownFolders.isEmpty() && shownDocs.isEmpty()) {
        Txt(
            if (tab === tabs[0]) tr("Nothing here yet. Tap New to add a folder or a document.") else tr("No {0} here.", if (tab.type == DocType.Pdf) tab.name else tab.name.inSentence()),
            Modifier.fillMaxWidth().padding(vertical = 80.dp),
            NotesType.body.copy(textAlign = TextAlign.Center), colors.ink3, maxLines = 2,
        )
    }
    if (shownFolders.isNotEmpty()) {
        FlowRow(
            Modifier.padding(top = if (LocalRoom.current.phone) 20.dp else 40.dp),
            horizontalArrangement = Arrangement.spacedBy(if (LocalRoom.current.phone) 12.dp else 40.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            for (f in shownFolders) FolderTile(f, library, actions)
        }
    }
    if (shownDocs.isNotEmpty()) {
        FlowRow(
            Modifier.padding(vertical = if (LocalRoom.current.phone) 20.dp else 40.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            for (doc in shownDocs) DocCard(doc, library, actions)
        }
    }
}

@Composable
private fun FolderTile(folder: Folder, library: Library, actions: Actions) {
    val drag = LocalLibraryDrag.current
    val haptic = LocalHapticFeedback.current
    val dropKey = "folder:${folder.id}"
    val hovered = drag?.hoveredKey == dropKey
    val lifted = drag?.dragging?.id == folder.id
    val dropBg by animateColorAsState(if (hovered) colors.panel else Color.Transparent, label = "folderDropBg")
    val dropBorder by animateColorAsState(if (hovered) colors.ink2 else Color.Transparent, label = "folderDropBorder")
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    DisposableEffect(drag, dropKey) { onDispose { drag?.unregister(dropKey) } }
    MenuButton(
        { openMenu ->
            Column(
                Modifier.width(cardWidth(200.dp))
                    .alpha(if (lifted) 0.45f else 1f)
                    .clip(NotesShapes.card)
                    .background(dropBg)
                    .border(if (hovered) 1.5.dp else 0.dp, dropBorder, NotesShapes.card)
                    .onGloballyPositioned {
                        coords = it
                        drag?.register(DropTarget(dropKey, it.boundsInRoot(), folder.spaceId, folder.id, folder.name))
                    }
                    .clickable(role = Role.Button) { actions.open(Place.folder(folder.id)) }
                    .pointerInput(folder.id, library, drag) {
                        if (drag == null) return@pointerInput
                        var moved = Offset.Zero
                        detectDragGesturesAfterLongPress(
                            onDragStart = { start ->
                                val root = coords?.localToRoot(start) ?: start
                                moved = Offset.Zero
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                drag.start(folder, root)
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                moved += amount
                                drag.move(amount, library.blockedFor(folder))
                            },
                            onDragEnd = {
                                val target = drag.finish(library.blockedFor(folder))
                                if (target != null) actions.move(folder, target.spaceId, target.folderId)
                                else if (moved.getDistance() < 12f) openMenu()
                            },
                            onDragCancel = { drag.cancel() },
                        )
                    }
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val count = library.itemCount(folder)
                FolderPicture(folder.tint(), icon = folder.icon)
                Txt(folder.name, Modifier.padding(top = 14.dp))
                Txt(if (count == 1) tr("1 item") else tr("{0} items", count), style = NotesType.caption, color = colors.ink3)
            }
        },
        menuFor(folder, library, actions),
    )
}

@Composable
private fun TabLabel(tab: Tab, on: Boolean, slim: Boolean, onClick: () -> Unit) {
    val ink = colors.ink
    Row(
        Modifier.padding(end = 26.dp).height(56.dp)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = on }
            .drawBehind {
                val line = 2.dp.toPx()
                if (on) drawRect(ink, Offset(0f, size.height - line), Size(size.width, line))
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!slim) Icon(tab.icon, tint = if (on) colors.ink else colors.ink3)
        Txt(tab.name, style = if (on) NotesType.bodyStrong else NotesType.body, color = if (on) colors.ink else colors.ink3)
    }
}

@Composable
private fun Empty(icon: Int, title: String, text: String) = Column(
    Modifier.fillMaxSize().padding(40.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(icon, size = 36.dp, tint = colors.ink2)
    Txt(title, style = NotesType.greeting)
    Txt(text, style = NotesType.body.copy(textAlign = TextAlign.Center), color = colors.ink3, maxLines = 3)
}
