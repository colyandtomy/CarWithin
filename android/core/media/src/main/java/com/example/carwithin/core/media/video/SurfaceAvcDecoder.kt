package com.example.carwithin.core.media.video

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Handler
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong

/** Used by one CarLife session. Call feed, attach and close under the owning fanout's lock. */
internal class SurfaceAvcDecoder(private val callbackHandler: Handler) {
    private var surface: Surface? = null
    private var codec: MediaCodec? = null
    @Volatile private var activeDecoder: MediaCodec? = null
    private val rendered = AtomicLong()
    val framesRendered: Long get() = rendered.get()
    val needsKeyFrame: Boolean
        @Synchronized get() = surface?.isValid == true && codec == null
    var dropped = 0L
        private set
    @Volatile var width = 0
        private set
    @Volatile var height = 0
        private set

    @Synchronized
    fun attach(next: Surface?) {
        if (next === surface) return
        closeCodec()
        surface = next
    }

    @Synchronized
    fun feed(data: ByteArray, key: Boolean, sps: ByteArray?, pps: ByteArray?, pts: Long, w: Int, h: Int) {
        val output = surface?.takeIf { it.isValid } ?: return
        if (codec == null) {
            if (!key || sps == null || pps == null) return
            val decoder = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            try {
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h)
                format.setByteBuffer("csd-0", ByteBuffer.wrap(sps))
                format.setByteBuffer("csd-1", ByteBuffer.wrap(pps))
                format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 2 * 1024 * 1024)
                decoder.configure(format, output, null, 0)
                decoder.setOnFrameRenderedListener({ instance, _, _ ->
                    if (activeDecoder === instance) rendered.incrementAndGet()
                }, callbackHandler)
                decoder.start()
                codec = decoder
                activeDecoder = decoder
                width = w
                height = h
            } catch (failure: Exception) {
                decoder.release()
                throw failure
            }
        }
        val decoder = checkNotNull(codec)
        val index = try {
            drain(decoder)
            decoder.dequeueInputBuffer(10_000)
        } catch (error: IllegalStateException) {
            onCodecUnavailable(error)
            return
        }
        if (index < 0) {
            dropped++
            closeCodec()
            return
        }
        val buffer = try {
            decoder.getInputBuffer(index)
        } catch (error: IllegalStateException) {
            onCodecUnavailable(error)
            return
        }
        if (buffer == null) {
            onCodecUnavailable(IllegalStateException("解码器输入缓冲区为空"))
            return
        }
        buffer.clear()
        check(buffer.remaining() >= data.size) { "CarLife 视频帧大于解码缓冲区" }
        buffer.put(data)
        try {
            decoder.queueInputBuffer(index, 0, data.size, pts, 0)
            drain(decoder)
        } catch (error: IllegalStateException) {
            onCodecUnavailable(error)
        }
    }

    /**
     * A stop/release race with a surface swap must never surface as a stream format error:
     * drop this frame and let the next key frame rebuild the codec on the new surface.
     */
    private fun onCodecUnavailable(error: IllegalStateException) {
        Log.w(TAG, "预览解码器不可用，丢弃当前帧: ${error.message}")
        closeCodec()
    }

    private fun drain(decoder: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (true) {
            val index = decoder.dequeueOutputBuffer(info, 0)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val format = decoder.outputFormat
                width = size(format, MediaFormat.KEY_WIDTH, "crop-left", "crop-right")
                height = size(format, MediaFormat.KEY_HEIGHT, "crop-top", "crop-bottom")
                continue
            }
            if (index < 0) return
            decoder.releaseOutputBuffer(index, info.size > 0)
        }
    }

    private fun size(format: MediaFormat, dimension: String, start: String, end: String): Int {
        if (!format.containsKey(end)) return format.getInteger(dimension)
        return format.getInteger(end) + 1 - if (format.containsKey(start)) format.getInteger(start) else 0
    }

    @Synchronized
    fun closeCodec() {
        val decoder = codec ?: return
        codec = null
        activeDecoder = null
        runCatching { decoder.stop() }
        decoder.release()
    }

    private companion object {
        const val TAG = "CarWithinPreview"
    }
}
