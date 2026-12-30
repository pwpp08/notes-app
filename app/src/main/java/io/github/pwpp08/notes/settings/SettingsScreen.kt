package io.github.pwpp08.notes.settings

import android.os.Build
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.Library
import io.github.pwpp08.notes.data.Paper
import io.github.pwpp08.notes.data.ThemeChoice
import io.github.pwpp08.notes.ui.Button
import io.github.pwpp08.notes.ui.Choices
import io.github.pwpp08.notes.ui.Field
import io.github.pwpp08.notes.ui.Gap
import io.github.pwpp08.notes.ui.Icon
import io.github.pwpp08.notes.ui.LocalRoom
import io.github.pwpp08.notes.ui.Slider
import io.github.pwpp08.notes.ui.Toggle
import io.github.pwpp08.notes.ui.Txt
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.page.Edge
import io.github.pwpp08.notes.ui.page.PenButtonList
import io.github.pwpp08.notes.ui.page.Tools
import io.github.pwpp08.notes.ui.theme.LocalNotesColors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.ui.theme.darkColors
import io.github.pwpp08.notes.ui.theme.onWhitePaper
import io.github.pwpp08.notes.words.Speech
import io.github.pwpp08.notes.words.tr

/** Everything that can be chosen once for the whole app. Each choice works at once. */
@Composable
fun SettingsScreen(
    library: Library,
    tools: Tools,
    onYou: (String, ThemeChoice) -> Unit,
    onAccount: () -> Unit,
    onBackup: (() -> Unit)?,
    onWritingTest: (() -> Unit)? = null,
    onTypefaceStudio: (() -> Unit)? = null,
    onPrivacy: () -> Unit = {},
    onCrash: (() -> Unit)? = null,
    version: String? = null,
    onUpdate: () -> Unit = {},
    /** Whether the tutor and transcribing use the person's own Gemini key. */
    ownKey: Boolean = false,
    onOwnKey: () -> Unit = {},
    onNvidia: () -> Unit = {},
) = Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
    val settings = tools.choices
    Column(
        Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = if (LocalRoom.current.phone) 16.dp else 24.dp).padding(top = 24.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Group(tr("You")) {
            var name by rememberSaveable { mutableStateOf(library.userName) }
            Field(tr("Your name"), name, tr("Shown in the greeting")) {
                name = it
                onYou(it, library.theme)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(tr("Account"), onAccount)
                if (onBackup != null) Button(tr("Backup and sync"), onBackup)
            }
        }
        Group(tr("Look#section")) {
            Pick(tr("Theme"), ThemeChoice.entries, library.theme, { it.label }) { onYou(library.userName, it) }
            Label(tr("How dark the dark theme is"))
            Slider(tr("How dark the dark theme is"), settings.darkness) {
                // The design's own dark theme is easy to find again.
                settings.darkness = if (it in 0.46f..0.54f) 0.5f else it
            }
            Row {
                Txt(tr("Soft gray"), Modifier.weight(1f), NotesType.caption, colors.ink3)
                Txt(tr("Pure black"), style = NotesType.caption, color = colors.ink3)
            }
            Preview(settings)
            Toggle(tr("White paper in the dark theme"), settings.whitePaper, tr("Pages stay white with dark ink")) { settings.whitePaper = it }
            Label(tr("App icon"))
            val context = LocalContext.current
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (icon in AppIcon.entries) {
                    val chosen = settings.appIcon == icon
                    Row(
                        Modifier.weight(1f).heightIn(min = 56.dp).clip(NotesShapes.button)
                            .background(if (chosen) colors.panel else colors.surface)
                            .border(if (chosen) 1.5.dp else 1.dp, if (chosen) colors.ink2 else colors.line, NotesShapes.button)
                            .clickable(role = Role.RadioButton) {
                                settings.appIcon = icon
                                applyAppIcon(context, icon)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            painterResource(if (icon == AppIcon.Default) R.drawable.ic_launcher_art else R.drawable.ic_launcher_alt_preview),
                            contentDescription = null,
                            modifier = Modifier.size(36.dp).clip(NotesShapes.button),
                        )
                        Gap(width = 10.dp)
                        Txt(icon.label)
                    }
                }
            }
            Label(tr("Language"))
            for (some in (listOf(null) + Speech.entries).chunked(if (LocalRoom.current.phone) 2 else 3)) {
                Choices(some, Speech.of(settings.language), { settings.language = it?.tag.orEmpty() }) { Txt(it?.itself ?: tr("Like the device")) }
            }
        }
        // Nothing is written on a phone.
        if (!LocalRoom.current.viewer) {
            Group(tr("Pen and gestures")) {
                Toggle(tr("Scribble to delete"), settings.scribbleDeletes, tr("Scribble over a word, line or shape with the pen to remove it")) { settings.scribbleDeletes = it }
                Toggle(tr("Solve written sums"), settings.solvesSums, tr("Write a sum that ends in = to see the answer behind it. Tap the answer to keep it")) { settings.solvesSums = it }
                Toggle(tr("Auto-refine handwriting"), settings.autoRefineInk, tr("Gently smooths handwritten strokes on device as you write")) { settings.autoRefineInk = it }
                Toggle(tr("Check handwriting spelling"), settings.spellcheckInk, tr("Underlines misspelled handwritten words and rewrites fixes in your handwriting")) { settings.spellcheckInk = it }
                Toggle(tr("Autocomplete sentences"), settings.autocompleteInk, tr("Suggests word completions from your notes and writes them in your handwriting")) { settings.autocompleteInk = it }
                Toggle(tr("Hold for a clean shape"), settings.holdShapes, tr("Keep the pen still after drawing a circle, a line or a rectangle")) { settings.holdShapes = it }
                Toggle(tr("Write with a finger"), tools.fingerWrites, tr("Off, a finger moves the page"), tools::letFingerWrite)
                Toggle(tr("Lock zoom"), settings.zoomLocked, tr("Prevents pinches from changing the zoom level")) { settings.zoomLocked = it }
                Toggle(tr("Pan with two fingers only"), settings.twoFingerPanOnly, tr("One finger will not scroll the page")) { settings.twoFingerPanOnly = it }
                Pick(tr("Tap with two fingers"), TwoFingerTap.entries, settings.twoFingerTap, { it.label }) {
                    settings.twoFingerTap = it
                    settings.twoFingersUndo = it == TwoFingerTap.Undo
                }
                Toggle(tr("Tap with three fingers to redo"), settings.threeFingersRedo) { settings.threeFingersRedo = it }
                PenButtonList(
                    tr("While the button on the pen is held"), PenButton.entries, settings.penButton, tools,
                    tr("Any document can have its own: open it and tap Paper on the toolbar."),
                ) { settings.penButton = it }
                PenButtonList(
                    tr("When the button is pressed twice"), PenButton.entries - PenButton.Move, settings.penButtonTwice, tools,
                    if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) {
                        tr("Hold the pen just above the page and press twice. Do it again to go back to what you had. If Samsung's menu opens instead, " +
                            "turn this off on the tablet: Settings > Advanced features > S Pen > Air command > Open Air command with Pen button.")
                    } else {
                        tr("Hold the pen just above the page and press twice. Do it again to go back to what you had.")
                    },
                ) { settings.penButtonTwice = it }
                Toggle(
                    tr("Pen button flick-up wheel"),
                    settings.penFlickWheel,
                    tr("Hold the pen button and flick up on the page to open a quick tool wheel"),
                ) { settings.penFlickWheel = it }
                if (settings.penFlickWheel) {
                    val chosen = settings.wheelTools
                    Txt(
                        tr("Wheel tools ({0}–{1})", ToolWheelSlots.MIN, ToolWheelSlots.MAX),
                        style = NotesType.caption,
                        color = colors.ink3,
                    )
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (tool in WheelTool.entries) {
                            val on = tool in chosen.slots
                            Box(
                                Modifier.heightIn(min = 44.dp)
                                    .clip(NotesShapes.chip)
                                    .background(if (on) colors.panel else colors.surface)
                                    .border(if (on) 1.5.dp else 1.dp, if (on) colors.ink2 else colors.line, NotesShapes.chip)
                                    .clickable(role = Role.Checkbox) { settings.wheelTools = chosen.toggle(tool) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Txt(tool.label, style = NotesType.caption, color = if (on) colors.ink else colors.ink2)
                            }
                        }
                    }
                }
                Pick(tr("Pressing harder makes new lines thicker"), Pressure.entries, settings.pressure, { it.label }) { settings.pressure = it }
            }
            if (onWritingTest != null || onTypefaceStudio != null) Group(tr("Handwriting")) {
                if (onWritingTest != null) {
                    Txt(tr("Copy a few sentences to see how well your handwriting is read. Search learns from it too."), color = colors.ink2, maxLines = 3)
                    Row { Button(tr("Handwriting test"), onWritingTest) }
                }
                if (onTypefaceStudio != null) {
                    Txt(tr("Draw letters and syllables on screen to build your own handwriting font"), color = colors.ink2, maxLines = 3)
                    Row { Button(tr("Personal typeface"), onTypefaceStudio) }
                }
            }
            Group(tr("Pages")) {
                Pick(tr("Paper of new notebooks"), Paper.entries, settings.paper, { it.label }) { settings.paper = it }
                Pick(tr("Toolbar"), Edge.entries, tools.edge, { it.side }, tools::dock)
            }
            Group(tr("Videos")) {
                Pick(tr("Open YouTube videos in"), VideoApp.entries, settings.videoApp, { it.label }) { settings.videoApp = it }
                Txt(videoText(settings), style = NotesType.caption, color = colors.ink3, maxLines = 3)
                Toggle(tr("Open beside my notes"), settings.videoBeside, tr("Asks Android for a split screen")) { settings.videoBeside = it }
            }
        }
        Group(tr("Tutor and transcribing")) {
            Txt(
                if (ownKey) tr("They use your own Gemini key, and with it your own limit at Google.")
                else tr("They use the app's key, which everybody shares. With your own Gemini key you have a limit to yourself."),
                color = colors.ink2, maxLines = 4,
            )
            Row { Button(if (ownKey) tr("Your Gemini key") else tr("Use your own Gemini key"), onOwnKey) }
            Row { Button(tr("NVIDIA trial"), onNvidia) }
        }
        Group(tr("Privacy and help")) {
            // Below each other, since a phone has no room for both in one line.
            Button(tr("What is stored and shared"), onPrivacy)
            if (onCrash != null) Button(tr("Crash report"), onCrash)
        }
        if (version != null) Group(tr("Updates")) {
            Txt(tr("You have version {0}. New ones are fetched over Wi-Fi and offered on Home.", version), color = colors.ink2, maxLines = 3)
            Row { Button(tr("Check for updates"), onUpdate) }
        }
    }
}

/** Says what will really happen, which depends on what is installed. */
@Composable
private fun videoText(settings: Settings): String {
    val context = LocalContext.current
    // Someone may leave to install an app and come back.
    var visits by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { visits++ }
    val app = remember(visits, settings.videoApp) { Videos.appFor(context, settings) }
    return when {
        settings.videoApp == VideoApp.Notes -> tr("Videos play in the YouTube widget.")
        app == Videos.MORPHE -> tr("Videos open in Morphe.")
        app == Videos.YOUTUBE && settings.videoApp == VideoApp.Automatic -> tr("Videos open in YouTube. Once Morphe is installed, they open there.")
        app == Videos.YOUTUBE -> tr("Videos open in YouTube.")
        settings.videoApp == VideoApp.Automatic -> tr("Neither Morphe nor YouTube is installed, so videos play in the YouTube widget.")
        else -> tr("{0} is not installed, so videos play in the YouTube widget.", settings.videoApp.label)
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) = Column(
    Modifier.fillMaxWidth().background(colors.surface, NotesShapes.card).border(1.dp, colors.line, NotesShapes.card).padding(if (LocalRoom.current.phone) 16.dp else 20.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    Txt(title, Modifier.semantics { heading() }, NotesType.cardTitle)
    content()
}

@Composable
private fun Label(text: String) = Txt(text, style = NotesType.caption, color = colors.ink3, maxLines = 2)

@Composable
private fun <T> Pick(label: String, options: List<T>, chosen: T, name: (T) -> String, onChoose: (T) -> Unit) {
    Label(label)
    Choices(options, chosen, onChoose) { Txt(name(it)) }
}

/** The dark theme in small, to judge it by while the app is light. */
@Composable
private fun Preview(settings: Settings) {
    val look = darkColors(settings.darkness).let { if (settings.whitePaper) it.onWhitePaper() else it }
    CompositionLocalProvider(LocalNotesColors provides look) {
        Row(
            Modifier.fillMaxWidth().height(112.dp).background(colors.desk, NotesShapes.control).border(1.dp, colors.line, NotesShapes.control).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.background(colors.glass, NotesShapes.toolbar).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(R.drawable.ic_pencil)
                Icon(R.drawable.ic_eraser, tint = colors.ink3)
            }
            Column(Modifier.weight(1f).height(88.dp).background(colors.paper, NotesShapes.button).padding(12.dp)) {
                Txt(tr("Your notes"), color = colors.pageInk)
                Gap(height = 8.dp)
                Box(Modifier.width(120.dp).height(3.dp).background(colors.blue, NotesShapes.key))
            }
        }
    }
}
