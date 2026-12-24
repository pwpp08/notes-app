package io.github.pwpp08.notes.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Generated from the design system's tokens.json. Change values there first.
@Immutable
data class NotesColors(
    val page: Color,
    val app: Color,
    val surface: Color,
    val card: Color,
    val thumb: Color,
    val selected: Color,
    val panel: Color,
    val glass: Color,
    val line: Color,
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val disabled: Color,
    val onDisabled: Color,
    val action: Color,
    val onAction: Color,
    val blue: Color,
    val green: Color,
    val orange: Color,
    val red: Color,
    val pink: Color,
    val violet: Color,
    val yellow: Color,
    val blueSoft: Color,
    val greenSoft: Color,
    val orangeSoft: Color,
    val pinkSoft: Color,
    val bubble: Color,
    val aiInk: Color,
    val toggle: Color,
    val key: Color,
    val avatar: Color,
    val folderBlue: Color,
    val folderGreen: Color,
    val folderOrange: Color,
    val heatEmpty: Color,
    val paper: Color,
    val grid: Color,
    val dot: Color,
    val scrim: Color,
    val desk: Color,
    val skyDesk: Color,
    val skyPanel: Color,
    val amberDesk: Color,
    val amberPanel: Color,
    /** The paper of a canvas and the ink on any paper, which can differ from the app around them. */
    val canvas: Color = page,
    val pageInk: Color = ink,
)

val LightNotesColors = NotesColors(
    page = Color(0xFFFCFCFC),
    app = Color(0xFFF6F6F6),
    surface = Color(0xFFFFFFFF),
    card = Color(0xFFF6F6F6),
    thumb = Color(0xFFE1E0E6),
    selected = Color(0xFFFFFFFF),
    panel = Color(0xFFF2F2F2),
    glass = Color(0xFFF6F6F6),
    line = Color(0xFFD8D8D8),
    ink = Color(0xFF111111),
    ink2 = Color(0xFF2B2B2B),
    ink3 = Color(0xFF555555),
    disabled = Color(0xFFBFBFBF),
    onDisabled = Color(0xFF4A4A4A),
    action = Color(0xFF0F0F0F),
    onAction = Color(0xFFFFFFFF),
    blue = Color(0xFF0088FF),
    green = Color(0xFF34C759),
    orange = Color(0xFFFF8D28),
    red = Color(0xFFFF383C),
    pink = Color(0xFFFF2D55),
    violet = Color(0xFF6D5BFF),
    yellow = Color(0xFFE5B800),
    blueSoft = Color(0xFFD8F0FF),
    greenSoft = Color(0xFFE6F8E9),
    orangeSoft = Color(0xFFFFE8D0),
    pinkSoft = Color(0xFFFFD2DD),
    bubble = Color(0xFF0070D6),
    aiInk = Color(0xFF02D02D),
    toggle = Color(0xFF69CE68),
    key = Color(0xFFE0E0E0),
    avatar = Color(0xFF1E7D36),
    folderBlue = Color(0xFF2784FF),
    folderGreen = Color(0xFF49C766),
    folderOrange = Color(0xFFFF9B25),
    heatEmpty = Color(0xFFF6F6F6),
    paper = Color(0xFFFFFFFF),
    grid = Color(0xFFE9EDF3),
    dot = Color(0xFFD9D9D9),
    scrim = Color(0xFFBFBFBF),
    desk = Color(0xFFF7F7F7),
    skyDesk = Color(0xFF80C1FF),
    skyPanel = Color(0xFFBCEBFF),
    amberDesk = Color(0xFFFFC879),
    amberPanel = Color(0xFFFEE8A2),
)

val DarkNotesColors = NotesColors(
    page = Color(0xFF141414),
    app = Color(0xFF101010),
    surface = Color(0xFF101010),
    card = Color(0xFF101010),
    thumb = Color(0xFF1C1C1F),
    selected = Color(0xFF181818),
    panel = Color(0xFF181818),
    glass = Color(0xFF222222),
    line = Color(0xFF252525),
    ink = Color(0xFFF5F5F5),
    ink2 = Color(0xFFC8C8C8),
    ink3 = Color(0xFF949494),
    disabled = Color(0xFF4A4A4A),
    onDisabled = Color(0xFFC8C8C8),
    action = Color(0xFFF5F5F5),
    onAction = Color(0xFF111111),
    blue = Color(0xFF3D9DFF),
    green = Color(0xFF31B14C),
    orange = Color(0xFFE88A1A),
    red = Color(0xFFFF5A5E),
    pink = Color(0xFFFF5474),
    violet = Color(0xFF9184FF),
    yellow = Color(0xFFE5B800),
    blueSoft = Color(0xFF12304A),
    greenSoft = Color(0xFF15341D),
    orangeSoft = Color(0xFF3B2610),
    pinkSoft = Color(0xFF431C28),
    bubble = Color(0xFF0069D9),
    aiInk = Color(0xFF02D02D),
    toggle = Color(0xFF3F9F4A),
    key = Color(0xFF333333),
    avatar = Color(0xFF1E7D36),
    folderBlue = Color(0xFF0069D9),
    folderGreen = Color(0xFF31A752),
    folderOrange = Color(0xFFDD7E00),
    heatEmpty = Color(0xFF1F1F1F),
    paper = Color(0xFF0B0B0B),
    grid = Color(0xFF1F2226),
    dot = Color(0xFF333333),
    scrim = Color(0xFF000000),
    desk = Color(0xFF141414),
    skyDesk = Color(0xFF17324A),
    skyPanel = Color(0xFF1F4560),
    amberDesk = Color(0xFF46310F),
    amberPanel = Color(0xFF5A4417),
)

object NotesShapes {
    val key = RoundedCornerShape(6.dp)
    val button = RoundedCornerShape(8.dp)
    val control = RoundedCornerShape(10.dp)
    val toolbar = RoundedCornerShape(14.dp)
    val card = RoundedCornerShape(16.dp)
    val doc = RoundedCornerShape(20.dp)
    val panel = RoundedCornerShape(20.dp)
    val chip = RoundedCornerShape(22.dp)
}

object NotesSpace {
    val space1 = 4.dp
    val space2 = 8.dp
    val space3 = 12.dp
    val space4 = 16.dp
    val space6 = 24.dp
    val space8 = 32.dp
    val space10 = 40.dp
    val space12 = 48.dp
}

val LocalNotesColors = staticCompositionLocalOf { LightNotesColors }

@Composable
fun NotesTheme(
    dark: Boolean = isSystemInDarkTheme(),
    darkness: Float = 0.5f,
    whitePaper: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = remember(dark, darkness, whitePaper) {
        if (!dark) LightNotesColors else darkColors(darkness).let { if (whitePaper) it.onWhitePaper() else it }
    }
    CompositionLocalProvider(
        LocalNotesColors provides colors,
        content = content,
    )
}
