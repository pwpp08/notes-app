package io.github.pwpp08.notes.desktop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import io.github.pwpp08.notes.data.Affine
import io.github.pwpp08.notes.data.Look
import io.github.pwpp08.notes.data.StrokeKind
import io.github.pwpp08.notes.data.StrokeRow
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What the pen did, in the format of Jetpack Ink's StrokeInputBatch: a zipped protocol buffer
 * with a run of numbers for each of x, y, time and pressure. The library itself has no version
 * for Windows. InkTest holds this against the real one.
 */
class Pen(val xs: FloatArray, val ys: FloatArray, /** From 0 to 1, or null for a finger or mouse. */ val pressure: FloatArray?) {
    val size get() = xs.size

    companion object {
        fun read(bytes: ByteArray): Pen {
            val runs = HashMap<Int, FloatArray>()
            Fields(GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }).forEach { number, content -> if (content != null && number in 1..4) runs[number] = run(content) }
            val xs = runs[1] ?: FloatArray(0)
            val ys = runs[2] ?: FloatArray(0)
            return Pen(xs, if (ys.size == xs.size) ys else FloatArray(xs.size), runs[4]?.takeIf { it.size == xs.size && it.all { p -> p >= 0 } })
        }

        /** Whole steps from one number to the next, all of them times a scale and on top of an offset. */
        private fun run(bytes: ByteArray): FloatArray {
            var steps = ByteArray(0)
            var scale = 1f
            var offset = 0f
            Fields(bytes).forEach({ number, f -> if (number == 2) scale = f else if (number == 3) offset = f }) { number, content -> if (number == 1 && content != null) steps = content }
            val out = ArrayList<Float>()
            val at = Fields(steps)
            var sum = 0L
            while (!at.done) {
                sum += at.varint().let { (it ushr 1) xor -(it and 1) }
                out += offset + scale * sum
            }
            return out.toFloatArray()
        }

        /** Ink drawn with a mouse, whose points come [times] seconds after the first. */
        fun write(xs: FloatArray, ys: FloatArray, times: FloatArray): ByteArray {
            val out = ByteArrayOutputStream()
            for ((i, run) in listOf(xs to 1 / 512f, ys to 1 / 512f, times to 1 / 32768f).withIndex()) {
                val (values, scale) = run
                val offset = values.firstOrNull() ?: 0f
                val steps = ByteArrayOutputStream()
                var last = 0L
                for (v in values) {
                    val now = ((v.toDouble() - offset) / scale).let(Math::round)
                    steps.varint((now - last).let { (it shl 1) xor (it shr 63) })
                    last = now
                }
                val all = ByteArrayOutputStream()
                all.write(0x0a)
                all.varint(steps.size().toLong())
                steps.writeTo(all)
                all.float(2, scale)
                all.float(3, offset)
                out.write((i + 1 shl 3) or 2)
                out.varint(all.size().toLong())
                all.writeTo(out)
            }
            out.write(7 shl 3)
            out.write(MOUSE)
            out.float(9, 0f)
            out.float(10, 0f)
            return ByteArrayOutputStream().also { zipped -> GZIPOutputStream(zipped).use { out.writeTo(it) } }.toByteArray()
        }

        private const val MOUSE = 1

        private fun ByteArrayOutputStream.varint(value: Long) {
            var rest = value
            while (rest and 0x7f.inv() != 0L) {
                write((rest and 0x7f or 0x80).toInt())
                rest = rest ushr 7
            }
            write(rest.toInt())
        }

        private fun ByteArrayOutputStream.float(number: Int, value: Float) {
            write((number shl 3) or 5)
            write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value).array())
        }
    }

    /** Goes through a protocol buffer. */
    private class Fields(private val bytes: ByteArray) {
        private var at = 0
        val done get() = at >= bytes.size

        fun varint(): Long {
            var value = 0L
            var shift = 0
            while (true) {
                val b = bytes[at++].toInt()
                value = value or ((b and 0x7f).toLong() shl shift)
                if (b >= 0) return value
                shift += 7
            }
        }

        fun forEach(float: (Int, Float) -> Unit = { _, _ -> }, block: (Int, ByteArray?) -> Unit) {
            while (!done) {
                val tag = varint().toInt()
                when (tag and 7) {
                    0 -> varint()
                    1 -> at += 8
                    2 -> {
                        val size = varint().toInt()
                        block(tag ushr 3, bytes.copyOfRange(at, at + size))
                        at += size
                    }
                    5 -> {
                        float(tag ushr 3, ByteBuffer.wrap(bytes, at, 4).order(ByteOrder.LITTLE_ENDIAN).float)
                        at += 4
                    }
                    else -> error("Not ink")
                }
            }
        }
    }
}

/** A stroke and its shape, in the measure of the stroke itself: [StrokeRow.place] puts it on the page. */
class Mark(val row: StrokeRow, private val pen: Pen) {
    val shape: Path by lazy { when {
        row.kind != StrokeKind.Pen -> flat(pen, row.size, 0.05f, 150.0)
        else -> when (Look.of(row.look)) {
            null, Look.Pencil -> round(pen, row.size, 0.5f, 1.6f)
            Look.Brush -> round(pen, row.size, 0.2f, 2f)
            Look.Fountain -> flat(pen, row.size, 0.35f, 135.0)
            Look.Dashed -> dashes(pen, row.size, apart = 3f, long = 2f)
            Look.Dotted -> dashes(pen, row.size, apart = 2f, long = 1f)
        }
    } }

    /** A box on the page that surely holds it. Null for a stroke without points. */
    val reach: Rect? = if (pen.size == 0) null else {
        val by = row.size + 1
        val (l, r) = pen.xs.min() - by to pen.xs.max() + by
        val (t, b) = pen.ys.min() - by to pen.ys.max() + by
        val xs = listOf(row.place.x(l, t), row.place.x(r, t), row.place.x(l, b), row.place.x(r, b))
        val ys = listOf(row.place.y(l, t), row.place.y(r, t), row.place.y(l, b), row.place.y(r, b))
        Rect(xs.min(), ys.min(), xs.max(), ys.max())
    }

    /** Whether an eraser of this size going from [from] to [to] on the page touches it. */
    fun touched(from: Offset, to: Offset, radius: Float): Boolean {
        if (reach?.overlaps(Rect(from, to).let { Rect(minOf(it.left, it.right), minOf(it.top, it.bottom), maxOf(it.left, it.right), maxOf(it.top, it.bottom)) }.inflate(radius)) != true) return false
        val near = radius + row.size * width(row.place) / 2
        val steps = maxOf(1, (hypot(to.x - from.x, to.y - from.y) / maxOf(radius, 1f)).roundToInt())
        return (0..steps).any { s ->
            val at = from + (to - from) * (s / steps.toFloat())
            var before: Offset? = null
            pen.xs.indices.any { i ->
                val here = Offset(row.place.x(pen.xs[i], pen.ys[i]), row.place.y(pen.xs[i], pen.ys[i]))
                (distance(at, before ?: here, here) < near).also { before = here }
            }
        }
    }

    companion object {
        /** Highlighter lies under ink, however late it was drawn. The same order as on the tablet. */
        val order = compareBy<Mark>({ it.row.kind == StrokeKind.Pen }, { it.row.z }, { it.row.id })

        fun of(row: StrokeRow): Mark = Mark(row, try {
            Pen.read(row.inputs)
        } catch (e: Exception) {
            Pen(FloatArray(0), FloatArray(0), null)
        })

        private fun width(place: Affine) = kotlin.math.sqrt(abs(place.a * place.e - place.b * place.d))

        private fun distance(p: Offset, a: Offset, b: Offset): Float {
            val along = b - a
            val long = along.getDistanceSquared()
            val t = if (long == 0f) 0f else (((p - a).x * along.x + (p - a).y * along.y) / long).coerceIn(0f, 1f)
            return (p - (a + along * t)).getDistance()
        }
    }
}

/** A round pen: how many times as thick as chosen it is at the lightest touch and when pressed hard. See Brushes on the tablet. */
private fun round(pen: Pen, size: Float, light: Float, hard: Float) = Path().apply {
    fillType = PathFillType.NonZero
    fun radius(i: Int) = size / 2 * (pen.pressure?.let { light + (hard - light) * it[i].coerceIn(0f, 1f) } ?: 1f)
    for (i in 0 until pen.size) {
        val (x, y) = pen.xs[i] to pen.ys[i]
        val r = radius(i)
        addOval(Rect(x - r, y - r, x + r, y + r), Path.Direction.Clockwise)
        if (i == 0) continue
        val (x0, y0) = pen.xs[i - 1] to pen.ys[i - 1]
        val long = hypot(x - x0, y - y0)
        if (long == 0f) continue
        val (nx, ny) = -(y - y0) / long to (x - x0) / long
        val r0 = radius(i - 1)
        // Clockwise like the ovals, or the overlaps would cancel out.
        quad(x0 - nx * r0, y0 - ny * r0, x - nx * r, y - ny * r, x + nx * r, y + ny * r, x0 + nx * r0, y0 + ny * r0)
    }
}

/** Pieces along the line, whose middles are [apart] and which are [long], both in sizes of the pen. */
private fun dashes(pen: Pen, size: Float, apart: Float, long: Float) = Path().apply {
    var left = 0f
    for (i in 0 until pen.size) {
        val from = Offset(pen.xs[maxOf(i - 1, 0)], pen.ys[maxOf(i - 1, 0)])
        val to = Offset(pen.xs[i], pen.ys[i])
        val way = (to - from).getDistance()
        val turn = if (way == 0f) 0f else Math.toDegrees(kotlin.math.atan2(to.y - from.y, to.x - from.x).toDouble()).toFloat()
        while (left <= way) {
            val at = if (way == 0f) to else from + (to - from) * (left / way)
            val half = Offset(size * long / 2, size / 2)
            val dash = Path().apply { addRoundRect(RoundRect(Rect(-half.x, -half.y, half.x, half.y), CornerRadius(size * if (long > 1) 0.225f else 0.5f))) }
            dash.transform(Matrix().apply {
                translate(at.x, at.y)
                rotateZ(turn)
            })
            addPath(dash)
            left += apart * size
        }
        left -= way
    }
}

/** A flat tip, which is thin in one direction and is held at a slant. */
private fun flat(pen: Pen, size: Float, narrow: Float, degrees: Double) = Path().apply {
    fillType = PathFillType.NonZero
    val (half, thin) = size / 2 to size * narrow / 2
    val turn = Math.toRadians(degrees)
    val (c, s) = cos(turn).toFloat() to sin(turn).toFloat()
    val corners = listOf(-thin to -half, thin to -half, thin to half, -thin to half).map { (x, y) -> x * c - y * s to x * s + y * c }
    for (i in 0 until pen.size) {
        val (x, y) = pen.xs[i] to pen.ys[i]
        corners.let { (p, q, r, t) -> quad(x + p.first, y + p.second, x + q.first, y + q.second, x + r.first, y + r.second, x + t.first, y + t.second) }
        if (i == 0) continue
        val (x0, y0) = pen.xs[i - 1] to pen.ys[i - 1]
        for (k in corners.indices) {
            val (p, q) = corners[k] to corners[(k + 1) % 4]
            quad(x0 + p.first, y0 + p.second, x + p.first, y + p.second, x + q.first, y + q.second, x0 + q.first, y0 + q.second)
        }
    }
}

/** Always the same way round. */
private fun Path.quad(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, dx: Float, dy: Float) {
    val area = (ax * by - bx * ay) + (bx * cy - cx * by) + (cx * dy - dx * cy) + (dx * ay - ax * dy)
    moveTo(ax, ay)
    if (area >= 0) {
        lineTo(bx, by); lineTo(cx, cy); lineTo(dx, dy)
    } else {
        lineTo(dx, dy); lineTo(cx, cy); lineTo(bx, by)
    }
    close()
}
