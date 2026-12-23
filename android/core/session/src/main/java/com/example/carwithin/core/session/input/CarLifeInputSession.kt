package com.example.carwithin.core.session.input

import android.view.Surface
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.profile.CanvasSize
import com.example.carwithin.core.model.profile.StreamProfile
import com.example.carwithin.core.protocol.port.CarLifeProtocol
import com.example.carwithin.core.protocol.port.CarLifeProtocolFactory
import com.example.carwithin.core.session.port.CarLifeMediaFactory
import com.example.carwithin.core.session.port.CarLifeMediaListener
import com.example.carwithin.core.session.port.CarLifeMediaPort
import com.example.carwithin.core.session.port.Clock
import com.example.carwithin.core.session.port.VideoFeedResult
import com.example.carwithin.vendor.carlife.CarLifeLink
import java.util.Locale
import java.util.concurrent.Executor

/**
 * One CarLife input session: immutable configuration plus the protocol adapter and media port.
 * Callback identity replaces the legacy `source === session` checks in the engine controller.
 */
class CarLifeInputSession(
    val id: Long,
    val host: HostSpec?,
    val retryStarterRestart: Boolean,
    val fallback: CanvasSize?,
    requestedWidth: Int,
    requestedHeight: Int,
    val fps: Int,
    private val profile: StreamProfile,
    protocolFactory: CarLifeProtocolFactory,
    mediaFactory: CarLifeMediaFactory,
    private val clock: Clock,
    private val protocolExecutor: Executor,
    private val post: (() -> Unit) -> Unit,
    private val previewLog: (String) -> Unit,
    private val events: Events,
) : CarLifeLink.Callback {
    interface Events {
        fun onState(session: CarLifeInputSession, message: String)
        fun onVideoInit(session: CarLifeInputSession, width: Int, height: Int, fps: Int)
        fun onFirstPicture(session: CarLifeInputSession)
        fun onVideoStats(
            session: CarLifeInputSession,
            description: String,
            width: Int,
            height: Int,
            receivedFps: Double,
            previewFps: Double,
        )

        fun onUnsupportedCanvas(session: CarLifeInputSession, width: Int, height: Int)
        fun onFormatError(session: CarLifeInputSession, message: String)
        fun onClosed(session: CarLifeInputSession, reason: String)
        fun onInstrumentDecoderError(session: CarLifeInputSession, message: String)
    }

    val requested: CanvasSize = requestedWidth to requestedHeight
    val media: CarLifeMediaPort
    val link: CarLifeProtocol
    val startedAtMs: Long = clock.elapsedMs()

    @Volatile
    private var width = requestedWidth

    @Volatile
    private var height = requestedHeight

    @Volatile
    private var initialized = false

    @Volatile
    private var negotiatedFps = fps

    @Volatile
    private var closed = false

    @Volatile
    private var pictureReady = false

    private var instrumentEnabled = false
    private var lastPts = 0L
    private var lastReport = 0L
    private var lastReceived = 0L
    private var lastRendered = 0L
    @Volatile
    private var lastRequested = 0L

    val hasPicture: Boolean get() = pictureReady
    val isInitialized: Boolean get() = initialized
    val isClosed: Boolean get() = closed
    fun canvasWidth(): Int = width
    fun canvasHeight(): Int = height
    fun negotiatedFps(): Int = negotiatedFps

    init {
        media = mediaFactory.create(host, profile, object : CarLifeMediaListener {
            override fun onInstrumentDecoderError(message: String) {
                post { events.onInstrumentDecoderError(this@CarLifeInputSession, message) }
            }
        })
        link = protocolFactory.create(requestedWidth, requestedHeight, fps, this).also { it.configure(host) }
    }

    @Synchronized
    fun attach(surface: Surface?) {
        if (!closed) media.attachPreview(surface)
    }

    @Synchronized
    fun setInstrumentEnabled(enabled: Boolean) {
        if (closed || instrumentEnabled == enabled) return
        instrumentEnabled = enabled
        media.setInstrumentEnabled(enabled)
        if (enabled) protocolExecutor.execute { requestFrame() }
    }

    fun requestFrame() {
        if (!link.isClosed) {
            lastRequested = clock.elapsedMs()
            link.requestKeyframe()
        }
    }

    fun touch(action: Int, x: Int, y: Int): Boolean = link.touch(action, x, y)

    override fun onState(message: String) {
        post { events.onState(this, message) }
    }

    override fun onVideoInit(width: Int, height: Int, fps: Int) {
        if (width !in 16..3840 || height !in 16..2160) {
            post { events.onUnsupportedCanvas(this, width, height) }
            return
        }
        synchronized(this) {
            initialized = true
            this.width = width
            this.height = height
            this.negotiatedFps = fps
        }
        media.onVideoInit(width, height, fps)
        post { events.onVideoInit(this, width, height, fps) }
    }

    @Synchronized
    override fun onVideoFrame(data: ByteArray, timestampSec: Long) {
        if (closed) return
        try {
            lastPts = maxOf(lastPts + 1, clock.elapsedNs() / 1000)
            val result = media.feedVideo(data, lastPts, width, height)
            if (result.firstPicture) {
                pictureReady = true
                post { events.onFirstPicture(this) }
            }
            report(result, width, height)
        } catch (error: Exception) {
            post { events.onFormatError(this, "CarLife 视频格式异常 · ${error.message}") }
        }
    }

    override fun onAudioFormat(navigation: Boolean, rate: Int, channels: Int, format: Int) =
        media.onAudioFormat(navigation, rate, channels, format)

    override fun onAudioFrame(navigation: Boolean, data: ByteArray, aac: Boolean) =
        media.onAudioFrame(navigation, data, aac)

    override fun onAudioStopped(navigation: Boolean, pause: Boolean) =
        media.onAudioStopped(navigation, pause)

    override fun onClosed(reason: String) {
        post { if (!closed) events.onClosed(this, reason) }
    }

    @Synchronized
    fun close() {
        closed = true
        runCatching { link.stop() }
        runCatching { media.close() }
    }

    private fun report(result: VideoFeedResult, sourceWidth: Int, sourceHeight: Int) {
        val now = clock.elapsedMs()
        if (lastReport == 0L) {
            lastReport = now
            return
        }
        val duration = now - lastReport
        if (duration < 1000) return
        val rendered = result.renderedFrames
        val actualWidth = result.previewWidth.takeIf { it > 0 } ?: sourceWidth
        val actualHeight = result.previewHeight.takeIf { it > 0 } ?: sourceHeight
        val receivedFps = (result.receivedFrames - lastReceived) * 1000.0 / duration
        val previewFps = (rendered - lastRendered) * 1000.0 / duration
        val description = String.format(
            Locale.ROOT,
            "CarLife %d×%d · 接收 %.1f / 预览 %.1f FPS",
            actualWidth,
            actualHeight,
            receivedFps,
            previewFps,
        )
        lastReport = now
        lastReceived = result.receivedFrames
        lastRendered = rendered
        previewLog(description + " · 解码输入丢帧 " + result.droppedFrames)
        post { events.onVideoStats(this, description, actualWidth, actualHeight, receivedFps, previewFps) }
        if (result.needsKeyFrame && now - lastRequested >= 1000) {
            lastRequested = now
            protocolExecutor.execute { requestFrame() }
        }
    }
}
