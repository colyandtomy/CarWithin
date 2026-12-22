package com.example.carwithin.core.media.video

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.example.carwithin.core.model.profile.OutputDisplayArea
import com.example.carwithin.core.model.profile.StreamProfile

/** Decoder-owned Bitmap cache with a monotonic serial and frame observer. */
class FrameBuffer {
    internal val lock = Any()
    internal var bitmap: Bitmap? = null
        private set
    internal var serial = 0L
        private set
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var frameObserver: Runnable? = null

    fun update(frame: Bitmap) {
        synchronized(lock) {
            val previous = bitmap
            val target: Bitmap = if (previous != null && previous.width == frame.width && previous.height == frame.height) {
                previous
            } else {
                previous?.recycle()
                Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888).also { bitmap = it }
            }
            Canvas(target).drawBitmap(frame, 0f, 0f, paint)
            serial++
            frameObserver?.run()
        }
    }

    fun clear() {
        synchronized(lock) {
            bitmap?.recycle()
            bitmap = null
            serial++
        }
    }

    internal fun setObserver(listener: Runnable?) {
        frameObserver = listener
    }

    fun source(profile: StreamProfile, displayArea: OutputDisplayArea): PreviewFrameSource =
        PreviewFrameSource(this, profile, displayArea)
}
