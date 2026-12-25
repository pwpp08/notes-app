package io.github.pwpp08.notes.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.loadXmlImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.pwpp08.notes.ui.theme.LocalNotesColors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import org.xml.sax.InputSource

/** The tablet's pieces, as far as a computer needs them. */
val colors @Composable get() = LocalNotesColors.current

private val grotesk by lazy {
    val bytes = Thread.currentThread().contextClassLoader.getResourceAsStream("space_grotesk.ttf")!!.readBytes()
    FontFamily(listOf(400, 500, 600).map { Font("space-grotesk-$it", bytes, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })
}

private fun style(size: Int, line: Int, weight: Int = 400) = TextStyle(fontFamily = grotesk, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight))

object NotesType {
    val greeting = style(28, 36, 500)
    val title = style(20, 26, 500)
    val body = style(15, 21)
    val strong = style(15, 21, 500)
    val caption = style(13, 18)
}

@Composable
fun Txt(text: String, modifier: Modifier = Modifier, style: TextStyle = NotesType.body, color: Color = colors.ink, maxLines: Int = 1) =
    BasicText(text, modifier, style.copy(color = color), maxLines = maxLines, overflow = TextOverflow.Ellipsis)

private val icons = HashMap<String, ImageVector>()

/** One of the tablet's icons by its name, such as "house". */
@Composable
fun Icon(name: String, tint: Color = colors.ink, size: Dp = 20.dp, modifier: Modifier = Modifier) {
    val density: Density = LocalDensity.current
    val picture = remember(name) {
        icons.getOrPut(name) { Thread.currentThread().contextClassLoader.getResourceAsStream("icons/ic_$name.xml")!!.use { loadXmlImageVector(InputSource(it), density) } }
    }
    Image(rememberVectorPainter(picture), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

@Composable
fun IconButton(name: String, label: String, on: Boolean = false, enabled: Boolean = true, tint: Color = colors.ink, onClick: () -> Unit) = Box(
    Modifier.size(38.dp).clip(NotesShapes.control).background(if (on) colors.key else Color.Transparent)
        .clickable(enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
) { Icon(name, if (enabled) tint else colors.disabled) }

@Composable
fun Button(text: String, enabled: Boolean = true, primary: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.height(42.dp).clip(NotesShapes.button)
        .background(if (!primary) Color.Transparent else if (enabled) colors.action else colors.disabled)
        .then(if (primary) Modifier else Modifier.border(1.dp, colors.line, NotesShapes.button))
        .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
    contentAlignment = Alignment.Center,
) { Txt(text, color = if (!primary) colors.ink else if (enabled) colors.onAction else colors.onDisabled) }

@Composable
fun Field(label: String, value: String, secret: Boolean = false, onChange: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Txt(label, style = NotesType.caption, color = colors.ink3)
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label }, singleLine = true,
        textStyle = NotesType.body.copy(color = colors.ink), cursorBrush = SolidColor(colors.blue),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        decorationBox = { input ->
            Box(Modifier.height(42.dp).border(1.dp, colors.line, NotesShapes.button).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) { input() }
        },
    )
}

@Composable
fun NotesDialog(title: String, onClose: () -> Unit, content: @Composable () -> Unit) = Dialog(onDismissRequest = onClose) {
    Column(
        Modifier.widthIn(max = 420.dp).fillMaxWidth().background(colors.surface, NotesShapes.panel).border(1.dp, colors.line, NotesShapes.panel).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(title, Modifier.weight(1f), NotesType.title)
            IconButton("x", "Close", onClick = onClose)
        }
        content()
    }
}
