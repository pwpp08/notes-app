package io.github.pwpp08.notes.reading

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.gutter
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import java.io.File

private val defaultSyllables = listOf("th", "ch", "sh", "ing", "tion", "sz", "cs", "gy", "ny", "ly", "zs")
private val accentChars = listOf("á", "é", "í", "ó", "ö", "ő", "ú", "ü", "ű")

private enum class GlyphTab(val label: String) {
    Lower("a–z"),
    Upper("A–Z"),
    Digits("0–9"),
    Accents("á–ű"),
    Syllables("Syllables"),
}

/**
 * On-screen studio for drawing letters, digits, accents and syllables to build a personal
 * handwriting typeface (inspired by inktype.cc). Follows Notely's design tokens strictly.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TypefaceStudioScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { TypefaceStore(File(context.filesDir, "personal_typeface.json")) }
    val typeface by store.typeface.collectAsState()

    var tabIndex by remember { mutableIntStateOf(0) }
    val tab = GlyphTab.entries[tabIndex]
    val customSyllables = remember(typeface) {
        typeface.glyphs.keys.filter { it.length > 1 && it !in defaultSyllables }.sorted()
    }
    val keys = remember(tab, customSyllables) {
        when (tab) {
            GlyphTab.Lower -> ('a'..'z').map { it.toString() }
            GlyphTab.Upper -> ('A'..'Z').map { it.toString() }
            GlyphTab.Digits -> ('0'..'9').map { it.toString() }
            GlyphTab.Accents -> accentChars
            GlyphTab.Syllables -> defaultSyllables + customSyllables
        }
    }

    var currentKey by remember(tab) { mutableStateOf(keys.first()) }
    var newSyllable by remember { mutableStateOf("") }
    var previewText by remember { mutableStateOf("Hello 2+2=4") }

    val strokes = remember { mutableStateListOf<GlyphStroke>() }
    val activeStroke = remember { mutableStateListOf<Pair<Float, Float>>() }

    // Load previously saved strokes whenever the user selects a glyph.
    LaunchedEffect(currentKey, typeface) {
        strokes.clear()
        activeStroke.clear()
        typeface.glyphs[currentKey]?.strokes?.let { strokes.addAll(it) }
    }

    val inkColor = colors.ink
    val guideLineColor = colors.line
    val xHeightColor = colors.grid

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = gutter, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Txt(tr("Personal typeface"), style = NotesType.pageTitle)
                Txt(
                    tr("{0} glyphs saved", typeface.glyphs.size),
                    style = NotesType.caption,
                    color = colors.ink3,
                )
            }
            if (typeface.glyphs.isNotEmpty()) {
                Button(tr("Clear all"), store::clearAll)
            }
        }

        // Category tabs (underline style matching TopBar/Contents).
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlyphTab.entries.forEachIndexed { idx, entry ->
                val active = idx == tabIndex
                Box(
                    Modifier.heightIn(min = 44.dp)
                        .clip(NotesShapes.chip)
                        .background(if (active) colors.panel else colors.surface)
                        .border(if (active) 1.5.dp else 1.dp, if (active) colors.ink2 else colors.line, NotesShapes.chip)
                        .clickable(role = Role.Tab) { tabIndex = idx }
                        .semantics { selected = active }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Txt(
                        if (entry == GlyphTab.Syllables) tr("Syllables") else entry.label,
                        style = if (active) NotesType.bodyStrong else NotesType.body,
                        color = if (active) colors.ink else colors.ink2,
                    )
                }
            }
        }

        if (tab == GlyphTab.Syllables) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(Modifier.weight(1f)) {
                    Field(tr("Add syllable"), newSyllable, "ing, sz, ch…") { newSyllable = it }
                }
                Button(tr("Add"), {
                    val clean = newSyllable.trim()
                    if (clean.isNotEmpty()) {
                        currentKey = clean
                        newSyllable = ""
                    }
                }, icon = R.drawable.ic_plus)
            }
        }

        // Interactive glyph drawing pad.
        Column(
            Modifier.fillMaxWidth()
                .clip(NotesShapes.card)
                .background(colors.surface)
                .border(1.dp, colors.line, NotesShapes.card)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Txt(tr("Draw “{0}”", currentKey), style = NotesType.bodyStrong)
                Txt(tr("Write along the baseline"), style = NotesType.caption, color = colors.ink3)
            }
            Box(
                Modifier.fillMaxWidth().height(220.dp)
                    .clip(NotesShapes.control)
                    .background(colors.paper)
                    .border(1.dp, colors.line, NotesShapes.control)
                    .clipToBounds()
                    .pointerInput(currentKey) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val nx = (start.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                val ny = (start.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                activeStroke.clear()
                                activeStroke.add(nx to ny)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val p = change.position
                                val nx = (p.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                val ny = (p.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                activeStroke.add(nx to ny)
                            },
                            onDragEnd = {
                                if (activeStroke.isNotEmpty()) {
                                    strokes.add(GlyphStroke(activeStroke.toList()))
                                    activeStroke.clear()
                                }
                            },
                            onDragCancel = { activeStroke.clear() },
                        )
                    },
            ) {
                // Faint template hint in the background.
                Txt(
                    currentKey,
                    Modifier.align(Alignment.Center),
                    style = NotesType.greeting.copy(
                        fontSize = NotesType.greeting.fontSize * 3f,
                        color = colors.line.copy(alpha = 0.55f),
                    ),
                )
                Canvas(Modifier.fillMaxSize()) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    // Cap height & descender.
                    drawLine(xHeightColor, Offset(0f, size.height * PersonalTypeface.CAP_HEIGHT_Y), Offset(size.width, size.height * PersonalTypeface.CAP_HEIGHT_Y), 1.5f, pathEffect = dash)
                    drawLine(xHeightColor, Offset(0f, size.height * PersonalTypeface.X_HEIGHT_Y), Offset(size.width, size.height * PersonalTypeface.X_HEIGHT_Y), 1.5f, pathEffect = dash)
                    drawLine(guideLineColor, Offset(0f, size.height * PersonalTypeface.BASELINE_Y), Offset(size.width, size.height * PersonalTypeface.BASELINE_Y), 2f)
                    drawLine(xHeightColor, Offset(0f, size.height * PersonalTypeface.DESCENDER_Y), Offset(size.width, size.height * PersonalTypeface.DESCENDER_Y), 1.5f, pathEffect = dash)

                    val pen = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    fun drawPts(pts: List<Pair<Float, Float>>) {
                        if (pts.isEmpty()) return
                        val path = Path().apply {
                            moveTo(pts[0].first * size.width, pts[0].second * size.height)
                            for (i in 1 until pts.size) lineTo(pts[i].first * size.width, pts[i].second * size.height)
                        }
                        drawPath(path, inkColor, style = pen)
                    }
                    for (s in strokes) drawPts(s.points)
                    drawPts(activeStroke)
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(tr("Undo"), { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }, icon = R.drawable.ic_undo_2)
                Button(tr("Clear"), { strokes.clear(); activeStroke.clear() })
                if (currentKey in typeface.glyphs) {
                    Button(tr("Delete"), { store.deleteGlyph(currentKey); strokes.clear() }, icon = R.drawable.ic_trash_2)
                }
                Box(Modifier.weight(1f))
                Button(
                    tr("Save & next"),
                    {
                        if (strokes.isNotEmpty()) {
                            store.saveGlyph(currentKey, strokes.toList())
                            val idx = keys.indexOf(currentKey)
                            if (idx >= 0 && idx < keys.lastIndex) currentKey = keys[idx + 1]
                        }
                    },
                    primary = true,
                )
            }
        }

        // Glyph selector grid.
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (k in keys) {
                val active = k == currentKey
                val saved = typeface.glyphs[k]
                Box(
                    Modifier.size(48.dp)
                        .clip(NotesShapes.button)
                        .background(if (active) colors.panel else colors.surface)
                        .border(if (active) 1.5.dp else 1.dp, if (active) colors.ink2 else colors.line, NotesShapes.button)
                        .clickable(role = Role.Button) { currentKey = k },
                    contentAlignment = Alignment.Center,
                ) {
                    if (saved != null) {
                        Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                            val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            for (gs in saved.strokes) {
                                if (gs.points.isEmpty()) continue
                                val path = Path().apply {
                                    moveTo(gs.points[0].first * size.width, gs.points[0].second * size.height)
                                    for (i in 1 until gs.points.size) lineTo(gs.points[i].first * size.width, gs.points[i].second * size.height)
                                }
                                drawPath(path, inkColor, style = stroke)
                            }
                        }
                        Box(
                            Modifier.align(Alignment.TopEnd).padding(4.dp).size(6.dp).background(colors.green, CircleShape),
                        )
                    } else {
                        Txt(k, style = NotesType.caption, color = colors.ink3)
                    }
                }
            }
        }

        // Live preview card.
        Column(
            Modifier.fillMaxWidth()
                .clip(NotesShapes.card)
                .background(colors.surface)
                .border(1.dp, colors.line, NotesShapes.card)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Txt(tr("Live preview"), style = NotesType.bodyStrong)
            Field(tr("Preview text"), previewText, "Hello 2+2=4") { previewText = it }
            Box(
                Modifier.fillMaxWidth().height(88.dp)
                    .clip(NotesShapes.control)
                    .background(colors.paper)
                    .border(1.dp, colors.line, NotesShapes.control)
                    .clipToBounds(),
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val base = size.height * 0.72f
                    drawLine(guideLineColor, Offset(0f, base), Offset(size.width, base), 1.5f)
                    val rendered = typeface.render(previewText, 24f, base, size.height * 0.65f)
                    val pen = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    for (pts in rendered) {
                        if (pts.isEmpty()) continue
                        val path = Path().apply {
                            moveTo(pts[0].first, pts[0].second)
                            for (i in 1 until pts.size) lineTo(pts[i].first, pts[i].second)
                        }
                        drawPath(path, inkColor, style = pen)
                    }
                }
            }
        }
    }
}
