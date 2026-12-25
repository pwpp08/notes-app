package io.github.pwpp08.notes.reading

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.pwpp08.notes.data.DocType
import io.github.pwpp08.notes.data.Page
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.gutter
import io.github.pwpp08.notes.ui.page.PageEditor
import io.github.pwpp08.notes.ui.page.PageView
import io.github.pwpp08.notes.ui.page.SHEET_WIDTH
import io.github.pwpp08.notes.ui.page.Tools
import io.github.pwpp08.notes.ui.page.paperOf
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Everyday words with letters that are easily taken for one another. */
private val sentences = mapOf(
    Language.English to listOf(
        "The current in a closed loop is zero",
        "Give two examples from the third lecture",
        "Water boils at a lower temperature on a mountain",
        "Every matrix has a unique reduced form",
        "Remember to ask about the exam on Friday",
    ),
    Language.Hungarian to listOf(
        "A zárt hurokban az áram összege nulla",
        "Írj két példát a harmadik előadásból",
        "A víz alacsonyabb hőmérsékleten forr a hegyen",
        "Minden függvény ábráját külön lapra rajzold",
        "Ne felejts el a pénteki vizsgáról érdeklődni",
    ),
)

private const val PAD = 230f

/** Shows sentences to copy by hand and tells how many of the words are read right. */
@Composable
fun WritingTest(readings: Readings, fingerWrites: Boolean, onDone: () -> Unit) {
    var language by remember { mutableStateOf(Language.default) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = gutter),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Txt(
            tr("Copy each sentence the way you normally write. This shows how well your handwriting is read, and search learns which of your letters get mixed up. Your writing stays on this device."),
            Modifier.padding(top = 24.dp).widthIn(max = 720.dp), color = colors.ink2, maxLines = 8,
        )
        Box(Modifier.widthIn(max = 360.dp)) { Choices(Language.entries, language, { language = it }) { Txt(it.label) } }
        key(language) { Sentences(language, readings, fingerWrites, onDone) }
    }
}

@Composable
private fun Sentences(language: Language, readings: Readings, fingerWrites: Boolean, onDone: () -> Unit) {
    val states by readings.languages.collectAsState()
    var asked by remember { mutableIntStateOf(0) }
    LaunchedEffect(asked) { readings.want(language) }
    when (states[language]) {
        Getting.Ready -> Unit
        Getting.Failed -> {
            Txt(tr("{0} could not be downloaded. It is needed once, about 20 MB.", language.label), color = colors.ink2, maxLines = 2)
            return Button(tr("Try again"), { asked++ })
        }
        else -> return Txt(tr("Downloading {0}, about 20 MB\u2026", language.label), color = colors.ink2)
    }

    val all = sentences.getValue(language)
    var at by remember { mutableIntStateOf(0) }
    var scores by remember { mutableStateOf(emptyList<Score>()) }
    var tries by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    if (at == all.size) return Result(scores, onAgain = { at = 0; scores = emptyList() }, onDone)

    Txt(tr("{0} of {1}", at + 1, all.size), style = NotesType.caption, color = colors.ink3)
    Txt(all[at], style = NotesType.greeting, maxLines = 3)
    key(at, tries) {
        val context = LocalContext.current
        val ink = colors.pageInk.toArgb()
        val look = colors
        val paper = remember(look) { paperOf(look, DocType.Notebook) }
        val pad = remember {
            // A page that is kept nowhere, with a pen of its own.
            val page = Page("test", "test", 0, 0, paper = Paper.Lines, width = SHEET_WIDTH, height = PAD)
            val editor = PageEditor(listOf(page), emptyList(), emptyList(), ink) {}
            val tools = Tools(context.getSharedPreferences("handwriting-test", Context.MODE_PRIVATE)).apply { letFingerWrite(fingerWrites) }
            PageView(context, editor, tools, DocType.Notebook).apply { grows = false }
        }
        AndroidView(
            factory = { pad },
            Modifier.fillMaxWidth().height(320.dp).clip(NotesShapes.panel).border(1.dp, colors.line, NotesShapes.panel).background(colors.desk),
        ) {
            it.inkColor = ink
            it.colors = paper
            it.editor.setInk(ink)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(tr("Start over"), { if (!busy) tries++ })
            Button(if (at == all.lastIndex) tr("Finish") else tr("Next sentence"), {
                pad.finishWriting()
                val rows = pad.editor.marks.map { it.row }
                if (busy) return@Button
                if (rows.isEmpty()) {
                    trouble = tr("Write the sentence on the lines first.")
                    return@Button
                }
                busy = true
                trouble = null
                scope.launch {
                    try {
                        scores = scores + readings.test(all[at], language, rows)
                        at++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        trouble = tr("That could not be read. Try once more.")
                    } finally {
                        busy = false
                    }
                }
            }, primary = true)
            trouble?.let { Txt(it, color = colors.ink2) }
        }
    }
}

@Composable
private fun Result(scores: List<Score>, onAgain: () -> Unit, onDone: () -> Unit) {
    val words = scores.sumOf { it.words.size }
    Txt(tr("Search finds {0} of your {1} words", scores.sumOf { it.findable }, words), style = NotesType.greeting, maxLines = 2)
    Txt(tr("{0} were read letter for letter, accents included.", scores.sumOf { it.exact }), color = colors.ink2, maxLines = 2)
    val wrong = scores.flatMap { it.words }.filter { !it.exact }
    if (wrong.isNotEmpty()) Column(
        Modifier.widthIn(max = 560.dp).fillMaxWidth().border(1.dp, colors.line, NotesShapes.panel).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Txt(tr("Read differently"), style = NotesType.caption, color = colors.ink3)
        for (word in wrong) Row {
            Txt(word.meant, Modifier.weight(1f))
            Txt(word.read ?: tr("Not read"), Modifier.weight(1f), color = colors.ink2)
            Txt(if (word.findable) tr("Still found") else "", Modifier.weight(1f), color = colors.ink3)
        }
    }
    Row(Modifier.padding(bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(tr("Again"), onAgain)
        Button(tr("Done"), onDone, primary = true)
    }
}
