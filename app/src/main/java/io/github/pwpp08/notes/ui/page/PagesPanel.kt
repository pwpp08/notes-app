package io.github.pwpp08.notes.ui.page

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Desk
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.MenuButton
import io.github.pwpp08.notes.ui.MenuItem
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType

/** Small pictures of all pages, for the side panel. */
@Composable
fun PagesPanel(editor: PageEditor, view: PageView, paper: PaperColors) = Column {
    val current by remember(view) { derivedStateOf { view.current } }
    val list = rememberLazyListState()
    LaunchedEffect(current) {
        if (list.layoutInfo.visibleItemsInfo.none { it.index == current && it.offset >= 0 }) list.animateScrollToItem(current)
    }
    Txt("Pages", Modifier.padding(8.dp), style = NotesType.bodyStrong)
    LazyColumn(
        Modifier.weight(1f),
        state = list,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(editor.leaves, key = { it.page.id }) { leaf ->
            Thumbnail(editor, leaf, leaf.index == current, paper) { view.goTo(leaf.index) }
        }
    }
    Row(
        Modifier.padding(top = 8.dp).fillMaxWidth().height(48.dp).clip(NotesShapes.control).background(colors.surface)
            .clickable(role = Role.Button) {
                editor.addPage()
                view.goTo(editor.leaves.lastIndex)
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(R.drawable.ic_plus)
        Txt("Add page")
    }
}

@Composable
private fun Thumbnail(editor: PageEditor, leaf: Leaf, on: Boolean, paper: PaperColors, onOpen: () -> Unit) = Column {
    val density = LocalDensity.current.density
    val context = LocalContext.current
    var pictures by remember { mutableIntStateOf(0) }
    val painter = remember { Painter(density, ImagePainter(Pictures.of(context)) { pictures++ }) }
    val name = "Page ${leaf.index + 1}"
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(leaf.bounds.run { (right - left) / (bottom - top) }).clip(NotesShapes.button)
            .border(if (on) 2.dp else 1.dp, if (on) colors.blue else colors.line, NotesShapes.button)
            .clickable(role = Role.Button, onClick = onOpen)
            .semantics {
                contentDescription = name
                selected = on
            },
    ) {
        editor.version // Drawn again after every change,
        pictures // and when a picture has been read.
        val scale = size.width / leaf.bounds.run { right - left }
        drawIntoCanvas {
            val v = Viewport(scale, -leaf.bounds.left * scale, -leaf.top * scale)
            painter.page(it.nativeCanvas, leaf, editor.items, editor.marks, v, paper, editor.faces)
        }
    }
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).padding(start = 48.dp), contentAlignment = Alignment.Center) {
            Txt(name, style = NotesType.caption, color = if (on) colors.ink else colors.ink3)
        }
        val ink = colors.ink
        MenuButton({ open -> IconButton(R.drawable.ic_ellipsis, "$name options", open) }, buildList {
            add(MenuItem("Add page after", R.drawable.ic_file_plus, ink) { editor.addPage(leaf.index) })
            if (editor.leaves.size > 1) add(MenuItem("Delete page", R.drawable.ic_trash_2, colors.red) { editor.deletePage(leaf.index) })
        })
    }
}

/** Chooses the paper, and for a notebook the desk around it. */
@Composable
fun PaperTool(editor: PageEditor, type: DocType, desk: Desk, onDesk: (Desk) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    ToolButton("Paper", R.drawable.ic_sliders_horizontal, open) { open = true }
    if (open) Popup(towardsPage(), onDismissRequest = { open = false }, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier.padding(8.dp).tray().width(292.dp).clip(NotesShapes.control).background(colors.surface).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val chosen = editor.leaves[0].page.paper ?: if (type == DocType.Notebook) Paper.Grid else Paper.Dots
            Txt("Paper", style = NotesType.caption, color = colors.ink3)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (paper in Paper.entries) Choice(paper.label, paper == chosen, Modifier.weight(1f), { editor.setPaper(paper) }) {
                    Print(paper)
                }
            }
            if (type == DocType.Notebook) {
                Txt("Desk", style = NotesType.caption, color = colors.ink3)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (d in Desk.entries) Choice(d.label, d == desk, Modifier.weight(1f), { onDesk(d) }) {
                        val color = when (d) {
                            Desk.Plain -> colors.panel
                            Desk.Sky -> colors.skyDesk
                            Desk.Amber -> colors.amberDesk
                        }
                        Box(Modifier.size(28.dp).background(color, CircleShape).border(1.dp, colors.line, CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun Choice(name: String, on: Boolean, modifier: Modifier, onClick: () -> Unit, picture: @Composable () -> Unit) = Column(
    modifier.clip(NotesShapes.button)
        .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.button)
        .clickable(role = Role.RadioButton, onClick = onClick)
        .semantics { selected = on }
        .padding(vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { picture() }
    Txt(name, style = NotesType.caption)
}

@Composable
private fun Print(paper: Paper) {
    val color: Color = colors.ink3
    Canvas(Modifier.size(28.dp)) {
        val step = size.width / 4
        for (i in 0..4) {
            val at = i * step
            if (paper == Paper.Lines || paper == Paper.Grid) drawLine(color, Offset(0f, at), Offset(size.width, at), 1.dp.toPx())
            if (paper == Paper.Grid) drawLine(color, Offset(at, 0f), Offset(at, size.height), 1.dp.toPx())
            if (paper == Paper.Dots) for (j in 0..4) drawCircle(color, 1.2.dp.toPx(), Offset(at, j * step))
        }
    }
}
