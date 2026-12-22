package com.example.carwithin.core.media

import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.view.Surface
import com.example.carwithin.core.media.audio.CarLifeAudioRouting
import com.example.carwithin.core.media.video.FrameBuffer
import com.example.carwithin.core.media.video.VideoFanout
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.profile.OutputDisplayArea
import com.example.carwithin.core.model.profile.StreamProfile
import com.example.carwithin.core.media.video.PreviewFrameSource
import com.example.carwithin.core.session.port.CarLifeMediaListener
import com.example.carwithin.core.session.port.CarLifeMediaPort
import com.example.carwithin.core.session.port.FrameSource
import com.example.carwithin.core.session.port.VideoFeedResult

/**
 * CarLife media implementation: preview Surface decoding, instrument Bitmap decoding into a
 * [FrameBuffer], first-picture detection and media/navigation audio routing.
 */
class CarLifeMediaSession(
    callbackHandler: Handler,
    host: HostSpec?,
    audioManager: AudioManager?,
    physicalOutput: (() -> AudioDeviceInfo?)?,
    private val profile: StreamProfile?,
    private val listener: CarLifeMediaListener,
) : CarLifeMediaPort {

    val frames = FrameBuffer()
    private val audio = CarLifeAudioRouting(host, audioManager, callbackHandler, physicalOutput)
    private val video = VideoFanout(callbackHandler, object : VideoFanout.Listener {
        override fun onBitmap(bitmap: Bitmap) = frames.update(bitmap)
        override fun onInstrumentDecoderError(message: String) = listener.onInstrumentDecoderError(message)
    })
    private var received = 0L

    val hasPicture: Boolean get() = video.hasPicture
    val receivedFrames: Long get() = received
    val renderedFrames: Long get() = video.renderedFrames
    val droppedFrames: Long get() = video.droppedFrames
    val previewWidth: Int get() = video.previewWidth
    val previewHeight: Int get() = video.previewHeight
    val needsKeyFrame: Boolean get() = video.needsKeyFrame

    override fun attachPreview(surface: Surface?) = video.attachPreview(surface)

    override fun frameSource(profile: StreamProfile, displayArea: OutputDisplayArea): FrameSource =
        PreviewFrameSource(frames, profile, displayArea)

    override fun onVideoInit(width: Int, height: Int, fps: Int) = Unit

    override fun feedVideo(bytes: ByteArray, ptsUs: Long, width: Int, height: Int): VideoFeedResult {
        received++
        val firstPicture = video.feed(bytes, ptsUs, width, height)
        return VideoFeedResult(
            firstPicture = firstPicture,
            hasPicture = video.hasPicture,
            width = width,
            height = height,
            receivedFrames = received,
            renderedFrames = video.renderedFrames,
            droppedFrames = video.droppedFrames,
            previewWidth = video.previewWidth,
            previewHeight = video.previewHeight,
            needsKeyFrame = video.needsKeyFrame,
        )
    }

    override fun setInstrumentEnabled(enabled: Boolean) {
        if (video.isInstrumentEnabled == enabled) return
        frames.clear()
        video.setInstrumentEnabled(enabled, profile)
    }

    override fun onAudioFormat(navigation: Boolean, rate: Int, channels: Int, format: Int) =
        audio.configure(navigation, rate, channels, format)

    override fun onAudioFrame(navigation: Boolean, data: ByteArray, aac: Boolean) =
        audio.accept(navigation, data, aac)

    override fun onAudioStopped(navigation: Boolean, pause: Boolean) =
        audio.stopped(navigation, pause)

    override fun close() {
        audio.close()
        video.close()
        frames.clear()
    }
}
