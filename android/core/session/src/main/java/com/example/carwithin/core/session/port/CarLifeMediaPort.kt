package com.example.carwithin.core.session.port

import android.view.Surface

/** Result of fanning a decoded CarLife video frame to preview, instrument decoder and stats. */
data class VideoFeedResult(
    val firstPicture: Boolean = false,
    val key: Boolean = false,
    val hasPicture: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
    val receivedFrames: Long = 0,
    val renderedFrames: Long = 0,
    val droppedFrames: Long = 0,
    val previewWidth: Int = 0,
    val previewHeight: Int = 0,
    val needsKeyFrame: Boolean = false,
)

/** Media-side input session: preview decoding, instrument transcoding and audio playback/routing. */
interface CarLifeMediaPort : AutoCloseable {
    fun attachPreview(surface: Surface?)
    fun onVideoInit(width: Int, height: Int, fps: Int)
    fun feedVideo(bytes: ByteArray, ptsUs: Long, width: Int, height: Int): VideoFeedResult
    fun setInstrumentEnabled(enabled: Boolean)
    fun onAudioFormat(navigation: Boolean, rate: Int, channels: Int, format: Int)
    fun onAudioFrame(navigation: Boolean, data: ByteArray, aac: Boolean)
    fun onAudioStopped(navigation: Boolean, pause: Boolean)
    override fun close()
}
