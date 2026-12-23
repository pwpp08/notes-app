package io.github.pwpp08.notes.ui.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.pwpp08.notes.R

@OptIn(ExperimentalTextApi::class)
private fun grotesk(weight: Int) = Font(
    R.font.space_grotesk,
    FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val SpaceGrotesk = FontFamily(grotesk(400), grotesk(500), grotesk(600))

private fun style(size: Int, line: Int, weight: Int = 400) = TextStyle(
    fontFamily = SpaceGrotesk,
    fontSize = size.sp,
    lineHeight = line.sp,
    fontWeight = FontWeight(weight),
)

object NotesType {
    val pageTitle = style(34, 42, 500)
    val greeting = style(30, 38, 500)
    val brand = style(22, 28, 500)
    val cardTitle = style(18, 24, 500)
    val body = style(16, 22)
    val bodyStrong = style(16, 22, 500)
    val caption = style(14, 20)
}
