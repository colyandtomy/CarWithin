package com.example.carwithin

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.net.wifi.p2p.WifiP2pDevice
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import com.example.carwithin.vendor.carlife.CarLifeLink
import com.example.carwithin.vendor.media.H264Decoder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors

internal val carLifeFrameRates = listOf(20, 30, 60)
private const val DEFAULT_CARLIFE_FPS = 60

internal enum class CarLifeResolutionMode(val title: String, val note: String) {
    INSTRUMENT_PROPORTIONAL("车机等比高清", "默认·按当前仪表比例放大"),
    INSTRUMENT_SMOOTH("车机等比流畅", "低延迟"),
    PHONE_PROPORTIONAL("手机等比横屏", "按手机屏幕比例自动适配"),
    HD_1080("1920×1080", "16:9 1080p"),
    HD_900("1600×900", "16:9 超清"),
    HD_720("1280×720", "16:9 偏大字"),
    SD_480("848×480", "原版小屏大字"),
}

private val DEFAULT_CARLIFE_RESOLUTION_MODE = CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL

internal fun defaultCarLifeResolutionMode(model: InstrumentModel): CarLifeResolutionMode =
    DEFAULT_CARLIFE_RESOLUTION_MODE

internal fun proportionalCanvasSize(
    sourceWidth: Int,
    sourceHeight: Int,
    forceLandscape: Boolean,
    maxLong: Int = 1920,
    maxShort: Int = 1080,
): Pair<Int, Int> {
    val rawW = sourceWidth.coerceAtLeast(1)
    val rawH = sourceHeight.coerceAtLeast(1)
    val (w, h) = if (forceLandscape && rawH > rawW) rawH to rawW else rawW to rawH
    val landscape = w >= h
    val limitW = if (landscape) maxLong else maxShort
    val limitH = if (landscape) maxShort else maxLong
    val scale = minOf(limitW.toDouble() / w, limitH.toDouble() / h)
    fun align8(value: Double, limit: Int): Int {
        val rounded = ((value / 8.0) + 0.5).toInt() * 8
        return rounded.coerceIn(320, limit and -8)
    }
    return align8(w * scale, limitW) to align8(h * scale, limitH)
}

internal fun resolveCarLifeCanvas(
    mode: CarLifeResolutionMode,
    model: InstrumentModel,
    phoneWidth: Int,
    phoneHeight: Int,
): Pair<Int, Int> = when (mode) {
    CarLifeResolutionMode.PHONE_PROPORTIONAL ->
        proportionalCanvasSize(phoneWidth, phoneHeight, forceLandscape = true)
    CarLifeResolutionMode.INSTRUMENT_SMOOTH -> {
        val profile = model.profile
        if (profile != null) {
            val maxLong = maxOf(1104, maxOf(profile.width(), profile.height())).coerceAtMost(1920)
            val maxShort = maxOf(720, minOf(profile.width(), profile.height())).coerceAtMost(1080)
            proportionalCanvasSize(profile.width(), profile.height(), forceLandscape = false, maxLong = maxLong, maxShort = maxShort)
        } else proportionalCanvasSize(phoneWidth, phoneHeight, forceLandscape = true, maxLong = 1280, maxShort = 720)
    }
    CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL -> {
        val profile = model.profile
        if (profile != null) proportionalCanvasSize(profile.width(), profile.height(), forceLandscape = false)
        else proportionalCanvasSize(phoneWidth, phoneHeight, forceLandscape = true)
    }
    CarLifeResolutionMode.HD_1080 -> 1920 to 1080
    CarLifeResolutionMode.HD_900 -> 1600 to 900
    CarLifeResolutionMode.HD_720 -> 1280 to 720
    CarLifeResolutionMode.SD_480 -> InstrumentOutput.WIDTH to InstrumentOutput.HEIGHT
}

internal data class ProjectionState(
    val source: String = "CarLife 未连接",
    val connection: String = "仪表未连接",
    val output: String = "投屏未开始",
    val peers: List<WifiP2pDevice> = emptyList(),
    val showAllP2pDevices: Boolean = false,
    val existingPeer: Target? = null,
    val hotspot: Hotspot? = null,
    val lastReplyMs: Long = 0,
    val outputStartedMs: Long = 0,
    val testFinished: Boolean = false,
    val outputFailure: String? = null,
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val carLifeRunning: Boolean = false,
    val pictureReady: Boolean = false,
    /** Kept here rather than in the activity, which the system may recreate while the user is in the car host. */
    val fullAmapPending: Boolean = false,
    val width: Int = InstrumentOutput.WIDTH,
    val height: Int = InstrumentOutput.HEIGHT,
    val outputRunning: Boolean = false,
    val testPattern: Boolean = false,
    val fps: Int = DEFAULT_CARLIFE_FPS,
    val resolutionMode: CarLifeResolutionMode = DEFAULT_CARLIFE_RESOLUTION_MODE,
    val resolvedCanvasWidth: Int = InstrumentOutput.WIDTH,
    val resolvedCanvasHeight: Int = InstrumentOutput.HEIGHT,
    val model: InstrumentModel = InstrumentModel.KYMCO_H150,
    val logs: List<String> = emptyList(),
    val vehicleLabel: String = "",
)

class ProjectionService : Service() {
    internal inner class LocalBinder : Binder() {
        val service get() = this@ProjectionService
    }

    private val main = Handler(Looper.getMainLooper())
    private val receiver = Executors.newSingleThreadExecutor()
    private val sender = Executors.newSingleThreadExecutor()
    private val mutableState = MutableStateFlow(ProjectionState())
    internal val state = mutableState.asStateFlow()
    private val preview = VideoPreview()
    private var previewSurface: Surface? = null
    private lateinit var p2p: P2pController
    private var route: P2pController.Route? = null
    private var apRoute = false
    private var selectedAp: Hotspot? = null
    private var inspection = 0
    private var source: CarLifeSession? = null
    private var output: InstrumentOutput? = null
    private var rejectedCanvas: Pair<Int, Int>? = null
    private var wantedCanvas: Pair<Int, Int>? = null
    private var resizeTask: Runnable? = null
    private var lastResize = -10000L
    private var foreground = false
    private var autoOutput = false
    private var promptedForInstrument = false
    private val settings by lazy { getSharedPreferences("projection", MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()

        val model = InstrumentModel.KYMCO_H150
        val savedResKey = settings.getString("carlife_resolution_mode", null)
        val savedResMode = CarLifeResolutionMode.entries.find { it.name == savedResKey }
            ?: defaultCarLifeResolutionMode(model)
        val (phoneW, phoneH) = phoneScreenSize()
        val (canvasW, canvasH) = resolveCarLifeCanvas(savedResMode, model, phoneW, phoneH)
        mutableState.update {
            it.copy(fps = settings.getInt("fps", DEFAULT_CARLIFE_FPS).takeIf { fps -> fps in carLifeFrameRates } ?: DEFAULT_CARLIFE_FPS,
                resolutionMode = savedResMode,
                resolvedCanvasWidth = canvasW,
                resolvedCanvasHeight = canvasH,
                model = model,
                showAllP2pDevices = settings.getBoolean("show_all_p2p_devices", false),
                vehicleLabel = settings.getString("vehicle_label", "").orEmpty())
        }
        p2p = P2pController(this, object : P2pController.Listener {
            override fun log(message: String) = record(message)
            override fun peers(peers: List<WifiP2pDevice>) = mutableState.update { it.copy(peers = peers) }
            override fun route(next: P2pController.Route?) {
                if (apRoute || !state.value.model.isInstrument) return
                if (next != route) stopOutput()
                route = next
                mutableState.update { it.copy(
                    connected = next != null, existingPeer = null, hotspot = null, testFinished = false,
                    connecting = false,
                    connection = next?.let { "P2P 已连接 · " + it.target().name() } ?: it.connection,
                    output = if (next == null && autoOutput) "等待连接仪表" else it.output,
                ) }
                if (next != null) {
                    val key = state.value.model.name
                    settings.edit().putString("target_name_" + key, next.target().name())
                        .putString("target_mac_" + key, next.target().mac()).apply()
                    if (autoOutput) startOutput(false)
                }
            }
            override fun connectionStatus(message: String, connecting: Boolean) {
                if (apRoute || !state.value.model.isInstrument) return
                mutableState.update { it.copy(connection = message, connecting = connecting) }
            }
        })
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "投屏会话", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onBind(intent: Intent): IBinder = LocalBinder()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopOutput()
            stopCarLife()
        }
        return START_NOT_STICKY
    }

    internal fun scan() {
        if (!state.value.model.supportsPeer || route != null || state.value.connecting) return
        p2p.scan()
        inspectConnections()
    }

    internal fun setShowAllP2pDevices(enabled: Boolean) {
        settings.edit().putBoolean("show_all_p2p_devices", enabled).apply()
        mutableState.update { it.copy(showAllP2pDevices = enabled) }
    }

    internal fun connect(device: WifiP2pDevice) {
        val current = state.value
        if (route != null || current.connecting || !current.model.matchesP2p(device.deviceName, current.showAllP2pDevices)) return
        runCatching { Target(device.deviceName.orEmpty(), device.deviceAddress.orEmpty()) }
            .onSuccess { p2p.connect(it, false) }
            .onFailure { record("设备缺少完整名称或地址") }
    }

    internal fun reusePeer(peer: Target) {
        val current = state.value
        if (route != null || current.connecting || current.existingPeer != peer ||
            !current.model.matchesP2p(peer.name(), current.showAllP2pDevices)) return
        p2p.connect(peer, false, true)
    }

    internal fun disconnect() {
        inspection++
        selectedAp = null
        mutableState.update { it.copy(existingPeer = null, hotspot = null, peers = emptyList(), testFinished = false, outputFailure = null) }
        if (!apRoute) {
            p2p.disconnect()
            return
        }
        stopOutput()
        apRoute = false
        route = null
        mutableState.update { it.copy(connected = false, connection = "仪表未连接") }
    }

    internal fun instrumentGateway(): String {
        val model = state.value.model
        return settings.getString("gateway_" + model.name, model.apGateway).orEmpty()
    }

    internal fun inspectConnections(tryRememberedAp: Boolean = false, onChecked: (() -> Unit)? = null) {
        val model = state.value.model
        if (!model.supportsPeer || route != null || state.value.connecting) return
        val id = ++inspection
        val ap = currentHotspot(model)
        mutableState.update { it.copy(existingPeer = null, hotspot = ap) }
        p2p.inspect { peer ->
            if (id != inspection || state.value.model != model || route != null || state.value.connecting) return@inspect
            mutableState.update { it.copy(existingPeer = peer) }
            val remembered = settings.getString("hotspot_" + model.name, null)
            if (tryRememberedAp && autoOutput && peer == null && ap != null &&
                remembered != null && remembered == ap.identity) {
                connectInstrumentAp(ap, instrumentGateway())
            } else onChecked?.invoke()
        }
    }

    internal fun connectInstrumentAp(expected: Hotspot?, gatewayOverride: String? = null) {
        val model = state.value.model
        if (!model.supportsAp || route != null || state.value.connecting) return
        val ap = currentHotspot(model)
        val address = gatewayOverride ?: instrumentGateway()
        val problem = when {
            ap == null -> "未检测到可用的仪表热点，请检查系统 Wi-Fi 和网关"
            ap != expected -> "当前网络已改变，请重新核对热点"
            model.usesNamedAp && ap.ssid == null -> "无法读取热点名，请检查精确位置权限和系统定位开关"
            model.usesNamedAp && !model.matches(ap.ssid) -> "热点名称与所选仪表不符，请核对网络"
            !model.acceptsHotspot(ap.ssid, ap.gateway, address) -> "网关不匹配，请核对当前 Wi-Fi 和仪表地址"
            else -> null
        }
        if (ap == null || problem != null) {
            mutableState.update { it.copy(connection = problem.orEmpty(), hotspot = ap) }
            return
        }
        inspection++
        p2p.disconnect()
        settings.edit().apply {
            if (model.usesManualGateway) putString("gateway_" + model.name, address)
            putString("hotspot_" + model.name, ap.identity)
        }.apply()
        apRoute = true
        selectedAp = ap
        route = ap.route
        mutableState.update { it.copy(connected = true, existingPeer = null, hotspot = null,
            connection = "已选择仪表热点 · " + ap.label) }
        if (autoOutput) startOutput(false)
    }

    internal fun selectFps(fps: Int) {
        if (source != null || output != null || fps !in carLifeFrameRates) return
        mutableState.update { it.copy(fps = fps) }
        settings.edit().putInt("fps", fps).apply()
    }

    internal fun selectResolutionMode(mode: CarLifeResolutionMode) {
        if (source != null || output != null) return
        val (phoneW, phoneH) = phoneScreenSize()
        val (canvasW, canvasH) = resolveCarLifeCanvas(mode, state.value.model, phoneW, phoneH)
        mutableState.update {
            it.copy(resolutionMode = mode, resolvedCanvasWidth = canvasW, resolvedCanvasHeight = canvasH)
        }
        settings.edit().putString("carlife_resolution_mode", mode.name).apply()
    }

    internal fun resolvedCanvasFor(mode: CarLifeResolutionMode, model: InstrumentModel = state.value.model): Pair<Int, Int> {
        val (phoneW, phoneH) = phoneScreenSize()
        return resolveCarLifeCanvas(mode, model, phoneW, phoneH)
    }

    private fun phoneScreenSize(): Pair<Int, Int> {
        val wm = getSystemService(android.view.WindowManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            val bounds = wm.maximumWindowMetrics.bounds
            if (bounds.width() > 0 && bounds.height() > 0) return bounds.width() to bounds.height()
        }
        val dm = resources.displayMetrics
        return dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
    }

    internal fun displayArea(model: InstrumentModel) =
        requireNotNull(model.profile).let { profile ->
            OutputDisplayArea.decode(settings.getString("output_area_${model.name}", null))
                .bounded(profile.width(), profile.height())
        }

    internal fun saveDisplayArea(model: InstrumentModel, area: OutputDisplayArea) {
        if (output != null || state.value.model != model) return
        val profile = model.profile ?: return
        val bounded = area.bounded(profile.width(), profile.height())
        settings.edit().putString("output_area_${model.name}", bounded.encode()).apply()
    }

    internal fun startCarLife(
        withInstrument: Boolean = false,
        canReconnect: Boolean = false,
        host: LocalCarLifeHost? = null,
    ): Boolean {
        if (source != null) return false
        if (state.value.testPattern) stopOutput()
        keepRunning()
        rejectedCanvas = null
        wantedCanvas = null
        lastResize = -10000L
        autoOutput = withInstrument
        promptedForInstrument = false
        val retryStarterRestart = host == LocalCarLifeHost.BAIDU_CARLIFE && Build.MANUFACTURER.equals("samsung", ignoreCase = true)
        connectCarLifeSource(host, retryStarterRestart)
        if (autoOutput) prepareInstrument(canReconnect)
        return true
    }

    internal fun resumeOutput(canReconnect: Boolean) {
        if (source == null || route == null || output != null) return
        autoOutput = true
        prepareInstrument(canReconnect)
    }

    private fun connectCarLifeSource(
        host: LocalCarLifeHost?, retryStarterRestart: Boolean,
        target: Pair<Int, Int>? = null, fallback: Pair<Int, Int>? = null,
    ) {
        val previous = source.takeIf { target != null }
        val model = state.value.model
        // full_amap lets OPPO Car+/Xiaomi CarWith render the phone-side large canvas directly.
        val fullAmap = Build.VERSION.SDK_INT >= 29 &&
            getSharedPreferences("android_navigation", MODE_PRIVATE).getBoolean("full_amap", false)
        val (preferredWidth, preferredHeight) = if (fullAmap) {
            resolvedCanvasFor(state.value.resolutionMode)
        } else {
            instrumentCanvas(checkNotNull(model.profile), displayArea(model))
        }
        val size = target ?: (preferredWidth to preferredHeight)
        val recoverySize = fallback ?: if (target == null && host == LocalCarLifeHost.BAIDU_CARLIFE &&
            size != (848 to 480) && !fullAmap) 848 to 480 else null
        val session = CarLifeSession(state.value.fps, size.first, size.second, host, retryStarterRestart, recoverySize)
        source = session
        previous?.close()
        session.attach(previewSurface)
        val hostLabel = host?.title ?: "车联组件"
        val connectTimeout = if (host == LocalCarLifeHost.VIVO_JOVI) 60_000L else 45_000L
        mutableState.update { it.copy(carLifeRunning = true, testFinished = false, pictureReady = false, fullAmapPending = false, source = "等待 ${hostLabel} 的本机 CarLife 连接") }
        val connect = Runnable {
            if (source === session) receiver.execute { if (!session.link.isClosed) session.link.connect(connectTimeout) }
        }
        if (previous == null) connect.run() else main.postDelayed(connect, 850)
        if (fallback != null) main.postDelayed({
            if (source === session && !session.hasPicture) session.restoreCanvas()
        }, 8000)
        if (output != null && !state.value.testPattern) session.enableInstrument(true)
        main.postDelayed({
            if (source === session && !session.hasPicture) {
                receiver.execute { session.link.requestKeyframe() }
            }
        }, connectTimeout + 5_000)
        main.postDelayed({
            if (source === session && !session.hasPicture) {
                if (recoverySize != null) session.restoreCanvas()
                else finishSource(session, "等待 CarLife 首帧超时，请检查 ${hostLabel} 版本和连接界面")
            }
        }, connectTimeout + 30_000)
    }

    private fun prepareInstrument(canReconnect: Boolean) {
        if (route != null) {
            startOutput(false)
            return
        }
        val model = state.value.model
        val key = model.name
        val name = settings.getString("target_name_" + key, null)
        val mac = settings.getString("target_mac_" + key, null)
        val target = if (name != null && mac != null && model.matchesP2p(name, state.value.showAllP2pDevices)) {
            runCatching { Target(name, mac) }.getOrNull()
        } else null
        val message = when {
            state.value.connecting -> "等待连接仪表"
            target == null -> "请到连接设置选择仪表 · ${model.connectionMethod}"
            !canReconnect -> "请在当前输出中授权并连接仪表"
            else -> "正在重连上次的仪表"
        }
        mutableState.update { it.copy(output = message) }
        record("CarLife 自动输出 · " + message)
        if (route == null && !state.value.connecting && model.supportsPeer) {
            inspectConnections(tryRememberedAp = true) {
                if (autoOutput && target != null && canReconnect) p2p.connect(target, true)
            }
        }
    }

    internal fun stopCarLife() {
        source?.let { finishSource(it, "CarLife 已停止") }
    }

    private fun finishSource(session: CarLifeSession, message: String) {
        if (source !== session) return
        source = null
        wantedCanvas = null
        resizeTask?.let { main.removeCallbacks(it) }
        resizeTask = null
        autoOutput = false
        inspection++
        if (state.value.connecting) disconnect()
        if (!state.value.testPattern) {
            stopOutput()
            mutableState.update { it.copy(output = "投屏已停止", outputFailure = null) }
        }
        session.close()
        mutableState.update { it.copy(carLifeRunning = false, pictureReady = false, fullAmapPending = false, source = message) }
        record(message)
        releaseForegroundIfIdle()
    }

    internal fun startOutput(testPattern: Boolean) {
        val target = route ?: return
        if (apRoute && (selectedAp == null || selectedAp != currentHotspot(state.value.model))) {
            disconnect()
            mutableState.update { it.copy(connection = "热点已变化，请重新确认仪表网络") }
            return
        }
        if ((!testPattern && source == null) || output != null) return
        val settings = state.value
        val model = settings.model
        val profile = model.profile ?: return
        keepRunning()
        lateinit var session: InstrumentOutput
        var failed: String? = null
        session = InstrumentOutput(
            this, target, profile, if (testPattern) null else preview, displayArea(model),
            onGeometry = { width, height ->
                main.post {
                    if (output === session && !testPattern &&
                        !getSharedPreferences("android_navigation", MODE_PRIVATE).getBoolean("full_amap", false) &&
                        (width != profile.width() || height != profile.height())) {
                        scheduleCanvas(instrumentCanvas(profile, displayArea(model), width, height))
                    }
                }
            },
            onStatus = { status ->
                main.post {
                    if (output === session) mutableState.update { it.copy(output = status) }
                }
            },
            onLog = { message ->
                main.post {
                    if (output === session) {
                        if (message.contains("失败")) failed = message
                        record(message)
                    }
                }
            },
            onFinished = { reason ->
                main.post {
                    if (output === session) {
                        val message = reason ?: failed ?: "仪表投屏会话已结束"
                        stopOutput(message)
                        mutableState.update { it.copy(outputFailure = message) }
                    }
                }
            },
            onAcknowledged = { elapsed ->
                main.post {
                    if (output === session) {
                        mutableState.update { it.copy(lastReplyMs = elapsed) }
                    }
                }
            },
            onTransportLost = { reason ->
                main.post {
                    if (output === session) stopOutput(reason)
                }
            },
        )
        output = session
        if (!testPattern) source?.enableInstrument(true)
        mutableState.update { it.copy(
            outputRunning = true, outputStartedMs = SystemClock.elapsedRealtime(), lastReplyMs = 0, testFinished = false,
            testPattern = testPattern, outputFailure = null,
            output = if (testPattern) "正在发送动态测试图" else "等待 CarLife 画面",
        ) }
        sender.execute { session.run() }
    }

    internal fun stopTest() {
        if (!state.value.testPattern) return
        stopOutput("测试已停止")
        mutableState.update { it.copy(testFinished = true) }
    }

    internal fun pauseOutput() {
        autoOutput = false
        stopOutput()
    }

    private fun stopOutput(message: String = "投屏已停止") {
        val session = output ?: return
        output = null
        if (state.value.model.isInstrument) {
            wantedCanvas = null
            resizeTask?.let { main.removeCallbacks(it) }
        }
        session.stop()
        source?.enableInstrument(false)
        mutableState.update { it.copy(outputRunning = false, testPattern = false, outputStartedMs = 0, lastReplyMs = 0, output = message) }
        releaseForegroundIfIdle()
    }

    internal fun attachPreview(surface: Surface) {
        previewSurface = surface
        source?.let { session ->
            session.attach(surface)
            receiver.execute { session.requestFrame() }
        }
    }

    internal fun setVehicleLabel(value: String) {
        val label = value.trim().take(40)
        settings.edit().putString("vehicle_label", label).apply()
        mutableState.update { it.copy(vehicleLabel = label) }
    }

    private fun scheduleCanvas(size: Pair<Int, Int>, firstFrame: Boolean = false) {
        val current = source ?: return
        if (!firstFrame && wantedCanvas == size) return
        wantedCanvas = size
        resizeTask?.let { main.removeCallbacks(it) }
        val task = Runnable {
            if (source !== current || !current.hasPicture || wantedCanvas != size) return@Runnable
            val actual = state.value.width to state.value.height
            if (size == rejectedCanvas || !needsCanvasChange(actual, size) || current.requested == size) return@Runnable
            if (current.host != LocalCarLifeHost.BAIDU_CARLIFE) {
                record("当前车联组件保留原画面，按输出区域等比显示")
                return@Runnable
            }
            lastResize = SystemClock.elapsedRealtime()
            record("跟随输出尺寸，重新协商 CarLife ${size.first}×${size.second}")
            connectCarLifeSource(current.host, false, size, actual)
        }
        resizeTask = task
        main.postDelayed(task, maxOf(1200L, lastResize + 5000L - SystemClock.elapsedRealtime()))
    }

    internal fun detachPreview(surface: Surface) {
        if (previewSurface !== surface) return
        previewSurface = null
        source?.attach(null)
    }

    internal fun touch(action: Int, x: Float, y: Float): Boolean {
        val session = source ?: return false
        val width = session.link.canvasWidth
        val height = session.link.canvasHeight
        if (!session.hasPicture || width <= 0 || height <= 0) return false
        return session.link.touch(action, (x * width).toInt(), (y * height).toInt())
    }

    internal fun setFullAmapPending(pending: Boolean) {
        mutableState.update { it.copy(fullAmapPending = pending && it.carLifeRunning) }
    }

    internal fun record(message: String) {
        if (message.isBlank()) return
        android.util.Log.i("CarWithin", message)
        val stamp = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.ROOT).format(java.util.Date())
        val line = "$stamp $message"
        mutableState.update { it.copy(logs = (listOf(line) + it.logs).take(200)) }
        appendLogFile(line)
    }

    private val logFileLock = Any()
    private fun appendLogFile(line: String) {
        synchronized(logFileLock) {
            runCatching {
                val file = java.io.File(filesDir, "carwithin.log")
                if (file.exists() && file.length() > 512 * 1024) {
                    val tail = file.readLines().takeLast(500).joinToString("\n") + "\n"
                    file.writeText(tail)
                }
                file.appendText(line + "\n")
            }
        }
    }

    private fun keepRunning() {
        if (foreground) return
        startService(Intent(this, ProjectionService::class.java))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 0, Intent(this, ProjectionService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_slideshow)
            .setContentTitle("CarWithin")
            .setContentText("车联会话运行中")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "停止", stop).build())
            .build()
        startForeground(1, notification)
        foreground = true
    }

    private fun releaseForegroundIfIdle() {
        if (source == null && output == null && foreground) {
            foreground = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        output?.stop()
        output = null
        val session = source
        source = null
        session?.close()
        p2p.close()
        receiver.shutdownNow()
        sender.shutdown()
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun carWithPhysicalOutput(): android.media.AudioDeviceInfo? {
        val audio = getSystemService(android.media.AudioManager::class.java)
        val outputs = audio.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
        val externalTypes = setOf(
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
            android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
            android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
        )
        val external = outputs.filter { it.type in externalTypes }
        // With multiple devices respect the system's route instead of guessing from enumeration order.
        return if (external.isEmpty()) outputs.firstOrNull {
            it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        } else external.singleOrNull()
    }

    private inner class CarLifeSession(fps: Int, requestedWidth: Int, requestedHeight: Int,
                                       val host: LocalCarLifeHost?,
                                       private val retryStarterRestart: Boolean,
                                       private val fallback: Pair<Int, Int>?) : CarLifeLink.Callback, H264Decoder.Listener {
        val requested = requestedWidth to requestedHeight

        fun restoreCanvas() {
            if (fallback == null || source !== this || hasPicture) return
            record("目标尺寸未出画，回退至 ${fallback.first}×${fallback.second}")
            rejectedCanvas = requested
            connectCarLifeSource(host, false, fallback)
        }
        // CarWith routes USAGE_MEDIA to a privileged loopback mix even when capture is disabled.
        // Its navigation usage stays in the media volume group without feeding the replay back in.
        private val xiaomi = host == LocalCarLifeHost.XIAOMI
        private val physicalOutput: (() -> android.media.AudioDeviceInfo?)? =
            if (host == LocalCarLifeHost.VIVO_JOVI || host == LocalCarLifeHost.OPPO) ::carWithPhysicalOutput else null
        private val excludeFromCapture = xiaomi || physicalOutput != null
        private val mediaAudio = CarLifeAudio(
            navigation = false,
            excludeFromCapture = excludeFromCapture,
            physicalOutput = physicalOutput,
            phoneUsage = if (xiaomi) android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE
                else android.media.AudioAttributes.USAGE_MEDIA,
        )
        private val navigationAudio = CarLifeAudio(
            navigation = true, excludeFromCapture = excludeFromCapture, physicalOutput = physicalOutput,
        )

        private val devices = object : android.media.AudioDeviceCallback() {
            private fun refresh() {
                if (source !== this@CarLifeSession || closed) return
                mediaAudio.refreshRoute()
                navigationAudio.refreshRoute()
            }
            override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(removed: Array<out android.media.AudioDeviceInfo>) = refresh()
        }
        private val routing = if (physicalOutput == null) null else runCatching {
            getSystemService(android.media.AudioManager::class.java).also { it.registerAudioDeviceCallback(devices, main) }
        }.getOrNull()

        override fun onAudioFormat(navigation: Boolean, rate: Int, channels: Int, format: Int) {
            (if (navigation) navigationAudio else mediaAudio).configure(rate, channels, format)
        }

        override fun onAudioFrame(navigation: Boolean, data: ByteArray, aac: Boolean) {
            (if (navigation) navigationAudio else mediaAudio).accept(data, aac)
        }

        override fun onAudioStopped(navigation: Boolean, pause: Boolean) {
            val audio = if (navigation) navigationAudio else mediaAudio
            when {
                pause -> audio.pause()
                navigation -> audio.endPrompt()
                else -> audio.reset()
            }
        }
        val link = CarLifeLink(this, requestedWidth, requestedHeight, fps).apply {
            // Xiaomi CarWith announces 4.1 and keeps the media channels closed until the version
            // handshake; OPPO Car+ keeps the verified 4.0 / open-everything-first behaviour.
            // Hosts whose downstream component is Baidu CarLife map a custom canvas back to 16:9
            // unless DISABLE_RESOLUTION_OPTION is sent. That need is declared per host as
            // keepExactCanvas (Xiaomi is covered implicitly by officialDeviceInfo). Protocol dialect
            // fields stay configured per host below.
            if (host?.keepExactCanvas == true && requested != (848 to 480)) preferExactCanvas()
            host?.let { configureHost(it.protocolMinor, it.defersChannels, it.officialDeviceInfo) }
        }
        private val surfaceDecoder = SurfaceAvcDecoder(main)
        private var instrumentDecoder: H264Decoder? = null
        private var instrumentWaitingForKey = false
        private var sps: ByteArray? = null
        private var pps: ByteArray? = null
        @Volatile private var initialized = false
        private var received = 0L
        private var lastReceived = 0L
        private var lastRendered = 0L
        private var lastRequested = 0L
        private var width = requestedWidth
        private var height = requestedHeight
        private var lastPts = 0L
        private var lastReport = 0L
        private var closed = false
        @Volatile var hasPicture = false
            private set

        override fun onState(message: String) = dispatch {
            mutableState.update { it.copy(source = message) }
            record(message)
        }

        @Synchronized
        override fun onVideoInit(width: Int, height: Int, fps: Int) {
            if (width !in 16..3840 || height !in 16..2160) {
                dispatch { finishSource(this, "收到不支持的 CarLife 画布 " + width + "×" + height) }
                return
            }
            initialized = true
            this.width = width
            this.height = height
            dispatch { mutableState.update { it.copy(width = width, height = height) } }
            onState("CarLife 已协商 " + width + "×" + height + " · " + fps + " FPS，等待画面")
        }

        @Synchronized
        override fun onVideoFrame(data: ByteArray, timestampSec: Long) {
            if (closed) return
            try {
                val bytes = Avc.annexB(data)
                lastPts = maxOf(lastPts + 1, SystemClock.elapsedRealtimeNanos() / 1000)
                received++
                val key = Avc.hasNal(bytes, 5)
                sps = Avc.parameterSet(bytes, 7) ?: sps
                pps = Avc.parameterSet(bytes, 8) ?: pps
                if (key && sps != null && pps != null && !hasPicture) {
                    hasPicture = true
                    dispatch {
                        mutableState.update { it.copy(pictureReady = true) }
                        record("CarLife 已接收首个完整关键帧")
                        val current = state.value
                        if (autoOutput && !promptedForInstrument && !current.connected && !current.connecting) {
                            promptedForInstrument = true
                            android.widget.Toast.makeText(this@ProjectionService, "手机已有画面，回到 CarWithin 完成仪表连接", android.widget.Toast.LENGTH_LONG).show()
                        }
                        if (requested != (width to height)) record("宿主调整画布，实际使用 ${width}×${height}")
                        wantedCanvas?.let { scheduleCanvas(it, firstFrame = true) }
                    }
                }
                surfaceDecoder.feed(bytes, key, sps, pps, lastPts, width, height)
                feedInstrument(bytes, key)
                report()
            } catch (error: Exception) {
                dispatch { finishSource(this, "CarLife 视频格式异常 · " + error.message) }
            }
        }

        private val startedAt = SystemClock.elapsedRealtime()

        override fun onClosed(reason: String) = dispatch {
            val starterRestarted = retryStarterRestart && SystemClock.elapsedRealtime() - startedAt < 15000 &&
                reason.startsWith("视频通道断开")
            if (fallback != null && !hasPicture && initialized) {
                restoreCanvas()
            } else if (starterRestarted) {
                record("三星 CarLife 启动后重置连接，正在重连一次")
                close()
                connectCarLifeSource(host, retryStarterRestart = false)
            } else finishSource(this, reason)
        }
        override fun onDecoderReady(width: Int, height: Int) = Unit
        override fun onDecoderError(message: String) {
            val failed = instrumentDecoder
            dispatch {
                if (failed !== instrumentDecoder) return@dispatch
                stopOutput("仪表转码失败 · " + message)
                record(message)
            }
        }

        override fun onBitmap(bitmap: Bitmap) = preview.update(bitmap)
        override fun onFrameRendered(totalFrames: Long, luminance: Int) = Unit

        @Synchronized
        fun attach(surface: Surface?) {
            if (!closed) surfaceDecoder.attach(surface)
        }

        fun requestFrame() {
            if (!link.isClosed) link.requestKeyframe()
        }

        @Synchronized
        fun enableInstrument(enabled: Boolean) {
            if ((instrumentDecoder != null) == enabled) return
            instrumentDecoder?.release()
            instrumentDecoder = if (enabled) {
                val profile = state.value.model.profile
                if (profile != null) H264Decoder(this, profile.width(), profile.height(), profile.fps() + 2)
                else H264Decoder(this, 960, 960, 30)
            } else null
            instrumentWaitingForKey = enabled
            preview.clear()
            if (enabled) receiver.execute { requestFrame() }
        }

        private fun feedInstrument(bytes: ByteArray, key: Boolean) {
            val decoder = instrumentDecoder ?: return
            var frame = bytes
            if (instrumentWaitingForKey) {
                if (!key) return
                val serial = sps ?: return
                val picture = pps ?: return
                frame = Avc.join(Avc.join(serial, picture), bytes)
                instrumentWaitingForKey = false
            }
            decoder.feed(frame, 0, frame.size, lastPts, width, height)
        }

        private fun report() {
            val now = SystemClock.elapsedRealtime()
            if (lastReport == 0L) {
                lastReport = now
                return
            }
            val duration = now - lastReport
            if (duration < 1000) return
            val rendered = surfaceDecoder.framesRendered
            val actualWidth = surfaceDecoder.width.takeIf { it > 0 } ?: width
            val actualHeight = surfaceDecoder.height.takeIf { it > 0 } ?: height
            val description = String.format(
                java.util.Locale.ROOT,
                "CarLife %d×%d · 接收 %.1f / 预览 %.1f FPS",
                actualWidth, actualHeight,
                (received - lastReceived) * 1000.0 / duration,
                (rendered - lastRendered) * 1000.0 / duration,
            )
            lastReport = now
            lastReceived = received
            lastRendered = rendered
            android.util.Log.i("CarWithinPreview", description + " · 解码输入丢帧 " + surfaceDecoder.dropped)
            dispatch { mutableState.update { it.copy(source = description, width = actualWidth, height = actualHeight) } }
            if (surfaceDecoder.needsKeyFrame && now - lastRequested >= 3000) {
                lastRequested = now
                receiver.execute { requestFrame() }
            }
        }

        private fun dispatch(block: () -> Unit) {
            main.post { if (source === this) block() }
        }

        @Synchronized
        fun close() {
            closed = true
            runCatching { routing?.unregisterAudioDeviceCallback(devices) }
            link.stop()
            mediaAudio.close()
            navigationAudio.close()
            surfaceDecoder.closeCodec()
            instrumentDecoder?.release()
            instrumentDecoder = null
            preview.clear()
        }
    }

    companion object {
        private const val CHANNEL = "projection"
        private const val STOP = "com.example.carwithin.STOP_PROJECTION"
    }
}
