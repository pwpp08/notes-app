package io.github.pwpp08.notes.ui.page

import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.StrokeInput
import androidx.ink.strokes.StrokeInputBatch
import kotlin.math.hypot

/**
 * Gently smooths handwritten polyline points while preserving sharp corners (> 55°) and
 * keeping both endpoints anchored. Runs 100% on-device.
 */
fun refinePoints(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
    if (points.size < 3) return points
    // Drop micro-jitter duplicates closer than 0.6 units.
    val cleaned = ArrayList<Pair<Float, Float>>(points.size)
    cleaned += points.first()
    for (i in 1 until points.lastIndex) {
        val prev = cleaned.last()
        val cur = points[i]
        if (hypot(cur.first - prev.first, cur.second - prev.second) >= 0.6f) {
            cleaned += cur
        }
    }
    cleaned += points.last()
    if (cleaned.size < 3) return cleaned

    val out = ArrayList<Pair<Float, Float>>(cleaned.size)
    out += cleaned.first()
    for (i in 1 until cleaned.lastIndex) {
        val p = cleaned[i - 1]
        val c = cleaned[i]
        val n = cleaned[i + 1]
        val v1x = c.first - p.first
        val v1y = c.second - p.second
        val v2x = n.first - c.first
        val v2y = n.second - c.second
        val l1 = hypot(v1x, v1y)
        val l2 = hypot(v2x, v2y)
        val sharpCorner = if (l1 > 0.001f && l2 > 0.001f) {
            val cosAngle = (v1x * v2x + v1y * v2y) / (l1 * l2)
            cosAngle < 0.57f // > ~55° turn
        } else false
        if (sharpCorner) {
            out += c
        } else {
            out += (0.25f * p.first + 0.5f * c.first + 0.25f * n.first) to
                (0.25f * p.second + 0.5f * c.second + 0.25f * n.second)
        }
    }
    out += cleaned.last()
    return out
}

/** Refines a finished [StrokeInputBatch] in place, keeping timestamps and pressure intact. */
fun refineStrokeInputs(inputs: StrokeInputBatch): StrokeInputBatch {
    val count = inputs.size
    if (count < 3) return inputs
    val scratch = StrokeInput()
    val pts = ArrayList<Pair<Float, Float>>(count)
    val times = LongArray(count)
    val pressures = FloatArray(count)
    val hasPressure = inputs.hasPressure()
    val unit = if (inputs.hasStrokeUnitLength()) inputs.getStrokeUnitLengthCm() else StrokeInput.NO_STROKE_UNIT_LENGTH
    for (i in 0 until count) {
        inputs.populate(i, scratch)
        pts += scratch.x to scratch.y
        times[i] = scratch.elapsedTimeMillis
        pressures[i] = if (hasPressure) scratch.pressure else StrokeInput.NO_PRESSURE
    }
    val smoothed = refinePoints(pts)
    val out = MutableStrokeInputBatch()
    val tool = inputs.getToolType()
    val n = smoothed.size
    for (i in 0 until n) {
        val srcIdx = if (n == count) i else (i.toFloat() / (n - 1).coerceAtLeast(1) * (count - 1)).toInt().coerceIn(0, count - 1)
        out.add(tool, smoothed[i].first, smoothed[i].second, times[srcIdx], unit, pressures[srcIdx])
    }
    return out.toImmutable()
}
