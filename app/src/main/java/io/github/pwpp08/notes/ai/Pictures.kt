package io.github.pwpp08.notes.ai

import android.graphics.Bitmap
import android.os.Build
import java.io.ByteArrayOutputStream

/** Small enough to send in a moment and keep in the chat, sharp enough to read handwriting. */
fun Bitmap.webp(): ByteArray = ByteArrayOutputStream().also {
    @Suppress("DEPRECATION")
    compress(if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP, 82, it)
}.toByteArray()
