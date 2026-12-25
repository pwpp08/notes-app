package io.github.pwpp08.notes.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.ink.brush.Brush
import androidx.ink.brush.InputToolType
import androidx.ink.brush.StockBrushes
import androidx.ink.storage.decode
import androidx.ink.storage.encode
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import androidx.ink.strokes.StrokeInputBatch
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.sin

/** Our reading and writing of ink against the library that the tablet uses. */
class InkTest {
    private fun batch(pen: Boolean, points: List<Pair<Float, Float>>) = MutableStrokeInputBatch().also {
        for ((i, p) in points.withIndex()) {
            if (pen) it.add(InputToolType.STYLUS, p.first, p.second, i * 8L, StrokeInput.NO_STROKE_UNIT_LENGTH, 0.2f + i % 50 / 100f, 0.3f, 1f)
            else it.add(InputToolType.MOUSE, p.first, p.second, i * 8L)
        }
    }

    private val wave = List(200) { 120f + it * 3.7f to 300f + 40 * sin(it * 0.2f) }

    @Test fun inkFromTheTabletIsRead() {
        val bytes = ByteArrayOutputStream().also { batch(true, wave).encode(it) }.toByteArray()
        val pen = Pen.read(bytes)
        // Saving rounds a little, so what counts is what the library itself reads back.
        val theirs = StrokeInputBatch.decode(ByteArrayInputStream(bytes))
        val at = StrokeInput()
        assertEquals(200, pen.size)
        for (i in wave.indices) {
            theirs.populate(i, at)
            assertEquals(at.x, pen.xs[i], 0.001f)
            assertEquals(at.y, pen.ys[i], 0.001f)
            assertEquals(at.pressure, pen.pressure!![i], 0.001f)
        }
        assertNull(Pen.read(ByteArrayOutputStream().also { batch(false, wave).encode(it) }.toByteArray()).pressure)
    }

    @Test fun theTabletReadsWhatIsDrawnHere() {
        val bytes = Pen.write(FloatArray(200) { wave[it].first }, FloatArray(200) { wave[it].second }, FloatArray(200) { it * 0.008f })
        val read = StrokeInputBatch.decode(ByteArrayInputStream(bytes))
        assertEquals(200, read.size)
        assertEquals(InputToolType.MOUSE, read.getToolType())
        val at = StrokeInput()
        for ((i, p) in wave.withIndex()) {
            read.populate(i, at)
            assertEquals(p.first, at.x, 0.01f)
            assertEquals(p.second, at.y, 0.01f)
            assertEquals(i * 8.0, at.elapsedTimeMillis.toDouble(), 1.0)
        }
        assertEquals(1, StrokeInputBatch.decode(ByteArrayInputStream(Pen.write(floatArrayOf(5f), floatArrayOf(6f), floatArrayOf(0f)))).size)
    }

    private fun mark(points: List<Pair<Float, Float>>, kind: StrokeKind, size: Float) =
        StrokeRow("a", "p", 1, kind, 0, size, Affine(), ByteArrayOutputStream().also { batch(false, points).encode(it) }.toByteArray(), 1).let(Mark::of)

    /** Compose finds what it draws with only once there is something to draw on. */
    @Before fun screen() = ImageComposeScene(1, 1) {}.close()

    @Test fun highlighterIsAsWideAsOnTheTablet() {
        val lines = listOf(List(60) { 100f + it * 5 to 100f }, List(60) { 100f to 100f + it * 5 }, List(60) { 100f + it * 4 to 100f + it * 3 })
        for (line in lines) {
            val brush = Brush.createWithColorIntArgb(StockBrushes.highlighter(version = StockBrushes.HighlighterVersion.V1), 0, 24f, 0.05f)
            val theirs = Stroke(brush, batch(false, line)).shape.computeBoundingBox()!!
            val ours = mark(line, StrokeKind.Highlighter, 24f).shape.getBounds()
            println("highlighter $theirs $ours")
            for ((a, b) in listOf(theirs.xMin to ours.left, theirs.yMin to ours.top, theirs.xMax to ours.right, theirs.yMax to ours.bottom)) assertEquals(a, b, 2f)
        }
    }

    @Test fun theEraserFindsWhatItTouches() {
        val line = mark(List(60) { 100f + it * 5 to 100f }, StrokeKind.Pen, 2f)
        assertTrue(line.touched(Offset(250f, 50f), Offset(250f, 150f), 4f))
        assertFalse(line.touched(Offset(250f, 50f), Offset(250f, 90f), 4f))
    }

    @Test fun brokenInkIsAnEmptyStroke() {
        assertNull(Mark.of(StrokeRow("a", "p", 1, StrokeKind.Pen, 0, 2f, Affine(), byteArrayOf(1, 2), 1)).reach)
    }
}
