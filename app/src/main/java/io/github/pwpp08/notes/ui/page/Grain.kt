package io.github.pwpp08.notes.ui.page

import android.graphics.Bitmap
import androidx.ink.brush.TextureBitmapStore
import java.util.Random

private const val SIDE = 256

/** Hands the renderer the pencil's grain. Drawn here, so it is nobody else's picture. */
object Grain : TextureBitmapStore {
    private val tile by lazy {
        val shades = grain(SIDE)
        Bitmap.createBitmap(IntArray(shades.size) { (shades[it] shl 24) or 0xFFFFFF }, SIDE, SIDE, Bitmap.Config.ARGB_8888)
    }

    private val clouds by lazy {
        val shades = clouds(SIDE)
        Bitmap.createBitmap(IntArray(shades.size) { (shades[it] shl 24) or 0xFFFFFF }, SIDE, SIDE, Bitmap.Config.ARGB_8888)
    }

    override fun get(clientTextureId: String): Bitmap? = when (clientTextureId) {
        GRAIN -> tile
        WASH -> clouds
        else -> null
    }
}

/** How much pigment settles at each spot of a wash, 150 to 255: soft clouds whose edges meet, always the same. */
fun clouds(side: Int): IntArray {
    val chance = Random(11)
    val cells = 8
    val noise = FloatArray(cells * cells) { chance.nextFloat() }
    fun at(x: Int, y: Int) = noise[(y % cells) * cells + x % cells]
    fun ease(t: Float) = t * t * (3 - 2 * t)
    return IntArray(side * side) { i ->
        val x = (i % side) * cells / side.toFloat()
        val y = (i / side) * cells / side.toFloat()
        val (cx, cy) = x.toInt() to y.toInt()
        val (fx, fy) = ease(x - cx) to ease(y - cy)
        val top = at(cx, cy) + (at(cx + 1, cy) - at(cx, cy)) * fx
        val low = at(cx, cy + 1) + (at(cx + 1, cy + 1) - at(cx, cy + 1)) * fx
        (150 + 105 * (top + (low - top) * fy)).toInt()
    }
}

/**
 * How much of the pencil sticks to each spot of rough paper, 0 to 255, for a square whose edges
 * meet. Always the same, because old drawings are drawn with it too.
 */
fun grain(side: Int): IntArray {
    val chance = Random(7)
    val noise = FloatArray(side * side) { chance.nextFloat() }
    fun at(from: FloatArray, x: Int, y: Int) = from[Math.floorMod(y, side) * side + Math.floorMod(x, side)]
    // Specks of a few pixels rather than single ones, which would only look grey.
    val specks = FloatArray(side * side) { i ->
        val x = i % side
        val y = i / side
        var sum = 0f
        for (dy in -1..1) for (dx in -1..1) sum += at(noise, x + dx, y + dy) * (if (dx == 0 && dy == 0) 2 else 1)
        sum / 10
    }
    // Averages lie close to a half. Spread them out again, so that some spots of paper stay bare.
    return IntArray(side * side) { (255 * (0.62f + (specks[it] - 0.5f) * 4.5f)).toInt().coerceIn(20, 255) }
}
