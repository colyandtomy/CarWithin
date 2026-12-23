package com.example.carwithin.core.session.output

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.example.carwithin.core.model.profile.StreamProfile
import com.example.carwithin.core.protocol.pacing.FramePacing
import com.example.carwithin.core.protocol.port.OutputTransport
import com.example.carwithin.core.session.port.Clock
import com.example.carwithin.core.session.port.EncoderConfig
import com.example.carwithin.core.session.port.EncoderFactory
import com.example.carwithin.core.session.port.EncoderListener
import com.example.carwithin.core.session.port.EncoderPort
import com.example.carwithin.core.session.port.FrameSource
import java.util.concurrent.locks.LockSupport

/** Callbacks of one instrument output session (mirrors the verified InstrumentOutput wiring). */
interface OutputListener {
    fun log(message: String)
    fun stats(message: String)
    fun geometry(width: Int, height: Int) {}
    fun acknowledged(elapsedMs: Long) {}
    fun transportLost(reason: String) { finished(reason) }
    fun finished(reason: String? = null)
    fun report(report: StreamStatsReport) {}
}

/**
 * The single output-session loop: connects the transport, starts the encoder, paces frames,
 * sends encoded access units and reports stats. Execution order, pacing and exception wording
 * match the verified baseline MirrorSession.run().
 */
class OutputSessionRunner(
    private val transport: OutputTransport,
    private val encoderFactory: EncoderFactory,
    private val source: FrameSource,
    private val profile: StreamProfile,
    private val listener: OutputListener,
    private val clock: Clock,
    private val bitmapFactory: (Int, Int) -> Bitmap = { width, height ->
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    },
    private val canvasFactory: (Bitmap) -> Canvas = { bitmap -> Canvas(bitmap) },
    private val parkNanos: (Long) -> Unit = { nanos -> LockSupport.parkNanos(nanos) },
) : Runnable {
    @Volatile
    private var stopped = false

    fun stop() {
        stopped = true
        transport.cancelFrameRead()
    }

    override fun run() {
        var encoder: EncoderPort? = null
        var bitmap: Bitmap? = null
        val stats = StreamStats()
        try {
            if (stopped) return
            val mediaSize = transport.connect()
            val width = mediaSize.width
            val height = mediaSize.height
            listener.stats("EasyConn 仪表已协商 $width×$height，等待画面")
            listener.geometry(width, height)
            val config = EncoderConfig.from(profile, mediaSize)
            val port = encoderFactory.create(config, EncoderListener { message -> listener.log(message) })
            encoder = port
            port.start()
            val frameBitmap = bitmapFactory(config.width, config.height)
            bitmap = frameBitmap
            val canvas = canvasFactory(frameBitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val began = clock.elapsedMs()
            var nextFrame = began
            var nextSync = began + 500
            var lastSubmittedAt = -1L
            stats.begin(began)
            while (!stopped) {
                val now = clock.elapsedMs()
                if (stats.inFlightCount < 2 &&
                    FramePacing.shouldSubmit(now, nextFrame, lastSubmittedAt, source.hasFreshFrame(), profile.fps())
                ) {
                    if (now >= nextSync) {
                        port.requestSyncFrame()
                        nextSync = now + 500
                    }
                    val drawStartedNs = clock.elapsedNs()
                    val ptsUs = (now - began) * 1000
                    // freshFrame() must be read after draw(): the source flags a new frame while
                    // drawing, and submitted() clears the flag once the frame has been queued.
                    val drawn = source.draw(canvas, paint, stats.submitted)
                    val fresh = drawn && source.freshFrame()
                    val accepted = drawn && port.submit(frameBitmap, ptsUs, fresh)
                    if (accepted) {
                        val queuedNs = clock.elapsedNs()
                        val captured = source.captureStartedNs()
                        val ready = source.readyNs()
                        val pending = PendingFrame(
                            capturedNs = if (captured > 0) captured else drawStartedNs,
                            readyNs = if (ready > 0) ready else drawStartedNs,
                            drawStartedNs = drawStartedNs,
                            queuedNs = queuedNs,
                            fresh = fresh,
                        )
                        stats.onQueued(ptsUs, pending)
                        source.submitted()
                        lastSubmittedAt = now
                        nextFrame = FramePacing.nextDeadline(now, nextFrame, profile.fps())
                    }
                }
                for (frame in port.drain()) {
                    val pending = stats.onEncoded(frame.ptsUs, clock.elapsedNs())
                    val sendStartedNs = clock.elapsedNs()
                    transport.sendFrame(frame.annexB)
                    val sentNs = clock.elapsedNs()
                    stats.onSent(frame.annexB.size, frame.key, sendStartedNs, sentNs, pending)
                }
                val report = stats.sample(clock.elapsedMs(), source.freshFrames(), profile.fps(), source.maxReadyGapNs())
                if (report != null) {
                    listener.report(report)
                    listener.stats(StreamStatsFormatter.status(report))
                    for (line in StreamStatsFormatter.lines(report)) listener.log(line)
                }
                parkNanos(1_000_000L)
            }
            listener.log("发送结束：来源更新 ${stats.sourceFrames} 帧，编码 ${stats.frames} 帧，封包 ${stats.packets} 个（TCP）")
        } catch (failure: Exception) {
            if (!stopped) listener.log("会话失败：${failure.javaClass.simpleName} / ${failure.message}")
        } finally {
            runCatching { transport.close() }
            encoder?.let { port -> runCatching { port.close() } }
            bitmap?.let { frame -> runCatching { frame.recycle() } }
            runCatching { source.close() }
            listener.finished(null)
        }
    }
}
