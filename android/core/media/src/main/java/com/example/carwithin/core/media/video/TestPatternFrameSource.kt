package com.example.carwithin.core.media.video

import android.graphics.Canvas
import android.graphics.Paint
import com.example.carwithin.core.session.port.FrameSource

/** Animated test pattern source used when no CarLife preview is attached. */
class TestPatternFrameSource(private val fps: Int = TestPatternRenderer.FPS) : FrameSource {
    override fun draw(canvas: Canvas, paint: Paint, frame: Int): Boolean {
        canvas.save()
        canvas.scale(canvas.width / 848f, canvas.height / 480f)
        TestPatternRenderer.draw(canvas, paint, frame, fps)
        canvas.restore()
        return true
    }

    override fun hasFreshFrame(): Boolean = true
    override fun freshFrame(): Boolean = true
    override fun freshFrames(): Long = -1L
}
