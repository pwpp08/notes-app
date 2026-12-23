package io.github.pwpp08.notes.cards

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import io.github.pwpp08.notes.ui.colors
import io.github.pwpp08.notes.ui.theme.NotesShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The flashcards, for any screen that shows or makes them. */
val LocalCards = staticCompositionLocalOf<CardStore> { error("No flashcards") }

/** Handwriting has a clear background and dark ink, so it can follow the theme. Photos cannot. */
private const val INK = ".ink.png"

fun inkPictureName(id: String) = id + INK

/** Turns dark into light and back while blue stays blue: every color is mirrored in its own gray. */
private val mirrored = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0.574f, -1.430f, -0.144f, 0f, 255f,
            -0.426f, -0.430f, -0.144f, 0f, 255f,
            -0.426f, -1.430f, 0.856f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/** A picture on a card, by its file name. Shows nothing while it loads or when the file is gone. */
@Composable
fun CardPicture(name: String, modifier: Modifier = Modifier) {
    val folder = LocalCards.current.pictures
    val picture by produceState<ImageBitmap?>(null, name) {
        value = withContext(Dispatchers.IO) { read(File(folder, name))?.asImageBitmap() }
    }
    val dark = colors.surface.luminance() < .5f
    picture?.let {
        Image(
            it, "Picture", modifier.clip(NotesShapes.button), contentScale = ContentScale.Fit,
            colorFilter = if (dark && name.endsWith(INK)) mirrored else null,
        )
    }
}

/** Large photos are read at a fraction of their size, about as sharp as the screen. */
internal fun read(file: File, most: Int = 1600): android.graphics.Bitmap? {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, size)
    val less = BitmapFactory.Options().apply {
        inSampleSize = 1
        while (maxOf(size.outWidth, size.outHeight) / inSampleSize > most) inSampleSize *= 2
    }
    return BitmapFactory.decodeFile(file.path, less)
}

/** One side of a card. The one place to change when equations can be drawn. */
@Composable
fun CardText(text: String, style: TextStyle, modifier: Modifier = Modifier) =
    BasicText(text, modifier, style.copy(color = colors.ink))
