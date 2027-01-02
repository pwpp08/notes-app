package io.github.pwpp08.notes.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Folder
import io.github.pwpp08.notes.data.FolderColor
import io.github.pwpp08.notes.data.Item
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Orientation
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.settings.LocalSettings
import io.github.pwpp08.notes.ui.page.Hsv
import io.github.pwpp08.notes.ui.page.codeOf
import io.github.pwpp08.notes.ui.page.colorOf
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

@Composable
fun CreateDocumentDialog(
    library: Library,
    ask: Ask.NewDocument,
    onClose: () -> Unit,
    onCreate: (DocType, Orientation, String, spaceId: String, folderId: String?, paper: Paper?, paperTint: String?, cover: String?) -> Unit,
) {
    val phone = LocalRoom.current.phone
    val defaultPaper = LocalSettings.current.paper
    var type by rememberSaveable { mutableStateOf(ask.type) }
    var way by rememberSaveable { mutableStateOf(Orientation.Portrait) }
    var paper by rememberSaveable { mutableStateOf(defaultPaper) }
    var paperTint by rememberSaveable { mutableStateOf<String?>(null) }
    var hasCover by rememberSaveable { mutableStateOf(false) }
    var cover by rememberSaveable { mutableStateOf(coverPresets.first().first) }
    var name by rememberSaveable { mutableStateOf("") }
    var spaceId by rememberSaveable { mutableStateOf(ask.spaceId) }
    var folderId by rememberSaveable { mutableStateOf(ask.folderId) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    val suggested = library.untitled(type)
    val twoColumns = !phone && type.paged

    val options: @Composable () -> Unit = {
        Choices(DocType.entries - DocType.Pdf, type, { type = it }) {
            Icon(it.icon(), tint = it.tint())
            Gap(width = 10.dp)
            Txt(it.label)
        }
        Txt(if (type.paged) tr("Pages, one below the other") else tr("One endless sheet, without pages"), style = NotesType.caption, color = colors.ink3)
        if (type.paged) {
            Choices(Orientation.entries, way, { way = it }) {
                Sheet(it)
                Gap(width = 10.dp)
                Txt(it.label)
            }
            Txt(tr("Paper"), style = NotesType.caption, color = colors.ink3)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (option in listOf(Paper.Blank, Paper.Dots, Paper.Grid, Paper.Lines)) {
                    PaperTile(option, paperTint, option == paper, Modifier.weight(1f)) { paper = option }
                }
            }
            Txt(tr("Paper color"), style = NotesType.caption, color = colors.ink3)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val tints = listOf(
                    Triple(null, tr("Auto"), colors.paper),
                    Triple("white", tr("White"), Color(0xFFFFFFFF)),
                    Triple("cream", tr("Cream"), Color(0xFFFAF3E0)),
                    Triple("dark", tr("Dark"), Color(0xFF1E1E22)),
                )
                for ((key, label, swatch) in tints) {
                    TintSwatch(swatch, label, paperTint == key, Modifier.weight(1f)) { paperTint = key }
                }
            }
            Toggle(tr("Cover#book"), hasCover) { hasCover = it }
            if (hasCover) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    for ((key, swatch) in coverPresets) {
                        val label = coverName(key)
                        SwatchCircle(swatch, label, cover == key) { cover = key }
                    }
                }
            }
        }
    }

    val details: @Composable () -> Unit = {
        Field(tr("Name"), name, suggested) { name = it }
        Txt(tr("Save in"), style = NotesType.caption, color = colors.ink3)
        Row(
            Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button)
                .border(1.dp, colors.line, NotesShapes.button)
                .clickable(onClickLabel = tr("Choose where to save"), role = Role.Button) { choosing = !choosing }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(library.where(spaceId, folderId), Modifier.weight(1f))
            Icon(R.drawable.ic_chevron_down, tint = colors.ink3)
        }
        if (choosing) PlaceList(library, spaceId, folderId, maxHeight = if (twoColumns) 220.dp else 288.dp) { space, folder ->
            spaceId = space
            folderId = folder
            choosing = false
        }
        WideButton(
            tr("Create"),
            {
                onCreate(
                    type,
                    if (type.paged) way else Orientation.Portrait,
                    name.trim().ifEmpty { suggested },
                    spaceId,
                    folderId,
                    if (type.paged) paper else null,
                    if (type.paged) paperTint else null,
                    if (type.paged && hasCover) cover else null,
                )
            },
        )
    }

    NotesDialog(tr("Create {0}", type.label), onClose, wide = if (twoColumns) 680.dp else 420.dp) {
        if (twoColumns) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { options() }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { details() }
            }
        } else {
            options()
            details()
        }
    }
}

private fun coverName(key: String) = when (key) {
    "blue" -> tr("Blue")
    "green" -> tr("Green")
    "orange" -> tr("Orange")
    "purple" -> tr("Purple")
    "rose" -> tr("Rose")
    "slate" -> tr("Slate")
    else -> key
}

@Composable
private fun PaperTile(paper: Paper, tint: String?, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg = when (tint) {
        "white" -> Color(0xFFFFFFFF)
        "cream" -> Color(0xFFFAF3E0)
        "dark" -> Color(0xFF1E1E22)
        else -> colors.paper
    }
    val mark = when (tint) {
        "white" -> Color(0xFFD0D6DF)
        "cream" -> Color(0xFFD5CBB3)
        "dark" -> Color(0xFF42444C)
        else -> colors.dot
    }
    Column(
        modifier.heightIn(min = 64.dp).clip(NotesShapes.button)
            .background(if (on) colors.panel else colors.surface)
            .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.button)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = on }
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(
            Modifier.size(28.dp, 34.dp).clip(RoundedCornerShape(4.dp))
                .background(bg)
                .border(1.dp, colors.line, RoundedCornerShape(4.dp)),
        ) {
            val step = 8.dp.toPx()
            val stroke = 1.dp.toPx()
            when (paper) {
                Paper.Blank -> Unit
                Paper.Grid -> {
                    var x = step
                    while (x < size.width) {
                        drawLine(mark, Offset(x, 0f), Offset(x, size.height), stroke)
                        x += step
                    }
                    var y = step
                    while (y < size.height) {
                        drawLine(mark, Offset(0f, y), Offset(size.width, y), stroke)
                        y += step
                    }
                }
                Paper.Lines -> {
                    var y = step
                    while (y < size.height) {
                        drawLine(mark, Offset(0f, y), Offset(size.width, y), stroke)
                        y += step
                    }
                }
                Paper.Dots -> {
                    var y = step
                    while (y < size.height) {
                        var x = step
                        while (x < size.width) {
                            drawCircle(mark, 1.dp.toPx(), Offset(x, y))
                            x += step
                        }
                        y += step
                    }
                }
            }
        }
        Txt(paper.label, style = NotesType.caption, color = if (on) colors.ink else colors.ink2)
    }
}

@Composable
private fun TintSwatch(swatch: Color, label: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = Column(
    modifier.heightIn(min = 48.dp).clip(NotesShapes.button)
        .clickable(role = Role.RadioButton, onClick = onClick)
        .semantics {
            contentDescription = label
            selected = on
        }
        .padding(vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
        if (on) Box(Modifier.size(32.dp).border(1.5.dp, colors.ink2, CircleShape))
        Box(Modifier.size(24.dp).background(swatch, CircleShape).border(1.dp, colors.line, CircleShape))
    }
    Txt(label, style = NotesType.caption, color = if (on) colors.ink else colors.ink3)
}

@Composable
private fun SwatchCircle(swatch: Color, label: String, on: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(48.dp).clip(NotesShapes.button)
        .clickable(role = Role.RadioButton, onClick = onClick)
        .semantics {
            contentDescription = label
            selected = on
        },
    contentAlignment = Alignment.Center,
) {
    if (on) Box(Modifier.size(34.dp).border(1.5.dp, colors.ink2, CircleShape))
    Box(Modifier.size(26.dp).background(swatch, CircleShape).border(1.dp, colors.line, CircleShape))
}

/** A small sheet of paper, upright or on its side. */
@Composable
internal fun Sheet(way: Orientation) = Box(
    Modifier.size(if (way == Orientation.Portrait) DpSize(14.dp, 20.dp) else DpSize(20.dp, 14.dp))
        .border(1.5.dp, colors.ink2, RoundedCornerShape(2.dp)),
)

/** Every space and folder, indented to show what is inside what. */
@Composable
private fun PlaceList(
    library: Library,
    spaceId: String,
    folderId: String?,
    blocked: Set<String> = emptySet(),
    maxHeight: Dp = 288.dp,
    onChoose: (String, String?) -> Unit,
) = Column(Modifier.fillMaxWidth().heightIn(max = maxHeight).verticalScroll(rememberScrollState())) {
    @Composable
    fun Line(depth: Int, name: String, on: Boolean, onClick: () -> Unit, picture: @Composable () -> Unit) = Row(
        Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button)
            .background(if (on) colors.panel else colors.surface)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = on }
            .padding(start = 12.dp + 20.dp * minOf(depth, 6), end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        picture()
        Txt(name, Modifier.weight(1f))
        if (on) Icon(R.drawable.ic_check, size = 16.dp)
    }

    @Composable
    fun Folders(space: Space, parent: String?, depth: Int) {
        for (f in library.foldersIn(space.id, parent)) {
            if (f.id in blocked) continue
            Line(depth, f.name, f.id == folderId, { onChoose(space.id, f.id) }) {
                FolderBadge(f)
            }
            Folders(space, f.id, depth + 1)
        }
    }

    for (space in library.spaces) {
        Line(0, space.name, space.id == spaceId && folderId == null, { onChoose(space.id, null) }) { SpacePicture(space) }
        Folders(space, null, 1)
    }
}

/** Puts another document of the same space on [canvas], or a new notebook. */
@Composable
fun AddToCanvasDialog(library: Library, canvas: Doc, onClose: () -> Unit, onNew: () -> Unit, onChoose: (Doc) -> Unit) {
    @Composable
    fun Line(name: String, detail: String, onClick: () -> Unit, picture: @Composable () -> Unit) = Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(NotesShapes.button)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        picture()
        Column(Modifier.weight(1f)) {
            Txt(name)
            Txt(detail, style = NotesType.caption, color = colors.ink3)
        }
    }
    NotesDialog(tr("Add to canvas"), onClose) {
        Line(tr("New notebook"), tr("Saved beside this canvas"), onNew) { Icon(R.drawable.ic_plus) }
        val docs = library.recents.filter { it.spaceId == canvas.spaceId && it.id != canvas.id }
        if (docs.isNotEmpty()) Txt(tr("Already in this space"), style = NotesType.caption, color = colors.ink3)
        Column(Modifier.fillMaxWidth().heightIn(max = 336.dp).verticalScroll(rememberScrollState())) {
            for (doc in docs) Line(doc.name, library.where(doc), { onChoose(doc) }) { Icon(doc.type.icon(), tint = doc.type.tint()) }
        }
    }
}

@Composable
fun MoveDialog(
    library: Library, item: Item, onClose: () -> Unit,
    title: String = tr("Move \u201C{0}\u201D", item.name),
    /** Several documents may come from several places, so their own is a place to move to like any other. */
    anywhere: Boolean = false,
    onMove: (String, String?) -> Unit,
) {
    val from = when (item) {
        is Folder -> item.spaceId to item.parentId
        is Doc -> item.spaceId to item.folderId
        is Space -> return
    }
    var spaceId by rememberSaveable { mutableStateOf(from.first) }
    var folderId by rememberSaveable { mutableStateOf(from.second) }
    NotesDialog(title, onClose) {
        PlaceList(library, spaceId, folderId, library.blockedFor(item)) { space, folder ->
            spaceId = space
            folderId = folder
        }
        WideButton(tr("Move here"), { onMove(spaceId, folderId) }, anywhere || spaceId to folderId != from)
    }
}

@Composable
fun DeleteForeverDialog(items: List<Item>, onClose: () -> Unit, onDelete: () -> Unit) {
    val what = if (items.size == 1) "\u201C${items.single().name}\u201D" else tr("{0} items", items.size)
    NotesDialog(tr("Delete for good?"), onClose) {
        Txt(
            tr("This deletes {0} and everything inside. It cannot be undone.", what),
            color = colors.ink2, maxLines = 4,
        )
        WideButton(tr("Delete"), onDelete)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateFolderDialog(
    library: Library,
    initialSpaceId: String,
    initialFolderId: String?,
    onClose: () -> Unit,
    onCreate: (String, FolderColor, spaceId: String, folderId: String?, colorArgb: Int?, icon: String?) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var colorArgb by rememberSaveable { mutableIntStateOf(folderPalette.first()) }
    var icon by rememberSaveable { mutableStateOf<String?>(null) }
    var pickingCustom by rememberSaveable { mutableStateOf(false) }
    var spaceId by rememberSaveable { mutableStateOf(initialSpaceId) }
    var folderId by rememberSaveable { mutableStateOf(initialFolderId) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    val twoColumns = !LocalRoom.current.phone

    val appearance: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            FolderPicture(Color(colorArgb), Modifier.size(110.dp, 80.dp), icon = icon)
        }
        Txt(tr("Color"), style = NotesType.caption, color = colors.ink3)
        val isCustom = colorArgb !in folderPalette
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (swatch in folderPalette) {
                SwatchCircle(Color(swatch), codeOf(swatch), colorArgb == swatch) { colorArgb = swatch }
            }
            Box(
                Modifier.size(48.dp).clip(NotesShapes.button)
                    .clickable(role = Role.Button) { pickingCustom = true }
                    .semantics {
                        contentDescription = tr("Custom")
                        selected = isCustom
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (isCustom) {
                    Box(Modifier.size(34.dp).border(1.5.dp, colors.ink2, CircleShape))
                    Box(Modifier.size(26.dp).background(Color(colorArgb), CircleShape).border(1.dp, colors.line, CircleShape))
                } else {
                    val line = colors.ink3
                    Canvas(Modifier.size(26.dp)) {
                        drawCircle(line, size.width / 2 - 1.dp.toPx(), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))))
                    }
                    Icon(R.drawable.ic_plus, tint = line, size = 14.dp)
                }
            }
        }
        Txt(tr("Icon"), style = NotesType.caption, color = colors.ink3)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            IconOption(R.drawable.ic_folder, tr("None"), icon == null) { icon = null }
            for ((key, res) in folderIcons) {
                IconOption(res, key, icon == key) { icon = key }
            }
        }
    }

    val details: @Composable () -> Unit = {
        Field(tr("Name"), name, tr("Enter name")) { name = it }
        Txt(tr("Save in"), style = NotesType.caption, color = colors.ink3)
        Row(
            Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button)
                .border(1.dp, colors.line, NotesShapes.button)
                .clickable(onClickLabel = tr("Choose where to save"), role = Role.Button) { choosing = !choosing }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(library.where(spaceId, folderId), Modifier.weight(1f))
            Icon(R.drawable.ic_chevron_down, tint = colors.ink3)
        }
        if (choosing) PlaceList(library, spaceId, folderId, maxHeight = if (twoColumns) 220.dp else 288.dp) { space, folder ->
            spaceId = space
            folderId = folder
            choosing = false
        }
        WideButton(
            tr("Create"),
            { onCreate(name.trim(), fallbackFolderColor(colorArgb), spaceId, folderId, colorArgb, icon) },
            name.isNotBlank(),
        )
    }

    NotesDialog(tr("Create Folder"), onClose, wide = if (twoColumns && !pickingCustom) 680.dp else 420.dp) {
        if (pickingCustom) {
            FolderCustomColor(colorArgb, onBack = { pickingCustom = false }) { chosen ->
                colorArgb = chosen
                pickingCustom = false
            }
            return@NotesDialog
        }
        if (twoColumns) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { appearance() }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) { details() }
            }
        } else {
            appearance()
            details()
        }
    }
}

private fun fallbackFolderColor(argb: Int): FolderColor = when (argb) {
    folderPalette[1] -> FolderColor.Green
    folderPalette[2] -> FolderColor.Orange
    else -> FolderColor.Blue
}

@Composable
private fun IconOption(res: Int, label: String, on: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(48.dp).clip(NotesShapes.button)
        .background(if (on) colors.panel else colors.surface)
        .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.button)
        .clickable(role = Role.RadioButton, onClick = onClick)
        .semantics {
            contentDescription = label
            selected = on
        },
    contentAlignment = Alignment.Center,
) { Icon(res, tint = if (on) colors.ink else colors.ink2) }

@Composable
private fun FolderCustomColor(start: Int, onBack: () -> Unit, onChoose: (Int) -> Unit) {
    var now by remember { mutableStateOf(Hsv.of(start)) }
    var code by remember { mutableStateOf(codeOf(now.argb())) }
    fun turn(to: Hsv) {
        now = to
        code = codeOf(to.argb())
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(R.drawable.ic_arrow_left, tr("Back"), onBack)
        Txt(tr("Custom"), Modifier.weight(1f), NotesType.bodyStrong)
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { FolderColorWheel(now, ::turn) }
    Txt(tr("Brightness"), style = NotesType.caption, color = colors.ink3)
    Slider(tr("Brightness"), now.value) { turn(now.copy(value = it)) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(tr("Code"), code, "#2784FF") { text ->
                code = text.take(9)
                colorOf(text)?.let { now = Hsv.of(it) }
            }
        }
        Box(Modifier.size(48.dp).background(Color(now.argb()), NotesShapes.button).border(1.dp, colors.line, NotesShapes.button))
    }
    WideButton(tr("Done"), { onChoose(now.argb()) }, enabled = colorOf(code) != null)
}

@Composable
private fun FolderColorWheel(color: Hsv, onChange: (Hsv) -> Unit) {
    val now by rememberUpdatedState(color)
    val change by rememberUpdatedState(onChange)
    Canvas(
        Modifier.size(180.dp).semantics {
            contentDescription = tr("Color wheel")
            stateDescription = codeOf(color.argb())
        }.pointerInput(Unit) {
            fun to(at: Offset) {
                val x = at.x - size.width / 2f
                val y = at.y - size.height / 2f
                change(now.copy(hue = (atan2(y, x) * 180 / PI.toFloat()).mod(360f), saturation = (hypot(x, y) / (size.width / 2f)).coerceAtMost(1f)))
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                to(down.position)
                drag(down.id) {
                    it.consume()
                    to(it.position)
                }
            }
        },
    ) {
        val far = size.width / 2
        drawCircle(Brush.sweepGradient(List(13) { Color(Hsv(it * 30f % 360, 1f, 1f).argb()) }), far)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), radius = far), far)
        drawCircle(Color.Black.copy(alpha = 1 - color.value), far)
        val turn = color.hue * PI.toFloat() / 180
        val at = center + Offset(cos(turn), sin(turn)) * (color.saturation * (far - 8.dp.toPx()))
        drawCircle(Color.White, 10.dp.toPx(), at)
        drawCircle(Color(color.argb()), 8.dp.toPx(), at)
        drawCircle(Color.Black.copy(alpha = 0.4f), 10.dp.toPx(), at, style = Stroke(1.dp.toPx()))
    }
}

@Composable
fun NameDialog(title: String, start: String, button: String, onClose: () -> Unit, onDone: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(start) }
    NotesDialog(title, onClose) {
        Field(tr("Name"), name, tr("Enter name")) { name = it }
        WideButton(button, { onDone(name.trim()) }, name.isNotBlank())
    }
}

@Composable
fun NotYetDialog(ask: Ask.NotYet, onClose: () -> Unit) = NotesDialog(ask.title, onClose) {
    Txt(ask.text, Modifier.padding(bottom = 6.dp), color = colors.ink2, maxLines = 4)
    WideButton(tr("OK"), onClose)
}

@Composable
fun ImportSharedDialog(
    library: Library,
    fileName: String,
    count: Int,
    /** A single PDF can also be attached to a notebook or canvas. */
    pdf: Boolean,
    initialSpaceId: String,
    initialFolderId: String?,
    onClose: () -> Unit,
    onImport: (spaceId: String, folderId: String?, pairWith: Doc?) -> Unit,
) {
    var spaceId by rememberSaveable { mutableStateOf(initialSpaceId) }
    var folderId by rememberSaveable { mutableStateOf(initialFolderId) }
    var pairWithId by rememberSaveable { mutableStateOf<String?>(null) }
    val candidates = remember(library, spaceId) {
        library.docs.filter { it.spaceId == spaceId && it.type != DocType.Pdf }.sortedByDescending { it.editedAt }
    }
    val pairWith = pairWithId?.let { id -> candidates.find { it.id == id } }
    val single = count == 1
    val title = when {
        !single -> tr("Import {0} files", count)
        pdf -> tr("Open PDF")
        else -> tr("Import file")
    }
    NotesDialog(title, onClose) {
        Txt(fileName, style = NotesType.bodyStrong, color = colors.ink, maxLines = 2)
        if (count == 2) Txt(tr("+ 1 more file"), color = colors.ink2)
        if (count > 2) Txt(tr("+ {0} more files", count - 1), color = colors.ink2)
        Txt(tr("Save in"), style = NotesType.caption, color = colors.ink3)
        PlaceList(library, spaceId, folderId, emptySet()) { space, folder ->
            if (space != spaceId) pairWithId = null
            spaceId = space
            folderId = folder
        }
        if (single && pdf && candidates.isNotEmpty()) {
            Txt(tr("Pair with notebook or canvas"), style = NotesType.caption, color = colors.ink3)
            Column(
                Modifier.fillMaxWidth().heightIn(max = 160.dp)
                    .border(1.dp, colors.line, NotesShapes.control)
                    .verticalScroll(rememberScrollState())
                    .padding(4.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(NotesShapes.button)
                        .background(if (pairWith == null) colors.selected else Color.Transparent)
                        .clickable(role = Role.RadioButton) { pairWithId = null }
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(R.drawable.ic_x, tint = colors.ink3, size = 16.dp)
                    Txt(tr("None"), color = if (pairWith == null) colors.ink else colors.ink2)
                }
                for (doc in candidates) {
                    val on = doc.id == pairWith?.id
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 42.dp).clip(NotesShapes.button)
                            .background(if (on) colors.selected else Color.Transparent)
                            .clickable(role = Role.RadioButton) { pairWithId = doc.id }
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(doc.type.icon(), tint = doc.type.tint(), size = 16.dp)
                        Txt(doc.name, Modifier.weight(1f), color = if (on) colors.ink else colors.ink2)
                    }
                }
            }
        }
        WideButton(if (pairWith != null) tr("Import and attach") else title, { onImport(spaceId, folderId, pairWith) })
    }
}

