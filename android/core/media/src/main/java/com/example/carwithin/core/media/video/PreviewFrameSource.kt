package com.example.carwithin.core.media.video

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.example.carwithin.core.model.profile.OutputDisplayArea
import com.example.carwithin.core.model.profile.StreamProfile
import com.example.carwithin.core.session.port.FrameSource

/**
 * Composes the cached CarLife preview frame onto the encoder canvas: black background, optional
 * display-area margins and StreamProfile FIT/CROP/STRETCH placement. Only redraws on new frames;
 * static content repeats the last picture for the pacer.
 */
class PreviewFrameSource(
    private val buffer: FrameBuffer,
    private val profile: StreamProfile,
    private val displayArea: OutputDisplayArea,
) : FrameSource {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var drawn = -1L
    private var fresh = false
    private var updates = 0L
    private val area = RectF()

    override fun draw(canvas: Canvas, paint: Paint, frame: Int): Boolean = synchronized(buffer.lock) {
        val picture = buffer.bitmap ?: return@synchronized false
        if (drawn != buffer.serial) {
            val display = displayArea.bounded(canvas.width, canvas.height)
            val usableWidth = canvas.width - display.left - display.right
            val usableHeight = canvas.height - display.top - display.bottom
            val bounds = profile.rect(picture.width, picture.height, usableWidth, usableHeight)
            area.set(
                display.left + bounds[0], display.top + bounds[1],
                display.left + bounds[2], display.top + bounds[3],
            )
            canvas.drawColor(Color.BLACK)
            canvas.save()
            canvas.clipRect(
                display.left, display.top,
                canvas.width - display.right, canvas.height - display.bottom,
            )
            canvas.drawBitmap(picture, null, area, this@PreviewFrameSource.paint)
            canvas.restore()
            drawn = buffer.serial
            fresh = true
            updates++
        }
        true
    }

    override fun hasFreshFrame(): Boolean = synchronized(buffer.lock) {
        buffer.bitmap != null && (drawn != buffer.serial || fresh)
    }

    override fun freshFrame(): Boolean = fresh

    override fun observeFrames(listener: Runnable?): Boolean = synchronized(buffer.lock) {
        buffer.setObserver(listener)
        true
    }

    override fun freshFrames(): Long = updates

    override fun submitted() {
        fresh = false
    }
}
