package com.example.carwithin.core.media.video

import android.graphics.Bitmap
import android.os.Handler
import android.view.Surface
import com.example.carwithin.core.model.profile.StreamProfile
import com.example.carwithin.core.protocol.avc.Avc

/**
 * Fans one CarLife Annex-B access unit out to the preview Surface decoder, the optional
 * instrument Bitmap decoder and SPS/PPS cache, preserving the verified ordering and
 * waiting-for-keyframe behaviour.
 */
class VideoFanout(
    callbackHandler: Handler,
    private val listener: Listener,
) : AutoCloseable {
    interface Listener {
        fun onBitmap(bitmap: Bitmap)
        fun onInstrumentDecoderError(message: String)
        fun onInstrumentDecoderReady(width: Int, height: Int) {}
        fun onInstrumentFrameRendered(totalFrames: Long, luminance: Int) {}
    }

    private val surfaceDecoder = SurfaceAvcDecoder(callbackHandler)
    private var instrumentDecoder: H264Decoder? = null
    private var instrumentWaitingForKey = false
    private var sps: ByteArray? = null
    private var pps: ByteArray? = null
    private var closed = false

    var hasPicture: Boolean = false
        private set
    var lastPts: Long = 0
        private set
    val isInstrumentEnabled: Boolean get() = instrumentDecoder != null
    val renderedFrames: Long get() = surfaceDecoder.framesRendered
    val previewWidth: Int get() = surfaceDecoder.width
    val previewHeight: Int get() = surfaceDecoder.height
    val droppedFrames: Long get() = surfaceDecoder.dropped
    val needsKeyFrame: Boolean get() = surfaceDecoder.needsKeyFrame

    @Synchronized
    fun attachPreview(surface: Surface?) = surfaceDecoder.attach(surface)

    /** Converts and fans out one frame. Returns true on the first complete key frame. */
    @Synchronized
    fun feed(data: ByteArray, ptsUs: Long, width: Int, height: Int): Boolean {
        if (closed) return false
        val bytes = Avc.annexB(data)
        lastPts = ptsUs
        val key = Avc.hasNal(bytes, 5)
        sps = Avc.parameterSet(bytes, 7) ?: sps
        pps = Avc.parameterSet(bytes, 8) ?: pps
        var firstPicture = false
        if (key && sps != null && pps != null && !hasPicture) {
            hasPicture = true
            firstPicture = true
        }
        surfaceDecoder.feed(bytes, key, sps, pps, ptsUs, width, height)
        feedInstrument(bytes, key, ptsUs, width, height)
        return firstPicture
    }

    @Synchronized
    fun setInstrumentEnabled(enabled: Boolean, profile: StreamProfile?) {
        if ((instrumentDecoder != null) == enabled) return
        instrumentDecoder?.release()
        instrumentDecoder = if (enabled) createInstrumentDecoder(profile) else null
        instrumentWaitingForKey = enabled
    }

    private fun createInstrumentDecoder(profile: StreamProfile?): H264Decoder {
        var next: H264Decoder? = null
        val decoderListener = object : H264Decoder.Listener {
            override fun onDecoderReady(width: Int, height: Int) {
                if (instrumentDecoder === next && next != null) listener.onInstrumentDecoderReady(width, height)
            }

            override fun onFrameRendered(totalFrames: Long, luminance: Int) {
                if (instrumentDecoder === next && next != null) {
                    listener.onInstrumentFrameRendered(totalFrames, luminance)
                }
            }

            override fun onBitmap(bitmap: Bitmap) = listener.onBitmap(bitmap)

            override fun onDecoderError(message: String) {
                if (instrumentDecoder === next && next != null) listener.onInstrumentDecoderError(message)
            }
        }
        next = if (profile != null) {
            H264Decoder(decoderListener, profile.width(), profile.height(), profile.fps() + 2)
        } else {
            H264Decoder(decoderListener, 960, 960, 30)
        }
        return next
    }

    private fun feedInstrument(bytes: ByteArray, key: Boolean, ptsUs: Long, width: Int, height: Int) {
        val decoder = instrumentDecoder ?: return
        var frame = bytes
        if (instrumentWaitingForKey) {
            if (!key) return
            val serial = sps ?: return
            val picture = pps ?: return
            frame = Avc.join(Avc.join(serial, picture), bytes)
            instrumentWaitingForKey = false
        }
        decoder.feed(frame, 0, frame.size, ptsUs, width, height)
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        surfaceDecoder.closeCodec()
        instrumentDecoder?.release()
        instrumentDecoder = null
    }
}
