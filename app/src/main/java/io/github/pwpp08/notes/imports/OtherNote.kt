package io.github.pwpp08.notes.imports

/** Why a file could not be read, in words for the person. */
class ImportProblem(message: String, cause: Throwable? = null) : Exception(message, cause)

data class Box(val left: Double, val top: Double, val right: Double, val bottom: Double) {
    val width get() = right - left
    val height get() = bottom - top
}

/**
 * A note of another app, as every reader in this folder gives it to [NoteImport]. Lengths are in the
 * measure of that app, from the top left corner of the page: only their share of the page counts.
 */
class OtherNote(
    val title: String,
    /** Typed text that runs down the pages. */
    val body: OtherText?,
    val pages: List<OtherPage>,
    /** Things on the pages that the reader does not know, such as sound recordings. */
    val leftOut: Int,
)

class OtherPage(
    val width: Int,
    val height: Int,
    val paper: OtherPaper? = null,
    /** ARGB, or null for white. */
    val color: Int? = null,
    val prints: List<OtherPrint> = emptyList(),
    val strokes: List<OtherStroke> = emptyList(),
    val pictures: List<OtherPicture> = emptyList(),
    val texts: List<OtherText> = emptyList(),
) {
    val isEmpty get() = prints.isEmpty() && strokes.isEmpty() && pictures.isEmpty() && texts.isEmpty()
}

enum class OtherPaper { Lines, Grid, Dots }

/** A page of a PDF that was written on. [file] is what the reader calls it. */
class OtherPrint(val file: String, val page: Int, val at: Box)

class OtherStroke(
    val x: FloatArray,
    val y: FloatArray,
    /** Null when it has the same thickness everywhere. */
    val pressure: FloatArray?,
    /** Milliseconds, never going back. */
    val time: LongArray,
    val color: Int,
    /** For the pens here: with [pressure], ink is from a half to 1.6 times as thick as this. */
    val size: Float,
    val marker: Boolean,
) {
    companion object {
        /** Ink from an app that keeps how thick it is at every point, but not when it was drawn. Null when there is nothing to see. */
        fun of(x: FloatArray, y: FloatArray, width: FloatArray, color: Int, marker: Boolean): OtherStroke? {
            if (x.isEmpty() || (x.asSequence() + y.asSequence() + width.asSequence()).any { !it.isFinite() }) return null
            val (thin, thick) = width.min() to width.max()
            if (thick <= 0) return null
            val even = marker || thick - thin < 0.02f * thick
            val size = if (even) thick else thick / 1.6f
            return OtherStroke(
                x, y, if (even) null else FloatArray(width.size) { ((width[it] / size - 0.5f) / 1.1f).coerceIn(0f, 1f) },
                LongArray(x.size) { 5L * it }, color, size, marker,
            )
        }
    }
}

/** [turn] is in degrees, around the middle. [crop] is the part to show, in pixels of the picture. */
class OtherPicture(val file: String, val at: Box, val turn: Float = 0f, val crop: Box? = null)

/** [size] is a share of the width of an upright page, null when nobody chose one. Colors and other styles are not read. */
class OtherText(val text: String, val size: Float?, val at: Box, val turn: Float = 0f)
