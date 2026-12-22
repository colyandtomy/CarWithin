package com.example.carwithin.core.session.port

import android.graphics.Bitmap
import com.example.carwithin.core.model.profile.MediaSize
import com.example.carwithin.core.model.profile.StreamProfile

/** Validated H.264 encoder parameters built from the negotiated media size and output profile. */
data class EncoderConfig(
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrate: Int,
    val avcLevel: Int,
) {
    init {
        require(width >= 64 && height >= 64 && width <= 1920 && height <= 1920 &&
            width % 2 == 0 && height % 2 == 0) { "宽高须为允许范围内的偶数，总像素不超过1920×1080" }
        require(fps in 5..30) { "帧率5–30" }
        require(bitrate in 250_000..8_000_000) { "码率250–8000kbps" }
        require(avcLevel == 30 || avcLevel == 31 || avcLevel == 40) { "不支持的 H.264 Level：$avcLevel" }
    }

    companion object {
        fun from(profile: StreamProfile, mediaSize: MediaSize): EncoderConfig = EncoderConfig(
            width = mediaSize.width,
            height = mediaSize.height,
            fps = profile.fps(),
            bitrate = profile.bitrate(),
            avcLevel = StreamProfile.avcLevel(mediaSize.width, mediaSize.height, profile.fps()),
        )
    }
}

/** One encoded access unit ready to be written to the EasyConn video channel. */
data class EncodedFrame(val annexB: ByteArray, val key: Boolean, val ptsUs: Long)

/** Logs emitted while configuring/coding; statistics stay in the session runner. */
fun interface EncoderListener {
    fun log(message: String)
}

interface EncoderPort : AutoCloseable {
    fun start()
    fun requestSyncFrame()

    /** Returns true when the frame was queued to the encoder (GPU path always accepts). */
    fun submit(bitmap: Bitmap, ptsUs: Long, changed: Boolean): Boolean
    fun drain(): List<EncodedFrame>
    override fun close()
}

fun interface EncoderFactory {
    fun create(config: EncoderConfig, listener: EncoderListener): EncoderPort
}
