package io.github.pwpp08.notes.ai

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.MenuButton
import io.github.pwpp08.notes.ui.MenuItem
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.TitleRow
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.cardWidth
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.gutter
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.launch

// What the server takes.
private const val MAX_BLOCKS = 12
private const val MAX_TITLE = 100
private const val MAX_TEXT = 2000

private val BlockKind.tint: Color @Composable get() = when (this) {
    BlockKind.Personality -> colors.violet
    BlockKind.Custom -> colors.blue
    BlockKind.Outcome -> colors.green
}

private val BlockKind.example get() = when (this) {
    BlockKind.Personality -> tr("Warm, patient and calm")
    BlockKind.Custom -> tr("Build topics up step by step from first principles")
    BlockKind.Outcome -> tr("I can solve last year's exam on my own")
}

private val faces = listOf(
    "\uD83E\uDDE0", "\uD83E\uDD89", "\uD83E\uDDD1\u200D\uD83C\uDFEB", "\uD83E\uDDD1\u200D\uD83D\uDD2C", "\uD83D\uDCD0", "\u2797",
    "\u269B\uFE0F", "\uD83E\uDDEA", "\uD83E\uDDEC", "\u26A1", "\u2699\uFE0F", "\uD83D\uDCBB",
    "\uD83C\uDFDB\uFE0F", "\uD83C\uDF0D", "\uD83D\uDCDA", "\uD83C\uDFA8", "\uD83C\uDFB5", "\uD83D\uDD25",
)

/** All tutors, and the map of the one that is open. */
@Composable
fun TutorsScreen(tutor: Tutor) {
    val teachers by tutor.teachers.collectAsState()
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val build = { from: Teacher? -> scope.launch { open = tutor.build(from) }; Unit }
    val teacher = teachers.find { it.id == open && open != null }
    if (teacher == null) AllTutors(teachers, onOpen = { open = it.id }, onNew = { build(null) })
    else {
        BackHandler { open = null }
        Builder(tutor, teacher, onClose = { open = null }, onCopy = { build(teacher) })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AllTutors(teachers: List<Teacher>, onOpen: (Teacher) -> Unit, onNew: () -> Unit) {
    var learned by rememberSaveable { mutableStateOf(false) }
    if (learned) LearnedDialog(LocalAutoCards.current.learning) { learned = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = gutter)) {
        TitleRow({ Txt(tr("AI Tutors"), Modifier.semantics { heading() }, NotesType.pageTitle) }) {
            Button(tr("What it learned"), { learned = true }, icon = R.drawable.ic_lightbulb)
            Box(Modifier.width(8.dp))
            Button(tr("New tutor"), onNew, icon = R.drawable.ic_plus, primary = true)
        }
        Txt(tr("Choose one in the chat beside a page, or build your own."), Modifier.padding(bottom = 24.dp), color = colors.ink3, maxLines = 2)
        FlowRow(
            Modifier.padding(bottom = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The plain one has nothing to look at or change.
            for (t in teachers.filter { it.id != null }) Column(
                Modifier.width(cardWidth()).heightIn(min = 188.dp).clip(NotesShapes.doc).background(colors.surface).border(1.dp, colors.line, NotesShapes.doc)
                    .clickable(role = Role.Button) { onOpen(t) }.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Face(t.face, 56)
                Txt(t.name, Modifier.padding(top = 8.dp), NotesType.cardTitle)
                Txt(t.about, color = colors.ink3, maxLines = if (LocalRoom.current.phone) 3 else 2)
                if (t.readyMade) Txt(tr("Ready-made"), style = NotesType.caption, color = colors.ink3)
            }
        }
    }
}

@Composable
private fun Face(face: String, size: Int) = Box(
    Modifier.size(size.dp).background(colors.panel, CircleShape).border(1.dp, colors.line, CircleShape),
    contentAlignment = Alignment.Center,
) { Txt(face, style = NotesType.pageTitle.copy(fontSize = NotesType.pageTitle.fontSize * (size / 72f))) }

@Composable
private fun Builder(tutor: Tutor, teacher: Teacher, onClose: () -> Unit, onCopy: () -> Unit) {
    val scope = rememberCoroutineScope()
    val files by tutor.files.collectAsState()
    val own = !teacher.readyMade
    var naming by rememberSaveable { mutableStateOf(false) }
    var filing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    // The block being changed, or the kind of the one being added.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf<BlockKind?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (LocalRoom.current.phone) 16.dp else 32.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Button(tr("All tutors"), onClose) }
            if (own) {
                if (teacher.blocks.size < MAX_BLOCKS) MenuButton(
                    { open -> Button(tr("Add"), open, icon = R.drawable.ic_plus, primary = true) },
                    BlockKind.entries.map { kind -> MenuItem(kind.label, R.drawable.ic_square, kind.tint) { adding = kind } },
                )
                Box(Modifier.width(8.dp))
                MenuButton(
                    { open -> Button(null, open, icon = R.drawable.ic_ellipsis, label = tr("More")) },
                    listOf(
                        MenuItem(tr("Name and picture"), R.drawable.ic_pencil, colors.ink) { naming = true },
                        MenuItem(tr("Make a copy"), R.drawable.ic_copy, colors.ink, onCopy),
                        MenuItem(tr("Delete"), R.drawable.ic_trash_2, colors.red) { deleting = true },
                    ),
                )
            } else Button(tr("Make it your own"), onCopy, icon = R.drawable.ic_copy, primary = true)
        }
        MindMap(
            Modifier.fillMaxWidth().padding(vertical = 32.dp),
            middle = {
                Column(
                    Modifier.fillMaxWidth().clip(NotesShapes.doc).background(colors.surface).border(1.dp, colors.line, NotesShapes.doc)
                        .clickable(own, onClickLabel = tr("Change name and picture")) { naming = true }.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Face(teacher.face, 72)
                    Txt(teacher.name, style = NotesType.brand)
                }
            },
            around = {
                for (block in teacher.blocks) MapCard(block.kind.label, block.kind.tint, block.title, block.text.ifBlank { tr("Tap to describe") }, own) { editing = block.id }
                if (own) {
                    val names = files.filter { it.ownerId == teacher.id }.map { it.name }
                    MapCard(tr("Files"), colors.orange, tr("Course files"), if (names.isEmpty()) tr("Tap to add slides or solutions") else names.joinToString(), true) { filing = true }
                }
            },
        )
    }

    val block = teacher.blocks.find { it.id == editing }
    if (block != null) BlockDialog(
        block.kind, block.title, block.text, { editing = null },
        onDelete = {
            editing = null
            scope.launch { tutor.dropBlock(block) }
        },
    ) { title, text ->
        editing = null
        scope.launch { tutor.putBlock(block.copy(title = title, text = text)) }
    }
    adding?.let { kind ->
        BlockDialog(kind, "", "", { adding = null }, onDelete = null) { title, text ->
            adding = null
            scope.launch { tutor.addBlock(teacher, kind, title, text) }
        }
    }
    if (naming) FaceDialog(teacher, { naming = false }) { name, face ->
        naming = false
        scope.launch { tutor.rename(teacher, name, face) }
    }
    if (filing) FilesDialog(tutor, teacher.id!!, tr("Course files"), tr("{0} reads these for every document.", teacher.name)) { filing = false }
    if (deleting) NotesDialog(tr("Delete {0}?", teacher.name), { deleting = false }) {
        Txt(tr("The tutor and its files go for good. Conversations stay."), color = colors.ink2, maxLines = 3)
        WideButton(tr("Delete"), {
            deleting = false
            onClose()
            scope.launch { tutor.delete(teacher) }
        })
    }
}

@Composable
private fun MapCard(label: String, tint: Color, title: String, text: String, enabled: Boolean, onClick: () -> Unit) = Column(
    Modifier.fillMaxWidth().clip(NotesShapes.card).background(colors.surface).border(1.dp, colors.line, NotesShapes.card)
        .clickable(enabled, role = Role.Button, onClick = onClick).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(tint, NotesShapes.key))
        Txt(label, style = NotesType.caption, color = tint)
    }
    Txt(title, style = NotesType.bodyStrong)
    Txt(text, color = colors.ink2, maxLines = 4)
}

/** One card in the middle and the others above and below it, each joined to it by a line. */
@Composable
private fun MindMap(modifier: Modifier, middle: @Composable () -> Unit, around: @Composable () -> Unit) {
    val line = colors.line
    var ends by remember { mutableStateOf(emptyList<Offset>()) }
    Layout(
        contents = listOf(middle, around),
        modifier.drawBehind { for (end in ends.drop(1)) drawLine(line, ends[0], end, 1.5.dp.toPx()) },
    ) { (hub, spokes), limits ->
        val width = limits.maxWidth
        val gap = 32.dp.roundToPx()
        val rise = 72.dp.roundToPx()
        val step = 28.dp.roundToPx()
        val columns = ((width + gap) / (260.dp.roundToPx() + gap)).coerceIn(1, 3)
        val card = minOf(280.dp.roundToPx(), width)
        val center = hub.single().measure(Constraints.fixedWidth(minOf(300.dp.roundToPx(), width)))
        val cards = spokes.map { it.measure(Constraints.fixedWidth(card)) }
        val (above, below) = cards.withIndex().partition { it.index % 2 == 0 }.let { (a, b) -> a.map { it.value } to b.map { it.value } }

        val spots = ArrayList<Triple<Placeable, Int, Int>>()
        /** Lays rows out from [top] and returns where they end. */
        fun rows(of: List<Placeable>, top: Int): Int {
            var y = top
            for (row in of.chunked(columns)) {
                val total = row.size * card + (row.size - 1) * gap * 2
                var x = (width - total) / 2
                row.forEachIndexed { i, it ->
                    // A little up and down, so it reads as a map and not as a table.
                    spots += Triple(it, x.coerceAtLeast(0), y + if (i % 2 == 1) step else 0)
                    x += card + gap * 2
                }
                y += row.withIndex().maxOf { (i, it) -> it.height + if (i % 2 == 1) step else 0 } + gap
            }
            return if (of.isEmpty()) top else y - gap
        }
        val hubTop = rows(above, 0).let { if (it == 0) 0 else it + rise }
        val hubBottom = hubTop + center.height
        val end = if (below.isEmpty()) hubBottom else rows(below, hubBottom + rise)
        layout(width, end) {
            center.place((width - center.width) / 2, hubTop)
            for ((it, x, y) in spots) it.place(x, y)
            val points = listOf(Offset(width / 2f, hubTop + center.height / 2f)) + spots.map { (it, x, y) -> Offset(x + it.width / 2f, y + it.height / 2f) }
            if (points != ends) ends = points
        }
    }
}

@Composable
private fun BlockDialog(kind: BlockKind, title: String, text: String, onClose: () -> Unit, onDelete: (() -> Unit)?, onSave: (String, String) -> Unit) {
    var newTitle by rememberSaveable { mutableStateOf(title) }
    var newText by rememberSaveable { mutableStateOf(text) }
    NotesDialog(kind.label, onClose) {
        Field(tr("Title"), newTitle, kind.label) { newTitle = it.take(MAX_TITLE) }
        Txt(tr("What the tutor should do"), style = NotesType.caption, color = colors.ink3)
        BasicTextField(
            newText, { newText = it.take(MAX_TEXT) },
            Modifier.fillMaxWidth().semantics { contentDescription = tr("What the tutor should do") },
            minLines = 4, maxLines = 10,
            textStyle = NotesType.body.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.blue),
            decorationBox = { input ->
                Box(Modifier.fillMaxWidth().border(1.dp, colors.line, NotesShapes.button).padding(12.dp)) {
                    if (newText.isEmpty()) Txt(kind.example, color = colors.ink3, maxLines = 3)
                    input()
                }
            },
        )
        WideButton(tr("Save"), { onSave(newTitle.trim().ifEmpty { kind.label }, newText.trim()) }, newText.isNotBlank())
        if (onDelete != null) Button(tr("Remove"), onDelete, icon = R.drawable.ic_trash_2)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FaceDialog(teacher: Teacher, onClose: () -> Unit, onSave: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(teacher.name) }
    var face by rememberSaveable { mutableStateOf(teacher.face) }
    NotesDialog(tr("Name and picture"), onClose) {
        Field(tr("Name"), name, "Sheldon") { name = it.take(MAX_TITLE) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in (listOf(teacher.face) + faces).distinct()) Box(
                Modifier.size(52.dp).clip(NotesShapes.control).background(if (f == face) colors.panel else colors.surface)
                    .border(if (f == face) 1.5.dp else 1.dp, if (f == face) colors.ink2 else colors.line, NotesShapes.control)
                    .clickable(role = Role.RadioButton) { face = f }.semantics { selected = f == face },
                contentAlignment = Alignment.Center,
            ) { Txt(f, style = NotesType.brand.copy(textAlign = TextAlign.Center)) }
        }
        WideButton(tr("Save"), { onSave(name.trim(), face) }, name.isNotBlank())
    }
}
