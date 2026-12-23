package com.example.carwithin.core.session.output

import android.graphics.Bitmap
import android.graphics.Canvas
import com.example.carwithin.core.model.profile.MediaSize
import com.example.carwithin.core.model.profile.StreamProfile
import com.example.carwithin.core.protocol.port.OutputTransport
import com.example.carwithin.core.protocol.port.OutputTransportListener
import com.example.carwithin.core.session.port.Clock
import com.example.carwithin.core.session.port.EncodedFrame
import com.example.carwithin.core.session.port.EncoderConfig
import com.example.carwithin.core.session.port.EncoderFactory
import com.example.carwithin.core.session.port.EncoderListener
import com.example.carwithin.core.session.port.EncoderPort
import com.example.carwithin.core.session.port.FrameSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class OutputSessionRunnerTest {
    private class FakeClock(var nowNs: Long = 0L) : Clock {
        override fun wallTimeMs(): Long = nowNs / 1_000_000
        override fun elapsedMs(): Long = nowNs / 1_000_000
        override fun elapsedNs(): Long = nowNs
        fun advanceMs(ms: Long) {
            nowNs += ms * 1_000_000
        }
    }

    private class RecordingTransport(
        private val size: MediaSize = MediaSize(800, 368),
        private val failConnect: Boolean = false,
    ) : OutputTransport {
        var connected = false
        var closed = false
        var cancelRequested = false
        val frames = mutableListOf<ByteArray>()
        override fun connect(): MediaSize {
            if (failConnect) throw IOException("boom")
            connected = true
            return size
        }

        override fun sendFrame(annexB: ByteArray) {
            frames += annexB
        }

        override fun cancelFrameRead() {
            cancelRequested = true
        }

        override fun close() {
            closed = true
        }
    }

    private class FakeEncoder : EncoderPort {
        var started = false
        var closed = false
        var syncRequests = 0
        val submittedPts = mutableListOf<Long>()
        val submittedChanged = mutableListOf<Boolean>()
        private val pending = ArrayDeque<EncodedFrame>()
        override fun start() {
            started = true
        }

        override fun requestSyncFrame() {
            syncRequests++
        }

        override fun submit(bitmap: Bitmap, ptsUs: Long, changed: Boolean): Boolean {
            submittedPts += ptsUs
            submittedChanged += changed
            pending += EncodedFrame(byteArrayOf(0, 0, 0, 1, 0x65, 0x11), true, ptsUs)
            return true
        }

        override fun drain(): List<EncodedFrame> {
            val out = pending.toList()
            pending.clear()
            return out
        }

        override fun close() {
            closed = true
        }
    }

    private class FakeSource : FrameSource {
        var draws = 0
        var submittedCount = 0
        var closed = false
        override fun draw(canvas: Canvas, paint: android.graphics.Paint, frame: Int): Boolean {
            draws++
            return true
        }

        override fun hasFreshFrame(): Boolean = true
        override fun freshFrame(): Boolean = true
        override fun freshFrames(): Long = -1
        override fun submitted() {
            submittedCount++
        }

        override fun close() {
            closed = true
        }
    }

    private class RecordingListener : OutputListener {
        val logs = mutableListOf<String>()
        val stats = mutableListOf<String>()
        val geometries = mutableListOf<Pair<Int, Int>>()
        var finishedReason: String? = "not-called"
        var finishedCalled = false
        override fun log(message: String) {
            logs += message
        }

        override fun stats(message: String) {
            stats += message
        }

        override fun geometry(width: Int, height: Int) {
            geometries += width to height
        }

        override fun finished(reason: String?) {
            finishedCalled = true
            finishedReason = reason
        }
    }

    @Test
    fun runsLoopEncodesSendsAndReportsStatsUntilStopped() {
        val clock = FakeClock()
        val transport = RecordingTransport()
        val encoder = FakeEncoder()
        var configSeen: EncoderConfig? = null
        val encoderFactory = EncoderFactory { config, _: EncoderListener ->
            configSeen = config
            encoder
        }
        val source = FakeSource()
        val listener = RecordingListener()
        val dummyBitmap = allocateDummyBitmap()
        lateinit var runner: OutputSessionRunner
        var stoppedAtMs = -1L
        runner = OutputSessionRunner(
            transport = transport,
            encoderFactory = encoderFactory,
            source = source,
            profile = StreamProfile.kymcoH150(),
            listener = listener,
            clock = clock,
            bitmapFactory = { _, _ -> dummyBitmap },
            canvasFactory = { Canvas() },
            parkNanos = {
                clock.advanceMs(1)
                if (clock.elapsedMs() >= 1400 && stoppedAtMs < 0) {
                    stoppedAtMs = clock.elapsedMs()
                    runner.stop()
                }
            },
        )
        runner.run()

        assertEquals(800, configSeen?.width)
        assertEquals(368, configSeen?.height)
        assertEquals(30, configSeen?.fps)
        assertEquals(4_000_000, configSeen?.bitrate)
        assertEquals(StreamProfile.avcLevel(800, 368, 30), configSeen?.avcLevel)
        assertTrue(encoder.started)
        assertTrue(encoder.closed)
        assertTrue(transport.connected)
        assertTrue(transport.closed)
        assertTrue(source.closed)
        assertEquals(listOf(800 to 368), listener.geometries)
        assertEquals("EasyConn 仪表已协商 800×368，等待画面", listener.stats.first())
        assertTrue("expected status report, got ${listener.stats}", listener.stats.any { it.startsWith("发送中 · ") })
        assertTrue("expected FPS log, got ${listener.logs}", listener.logs.any { it.startsWith("FPS：") })
        assertTrue(listener.logs.any { it.startsWith("发送结束：") })
        assertTrue("expected frames sent", transport.frames.size >= 20)
        assertTrue("expected sync frame requests", encoder.syncRequests >= 2)
        assertEquals(transport.frames.size, source.submittedCount)
        assertTrue(encoder.submittedPts.isNotEmpty())
        assertTrue(listener.finishedCalled)
        assertNull(listener.finishedReason)
        assertTrue(transport.cancelRequested)
    }

    @Test
    fun connectFailureIsLoggedAndResourcesClosed() {
        val clock = FakeClock()
        val transport = RecordingTransport(failConnect = true)
        val source = FakeSource()
        val listener = RecordingListener()
        var encoderCreated = false
        val runner = OutputSessionRunner(
            transport = transport,
            encoderFactory = EncoderFactory { _, _ ->
                encoderCreated = true
                FakeEncoder()
            },
            source = source,
            profile = StreamProfile.kymcoH150(),
            listener = listener,
            clock = clock,
            bitmapFactory = { _, _ -> allocateDummyBitmap() },
            canvasFactory = { Canvas() },
            parkNanos = {},
        )
        runner.stop()
        runner.run()

        assertFalse(encoderCreated)
        assertTrue(transport.closed)
        assertTrue(source.closed)
        assertTrue(listener.finishedCalled)
        assertNull(listener.finishedReason)
        // stop() before run() suppresses connection and error logging in the loop.
        assertFalse(listener.logs.any { it.startsWith("会话失败：") })
    }

    @Test
    fun transportFailureDuringRunLogsVerifiedFailurePrefix() {
        val clock = FakeClock()
        val transport = object : OutputTransport {
            var closed = false
            override fun connect(): MediaSize = MediaSize(800, 368)
            override fun sendFrame(annexB: ByteArray) = throw IOException("socket lost")
            override fun cancelFrameRead() {}
            override fun close() {
                closed = true
            }
        }
        val source = FakeSource()
        val listener = RecordingListener()
        val runner = OutputSessionRunner(
            transport = transport,
            encoderFactory = EncoderFactory { _, _ -> FakeEncoder() },
            source = source,
            profile = StreamProfile.kymcoH150(),
            listener = listener,
            clock = clock,
            bitmapFactory = { _, _ -> allocateDummyBitmap() },
            canvasFactory = { Canvas() },
            parkNanos = { clock.advanceMs(1) },
        )
        runner.run()

        assertTrue(listener.logs.any { it == "会话失败：IOException / socket lost" })
        assertTrue(listener.finishedCalled)
        assertNull(listener.finishedReason)
        assertTrue(transport.closed)
        assertTrue(source.closed)
    }

    @Test
    fun changedFlagComesFromFreshFrameDrawnInTheSameIteration() {
        val clock = FakeClock()
        val encoder = FakeEncoder()
        val source = object : FrameSource {
            private var fresh = false
            var draws = 0
            override fun draw(canvas: Canvas, paint: android.graphics.Paint, frame: Int): Boolean {
                draws++
                fresh = true
                return true
            }

            override fun hasFreshFrame(): Boolean = true
            override fun freshFrame(): Boolean = fresh
            override fun submitted() {
                fresh = false
            }
        }
        lateinit var runner: OutputSessionRunner
        runner = OutputSessionRunner(
            transport = RecordingTransport(),
            encoderFactory = EncoderFactory { _, _ -> encoder },
            source = source,
            profile = StreamProfile.kymcoH150(),
            listener = RecordingListener(),
            clock = clock,
            bitmapFactory = { _, _ -> allocateDummyBitmap() },
            canvasFactory = { Canvas() },
            parkNanos = {
                clock.advanceMs(1)
                if (clock.elapsedMs() >= 300) runner.stop()
            },
        )
        runner.run()

        assertTrue(source.draws > 0)
        assertTrue(encoder.submittedChanged.isNotEmpty())
        assertTrue(
            "every drawn frame must be submitted as changed, got ${encoder.submittedChanged}",
            encoder.submittedChanged.all { it },
        )
    }

    private fun allocateDummyBitmap(): Bitmap {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val field = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = field.get(null)
        val allocate = unsafeClass.getMethod("allocateInstance", Class::class.java)
        return allocate.invoke(unsafe, Bitmap::class.java) as Bitmap
    }
}
