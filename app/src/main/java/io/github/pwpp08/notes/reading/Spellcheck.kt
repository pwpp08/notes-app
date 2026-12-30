package io.github.pwpp08.notes.reading

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.data.Doc
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Bounds
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.tray
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlin.math.abs

/** On-device spelling checker for recognized handwritten words. */
object InkSpellcheck {
    private val dictionary: Set<String> = setOf(
        // Common study & academic words
        "about", "above", "absorbs", "acid", "across", "action", "active", "after", "again", "against",
        "algebra", "allow", "almost", "along", "already", "also", "always", "among", "amount", "angle",
        "animal", "anode", "answer", "area", "around", "atom", "atoms", "atomic", "average", "axis",
        "back", "base", "basic", "battery", "because", "become", "before", "begin", "below", "between",
        "biology", "blood", "body", "bond", "bonds", "bone", "bones", "brain", "build", "calc",
        "calculus", "carbon", "cathode", "cause", "cell", "cells", "center", "change", "charge", "charged",
        "chart", "check", "chemical", "chemistry", "circle", "circuit", "class", "clear", "close", "color",
        "column", "common", "compare", "complex", "compound", "concept", "conclusion", "constant", "contain",
        "content", "control", "convert", "copy", "core", "correct", "could", "count", "course", "create",
        "current", "curve", "cycle", "data", "define", "degree", "density", "depends", "derivative", "describe",
        "design", "detail", "diagram", "different", "direct", "distance", "divide", "domain", "down", "draw",
        "during", "each", "early", "earth", "effect", "electron", "electrons", "element", "elements", "energy",
        "equal", "equals", "equation", "equations", "error", "every", "example", "exist", "explain", "factor",
        "fast", "field", "figure", "final", "find", "first", "flow", "fluid", "focus", "follow",
        "force", "forces", "form", "formula", "found", "fraction", "frequency", "from", "function", "functions",
        "gains", "gas", "gene", "genes", "general", "given", "gland", "glands", "glucose", "graph",
        "gravity", "great", "group", "grow", "growth", "hand", "have", "head", "heart", "heat",
        "height", "help", "here", "high", "history", "hold", "home", "hormone", "hormones", "hour",
        "human", "hydrogen", "idea", "image", "important", "include", "increase", "index", "input", "inside",
        "integral", "into", "ionic", "ions", "issue", "item", "keep", "kind", "kinetic", "know",
        "label", "large", "last", "later", "layer", "lead", "learn", "least", "left", "length",
        "less", "level", "life", "light", "like", "limit", "limits", "line", "linear", "lines",
        "liquid", "list", "little", "live", "local", "long", "look", "lungs", "made", "main",
        "make", "many", "mass", "match", "math", "matrix", "matter", "mean", "means", "measure",
        "medium", "membrane", "memory", "metal", "method", "might", "mind", "minus", "model", "modern",
        "mole", "molecule", "molecules", "moment", "more", "most", "motion", "move", "much", "muscle",
        "muscles", "must", "name", "nature", "near", "need", "negative", "nerve", "nerves", "network",
        "neuron", "neurons", "neutral", "neutron", "neutrons", "never", "next", "nitrogen", "node", "normal",
        "note", "notes", "notice", "nucleus", "number", "numbers", "object", "often", "only", "open",
        "order", "organ", "organs", "other", "output", "outside", "over", "oxide", "oxygen", "page",
        "pair", "paper", "part", "particle", "parts", "pass", "past", "path", "pattern", "people",
        "percent", "period", "phase", "physics", "place", "plan", "plane", "plant", "plants", "plasma",
        "play", "plus", "point", "points", "polar", "positive", "possible", "potential", "power", "practice",
        "pressure", "primary", "problem", "process", "product", "project", "proof", "property", "protein", "proteins",
        "proton", "protons", "public", "pull", "pulse", "pure", "push", "question", "quick", "range",
        "rate", "ratio", "react", "reaction", "reactions", "read", "real", "reason", "receive", "record",
        "reduce", "region", "related", "release", "releases", "remove", "repeat", "report", "require", "research",
        "reset", "resist", "resistance", "result", "results", "return", "review", "right", "rise", "root",
        "roots", "rule", "rules", "salt", "same", "sample", "save", "scale", "school", "science",
        "score", "screen", "search", "second", "section", "select", "self", "send", "sense", "separate",
        "series", "shape", "share", "sheet", "shift", "short", "should", "show", "side", "sign",
        "signal", "similar", "simple", "since", "single", "site", "size", "skin", "slope", "slow",
        "small", "smart", "smooth", "social", "solid", "solution", "solve", "some", "sound", "source",
        "space", "speed", "spin", "split", "square", "stage", "stand", "standard", "start", "state",
        "static", "step", "steps", "still", "stock", "stop", "store", "story", "straight", "stream",
        "strength", "stress", "stroke", "strong", "structure", "study", "style", "subject", "substance", "such",
        "sugar", "supply", "support", "sure", "surface", "switch", "symbol", "system", "table", "take",
        "tangent", "target", "task", "teach", "team", "temp", "temperature", "term", "terms", "test",
        "text", "than", "that", "their", "them", "then", "theory", "there", "therefore", "these",
        "they", "thing", "think", "third", "this", "those", "three", "through", "time", "tissue",
        "tissues", "together", "tool", "tools", "total", "touch", "track", "transfer", "transform", "tree",
        "true", "turn", "type", "under", "unit", "units", "until", "upon", "used", "using",
        "value", "values", "variable", "vector", "vectors", "velocity", "version", "very", "view", "volt",
        "voltage", "volume", "wait", "walk", "wall", "want", "warm", "water", "wave", "waves",
        "weak", "weight", "well", "were", "what", "when", "where", "which", "while", "white",
        "whole", "width", "will", "with", "within", "without", "word", "words", "work", "world",
        "would", "write", "writing", "written", "wrong", "year", "your", "zero", "zone",
    )

    fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(cur, 0, prev, 0, prev.size)
        }
        return prev[b.length]
    }

    /** Returns up to 3 spelling suggestions if [word] looks misspelled, or empty if valid/skipped. */
    fun suggest(word: String, extraWords: Set<String> = emptySet(), ignored: Set<String> = emptySet()): List<String> {
        val clean = word.trim { !it.isLetter() }
        if (clean.length < 4) return emptyList()
        if (clean.any { !it.isLetter() }) return emptyList()
        if (clean.all { it.isUpperCase() }) return emptyList()
        val lower = clean.lowercase()
        if (lower in dictionary || lower in extraWords || lower in ignored) return emptyList()
        val cap = clean.first().isUpperCase()
        val candidates = dictionary.mapNotNull { entry ->
            if (abs(entry.length - lower.length) > 2) return@mapNotNull null
            val d = editDistance(lower, entry)
            if (d in 1..2) entry to d else null
        }.sortedWith(compareBy({ it.second }, { abs(it.first.length - lower.length) }, { it.first }))
            .take(3)
            .map { (w, _) -> if (cap) w.replaceFirstChar { it.uppercase() } else w }
        return candidates
    }
}

private data class MisspelledWord(
    val key: String,
    val raw: String,
    val suggestions: List<String>,
    val box: Bounds,
    val pageId: String,
    val strokes: Set<String>,
)

/** Red dotted underlines under misspelled handwritten words with a compact fix/ignore popover. */
@Composable
fun SpellcheckLayer(doc: Doc, editor: PageEditor, view: PageView) {
    val readings = LocalReadings.current ?: return
    val changes = readings.changes(doc.id)
    var ignored by remember(doc.id) { mutableStateOf(emptySet<String>()) }
    var activeKey by remember(doc.id) { mutableStateOf<String?>(null) }
    var expanded by remember(activeKey) { mutableStateOf(false) }

    val flagged by produceState(emptyList<MisspelledWord>(), changes, editor, ignored) {
        val pages = readings.textOf(doc.id)
        val out = ArrayList<MisspelledWord>()
        for (page in pages) {
            val leaf = editor.leaf(page.pageId) ?: continue
            for (line in page.lines) {
                for (word in line.words) {
                    val suggestions = InkSpellcheck.suggest(word.text, ignored = ignored)
                    if (suggestions.isEmpty()) continue
                    val box = word.box.run { Bounds(left + leaf.left, top + leaf.top, right + leaf.left, bottom + leaf.top) }
                    val key = "${page.pageId}:${word.text}:${box.left.toInt()}:${box.top.toInt()}"
                    out += MisspelledWord(key, word.text, suggestions, box, page.pageId, word.strokes.toSet())
                }
            }
        }
        value = out
    }

    if (flagged.isEmpty() || view.busy) return
    val v = view.viewport
    val red = colors.red
    val density = LocalDensity.current
    val dash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }

    for (item in flagged) {
        val s = v.toScreen(item.box)
        val wDp = with(density) { (s.right - s.left).coerceAtLeast(24f).toDp() }
        val open = activeKey == item.key
        Box(
            Modifier.layout { measurable, limits ->
                val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                layout(0, 0) { placed.place(s.left.toInt(), (s.bottom - 2f).toInt()) }
            }.width(wDp).heightIn(min = 20.dp)
                .clickable(role = Role.Button) { activeKey = if (open) null else item.key }
                .semantics { contentDescription = tr("Spelling: {0}", item.raw) },
        ) {
            Canvas(Modifier.width(wDp).height(4.dp).align(Alignment.TopStart)) {
                drawLine(red, Offset(0f, 2f), Offset(size.width, 2f), strokeWidth = 2.5f, pathEffect = dash)
            }
        }
        AnimatedVisibility(
            open,
            Modifier.layout { measurable, limits ->
                val placed = measurable.measure(limits.copy(minWidth = 0, minHeight = 0))
                layout(0, 0) { placed.place(s.left.toInt(), (s.top - placed.height - 10f).coerceAtLeast(8f).toInt()) }
            },
        ) {
            val leaf = editor.leaf(item.pageId)
            val color = editor.marks.firstOrNull { it.row.id in item.strokes }?.row?.color ?: android.graphics.Color.BLACK
            val size = (item.box.tall.coerceAtLeast(16f) * 1.15f).coerceIn(22f, 96f)
            Column(
                Modifier.tray().clip(NotesShapes.control).background(colors.surface).border(1.dp, colors.line, NotesShapes.control),
            ) {
                Row(
                    Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val primary = item.suggestions.first()
                    Box(
                        Modifier.heightIn(min = 40.dp).clip(NotesShapes.button)
                            .clickable(role = Role.Button) {
                                if (leaf != null) {
                                    writeInHandOrTyped(
                                        view.context, editor, leaf, primary,
                                        item.box.left, item.box.bottom - item.box.tall * 0.12f,
                                        size, color, replaceStrokeIds = item.strokes,
                                    )
                                }
                                activeKey = null
                            }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Txt(primary, style = NotesType.bodyStrong, color = colors.ink) }
                    Box(Modifier.width(1.dp).height(20.dp).background(colors.line))
                    Box(
                        Modifier.heightIn(min = 40.dp).clip(NotesShapes.button)
                            .clickable(role = Role.Button) {
                                ignored = ignored + item.raw.trim { !it.isLetter() }.lowercase()
                                activeKey = null
                            }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Txt(tr("Ignore"), style = NotesType.caption, color = colors.ink2) }
                    if (item.suggestions.size > 1) {
                        Box(Modifier.width(1.dp).height(20.dp).background(colors.line))
                        Box(
                            Modifier.heightIn(min = 40.dp).clip(NotesShapes.button)
                                .clickable(role = Role.Button) { expanded = !expanded }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) { Txt(tr("More\u2026"), style = NotesType.caption, color = colors.ink3) }
                    }
                }
                if (expanded && item.suggestions.size > 1) {
                    Row(
                        Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (alt in item.suggestions.drop(1)) {
                            Box(
                                Modifier.heightIn(min = 36.dp).clip(NotesShapes.chip)
                                    .background(colors.panel)
                                    .border(1.dp, colors.line, NotesShapes.chip)
                                    .clickable(role = Role.Button) {
                                        if (leaf != null) {
                                            writeInHandOrTyped(
                                                view.context, editor, leaf, alt,
                                                item.box.left, item.box.bottom - item.box.tall * 0.12f,
                                                size, color, replaceStrokeIds = item.strokes,
                                            )
                                        }
                                        activeKey = null
                                    }.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) { Txt(alt, style = NotesType.caption, color = colors.ink) }
                        }
                    }
                }
            }
        }
    }
}
