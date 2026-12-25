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

    override fun get(clientTextureId: String): Bitmap? = if (clientTextureId == GRAIN) tile else null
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
