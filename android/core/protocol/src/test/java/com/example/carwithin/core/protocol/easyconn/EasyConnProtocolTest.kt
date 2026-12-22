package com.example.carwithin.core.protocol.easyconn

import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.instrument.KymcoH150Spec
import com.example.carwithin.core.model.profile.MediaSize
import com.example.carwithin.core.protocol.port.OutputTransportListener
import com.example.carwithin.core.protocol.route.InstrumentRoute
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

/** EasyConn/PXC framing, channels and identity behaviour ported from the verified baseline. */
class EasyConnProtocolTest {
    private class RecordingListener : OutputTransportListener {
        val logs = CopyOnWriteArrayList<String>()
        val stats = CopyOnWriteArrayList<String>()
        override fun log(message: String) {
            logs += message
        }

        override fun stats(message: String) {
            stats += message
        }
    }

    private class MemoryIdentityStore : InstrumentIdentityStore {
        private val values = mutableMapOf<String, String>()
        override fun loadPublic(): String? = values[Settings.PUBLIC]
        override fun loadPrivate(): String? = values[Settings.PRIVATE]
        override fun loadPhoneId(): String? = values[Settings.PHONE_ID]
        override fun save(publicKey: String, privateKey: String, phoneId: String): Boolean {
            values[Settings.PUBLIC] = publicKey
            values[Settings.PRIVATE] = privateKey
            values[Settings.PHONE_ID] = phoneId
            return true
        }

        private object Settings {
            const val PUBLIC = "public"
            const val PRIVATE = "private"
            const val PHONE_ID = "phone_id"
        }
    }

    private fun loopbackRoute() = InstrumentRoute(
        PeerTarget("KYMCO", "AA:BB:CC:DD:EE:FF"),
        "lo",
        InetAddress.getByName("127.0.0.1") as Inet4Address,
        InetAddress.getByName("127.0.0.1") as Inet4Address,
        null,
    )

    private fun connection(
        listener: OutputTransportListener = RecordingListener(),
        store: InstrumentIdentityStore = MemoryIdentityStore(),
    ) = EasyConnConnection(
        loopbackRoute(),
        KymcoH150Spec.profile,
        listener,
        store,
        DeviceDescriptor("Test", "Pixel", "14", "com.example.carwithin", 12),
    )

    @Test
    fun auxiliaryReconfigureAndHeartbeatRemainFramed() {
        val stream = ByteArrayOutputStream()
        stream.write(EasyConnFraming.auxiliary(16, 7, ByteArray(204)))
        stream.write(EasyConnFraming.auxiliary(112, 8, null))
        stream.write(EasyConnFraming.auxiliary(64, 9, null))
        stream.write(EasyConnFraming.auxiliary(16, 10, ByteArray(376)))
        stream.write(EasyConnFraming.auxiliary(112, 11, null))
        val input = object : ByteArrayInputStream(stream.toByteArray()) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(len, 3))
        }
        var frame = EasyConnFraming.readAuxiliary(input)
        assertEquals(16, frame.command())
        assertEquals(7, frame.token())
        assertEquals(204, frame.payload().size)
        assertEquals(112, EasyConnFraming.readAuxiliary(input).command())
        assertEquals(64, EasyConnFraming.readAuxiliary(input).command())
        frame = EasyConnFraming.readAuxiliary(input)
        assertEquals(16, frame.command())
        assertEquals(10, frame.token())
        assertEquals(376, frame.payload().size)
        assertEquals(112, EasyConnFraming.readAuxiliary(input).command())
        assertEquals(-1, input.read())
    }

    @Test(expected = IOException::class)
    fun oversizedAuxiliaryPayloadIsRejected() {
        val head = byteArrayOf(16, 0, 0, 0x80.toByte(), 0, 0, 0, 0)
        EasyConnFraming.readAuxiliary(ByteArrayInputStream(head))
    }

    @Test
    fun capturedHeartbeatIsExactAndStreamsCanFragment() {
        val captured = byteArrayOf(0, 0, 0, 112, 16, 0, 0, 0, 16, 0, 0, 112, 0, 0, 0, 0)
        assertArrayEquals(captured, EasyConnFraming.message(0x70000000, null))
        val fragmented = object : ByteArrayInputStream(captured) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(1, len))
        }
        assertEquals(0x70000000, EasyConnFraming.read(fragmented).command())
    }

    @Test
    fun coalescedControlFramesStaySeparate() {
        val out = ByteArrayOutputStream()
        out.write(EasyConnFraming.message(0x10000, null))
        out.write(EasyConnFraming.message(0x10010, "{}"))
        val input = ByteArrayInputStream(out.toByteArray())
        assertEquals(0x10000, EasyConnFraming.read(input).command())
        assertArrayEquals(byteArrayOf(123, 125), EasyConnFraming.read(input).payload())
        assertEquals(-1, input.read())
    }

    @Test(expected = IOException::class)
    fun corruptLengthFailsBeforeAllocating() {
        val packet = EasyConnFraming.message(1, null)
        packet[7] = 127
        EasyConnFraming.read(ByteArrayInputStream(packet))
    }

    @Test(expected = EOFException::class)
    fun partialHeaderFails() {
        EasyConnFraming.read(ByteArrayInputStream(ByteArray(10)))
    }

    @Test
    fun mediaNegotiationReplyAlignsSizeAndKeepsEncoderField() {
        val request = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(800).putShort(368).putInt(25).putInt(2)
            .put(ByteArray(17)).put(7).array()
        val reply = EasyConnMediaChannel.captureReply(request)
        val decoded = ByteBuffer.wrap(reply).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(9, reply.size)
        assertEquals(2, decoded.getInt(0))
        assertEquals(800, decoded.getShort(4).toInt() and 65535)
        assertEquals(368, decoded.getShort(6).toInt() and 65535)
        assertEquals(7, reply[8].toInt())

        // Odd sizes are aligned to even encoder dimensions; encoder 0 maps to the default H.264 id.
        val odd = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(799).putShort(369).putInt(1).putInt(0).array()
        val oddReply = ByteBuffer.wrap(EasyConnMediaChannel.captureReply(odd)).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(2, oddReply.getInt(0))
        assertEquals(798, oddReply.getShort(4).toInt() and 65535)
        assertEquals(370, oddReply.getShort(6).toInt() and 65535)
    }

    @Test(expected = IOException::class)
    fun mediaNegotiationRejectsInvalidSize() {
        val tiny = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(100).putShort(100).array()
        EasyConnMediaChannel.captureReply(tiny)
    }

    @Test
    fun controlChannelRepliesAndSkipsOneWayNotifications() {
        val listener = RecordingListener()
        val connection = connection(listener)
        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                Socket("127.0.0.1", server.localPort).use { client ->
                    client.soTimeout = 1000
                    server.accept().use { accepted ->
                        val worker = Thread { runCatching { connection.controlChannel.handle(accepted) } }
                        worker.start()

                        fun exchange(command: Int, id: Int): EasyConnFraming.Message {
                            try {
                                client.getOutputStream().write(EasyConnFraming.message(command, id, null))
                                client.getOutputStream().flush()
                                return EasyConnFraming.read(client.getInputStream(), true)
                            } catch (error: IOException) {
                                throw AssertionError(error)
                            }
                        }

                        val primary = exchange(0x10000, 1)
                        assertEquals(0x10001, primary.command())
                        assertEquals(1, primary.id())

                        val secondary = exchange(0x20000, 4)
                        assertEquals(0x20001, secondary.command())
                        assertEquals(4, secondary.id())

                        val capabilities = exchange(0x10040, 6)
                        assertEquals(0x10041, capabilities.command())
                        assertEquals(0, capabilities.payload().size)

                        val time = exchange(0x10450, 8)
                        assertEquals(0x10451, time.command())
                        val body = String(time.payload(), StandardCharsets.UTF_8)
                        assertTrue(body.contains("currentTime"))
                        assertTrue(body.contains("dateTime"))

                        // One-way 0x102b0 notification must not emit 0x102b1 ahead of 0x10431.
                        client.getOutputStream().write(
                            EasyConnFraming.message(0x102b0, 9, "{\"tbox\":{\"sn\":\"(null)\"}}")
                        )
                        client.getOutputStream().flush()
                        val status = exchange(0x10430, 10)
                        assertEquals(0x10431, status.command())
                        assertEquals(10, status.id())
                        assertEquals(0, status.payload().size)

                        client.close()
                        worker.join(1000)
                        assertFalse(worker.isAlive)
                    }
                }
            }
        } finally {
            connection.close()
        }
    }

    @Test
    fun controlChannelExchangesIdentityAndConfirmsSession() {
        val listener = RecordingListener()
        val connection = connection(listener)
        connection.identity.load()
        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                Socket("127.0.0.1", server.localPort).use { client ->
                    client.soTimeout = 1500
                    server.accept().use { accepted ->
                        val worker = Thread { runCatching { connection.controlChannel.handle(accepted) } }
                        worker.start()

                        client.getOutputStream().write(
                            EasyConnFraming.message(0x10010, 3, "{\"HUID\":\"HUID-123\"}")
                        )
                        client.getOutputStream().flush()
                        val identity = EasyConnFraming.read(client.getInputStream(), true)
                        assertEquals(0x10011, identity.command())
                        assertEquals(3, identity.id())
                        val body = JSONObject(String(identity.payload(), StandardCharsets.UTF_8))
                        assertEquals("1.0.2", body.getString("pxcVersion"))
                        assertEquals("com.sundirohonda.app", body.getString("package"))
                        assertEquals("Android", body.getString("phoneOs"))
                        assertEquals("CarWithin", body.getString("bluetoothName"))
                        assertTrue(body.getString("pubkey").isNotEmpty())
                        assertTrue(body.getString("encryptedHUID").isNotEmpty())
                        assertEquals("HUID-123", connection.instrumentIdentity)
                        assertTrue(listener.logs.contains("EasyConn 仪表身份已核对"))

                        client.getOutputStream().write(EasyConnFraming.message(0x103e0, 5, "{\"sn\":\"SN42\"}"))
                        client.getOutputStream().flush()
                        val ack = EasyConnFraming.read(client.getInputStream(), true)
                        assertEquals(0x103e1, ack.command())
                        assertEquals(5, ack.id())
                        assertEquals(0, ack.payload().size)
                        val status = EasyConnFraming.read(client.getInputStream(), true)
                        assertEquals(0x201c0, status.command())
                        assertEquals(0, status.id())
                        val statusJson = JSONObject(String(status.payload(), StandardCharsets.UTF_8))
                        assertTrue(statusJson.getBoolean("isOk"))
                        assertEquals("SN42", statusJson.getString("id"))
                        assertTrue(listener.logs.contains("EasyConn 10922 已回应 0x103e0 + 0x201c0"))

                        client.close()
                        worker.join(1000)
                        assertFalse(worker.isAlive)
                    }
                }
            }
        } finally {
            connection.close()
        }
    }

    @Test
    fun identityRejectsEmptyOrOversizedHuid() {
        val connection = connection()
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            Socket("127.0.0.1", server.localPort).use { client ->
                server.accept().use { accepted ->
                    val failure = AtomicReference<Throwable?>()
                    val worker = Thread {
                        try {
                            connection.controlChannel.handle(accepted)
                        } catch (error: Throwable) {
                            failure.set(error)
                        }
                    }
                    worker.start()
                    client.getOutputStream().write(EasyConnFraming.message(0x10010, 7, "{\"HUID\":\"\"}"))
                    client.getOutputStream().flush()
                    worker.join(1500)
                    assertFalse(worker.isAlive)
                    assertTrue(failure.get() is IOException)
                    assertEquals("EasyConn 仪表身份无效", failure.get()!!.message)

                    val oversized = "H".repeat(246)
                    val second = connection(
                        store = claimUnreachableIdentityStore(),
                    )
                    // Oversized HUID is rejected before any signing/key access.
                    val secondFailure = AtomicReference<Throwable?>()
                    ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server2 ->
                        Socket("127.0.0.1", server2.localPort).use { client2 ->
                            server2.accept().use { accepted2 ->
                                val secondWorker = Thread {
                                    try {
                                        second.controlChannel.handle(accepted2)
                                    } catch (error: Throwable) {
                                        secondFailure.set(error)
                                    }
                                }
                                secondWorker.start()
                                client2.getOutputStream().write(
                                    EasyConnFraming.message(0x10010, 8, JSONObject().put("HUID", oversized).toString())
                                )
                                client2.getOutputStream().flush()
                                secondWorker.join(1500)
                                assertFalse(secondWorker.isAlive)
                                assertTrue(secondFailure.get() is IOException)
                                assertEquals("EasyConn 仪表身份无效", secondFailure.get()!!.message)
                            }
                        }
                    }
                    second.close()
                }
            }
        }
        connection.close()
    }

    private fun claimUnreachableIdentityStore() = object : InstrumentIdentityStore {
        override fun loadPublic(): String? = error("identity store must not be read")
        override fun loadPrivate(): String? = error("identity store must not be read")
        override fun loadPhoneId(): String? = error("identity store must not be read")
        override fun save(publicKey: String, privateKey: String, phoneId: String): Boolean =
            error("identity store must not be written")
    }

    @Test
    fun mediaChannelNegotiatesStartsStreamingAndAnswersHeartbeats() {
        val listener = RecordingListener()
        val connection = connection(listener)
        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                Socket("127.0.0.1", server.localPort).use { client ->
                    client.soTimeout = 1500
                    server.accept().use { accepted ->
                        val worker = Thread { runCatching { connection.mediaChannel.handle(accepted) } }
                        worker.start()
                        val input = client.getInputStream()
                        val output = client.getOutputStream()

                        val request = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN)
                            .putShort(800).putShort(368).putInt(25).putInt(2)
                            .put(ByteArray(17)).put(7).array()
                        output.write(EasyConnFraming.auxiliary(16, 7, request))
                        output.flush()
                        val negotiated = EasyConnFraming.readAuxiliary(input)
                        assertEquals(17, negotiated.command())
                        assertEquals(7, negotiated.token())
                        assertEquals(9, negotiated.payload().size)
                        assertEquals(800, connection.mediaWidth)
                        assertEquals(368, connection.mediaHeight)
                        assertTrue("logs=${listener.logs}", listener.logs.contains("EasyConn 媒体协商：800×368 encoder=2 (resp=9B)"))

                        output.write(EasyConnFraming.auxiliary(48, 8, null))
                        output.flush()
                        val mediaHeartbeat = EasyConnFraming.readAuxiliary(input)
                        assertEquals(49, mediaHeartbeat.command())
                        assertArrayEquals(byteArrayOf(3, 0, 0, 0, 1, 0, 0, 0), mediaHeartbeat.payload())

                        output.write(EasyConnFraming.auxiliary(112, 9, null))
                        output.flush()
                        val start = EasyConnFraming.readAuxiliary(input)
                        assertEquals(113, start.command())
                        assertEquals(9, start.token())
                        assertEquals(0, start.payload().size)
                        assertEquals(0L, connection.mediaStarted.count)
                        assertTrue(listener.logs.contains("EasyConn 收到 0x70 推流启动请求"))

                        client.close()
                        worker.join(1000)
                        assertFalse(worker.isAlive)
                    }
                }
            }
        } finally {
            connection.close()
        }
    }

    @Test
    fun mediaStartBeforeNegotiationFails() {
        val connection = connection()
        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                Socket("127.0.0.1", server.localPort).use { client ->
                    server.accept().use { accepted ->
                        val failure = AtomicReference<Throwable?>()
                        val worker = Thread {
                            try {
                                connection.mediaChannel.handle(accepted)
                            } catch (error: Throwable) {
                                failure.set(error)
                            }
                        }
                        worker.start()
                        client.getOutputStream().write(EasyConnFraming.auxiliary(112, 1, null))
                        client.getOutputStream().flush()
                        worker.join(1500)
                        assertFalse(worker.isAlive)
                        assertTrue(failure.get() is IOException)
                        assertEquals("EasyConn 媒体未配置", failure.get()!!.message)
                    }
                }
            }
        } finally {
            connection.close()
        }
    }

    @Test
    fun videoChannelPullsAndSendsLengthPrefixedAnnexB() {
        val listener = RecordingListener()
        val connection = connection(listener)
        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                Socket("127.0.0.1", server.localPort).use { client ->
                    client.soTimeout = 1500
                    server.accept().use { accepted ->
                        assertTrue(connection.videoChannel.attach(accepted))
                        assertFalse(connection.videoChannel.attach(accepted))

                        val frame = byteArrayOf(0, 0, 1, 0x65, 0x11)
                        client.getOutputStream().write(EasyConnFraming.auxiliary(114, 1, null))
                        client.getOutputStream().flush()
                        connection.sendFrame(frame)

                        val input = client.getInputStream()
                        val length = ByteBuffer.wrap(EasyConnFraming.exact(input, 4))
                            .order(ByteOrder.LITTLE_ENDIAN).int
                        assertEquals(6, length)
                        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x65, 0x11), EasyConnFraming.exact(input, length))
                        assertTrue(
                            listener.logs.contains("EasyConn 第 1 帧 H.264 已发送（6 字节，头=[00 00 00 01 65 11]）")
                        )

                        assertThrows(IOException::class.java) { connection.sendFrame(byteArrayOf(0, 0, 0)) }
                    }
                }
            }
        } finally {
            connection.close()
        }
    }

    @Test
    fun loopbackInstrumentCompletesHandshakeAndReturnsMediaSize() {
        val listener = RecordingListener()
        val connection = connection(listener)
        val openSockets = Collections.synchronizedList(mutableListOf<Socket>())
        val failures = AtomicReference<Throwable?>()
        val wake = ServerSocket(10930, 1, InetAddress.getByName("127.0.0.1"))
        val instrument = Thread {
            try {
                wake.accept().use { socket ->
                    socket.soTimeout = 5000
                    val probe = EasyConnFraming.read(socket.getInputStream(), true)
                    assertEquals(0x70000010, probe.command())
                    val probeJson = JSONObject(String(probe.payload(), StandardCharsets.UTF_8))
                    assertEquals("Android", probeJson.getString("phoneType"))
                    assertEquals("com.sundirohonda.app", probeJson.getString("packageName"))
                    socket.getOutputStream().write(
                        EasyConnFraming.message(0x70000011, JSONObject().put("status", true).toString())
                    )
                    socket.getOutputStream().flush()
                }

                val video = Socket("127.0.0.1", 10920).also { openSockets += it }

                val control = Socket("127.0.0.1", 10922).also { openSockets += it }
                control.soTimeout = 5000
                control.getOutputStream().write(EasyConnFraming.message(0x10010, 1, "{\"HUID\":\"HUID-E2E\"}"))
                control.getOutputStream().flush()
                val identity = EasyConnFraming.read(control.getInputStream(), true)
                assertEquals(0x10011, identity.command())

                val media = Socket("127.0.0.1", 10921).also { openSockets += it }
                media.soTimeout = 5000
                val negotiate = ByteBuffer.allocate(30).order(ByteOrder.LITTLE_ENDIAN)
                    .putShort(800).putShort(368).putInt(25).putInt(2)
                    .put(ByteArray(17)).put(7).array()
                media.getOutputStream().write(EasyConnFraming.auxiliary(16, 1, negotiate))
                media.getOutputStream().flush()
                assertEquals(17, EasyConnFraming.readAuxiliary(media.getInputStream()).command())
                media.getOutputStream().write(EasyConnFraming.auxiliary(112, 2, null))
                media.getOutputStream().flush()
                assertEquals(113, EasyConnFraming.readAuxiliary(media.getInputStream()).command())

                // Keep the video and control sockets open until the session is ready.
                video.soTimeout = 5000
                control.getInputStream().read()
            } catch (error: Throwable) {
                failures.set(error)
            }
        }.also {
            it.isDaemon = true
            it.start()
        }
        try {
            val size = connection.connect()
            assertEquals(MediaSize(800, 368), size)
            assertTrue(listener.stats.contains("EasyConn Wi-Fi 已连接 · 正在协商投屏会话"))
            assertTrue(listener.logs.contains("EasyConn 10930 唤醒成功"))
            assertTrue(listener.logs.contains("EasyConn投屏会话已就绪：TCP10920，等待逐帧反馈"))
            assertTrue(listener.logs.contains("EasyConn 仪表身份已核对"))
            assertEquals("HUID-E2E", connection.instrumentIdentity)
        } finally {
            connection.close()
            openSockets.forEach { runCatching { it.close() } }
            wake.close()
            instrument.join(2000)
        }
        failures.get()?.let { throw AssertionError(it) }
    }
}
