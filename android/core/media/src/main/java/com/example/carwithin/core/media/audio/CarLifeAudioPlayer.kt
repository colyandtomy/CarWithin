package com.example.carwithin.core.media.audio

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.util.Log
import java.nio.ByteBuffer

/**
 * One CarLife audio stream (media or navigation): AAC decode, PCM replay, backpressure and
 * optional routing/anti-recapture policy. Ported line by line from the verified CarLifeAudio.
 */
internal class CarLifeAudioPlayer(
    private val navigation: Boolean,
    private val excludeFromCapture: Boolean = false,
    private val physicalOutput: (() -> AudioDeviceInfo?)? = null,
    private val phoneUsage: Int = if (navigation) AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE
        else AudioAttributes.USAGE_MEDIA,
) {
    private var rate = 0
    private var channels = 0
    private var track: PhoneAudioOutput? = null
    private var draining: PhoneAudioOutput? = null
    private var codec: MediaCodec? = null
    private var closed = false
    private var reportedFailure = false

    @Synchronized
    fun configure(sampleRate: Int, channelConfig: Int, sampleFormat: Int) {
        if (closed) return
        val count = when (channelConfig) {
            1, AudioFormat.CHANNEL_OUT_MONO -> 1
            2, AudioFormat.CHANNEL_OUT_STEREO -> 2
            else -> 0
        }
        if (sampleRate !in rates || count == 0 || sampleFormat !in listOf(16, AudioFormat.ENCODING_PCM_16BIT)) {
            reset()
            Log.w("CarWithinAudio", "不支持的音频参数: ${sampleRate}/${channelConfig}/${sampleFormat}")
            return
        }
        if (rate == sampleRate && channels == count && track?.isClosed == false) {
            reportedFailure = false
            return
        }
        if (rate != 0 || track != null || codec != null) reset()
        channels = count
        rate = sampleRate
        reportedFailure = false
        Log.i("CarWithinAudio", "CarLife ${if (navigation) "导航" else "媒体"}音频已协商: ${rate} Hz / ${channels} 声道")
    }

    @Synchronized
    fun accept(bytes: ByteArray, aac: Boolean) {
        if (closed || rate == 0 || bytes.isEmpty() || bytes.size > 65536) return
        try {
            if (aac) decode(bytes) else play(bytes)
        } catch (failure: Exception) {
            if (!reportedFailure) {
                Log.w("CarWithinAudio", "CarLife 音频播放失败", failure)
                reportedFailure = true
            }
        }
    }

    private fun decode(bytes: ByteArray) {
        val decoder = codec ?: MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also { next ->
            try {
                val index = rates.indexOf(rate)
                val config = byteArrayOf(
                    (16 or (index shr 1)).toByte(),
                    (((index and 1) shl 7) or (channels shl 3)).toByte(),
                )
                val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels)
                format.setInteger(MediaFormat.KEY_IS_ADTS, 1)
                format.setByteBuffer("csd-0", ByteBuffer.wrap(config))
                next.configure(format, null, null, 0)
                next.start()
                codec = next
            } catch (failure: Exception) {
                next.release()
                throw failure
            }
        }
        val input = decoder.dequeueInputBuffer(5000)
        if (input >= 0) {
            val buffer = checkNotNull(decoder.getInputBuffer(input))
            buffer.clear()
            val size = if (bytes.size <= buffer.remaining()) bytes.size else 0
            if (size > 0) buffer.put(bytes)
            decoder.queueInputBuffer(input, 0, size, System.nanoTime() / 1000, 0)
        }
        val info = MediaCodec.BufferInfo()
        while (true) {
            val index = decoder.dequeueOutputBuffer(info, 0)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val format = decoder.outputFormat
                val outputRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                val outputChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                if (outputRate !in rates || outputChannels !in 1..2) return
                if (rate != outputRate || channels != outputChannels) {
                    track?.close()
                    track = null
                    rate = outputRate
                    channels = outputChannels
                }
                continue
            }
            if (index < 0) return
            try {
                decoder.getOutputBuffer(index)?.let { data ->
                    if (info.size > 0) {
                        data.position(info.offset)
                        data.limit(info.offset + info.size)
                        play(ByteArray(info.size).also { data.get(it) })
                    }
                }
            } finally {
                decoder.releaseOutputBuffer(index, false)
            }
        }
    }

    private fun play(pcm: ByteArray) {
        if (pcm.size % (channels * 2) != 0) return
        val player = track?.takeUnless { it.isClosed } ?: createOutput().also { track = it }
        player.send(pcm)
    }

    @Synchronized
    fun refreshRoute() {
        if (!closed && physicalOutput != null) track?.route(physicalOutput.invoke())
    }

    private fun createOutput(): PhoneAudioOutput {
        val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        val min = AudioTrack.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
        check(min > 0) { "不支持的输出格式" }
        val attributes = AudioAttributes.Builder().setUsage(phoneUsage)
        // CarWith captures the source mix. Keep our replay out of that same mix.
        if (excludeFromCapture && Build.VERSION.SDK_INT >= 29) {
            attributes.setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_NONE)
        }
        val bytesPerSecond = rate * channels * 2
        val targetBuffer = maxOf(min * 3, bytesPerSecond / 2)
        val output = AudioTrack.Builder()
            .setAudioAttributes(attributes.build())
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate).setChannelMask(mask).build()
            )
            .setBufferSizeInBytes(targetBuffer)
            .setTransferMode(AudioTrack.MODE_STREAM).build()
        if (Build.VERSION.SDK_INT >= 31) {
            // The application already primes this stream. Don't wait for a second
            // half-second buffer inside AudioTrack, especially for a one-packet prompt.
            runCatching { output.setStartThresholdInFrames(1) }
        }
        runCatching { physicalOutput?.invoke() }.getOrNull()?.let { device ->
            val accepted = output.setPreferredDevice(device)
            Log.i("CarWithinAudio", "本机音频输出偏好类型 ${device.type}，系统接受：$accepted")
        }
        return PhoneAudioOutput(
            output, bytesPerSecond,
            minOf(targetBuffer, output.bufferSizeInFrames * channels * 2),
        )
    }

    // A navigation end marker often follows the final PCM packet immediately.
    // Drain it in order, while explicit pause/close must still interrupt the worker.
    @Synchronized
    fun endPrompt() {
        if (!navigation) return
        draining?.close()
        draining = track
        track = null
        draining?.finish()
        codec?.release()
        codec = null
        rate = 0
    }

    @Synchronized
    fun pause() {
        draining?.close()
        draining = null
        track?.close()
        track = null
    }

    @Synchronized
    fun reset() {
        pause()
        codec?.release()
        codec = null
        rate = 0
    }

    @Synchronized
    fun close() {
        closed = true
        reset()
    }

    private companion object {
        val rates = listOf(
            96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050,
            16000, 12000, 11025, 8000, 7350,
        )
    }
}
