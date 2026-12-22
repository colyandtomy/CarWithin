package com.example.carwithin.core.session.port

import android.graphics.Canvas
import android.graphics.Paint

/** Source of raw frames for an output session (CarLife preview or animated test pattern). */
interface FrameSource : AutoCloseable {
    fun draw(canvas: Canvas, paint: Paint, frame: Int): Boolean
    fun hasFreshFrame(): Boolean
    fun freshFrame(): Boolean
    fun observeFrames(listener: Runnable?): Boolean = false
    fun freshFrames(): Long = -1
    fun submitted() {}
    fun captureStartedNs(): Long = 0
    fun readyNs(): Long = 0
    fun maxReadyGapNs(): Long = 0
    override fun close() {}
}
