package io.github.pwpp08.notes.ui

import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.pwpp08.notes.R
import io.github.pwpp08.notes.data.FolderColor
import io.github.pwpp08.notes.data.Space
import io.github.pwpp08.notes.data.awaitHere
import io.github.pwpp08.notes.ui.theme.LocalNotesColors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import io.github.pwpp08.notes.ui.theme.NotesType
import io.github.pwpp08.notes.words.tr
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val colors @Composable get() = LocalNotesColors.current

/**
 * Taps between the buttons stop here instead of reaching the page below. Not "clickable", which
 * makes all that is inside one big button to TalkBack, and hides that a list in it can scroll.
 */
fun Modifier.stopTaps() = pointerInput(Unit) { detectTapGestures {} }

@Composable
fun Txt(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = NotesType.body,
    color: Color = colors.ink,
    maxLines: Int = 1,
) = BasicText(text, modifier, style.copy(color = color), maxLines = maxLines, overflow = TextOverflow.Ellipsis)

/** [label] is read aloud by TalkBack. Leave it null when text beside the icon says the same. */
@Composable
fun Icon(
    @DrawableRes id: Int,
    label: String? = null,
    tint: Color = colors.ink,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier,
) = Image(painterResource(id), label, modifier.size(size), colorFilter = ColorFilter.tint(tint))

/** The icon is small but the touch area is always 48dp. */
@Composable
fun IconButton(
    @DrawableRes id: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = colors.ink,
    iconSize: Dp = 20.dp,
) = Box(
    modifier.size(48.dp).clip(NotesShapes.control).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Icon(id, label, tint, iconSize) }

/** A button in a frame of its own, for the top of a phone's screens. */
@Composable
fun Tile(@DrawableRes icon: Int, label: String, onClick: () -> Unit, enabled: Boolean = true, on: Boolean = false) = Box(
    Modifier.size(48.dp).clip(NotesShapes.control).clickable(enabled, role = Role.Button, onClick = onClick)
        .semantics { selected = on },
    contentAlignment = Alignment.Center,
) {
    Box(
        Modifier.size(42.dp).background(if (on) colors.key else colors.surface, NotesShapes.control)
            .border(1.dp, if (on) colors.ink2 else colors.line, NotesShapes.control),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, if (enabled) colors.ink else colors.disabled) }
}

/** Drawn 32dp high inside a 48dp touch area. Use one primary button per screen. */
@Composable
fun Button(
    text: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    primary: Boolean = false,
    label: String? = null,
) {
    val content = if (primary) colors.onAction else colors.ink
    Box(
        modifier.height(48.dp).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.height(32.dp)
                .background(if (primary) colors.action else colors.surface, NotesShapes.button)
                .border(1.dp, if (primary) colors.action else colors.line, NotesShapes.button)
                .padding(horizontal = if (text == null) 8.dp else 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, label, content, 16.dp)
            if (text != null) Txt(text, color = content)
        }
    }
}

@Composable
fun WideButton(text: String, onClick: () -> Unit, enabled: Boolean = true) = Box(
    Modifier.fillMaxWidth().height(48.dp).clip(NotesShapes.button)
        .background(if (enabled) colors.action else colors.disabled)
        .clickable(enabled, role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Txt(text, color = if (enabled) colors.onAction else colors.onDisabled) }

@Composable
fun FolderColor.color() = when (this) {
    FolderColor.Blue -> colors.folderBlue
    FolderColor.Green -> colors.folderGreen
    FolderColor.Orange -> colors.folderOrange
}

private val folderBack = PathParser()
    .parsePathString("M1 18Q1 1 18 1H54C70 1 78 17 94 17H144Q169 17 169 44V80H1Z").toPath()

/** The large folder, 170 by 124dp, in two flat tones. */
@Composable
fun FolderPicture(color: Color, modifier: Modifier = Modifier) {
    val shade = colors.ink.copy(alpha = .07f)
    Canvas(modifier.size(170.dp, 124.dp)) {
        scale(size.width / 170f, size.height / 124f, Offset.Zero) {
            drawPath(folderBack, color)
            for (tone in listOf(color, shade)) {
                drawRoundRect(tone, Offset(0f, 35f), Size(170f, 89f), CornerRadius(16f))
            }
        }
    }
}

private val hills = listOf("M0 14 7 5l5 6 3-3 5 6v6H0z", "M0 9l7-3 5 2 8-4v16H0z")
    .map { PathParser().parsePathString(it).toPath() }
private val shore = PathParser().parsePathString("M0 15c6-2 12 2 20-1v6H0z").toPath()

/** Where the spaces' own pictures are kept. */
val LocalPictures = staticCompositionLocalOf<File> { error("No pictures folder") }

/** The space's own picture, or a drawn one until it has one. */
@Composable
fun SpacePicture(space: Space, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    val folder = LocalPictures.current
    val own by produceState<ImageBitmap?>(null, space.picture) {
        value = space.picture?.let { name ->
            val file = File(folder, name).apply { awaitHere() }
            withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }
        }
    }
    own?.let {
        Image(it, null, modifier.size(size).clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
        return
    }
    val kind = space.id.hashCode().mod(2)
    val sky = colors.skyPanel
    val hill = if (kind == 0) colors.violet else colors.blue
    val sand = colors.amberDesk
    Canvas(modifier.size(size).clip(RoundedCornerShape(4.dp)).background(sky)) {
        scale(this.size.width / 20f, Offset.Zero) {
            drawPath(hills[kind], hill)
            drawPath(shore, sand)
        }
    }
}

@Composable
fun NotesDialog(title: String, onClose: () -> Unit, wide: Dp = 420.dp, content: @Composable () -> Unit) {
    // No higher than what the keyboard leaves, so that it scrolls and its last button stays in reach.
    val covered = WindowInsets.safeDrawing
    val room = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height - covered.getTop(this) - covered.getBottom(this)).toDp() }
    // Android's own limit is narrower than what some dialogs ask for.
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = wide <= 420.dp)) {
        Column(
            Modifier.widthIn(max = wide).fillMaxWidth().heightIn(max = maxOf(room, 120.dp))
                .background(colors.surface, NotesShapes.panel)
                .border(1.dp, colors.line, NotesShapes.panel)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(title, Modifier.weight(1f), NotesType.cardTitle)
                IconButton(R.drawable.ic_x, tr("Close"), onClose)
            }
            content()
        }
    }
}

/** The moving part of a switch. Whoever holds it takes the taps. */
@Composable
fun SwitchMark(on: Boolean) = Box(
    Modifier.size(52.dp, 32.dp).background(if (on) colors.toggle else colors.key, CircleShape).padding(2.dp),
    contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
) { Box(Modifier.size(28.dp).background(Color.White, CircleShape)) }

@Composable
fun Field(
    label: String,
    value: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    Txt(label, style = NotesType.caption, color = colors.ink3)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
        singleLine = true,
        textStyle = NotesType.body.copy(color = colors.ink),
        cursorBrush = SolidColor(colors.blue),
        decorationBox = { input ->
            Box(
                Modifier.height(48.dp).border(1.dp, colors.line, NotesShapes.button).padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) Txt(placeholder, color = colors.ink3)
                input()
            }
        },
    )
}

/** A row of equal choices, for example Light and Dark. */
@Composable
fun <T> Choices(options: List<T>, chosen: T, onChoose: (T) -> Unit, content: @Composable RowScope.(T) -> Unit) =
    if (LocalRoom.current.phone && options.size > 3) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Their names need the room.
        for (two in options.chunked(2)) ChoiceRow(two, chosen, onChoose, content)
    } else ChoiceRow(options, chosen, onChoose, content)

@Composable
private fun <T> ChoiceRow(options: List<T>, chosen: T, onChoose: (T) -> Unit, content: @Composable RowScope.(T) -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in options) Row(
            Modifier.weight(1f).height(48.dp).clip(NotesShapes.button)
                .background(if (option == chosen) colors.panel else colors.surface)
                .border(
                    if (option == chosen) 1.5.dp else 1.dp,
                    if (option == chosen) colors.ink2 else colors.line,
                    NotesShapes.button,
                )
                .clickable(role = Role.RadioButton) { onChoose(option) },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) { content(option) }
    }

/** A switch with its name, and what it does when that is not plain. */
@Composable
fun Toggle(name: String, on: Boolean, about: String? = null, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(NotesShapes.button)
        .toggleable(on, role = Role.Switch, onValueChange = onChange),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Txt(name)
        if (about != null) Txt(about, style = NotesType.caption, color = colors.ink3, maxLines = 3)
    }
    SwitchMark(on)
}

/** Drag or tap to set a value from 0 to 1. */
@Composable
fun Slider(label: String, value: Float, onChange: (Float) -> Unit) {
    val now by rememberUpdatedState(onChange)
    val knob = 28.dp
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(48.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { to ->
                    now(to.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(Unit) {
                fun at(x: Float) = ((x - knob.toPx() / 2) / (size.width - knob.toPx())).coerceIn(0f, 1f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Sideways only, so that the screen can still be scrolled from here.
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (drag == null) {
                        if (currentEvent.changes.all { it.changedToUp() && !it.isConsumed }) now(at(down.position.x))
                        return@awaitEachGesture
                    }
                    now(at(drag.position.x))
                    horizontalDrag(drag.id) {
                        it.consume()
                        now(at(it.position.x))
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(6.dp).background(colors.key, CircleShape))
        Box(
            Modifier.offset(x = (maxWidth - knob) * value).size(knob).background(Color.White, CircleShape)
                .border(1.dp, colors.line, CircleShape),
        )
    }
}

@Composable
fun Gap(width: Dp = 0.dp, height: Dp = 0.dp) = Spacer(Modifier.width(width).height(height))

/** The name of a screen with its buttons beside it, or below it on a phone. */
@Composable
fun TitleRow(title: @Composable () -> Unit, buttons: @Composable RowScope.() -> Unit) =
    if (LocalRoom.current.phone) Column(Modifier.padding(top = 16.dp, bottom = 8.dp)) {
        title()
        Row(verticalAlignment = Alignment.CenterVertically, content = buttons)
    } else Row(Modifier.padding(top = 30.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { title() }
        buttons()
    }
