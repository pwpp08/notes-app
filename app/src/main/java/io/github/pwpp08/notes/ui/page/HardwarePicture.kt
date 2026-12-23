package io.github.pwpp08.notes.ui.page

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader

/**
 * Draws into a picture with the graphics chip, away from the screen. Android's ink cannot be
 * drawn into an ordinary bitmap. Null when the chip gives nothing back.
 */
fun hardwarePicture(width: Int, height: Int, draw: (Canvas) -> Unit): Bitmap? {
    val reader = ImageReader.newInstance(
        width, height, PixelFormat.RGBA_8888, 1,
        HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
    )
    val renderer = HardwareRenderer()
    val node = RenderNode("picture").apply { setPosition(0, 0, width, height) }
    try {
        draw(node.beginRecording())
        node.endRecording()
        renderer.setSurface(reader.surface)
        renderer.setContentRoot(node)
        renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        return reader.acquireNextImage()?.use { image ->
            image.hardwareBuffer?.use { buffer ->
                Bitmap.wrapHardwareBuffer(buffer, null)?.copy(Bitmap.Config.ARGB_8888, false)
            }
        }
    } finally {
        renderer.destroy()
        node.discardDisplayList()
        reader.close()
    }
}
