package io.github.pwpp08.notes.ui.widgets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.DocWidgets
import io.github.pwpp08.notes.data.Todo
import io.github.pwpp08.notes.data.WidgetRow
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.IconButton
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import kotlinx.coroutines.delay

private val lengths = listOf(15, 25, 50)

@Composable
fun TimerWidget(widgets: DocWidgets, row: WidgetRow) = BoxWithConstraints(Modifier.fillMaxSize()) {
    // On a phone it is large enough for everything to have a name.
    TimerFace(widgets, row, phone = LocalRoom.current.phone && maxWidth >= 270.dp && maxHeight >= 330.dp)
}

@Composable
private fun TimerFace(widgets: DocWidgets, row: WidgetRow, phone: Boolean) = Column(
    Modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    var now by remember { mutableLongStateOf(widgets.now()) }
    LaunchedEffect(row.startedAt) {
        now = widgets.now()
        while (row.startedAt != null) {
            delay(200)
            now = widgets.now()
        }
    }
    val timer = Pomodoro(row)
    val left = timer.left(now)
    val color = if (timer.resting) colors.green else row.color.color()
    val soft = if (timer.resting) colors.greenSoft else row.color.soft()
    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(minOf(maxWidth, maxHeight, 320.dp).let { if (phone) minOf(it, maxWidth * .72f) else it }).clip(CircleShape)
                .clickable(role = Role.Button) { widgets.now().let { at -> widgets.change(row.id) { Pomodoro(it).toggled(at) } } }
                .semantics { contentDescription = if (timer.running) tr("Pause timer") else tr("Start timer") },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                val line = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(soft, size.minDimension / 2, style = line)
                drawArc(color, -90f, 360f * left / timer.length, false, Offset.Zero, Size(size.width, size.height), style = line)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(if (timer.running) R.drawable.ic_pause else R.drawable.ic_play, tint = color)
                Txt(Pomodoro.clock(left), style = NotesType.pageTitle)
                Txt(timer.label, style = NotesType.caption, color = colors.ink3)
            }
        }
    }
    if (phone) {
        val next = lengths[(lengths.indexOf(timer.minutes) + 1) % lengths.size]
        Row(Modifier.padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Fact(tr("focus"), R.drawable.ic_lightbulb, tr("{0}m", timer.minutes), tr("Focus for {0} minutes instead", next), Modifier.weight(1f)) { widgets.change(row.id) { Pomodoro(it).lasting(next) } }
            Fact(tr("break"), R.drawable.ic_skip_forward, tr("{0}m", 5), tr("Skip to the next turn"), Modifier.weight(1f)) { widgets.change(row.id) { Pomodoro(it).next() } }
            Fact("round", R.drawable.ic_rotate_ccw, "${timer.round}/4", tr("Start this turn again"), Modifier.weight(1f)) { widgets.change(row.id) { Pomodoro(it).reset() } }
        }
        Box(
            Modifier.padding(6.dp).padding(top = 6.dp).fillMaxWidth().height(48.dp).clip(NotesShapes.control).background(color)
                .clickable(role = Role.Button) { widgets.now().let { at -> widgets.change(row.id) { Pomodoro(it).toggled(at) } } },
            contentAlignment = Alignment.Center,
        ) { Txt(if (timer.running) tr("Pause") else tr("Start"), style = NotesType.cardTitle, color = Color.White) }
    } else Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(R.drawable.ic_rotate_ccw, tr("Start this turn again"), { widgets.change(row.id) { Pomodoro(it).reset() } }, iconSize = 18.dp)
        val next = lengths[(lengths.indexOf(timer.minutes) + 1) % lengths.size]
        Box(
            Modifier.size(72.dp, 48.dp).clip(NotesShapes.button)
                .clickable(role = Role.Button) { widgets.change(row.id) { Pomodoro(it).lasting(next) } }
                .semantics { contentDescription = tr("Focus for {0} minutes instead", next) },
            contentAlignment = Alignment.Center,
        ) { Txt(tr("{0} min", timer.minutes), style = NotesType.caption) }
        IconButton(R.drawable.ic_skip_forward, tr("Skip to the next turn"), { widgets.change(row.id) { Pomodoro(it).next() } }, iconSize = 18.dp)
    }
}

/** A number of the timer on a phone, and what a tap on it does. */
@Composable
private fun Fact(name: String, icon: Int, value: String, action: String, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.clip(NotesShapes.control).border(1.dp, colors.line, NotesShapes.control)
        .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = action }.padding(8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, size = 14.dp)
        Txt(name, style = NotesType.caption)
    }
    Box(Modifier.fillMaxWidth().background(colors.panel, CircleShape).padding(vertical = 4.dp), contentAlignment = Alignment.Center) { Txt(value, style = NotesType.bodyStrong) }
}

@Composable
fun TodoWidget(widgets: DocWidgets, row: WidgetRow) = Box(Modifier.fillMaxSize()) {
    val todos = widgets.todosOf(row.id)
    var fresh by remember { mutableStateOf<String?>(null) }
    val list = rememberLazyListState()
    fun add() {
        fresh = widgets.addTodo(row.id).id
    }
    LaunchedEffect(fresh) {
        val at = widgets.todosOf(row.id).indexOfFirst { it.id == fresh }
        if (at >= 0) list.animateScrollToItem(at)
    }
    if (todos.isEmpty()) Txt(
        tr("Nothing to do yet. Tap + to add something."),
        Modifier.align(Alignment.Center).padding(24.dp), NotesType.caption, colors.ink3, maxLines = 3,
    )
    LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = 60.dp)) {
        items(todos, key = { it.id }) { todo ->
            TodoLine(widgets, row, todo, todo.id == fresh, onNext = ::add) { if (fresh == todo.id) fresh = null }
        }
    }
    Box(
        // Clear of the corner that changes the size.
        Modifier.align(Alignment.BottomEnd).padding(end = 34.dp, bottom = 6.dp).size(48.dp).shadow(4.dp, NotesShapes.control)
            .background(row.color.color()).clickable(role = Role.Button, onClick = ::add)
            .semantics { contentDescription = tr("Add to-do") },
        contentAlignment = Alignment.Center,
    ) { Icon(R.drawable.ic_plus, tint = Color.White) }
}

@Composable
private fun TodoLine(widgets: DocWidgets, row: WidgetRow, todo: Todo, fresh: Boolean, onNext: () -> Unit, onFocused: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val focus = remember { FocusRequester() }
    var typing by remember { mutableStateOf(false) }
    LaunchedEffect(fresh) {
        if (fresh) {
            focus.requestFocus()
            onFocused()
        }
    }
    val name = todo.text.ifBlank { "to-do" }
    Box(
        Modifier.size(44.dp, 48.dp).clip(NotesShapes.button)
            .clickable(role = Role.Checkbox) { widgets.change(todo) { it.copy(done = !todo.done) } }
            .semantics {
                contentDescription = if (todo.done) tr("Not done: {0}", name) else tr("Done: {0}", name)
                selected = todo.done
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(20.dp).background(if (todo.done) row.color.color() else colors.surface, NotesShapes.key)
                .border(1.5.dp, row.color.color(), NotesShapes.key),
            contentAlignment = Alignment.Center,
        ) { if (todo.done) Icon(R.drawable.ic_check, tint = Color.White, size = 14.dp) }
    }
    BasicTextField(
        todo.text, { new -> widgets.change(todo) { it.copy(text = new.replace('\n', ' ')) } },
        Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = tr("To-do") }.onFocusChanged {
            // A line that was left empty was not meant.
            if (typing && !it.isFocused && widgets.todos.any { t -> t.id == todo.id && t.text.isBlank() }) widgets.remove(todo)
            typing = it.isFocused
        },
        textStyle = NotesType.body.copy(
            color = if (todo.done) colors.ink3 else colors.ink,
            textDecoration = if (todo.done) TextDecoration.LineThrough else null,
        ),
        cursorBrush = SolidColor(colors.blue),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { if (todo.text.isNotBlank()) onNext() }),
    )
    IconButton(R.drawable.ic_x, tr("Delete {0}", name), { widgets.remove(todo) }, tint = colors.ink3, iconSize = 16.dp)
}

private val scientific = listOf(listOf("sin", "cos", "tan", "^"), listOf("ln", "log", "√", "x²"), listOf("π", "e", "1/x", "x!"))
private val plain = listOf(
    listOf("AC", "±", "%", "÷"), listOf("7", "8", "9", "×"), listOf("4", "5", "6", "−"),
    listOf("1", "2", "3", "+"), listOf(".", "0", "⌫", "="),
)
private val spoken get() = mapOf(
    "^" to tr("to the power of"), "√" to tr("square root"), "x²" to tr("squared"), "1/x" to tr("one over"), "x!" to tr("factorial"),
    "AC" to tr("Clear"), "±" to tr("plus or minus"), "%" to tr("percent"), "÷" to tr("divided by"), "×" to tr("times"), "−" to tr("minus"),
    "+" to tr("plus"), "=" to tr("equals"), "⌫" to tr("Delete last digit"), "." to tr("point"), "π" to tr("pi"),
)

@Composable
fun CalculatorWidget(calculator: Calculator, row: WidgetRow) = Column(
    Modifier.fillMaxSize().padding(start = 4.dp, top = 4.dp, end = 4.dp, bottom = 18.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    val more = row.scientific != false
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (more) Box(
            Modifier.size(48.dp).clip(NotesShapes.button)
                .clickable(role = Role.Button) { calculator.degrees = !calculator.degrees }
                .semantics { contentDescription = if (calculator.degrees) tr("Angles in degrees") else tr("Angles in radians") },
            contentAlignment = Alignment.Center,
        ) { Txt(if (calculator.degrees) "deg" else "rad", style = NotesType.caption, color = colors.ink3) }
        val long = calculator.display.length > 11
        Txt(
            if (calculator.display == Calculator.ERROR) tr("Error") else calculator.display,
            Modifier.weight(1f).padding(horizontal = 8.dp).semantics { contentDescription = tr("Result {0}", calculator.display) },
            (if (long) NotesType.brand else NotesType.pageTitle).copy(textAlign = TextAlign.End),
        )
    }
    for (keys in if (more) scientific + plain else plain) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (key in keys) {
            val operator = key in listOf("÷", "×", "−", "+", "=")
            val held = calculator.waiting?.toString() == key
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(NotesShapes.button).background(
                    when {
                        operator -> row.color.color()
                        keys in scientific -> row.color.soft()
                        key in listOf("AC", "±", "%", "⌫") -> colors.key
                        else -> colors.surface
                    },
                ).then(if (held) Modifier.border(2.dp, colors.ink, NotesShapes.button) else Modifier)
                    .clickable(role = Role.Button) { calculator.press(key) }
                    .semantics { contentDescription = spoken[key] ?: key },
                contentAlignment = Alignment.Center,
            ) {
                when (key) {
                    "⌫" -> Icon(R.drawable.ic_delete)
                    "^" -> Txt("xʸ")
                    else -> Txt(key, style = NotesType.bodyStrong, color = if (operator) Color.White else colors.ink)
                }
            }
        }
    }
}
