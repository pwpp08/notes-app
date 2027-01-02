package io.github.pwpp08.notes.style

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.NotesDialog
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.WideButton
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.Painter
import io.github.pwpp08.notes.ui.page.SHEET_HEIGHT
import io.github.pwpp08.notes.ui.page.SHEET_WIDTH
import io.github.pwpp08.notes.ui.page.Viewport
import io.github.pwpp08.notes.ui.page.paperOf
import io.github.pwpp08.notes.ui.page.tinted
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr

/** The shape of a cover: a little higher than wide, with a square spine and rounded edge. */
const val COVER_RATIO = 0.78f
private val bookShape = RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 9.dp, bottomEnd = 9.dp)

@Composable
fun CoverPicture(design: CoverDesign, name: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val font = remember(context) { ResourcesCompat.getFont(context, R.font.space_grotesk) }
    Canvas(modifier.aspectRatio(COVER_RATIO).clip(bookShape)) {
        drawIntoCanvas { drawCover(it.nativeCanvas, size.width, size.height, design, name, font) }
    }
}

/** A small sheet with what would be printed on a page. */
@Composable
private fun PaperPicture(paper: Paper, template: Template?, tint: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val painter = remember(context) { Painter(density / 3, font = ResourcesCompat.getFont(context, R.font.space_grotesk)) }
    val look = paperOf(colors, DocType.Notebook).tinted(tint)
    val line = colors.line
    Canvas(modifier.aspectRatio(SHEET_WIDTH / SHEET_HEIGHT).clip(NotesShapes.key).background(Color(look.paper)).border(1.dp, line, NotesShapes.key)) {
        drawIntoCanvas {
            val v = Viewport(size.width / SHEET_WIDTH, 0f, 0f)
            val sheet = Bounds(0f, 0f, SHEET_WIDTH, SHEET_HEIGHT)
            if (template != null) painter.template(it.nativeCanvas, template, sheet, v, look)
            else painter.pattern(it.nativeCanvas, paper, v, v.toScreen(sheet), look)
        }
    }
}

@Composable
private fun Chip(name: String, on: Boolean, onClick: () -> Unit) = Box(
    Modifier.heightIn(min = 44.dp).clip(NotesShapes.chip).background(if (on) colors.panel else Color.Transparent)
        .border(1.dp, if (on) colors.ink2 else Color.Transparent, NotesShapes.chip)
        .clickable(role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(horizontal = 16.dp),
    contentAlignment = Alignment.Center,
) { Txt(name, color = if (on) colors.ink else colors.ink3) }

/** One of a few words, under what they are about. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, all: List<T>, chosen: T, said: @Composable (T) -> String, onChoose: (T) -> Unit) {
    Txt(title, style = NotesType.caption, color = colors.ink3)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (one in all) Chip(said(one), one == chosen) { onChoose(one) }
    }
}

/** One thing to pick, with an outline when it is the one, and its name under it when [named]. */
@Composable
private fun Pick(name: String, on: Boolean, onClick: () -> Unit, named: Boolean = false, picture: @Composable () -> Unit) = Column(
    Modifier.width(92.dp).clip(NotesShapes.button).clickable(role = Role.RadioButton, onClick = onClick)
        .semantics {
            selected = on
            if (!named) contentDescription = name
        }
        .padding(4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    Box(Modifier.border(2.dp, if (on) colors.ink else Color.Transparent, NotesShapes.control).padding(4.dp)) { picture() }
    if (named) Txt(name, style = NotesType.caption, color = if (on) colors.ink else colors.ink2, maxLines = 2)
}

private enum class CoverTab { Pattern, Illustration, Text }

/** Patterns, illustrations, or colors and a title, with stickers on any of them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CoverEditor(design: CoverDesign, name: String, onChange: (CoverDesign) -> Unit) {
    var tab by rememberSaveable {
        mutableStateOf(if (design.art == null) CoverTab.Text else if (design.art.repeats) CoverTab.Pattern else CoverTab.Illustration)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(tr("Pattern"), tab == CoverTab.Pattern) { tab = CoverTab.Pattern }
        Chip(tr("Illustration"), tab == CoverTab.Illustration) { tab = CoverTab.Illustration }
        Chip(tr("Text"), tab == CoverTab.Text) { tab = CoverTab.Text }
    }
    FlowRow(Modifier.fillMaxWidth()) {
        for (color in CoverColor.entries) Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.RadioButton) { onChange(design.copy(color = color)) }
                .semantics {
                    contentDescription = color.label
                    selected = color == design.color
                },
            contentAlignment = Alignment.Center,
        ) {
            if (color == design.color) Box(Modifier.size(38.dp).border(2.dp, colors.ink, CircleShape))
            Canvas(Modifier.size(28.dp).clip(CircleShape)) {
                drawRect(Color(color.soft))
                drawRect(Color(color.strong), size = size.copy(height = size.height / 2))
            }
        }
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (tab == CoverTab.Text) for (layout in CoverLayout.entries) {
            val made = design.copy(layout = layout, art = null)
            Pick(layout.label, design.art == null && design.layout == layout, { onChange(made) }) {
                CoverPicture(made.copy(title = "", sticker = null), name, Modifier.width(64.dp))
            }
        } else for (art in CoverArt.entries.filter { it.repeats == (tab == CoverTab.Pattern) }) {
            val made = design.copy(art = art)
            Pick(art.label, design.art == art, { onChange(made) }, named = true) {
                CoverPicture(made.copy(title = "", sticker = null), name, Modifier.width(64.dp))
            }
        }
    }
    Field(tr("Title on the cover"), design.title ?: name, tr("No title")) { onChange(design.copy(title = it.take(60))) }
    if ((design.title ?: name).isNotBlank()) {
        Choices(tr("Lettering"), CoverLettering.entries, design.lettering, { it.label }) { onChange(design.copy(lettering = it)) }
        Choices(tr("Title size"), TitleSize.entries, design.size, { it.label }) { onChange(design.copy(size = it)) }
        Choices(tr("Title position"), TitlePlace.entries, design.place, { it.label }) { onChange(design.copy(place = it)) }
        Choices(tr("Behind the title"), TitleBacking.entries, design.backing, { it.label }) { onChange(design.copy(backing = it)) }
    }
    Txt(tr("Stickers"), style = NotesType.caption, color = colors.ink3)
    FlowRow(Modifier.fillMaxWidth()) {
        for (sticker in listOf(null) + coverStickers) Box(
            Modifier.size(44.dp).clip(NotesShapes.button)
                .border(if (sticker == design.sticker) 2.dp else 0.dp, if (sticker == design.sticker) colors.ink else Color.Transparent, NotesShapes.button)
                .clickable(role = Role.RadioButton) { onChange(design.copy(sticker = sticker)) }
                .semantics {
                    contentDescription = sticker ?: tr("No sticker")
                    selected = sticker == design.sticker
                },
            contentAlignment = Alignment.Center,
        ) { if (sticker == null) Icon(R.drawable.ic_ban, tint = colors.ink3) else Txt(sticker) }
    }
}

/** What is chosen for the paper of a notebook's pages. */
data class PaperChoice(val paper: Paper, val template: Template?)

/** How the pages follow each other, [flow] null where there are none to lay out, and the color of the plain ones. */
data class PageSetup(val flow: PageFlow?, val tint: String?, val colored: Boolean)

/**
 * A document's cover, the paper of its pages and how they are laid out. [page] is null where there is no paper to choose,
 * as in the library or for a PDF; [setup] is null in the library, which leaves the cover alone.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoteStyleDialog(
    name: String,
    cover: String?,
    page: PaperChoice?,
    /** A canvas has no edges, so nothing is laid out on it but the plain papers. */
    templates: Boolean,
    setup: PageSetup?,
    onClose: () -> Unit,
    onApply: (cover: String?, page: PaperChoice?, setup: PageSetup?) -> Unit,
) {
    var chosen by rememberSaveable { mutableStateOf(cover) }
    var paper by remember { mutableStateOf(page) }
    var onPage by rememberSaveable { mutableStateOf(page != null) }
    var group by rememberSaveable { mutableStateOf(page?.template?.group ?: PaperGroup.Basic) }
    var set by remember { mutableStateOf(setup) }
    val tint = set?.tint
    val design = chosen?.let(CoverDesign::of)
    NotesDialog(if (page == null && setup == null) tr("Edit cover") else tr("Note style"), onClose, wide = 520.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box {
                    val open = Modifier.width(132.dp).clickable(role = Role.Button) {
                        onPage = false
                        if (chosen == null) chosen = CoverDesign().encode()
                    }
                    if (design != null) CoverPicture(design, name, open)
                    else Box(open.aspectRatio(COVER_RATIO).border(1.dp, colors.line, NotesShapes.control), Alignment.Center) {
                        Txt(tr("Add cover"), style = NotesType.caption, color = colors.ink3)
                    }
                    if (design != null) Box(Modifier.align(Alignment.TopEnd).background(colors.surface, CircleShape)) {
                        IconButton(R.drawable.ic_x, tr("Remove cover"), { chosen = null })
                    }
                }
                Txt(tr("Cover#book"), color = if (!onPage) colors.ink else colors.ink3)
            }
            paper?.let { now ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaperPicture(now.paper, now.template, tint, Modifier.width(98.dp).clickable(role = Role.Button) { onPage = true })
                    Txt(tr("Page"), color = if (onPage) colors.ink else colors.ink3)
                }
            }
        }
        if (onPage && paper != null) {
            if (templates) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (g in PaperGroup.entries) Chip(g.label, g == group) { group = g }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                val plain = if (group == PaperGroup.Basic || !templates) listOf(Paper.Blank, Paper.Lines, Paper.Grid, Paper.Dots) else emptyList()
                val options = plain.map { PaperChoice(it, null) } +
                    if (templates) Template.entries.filter { it.group == group }.map { PaperChoice(it.base, it) } else emptyList()
                for (option in options) {
                    Pick(option.template?.label ?: option.paper.label, option == paper, { paper = option }, named = true) {
                        PaperPicture(option.paper, option.template, tint, Modifier.width(68.dp))
                    }
                }
            }
        } else if (design != null) {
            CoverEditor(design, name) { chosen = it.encode() }
        }
        set?.let { now -> PageSettings(now) { set = it } }
        WideButton(tr("Apply"), { onApply(chosen, paper.takeIf { it != page }, set) })
    }
}

/** Which way the pages follow each other, and the color of their paper, under the note's style. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageSettings(setup: PageSetup, onChange: (PageSetup) -> Unit) {
    val flow = setup.flow
    val tint = setup.tint
    if (flow == null && !setup.colored) return
    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    Txt(tr("Page settings"), style = NotesType.cardTitle)
    if (flow != null) {
        Txt(tr("Scrolling direction"), style = NotesType.caption, color = colors.ink3)
        Column {
            for (way in PageFlow.entries) Row(
                Modifier.fillMaxWidth().height(52.dp).clip(NotesShapes.button)
                    .clickable(role = Role.RadioButton) { onChange(setup.copy(flow = way)) }.semantics { selected = way == flow }.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(20.dp).border(1.5.dp, if (way == flow) colors.blue else colors.ink3, CircleShape), Alignment.Center) {
                    if (way == flow) Box(Modifier.size(10.dp).background(colors.blue, CircleShape))
                }
                Txt(way.label, Modifier.weight(1f))
                FlowPicture(way, if (way == flow) colors.blue else colors.ink3)
            }
        }
    }
    if (setup.colored) {
        Txt(tr("Background color"), style = NotesType.caption, color = colors.ink3)
        FlowRow(Modifier.fillMaxWidth()) {
            val own = colors.paper
            for (option in listOf(null) + PaperTint.entries) {
                val label = option?.label ?: tr("Auto")
                val on = option?.key == tint
                Column(
                    Modifier.width(64.dp).clip(NotesShapes.button).clickable(role = Role.RadioButton) { onChange(setup.copy(tint = option?.key)) }
                        .semantics {
                            contentDescription = label
                            selected = on
                        }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val swatch = option?.let { Color(it.paper) } ?: own
                    Box(Modifier.size(38.dp).border(2.dp, if (on) colors.ink else Color.Transparent, CircleShape), Alignment.Center) {
                        Box(Modifier.size(30.dp).background(swatch, CircleShape).border(1.dp, colors.line, CircleShape))
                    }
                    Txt(label, style = NotesType.caption, color = if (on) colors.ink else colors.ink3)
                }
            }
        }
    }
}

/** One page between two others, above and below or left and right, or two open side by side. */
@Composable
private fun FlowPicture(flow: PageFlow, color: Color) = Canvas(Modifier.size(40.dp, 30.dp)) {
    val unit = size.width / 40
    fun sheet(x: Float, y: Float, w: Float, h: Float) = drawRect(
        color, androidx.compose.ui.geometry.Offset(x * unit, y * unit), androidx.compose.ui.geometry.Size(w * unit, h * unit),
        style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f * unit),
    )
    if (flow == PageFlow.Down) {
        sheet(14f, 7f, 12f, 16f)
        sheet(14f, 0f, 12f, 3f)
        sheet(14f, 27f, 12f, 3f)
    } else {
        if (flow == PageFlow.Across) sheet(14f, 7f, 12f, 16f) else {
            sheet(9f, 7f, 11f, 16f)
            sheet(20f, 7f, 11f, 16f)
        }
        sheet(0f, 7f, 4f, 16f)
        sheet(36f, 7f, 4f, 16f)
    }
}
