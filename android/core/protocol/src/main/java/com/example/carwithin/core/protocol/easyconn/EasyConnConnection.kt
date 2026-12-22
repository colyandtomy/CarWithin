package com.example.carwithin.core.protocol.easyconn

import com.example.carwithin.core.model.profile.MediaSize
import com.example.carwithin.core.model.profile.StreamProfile
import com.example.carwithin.core.protocol.port.OutputTransport
import com.example.carwithin.core.protocol.port.OutputTransportListener
import com.example.carwithin.core.protocol.route.InstrumentRoute
import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.net.BindException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * EasyConn/PXC TCP session for KYMCO H150 (NS150GX dialect). Ported line by line from the
 * verified implementation: listeners 10922/10921/10920, wake probe 10930, RSA-2048 identity,
 * 0x10 media negotiation, 0x70 start and 0x72 frame pulls.
 */
class EasyConnConnection(
    private val route: InstrumentRoute,
    internal val profile: StreamProfile,
    private val listener: OutputTransportListener,
    identityStore: InstrumentIdentityStore,
    internal val descriptor: DeviceDescriptor,
) : OutputTransport {
    private val resources = CopyOnWriteArrayList<Closeable>()
    private val threads = Executors.newCachedThreadPool()
    internal val identified = CountDownLatch(1)
    internal val videoArrived = CountDownLatch(1)
    internal val mediaStarted = CountDownLatch(1)
    private val controlCodes = LinkedHashSet<String>()
    private val mediaCodes = LinkedHashSet<String>()
    private var summaryLogged = false
    internal val identity = EasyConnIdentity(identityStore)
    internal val controlChannel = EasyConnControlChannel(this)
    internal val mediaChannel = EasyConnMediaChannel(this)
    internal val videoChannel = EasyConnVideoChannel(this)
    @Volatile internal var instrumentIdentity: String? = null
    @Volatile internal var closed = false
    @Volatile private var failure: IOException? = null
    @Volatile internal var mediaWidth = 0
        private set
    @Volatile internal var mediaHeight = 0
        private set

    override fun connect(): MediaSize {
        start()
        return MediaSize(mediaWidth, mediaHeight)
    }

    private fun start() {
        identity.load()
        // All listeners must exist before announcing the phone to the instrument.
        for (port in intArrayOf(10922, 10921, 10920)) {
            val server = track(ServerSocket())
            server.reuseAddress = true
            try {
                server.bind(InetSocketAddress(route.local(), port))
            } catch (e: BindException) {
                throw IOException("EasyConn TCP ${port}被占用，请退出官方App投屏后重试", e)
            }
            threads.execute { accept(server, port) }
        }
        listener.stats("EasyConn Wi-Fi 已连接 · 正在协商投屏会话")
        val allowReverse = profile.hondaWake()
        var attempt = 1
        while (true) {
            check()
            if (allowReverse && identified.count == 0L) break
            try {
                outbound(10930).use { socket ->
                    val packageName = profile.pxcPackage(descriptor.packageName)
                    socket.getOutputStream().write(
                        EasyConnFraming.message(
                            0x70000010,
                            JSONObject().put("phoneType", "Android").put("packageName", packageName).toString(),
                        )
                    )
                    val reply = EasyConnFraming.read(socket.getInputStream(), true)
                    val accepted = if (reply.command() == 0x70000011) {
                        JSONObject(String(reply.payload(), Charsets.UTF_8)).optBoolean("status")
                    } else false
                    if (!accepted) throw IOException("仪表未接受投屏连接请求")
                    listener.log("EasyConn 10930 唤醒成功")
                }
                break
            } catch (error: IOException) {
                listener.log("EasyConn 10930 第 $attempt 次连接失败：${error.message}")
                if (closed) throw error
                // A valid reverse identity exchange can finish while the wake probe is timing out.
                if (allowReverse && identified.await(1200, TimeUnit.MILLISECONDS)) break
                if (attempt == 4) throw error
            }
            attempt++
        }
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (!closed && failure == null &&
            (identified.count != 0L || videoArrived.count != 0L || mediaStarted.count != 0L)
        ) {
            if (System.nanoTime() >= deadline) {
                throw SocketTimeoutException("EasyConn会话未就绪，请退出官方投屏后重试；必要时重新连接仪表")
            }
            Thread.sleep(50)
        }
        check()
        listener.log("EasyConn投屏会话已就绪：TCP10920，等待逐帧反馈")
    }

    private fun <T : Closeable> track(closeable: T): T {
        resources.add(closeable)
        if (closed) {
            closeable.close()
            throw IOException("EasyConn会话已停止")
        }
        return closeable
    }

    private fun outbound(port: Int): Socket {
        val socket = track(Socket())
        route.network()?.bindSocket(socket)
        socket.bind(InetSocketAddress(route.local(), 0))
        socket.connect(InetSocketAddress(route.remote(), port), 3000)
        socket.soTimeout = 3000
        return socket
    }

    private fun accept(server: ServerSocket, port: Int) {
        try {
            while (!closed) {
                val socket = track(server.accept())
                if (route.remote() != socket.inetAddress) {
                    socket.close()
                    continue
                }
                socket.tcpNoDelay = true
                socket.soTimeout = 10000
                if (port == 10920) {
                    if (!videoChannel.attach(socket)) {
                        socket.close()
                        continue
                    }
                    videoArrived.countDown()
                    listener.log("EasyConn 10920 视频通道已接入")
                } else {
                    listener.log("EasyConn $port 通道已接入")
                    threads.execute { handle(socket, port) }
                }
            }
        } catch (e: Exception) {
            if (!closed) listener.log("EasyConn $port 通道异常：${e.javaClass.simpleName} / ${e.message}")
            fail(e)
        }
    }

    private fun handle(socket: Socket, port: Int) {
        try {
            if (port == 10921) mediaChannel.handle(socket) else controlChannel.handle(socket)
        } catch (e: Exception) {
            if (!closed) listener.log("EasyConn $port 通道异常：${e.javaClass.simpleName} / ${e.message}")
            fail(e)
        }
    }

    internal fun sendControl(socket: Socket, command: Int, id: Int, json: String?) {
        synchronized(socket) {
            socket.getOutputStream().write(EasyConnFraming.message(command, id, json))
            socket.getOutputStream().flush()
        }
    }

    internal fun markIdentified(identity: String) {
        instrumentIdentity = identity
        identified.countDown()
    }

    @Synchronized
    internal fun setMediaSize(width: Int, height: Int) {
        if (mediaWidth != 0 && (width != mediaWidth || height != mediaHeight)) {
            throw IOException("EasyConn 会话内媒体尺寸改变")
        }
        mediaWidth = width
        mediaHeight = height
    }

    internal fun rememberControl(command: Int) = synchronized(this) {
        if (controlCodes.size < 32) controlCodes.add("0x" + Integer.toHexString(command))
    }

    internal fun rememberMedia(command: Int) = synchronized(this) {
        if (mediaCodes.size < 32) mediaCodes.add("0x" + Integer.toHexString(command))
    }

    @Synchronized
    private fun logSummary() {
        if (summaryLogged || (controlCodes.isEmpty() && mediaCodes.isEmpty())) return
        summaryLogged = true
        listener.log("EasyConn 命令汇总 10922=$controlCodes 10921=$mediaCodes")
    }

    internal fun log(message: String) = listener.log(message)
    internal fun stats(message: String) = listener.stats(message)

    override fun sendFrame(annexB: ByteArray) = videoChannel.sendFrame(annexB)

    override fun cancelFrameRead() = videoChannel.cancelVideoRead()

    internal fun check() {
        failure?.let { throw it }
        if (closed) throw IOException("EasyConn会话已停止")
    }

    private fun fail(e: Exception) {
        synchronized(this) {
            if (closed || failure != null) return
            failure = e as? IOException ?: IOException(e)
        }
        close()
    }

    override fun close() {
        closed = true
        logSummary()
        for (resource in resources) {
            try {
                resource.close()
            } catch (_: IOException) {
            }
        }
        threads.shutdownNow()
    }
}
