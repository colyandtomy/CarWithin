package com.example.carwithin.core.session.engine

import android.view.Surface
import com.example.carwithin.core.model.connection.HotspotCredentials
import com.example.carwithin.core.model.connection.PeerDevice
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.connection.WifiHotspot
import com.example.carwithin.core.model.error.ProjectionError
import com.example.carwithin.core.model.host.CarLifeHostCatalog
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.instrument.InstrumentCatalog
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.model.profile.CanvasSize
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.model.profile.OutputDisplayArea
import com.example.carwithin.core.model.profile.StreamProfile
import com.example.carwithin.core.protocol.port.CarLifeProtocol
import com.example.carwithin.core.protocol.port.CarLifeProtocolFactory
import com.example.carwithin.core.protocol.route.HotspotInfo
import com.example.carwithin.core.protocol.route.InstrumentRoute
import com.example.carwithin.core.session.input.CarLifeInputSession
import com.example.carwithin.core.session.input.CarLifeState
import com.example.carwithin.core.session.link.HotspotState
import com.example.carwithin.core.session.link.LinkKind
import com.example.carwithin.core.session.link.LinkState
import com.example.carwithin.core.session.output.OutputEvent
import com.example.carwithin.core.session.output.OutputHandle
import com.example.carwithin.core.session.output.OutputSessionFactory
import com.example.carwithin.core.session.output.OutputSessionRunner
import com.example.carwithin.core.session.output.OutputSource
import com.example.carwithin.core.session.output.OutputState
import com.example.carwithin.core.session.port.Cancellable
import com.example.carwithin.core.session.port.CarLifeMediaFactory
import com.example.carwithin.core.session.port.CarLifeMediaListener
import com.example.carwithin.core.session.port.CarLifeMediaPort
import com.example.carwithin.core.session.port.Clock
import com.example.carwithin.core.session.port.DeviceInfo
import com.example.carwithin.core.session.port.EncoderFactory
import com.example.carwithin.core.session.port.ForegroundSession
import com.example.carwithin.core.session.port.FrameSource
import com.example.carwithin.core.session.port.HostPreferences
import com.example.carwithin.core.session.port.HotspotConnector
import com.example.carwithin.core.session.port.HotspotDetector
import com.example.carwithin.core.session.port.LogWriter
import com.example.carwithin.core.session.port.NavigationSettings
import com.example.carwithin.core.session.port.PeerTransport
import com.example.carwithin.core.session.port.PermissionStatus
import com.example.carwithin.core.session.port.ProjectionSettings
import com.example.carwithin.core.session.port.Scheduler
import com.example.carwithin.core.session.port.ScreenMetrics
import com.example.carwithin.core.session.port.VideoFeedResult
import com.example.carwithin.vendor.carlife.CarLifeLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.Executor

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectionEngineTest {
    private class VirtualClock(var elapsed: Long = 0, var wall: Long = 1_700_000_000_000) : Clock {
        override fun wallTimeMs(): Long = wall
        override fun elapsedMs(): Long = elapsed
        override fun elapsedNs(): Long = elapsed * 1_000_000L
    }

    private class VirtualScheduler(private val clock: VirtualClock) : Scheduler {
        private data class Task(
            val due: Long,
            val seq: Long,
            val action: () -> Unit,
            var cancelled: Boolean = false,
        )

        private val queue = mutableListOf<Task>()
        private var seq = 0L

        override fun postDelayed(delayMs: Long, action: () -> Unit): Cancellable {
            val task = Task(clock.elapsed + delayMs, seq++, action)
            queue += task
            return Cancellable { task.cancelled = true }
        }

        fun advanceBy(deltaMs: Long) {
            val target = clock.elapsed + deltaMs
            while (true) {
                val next = queue.filter { !it.cancelled && it.due <= target }
                    .minWithOrNull(compareBy({ it.due }, { it.seq })) ?: break
                queue.remove(next)
                clock.elapsed = next.due
                next.action()
            }
            clock.elapsed = target
        }
    }

    private class FakeSettings : ProjectionSettings, NavigationSettings, HostPreferences {
        var fpsValue = 60
        var mode = CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL
        var showAll = false
        var label = ""
        var target: PeerTarget? = null
        var hotspot: String? = null
        var hotspotPassword: String? = null
        var gateway: String? = null
        var area = OutputDisplayArea()
        var fullAmapValue = false
        var hintSeen = false
        var preferredHost: String? = null
        var userNameValue = "骑士"
        var onboardingSeenValue = false

        override fun fps(): Int = fpsValue
        override fun setFps(fps: Int) { fpsValue = fps }
        override fun resolutionMode(): CarLifeResolutionMode = mode
        override fun setResolutionMode(mode: CarLifeResolutionMode) { this.mode = mode }
        override fun showAllP2pDevices(): Boolean = showAll
        override fun setShowAllP2pDevices(enabled: Boolean) { showAll = enabled }
        override fun vehicleLabel(): String = label
        override fun setVehicleLabel(label: String) { this.label = label.trim().take(40) }
        override fun targetFor(spec: InstrumentSpec): PeerTarget? = target
        override fun rememberTarget(spec: InstrumentSpec, target: PeerTarget) { this.target = target }
        override fun forgetTarget(spec: InstrumentSpec) { target = null }
        override fun rememberedHotspot(spec: InstrumentSpec): String? = hotspot
        override fun rememberHotspot(spec: InstrumentSpec, identity: String) { hotspot = identity }
        override fun rememberedHotspotPassword(spec: InstrumentSpec): String? = hotspotPassword
        override fun rememberHotspotPassword(spec: InstrumentSpec, password: String?) {
            hotspotPassword = password
        }
        override fun forgetHotspot(spec: InstrumentSpec) {
            hotspot = null
            hotspotPassword = null
        }
        override fun gateway(spec: InstrumentSpec): String? = gateway
        override fun setGateway(spec: InstrumentSpec, gateway: String) { this.gateway = gateway }
        override fun displayArea(spec: InstrumentSpec): OutputDisplayArea = area
        override fun setDisplayArea(spec: InstrumentSpec, area: OutputDisplayArea) { this.area = area }
        override fun fullAmap(): Boolean = fullAmapValue
        override fun setFullAmap(enabled: Boolean) { fullAmapValue = enabled }
        override fun fullscreenDrawerHintSeen(): Boolean = hintSeen
        override fun markFullscreenDrawerHintSeen() { hintSeen = true }
        override fun preferredHostName(): String? = preferredHost
        override fun setPreferredHostName(name: String?) { preferredHost = name }
        override fun userName(): String = userNameValue
        override fun setUserName(name: String) {
            val normalized = name.trim().take(20)
            userNameValue = normalized.ifEmpty { "骑士" }
        }
        override fun onboardingSeen(): Boolean = onboardingSeenValue
        override fun markOnboardingSeen() { onboardingSeenValue = true }
        override fun resetOnboarding() { onboardingSeenValue = false }
    }

    private class FakePeerTransport : PeerTransport {
        var currentListener: PeerTransport.Listener? = null
        val scans = mutableListOf<Unit>()
        val connects = mutableListOf<Triple<PeerTarget, Boolean, Boolean>>()
        val inspects = mutableListOf<(() -> Unit)?>()
        var disconnects = 0
        var closed = false
        var autoInspect = true
        var inspectResult: PeerTarget? = null

        override fun setListener(listener: PeerTransport.Listener) { currentListener = listener }
        override fun scan() { scans += Unit }
        override fun inspect(onResult: (PeerTarget?) -> Unit) {
            inspects += null
            if (autoInspect) onResult(inspectResult)
        }
        override fun connect(target: PeerTarget, automatic: Boolean, existingOnly: Boolean) {
            connects += Triple(target, automatic, existingOnly)
        }
        override fun disconnect() {
            disconnects++
            currentListener?.route(null)
        }
        override fun close() { closed = true }
        fun emitRoute(next: InstrumentRoute?) { currentListener?.route(next) }
        fun emitStatus(message: String, connecting: Boolean) {
            currentListener?.connectionStatus(message, connecting)
        }
        fun emitFailure(message: String) { currentListener?.failure(message) }
        fun emitPeers(peers: List<PeerDevice>) { currentListener?.peers(peers) }
        fun emitScanning(active: Boolean) { currentListener?.scanning(active) }
    }

    private class FakeProtocol(
        val width: Int,
        val height: Int,
        val fps: Int,
        val callback: CarLifeLink.Callback,
    ) : CarLifeProtocol {
        var configuredHost: HostSpec? = null
        var configureCalls = 0
        val connectDeadlines = mutableListOf<Long>()
        var keyframeCount = 0
        val touches = mutableListOf<Triple<Int, Int, Int>>()
        var stopCalls = 0
        var closed = false
        override val canvasWidth: Int get() = width
        override val canvasHeight: Int get() = height
        override val isClosed: Boolean get() = closed
        override val isVideoStarted: Boolean get() = true
        override val isEncryptionOn: Boolean get() = false
        override fun configure(host: HostSpec?) { configuredHost = host; configureCalls++ }
        override fun connect(deadlineMs: Long) { connectDeadlines += deadlineMs }
        override fun requestKeyframe(): Boolean { keyframeCount++; return true }
        override fun touch(action: Int, x: Int, y: Int): Boolean { touches += Triple(action, x, y); return true }
        override fun stop() { stopCalls++; closed = true }
    }

    private class FakeProtocolFactory : CarLifeProtocolFactory {
        val protocols = mutableListOf<FakeProtocol>()
        override fun create(width: Int, height: Int, fps: Int, callback: CarLifeLink.Callback): CarLifeProtocol {
            val protocol = FakeProtocol(width, height, fps, callback)
            protocols += protocol
            return protocol
        }
    }

    private class FakeMedia(
        val listener: CarLifeMediaListener,
    ) : CarLifeMediaPort {
        var outputEnabled = false
        var previewSurface: Surface? = null
        var feedCalls = 0
        var closeCalls = 0
        var nextResult = VideoFeedResult(
            firstPicture = true,
            hasPicture = true,
            receivedFrames = 1,
            renderedFrames = 1,
        )

        override fun attachPreview(surface: Surface?) { previewSurface = surface }
        override fun frameSource(profile: StreamProfile, displayArea: OutputDisplayArea): FrameSource =
            FakeFrameSource()
        override fun onVideoInit(width: Int, height: Int, fps: Int) = Unit
        override fun feedVideo(bytes: ByteArray, ptsUs: Long, width: Int, height: Int): VideoFeedResult {
            feedCalls++
            return nextResult
        }
        override fun setInstrumentEnabled(enabled: Boolean) { outputEnabled = enabled }
        override fun onAudioFormat(navigation: Boolean, rate: Int, channels: Int, format: Int) = Unit
        override fun onAudioFrame(navigation: Boolean, data: ByteArray, aac: Boolean) = Unit
        override fun onAudioStopped(navigation: Boolean, pause: Boolean) = Unit
        override fun close() { closeCalls++ }
    }

    private class FakeMediaFactory : CarLifeMediaFactory {
        val sessions = mutableListOf<FakeMedia>()
        override fun create(host: HostSpec?, profile: StreamProfile, listener: CarLifeMediaListener): CarLifeMediaPort {
            val media = FakeMedia(listener)
            sessions += media
            return media
        }
    }

    private class FakeFrameSource : FrameSource {
        override fun draw(canvas: android.graphics.Canvas, paint: android.graphics.Paint, frame: Int): Boolean = true
        override fun hasFreshFrame(): Boolean = true
        override fun freshFrame(): Boolean = true
    }

    private class FakeOutputSessionFactory : OutputSessionFactory {
        data class Started(
            val token: Long,
            val route: InstrumentRoute,
            val profile: StreamProfile,
            val source: FrameSource,
            val onEvent: (OutputEvent) -> Unit,
            var stopped: Boolean = false,
        )

        val sessions = mutableListOf<Started>()
        override fun start(
            token: Long,
            route: InstrumentRoute,
            profile: StreamProfile,
            source: FrameSource,
            onEvent: (OutputEvent) -> Unit,
        ): OutputHandle {
            val started = Started(token, route, profile, source, onEvent)
            sessions += started
            return OutputHandle { started.stopped = true }
        }
        fun emit(session: Started, event: OutputEvent) = session.onEvent(event)
    }

    private class FakeForeground : ForegroundSession {
        var ensured = 0
        var released = 0
        override fun ensureRunning() { ensured++ }
        override fun releaseIfIdle() { released++ }
    }

    private class FakeHotspot : HotspotDetector {
        var current: HotspotInfo? = null
        val expectedSsids = mutableListOf<String?>()
        override fun current(spec: InstrumentSpec): HotspotInfo? = current
        override fun current(spec: InstrumentSpec, expectedSsid: String?): HotspotInfo? {
            expectedSsids += expectedSsid
            return current
        }
    }

    private class FakeHotspotConnector : HotspotConnector {
        var currentListener: HotspotConnector.Listener? = null
        var scans = 0
        val connects = mutableListOf<HotspotCredentials>()
        var disconnects = 0
        var closed = false

        override fun setListener(listener: HotspotConnector.Listener) { currentListener = listener }
        override fun scan() { scans++ }
        override fun connect(credentials: HotspotCredentials) { connects += credentials }
        override fun disconnect() { disconnects++ }
        override fun close() { closed = true }

        fun emitHotspots(networks: List<WifiHotspot>) { currentListener?.hotspots(networks) }
        fun emitScanFailed(message: String) { currentListener?.scanFailed(message) }
        fun emitConnected(ssid: String) { currentListener?.connected(ssid) }
        fun emitConnectionFailed(ssid: String, message: String) { currentListener?.connectionFailed(ssid, message) }
        fun emitDisconnected(ssid: String, reason: String = "") { currentListener?.disconnected(ssid, reason) }
    }

    private class Harness(
        val scope: TestScope,
        val clock: VirtualClock,
        val scheduler: VirtualScheduler,
        val settings: FakeSettings,
        val transport: FakePeerTransport,
        val hotspot: FakeHotspot,
        val hotspotConnector: FakeHotspotConnector,
        val protocols: FakeProtocolFactory,
        val mediaFactory: FakeMediaFactory,
        val output: FakeOutputSessionFactory,
        val foreground: FakeForeground,
        val engine: ProjectionEngine,
        val effects: MutableList<ProjectionEffect>,
    ) {
        fun dispatch(action: ProjectionAction) {
            engine.dispatch(action)
            scope.advanceUntilIdle()
        }

        fun pump() {
            scope.advanceUntilIdle()
        }

        fun advance(ms: Long) {
            scheduler.advanceBy(ms)
            scope.advanceUntilIdle()
        }

        fun lastProtocol(): FakeProtocol = protocols.protocols.last()
        fun lastMedia(): FakeMedia = mediaFactory.sessions.last()
        fun logs(): List<String> = engine.state.value.logs.map { it.line }
    }

    private fun TestScope.harness(
        deviceManufacturer: String = "test",
        sdkInt: Int = 33,
        permissions: PermissionStatus? = null,
        configureSettings: (FakeSettings) -> Unit = {},
    ): Harness {
        val clock = VirtualClock()
        val scheduler = VirtualScheduler(clock)
        val settings = FakeSettings().also(configureSettings)
        val transport = FakePeerTransport()
        val hotspot = FakeHotspot()
        val hotspotConnector = FakeHotspotConnector()
        val protocols = FakeProtocolFactory()
        val mediaFactory = FakeMediaFactory()
        val output = FakeOutputSessionFactory()
        val foreground = FakeForeground()
        val effects = mutableListOf<ProjectionEffect>()
        val permissionStatus = permissions ?: object : PermissionStatus {
            override fun hasWifiPermission(): Boolean = true
            override fun hasFineLocation(): Boolean = true
        }
        val deviceInfo = object : DeviceInfo {
            override val sdkInt: Int = sdkInt
            override val manufacturer: String = deviceManufacturer
            override fun isIgnoringBatteryOptimizations(): Boolean = true
        }
        val depLogger = LogWriter { }
        val engineDispatcher = StandardTestDispatcher(testScheduler)
        val deps = EngineDeps(
            settings = settings,
            navigationSettings = settings,
            hostPreferences = settings,
            peerTransport = transport,
            hotspotDetector = hotspot,
            hotspotConnector = hotspotConnector,
            protocolFactory = protocols,
            mediaFactory = mediaFactory,
            outputSessionFactory = output,
            testPatternSourceFactory = { FakeFrameSource() },
            screenMetrics = object : ScreenMetrics {
                override fun size(): CanvasSize = 1080 to 2400
            },
            permissions = permissionStatus,
            foreground = foreground,
            clock = clock,
            scheduler = scheduler,
            logWriter = depLogger,
            deviceInfo = deviceInfo,
            protocolExecutor = Executor { it.run() },
            engineDispatcher = engineDispatcher,
            spec = InstrumentCatalog.default,
        )
        val engineScope = CoroutineScope(SupervisorJob() + engineDispatcher)
        val engine = ProjectionEngine(deps, engineScope)
        engineScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            engine.effects.collect { effects += it }
        }
        advanceUntilIdle()
        return Harness(this, clock, scheduler, settings, transport, hotspot, hotspotConnector, protocols, mediaFactory, output, foreground, engine, effects)
    }

    private val target = PeerTarget("EASYCONN_5G-ABC", "AA:BB:CC:DD:EE:FF")

    private fun route(target: PeerTarget = this.target): InstrumentRoute = InstrumentRoute(
        target,
        "p2p-wlan0-0",
        Inet4Address.getByName("192.168.49.1") as Inet4Address,
        Inet4Address.getByName("192.168.49.2") as Inet4Address,
        null,
    )

    @Test
    fun startCarLifeWithAutoOutputReconnectsAndStreams() = runTest {
        val h = harness { client ->
            client.target = target
        }
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = true, canReconnect = true))
        var state = h.engine.state.value
        assertEquals("等待 OPPO Car+ 的本机 CarLife 连接", state.sourceText)
        assertTrue(state.input is CarLifeState.Connecting)
        assertEquals("光阳 H150（25 款）", state.spec.title)
        assertEquals(1, h.protocols.protocols.size)
        assertEquals(1600 to 700, h.protocols.protocols[0].width to h.protocols.protocols[0].height)
        assertEquals(45_000L, h.protocols.protocols[0].connectDeadlines.single())
        assertEquals(CarLifeHostCatalog.OPPO, h.protocols.protocols[0].configuredHost)
        assertEquals(
            listOf(Triple(target, true, false)),
            h.transport.connects,
        )
        assertEquals("正在重连上次的仪表", state.outputText)
        assertTrue(h.logs().any { it.contains("CarLife 自动输出 · 正在重连上次的仪表") })
        assertTrue(h.effects.filterIsInstance<ProjectionEffect.LaunchCarLifeHost>().any { it.host == CarLifeHostCatalog.OPPO })

        h.transport.emitRoute(route())
        h.pump()
        state = h.engine.state.value
        assertTrue(state.connected)
        assertEquals("P2P 已连接 · EASYCONN_5G-ABC", state.connectionText)
        assertTrue(state.link is LinkState.Connected)
        assertEquals(LinkKind.P2P, state.link.kind)
        assertEquals(1, h.output.sessions.size)
        assertTrue(state.output is OutputState.Starting)
        assertEquals(OutputSource.CARLIFE, state.output.source)
        assertEquals("等待 CarLife 画面", state.outputText)
        assertTrue(h.lastMedia().outputEnabled)
        assertEquals(1, h.lastProtocol().keyframeCount)

        h.lastProtocol().callback.onVideoInit(1280, 720, 60)
        h.pump()
        state = h.engine.state.value
        assertEquals(1280, state.width)
        assertEquals(720, state.height)
        assertEquals(CarLifeState.Negotiated(1280 to 720, 60), state.input)
        assertEquals("CarLife 已协商 1280×720 · 60 FPS，等待画面", state.sourceText)

        h.lastMedia().nextResult = VideoFeedResult(
            firstPicture = true,
            hasPicture = true,
            receivedFrames = 1,
            renderedFrames = 1,
        )
        h.lastProtocol().callback.onVideoFrame(ByteArray(0), 0)
        h.pump()
        state = h.engine.state.value
        assertTrue(state.pictureReady)
        assertTrue(state.input is CarLifeState.Streaming)
        assertTrue(h.logs().any { it.contains("CarLife 已接收首个完整关键帧") })
        assertTrue(h.logs().any { it.contains("宿主调整画布，实际使用 1280×720") })
        val toasts = h.effects.filterIsInstance<ProjectionEffect.ShowToast>()
        assertEquals(1, toasts.size)
        assertTrue(toasts.single().text.contains("已连接仪表"))
    }

    @Test
    fun firstPicturePromptsWhenInstrumentNotConnected() = runTest {
        val h = harness()
        h.dispatch(ProjectionAction.StartCarLife(null, withInstrument = true, canReconnect = true))
        h.lastProtocol().callback.onVideoInit(1280, 720, 60)
        h.lastProtocol().callback.onVideoFrame(ByteArray(0), 0)
        h.pump()
        val state = h.engine.state.value
        assertTrue(state.pictureReady)
        assertFalse(state.connected)
        assertFalse(state.connecting)
        val toasts = h.effects.filterIsInstance<ProjectionEffect.ShowToast>().map { it.text }
        assertEquals(listOf("手机已有画面，回到 CarWithin 完成仪表连接"), toasts)
        assertTrue(h.logs().any { it.contains("请手动打开系统车联组件或独立百度 CarLife+") })
        assertEquals("请到连接设置选择仪表 · P2P 或仪表热点", state.outputText)
        assertFalse(state.fullAmapPending)
    }

    @Test
    fun connectionRequestsKeyframeAtFiveSecondsAndTimesOutAtSeventyFiveSeconds() = runTest {
        val h = harness()
        h.dispatch(ProjectionAction.StartCarLife(null, withInstrument = false, canReconnect = false))
        assertEquals(45_000L, h.lastProtocol().connectDeadlines.single())
        h.advance(50_000)
        assertEquals(1, h.lastProtocol().keyframeCount)
        assertTrue(h.engine.state.value.carLifeRunning)
        h.advance(30_000)
        val state = h.engine.state.value
        assertFalse(state.carLifeRunning)
        assertTrue(state.input is CarLifeState.Failed)
        val expected = "等待 CarLife 首帧超时，请检查 车联组件 版本和连接界面"
        assertEquals(expected, state.sourceText)
        assertEquals("投屏已停止", state.outputText)
        assertTrue(state.lastError is ProjectionError.Input)
        assertEquals(expected, state.lastError?.message)
        assertEquals(1, h.lastProtocol().stopCalls)
        assertTrue(h.lastMedia().closeCalls >= 1)
        assertEquals(1, h.foreground.released)
        assertTrue(h.logs().any { it.contains(expected) })
    }

    @Test
    fun unsupportedCanvasFailsSession() = runTest {
        val h = harness()
        h.dispatch(ProjectionAction.StartCarLife(null, withInstrument = false, canReconnect = false))
        h.lastProtocol().callback.onVideoInit(4096, 720, 60)
        h.pump()
        val state = h.engine.state.value
        assertFalse(state.carLifeRunning)
        assertEquals("收到不支持的 CarLife 画布 4096×720", state.sourceText)
        assertTrue(state.lastError is ProjectionError.Input)
        assertEquals(1, h.lastProtocol().stopCalls)
    }

    @Test
    fun baiduFallsBackTo848x480OnCloseBeforeFirstPicture() = runTest {
        val h = harness()
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.BAIDU_CARLIFE, withInstrument = false, canReconnect = false))
        assertEquals(1, h.protocols.protocols.size)
        assertEquals(1600 to 700, h.lastProtocol().width to h.lastProtocol().height)
        h.lastProtocol().callback.onVideoInit(1600, 700, 60)
        h.lastProtocol().callback.onClosed("视频通道断开")
        h.pump()
        assertEquals(2, h.protocols.protocols.size)
        assertEquals(848 to 480, h.lastProtocol().width to h.lastProtocol().height)
        assertTrue(h.logs().any { it.contains("目标尺寸未出画，回退至 848×480") })
        var state = h.engine.state.value
        assertTrue(state.carLifeRunning)
        assertTrue(state.input is CarLifeState.Starting)
        assertEquals((848 to 480), (state.input as CarLifeState.Starting).requestedCanvas)
        assertTrue(h.lastProtocol().connectDeadlines.isEmpty())
        assertTrue(h.protocols.protocols[0].stopCalls >= 1)

        h.advance(850)
        assertEquals(45_000L, h.lastProtocol().connectDeadlines.single())
    }

    @Test
    fun samsungBaiduRestartsOnceAfterStarterReset() = runTest {
        val h = harness(deviceManufacturer = "samsung")
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.BAIDU_CARLIFE, withInstrument = false, canReconnect = false))
        h.lastProtocol().callback.onClosed("视频通道断开")
        h.pump()
        assertEquals(2, h.protocols.protocols.size)
        assertTrue(h.logs().any { it.contains("三星 CarLife 启动后重置连接，正在重连一次") })
        assertTrue(h.engine.state.value.carLifeRunning)
        assertEquals(1, h.protocols.protocols[0].stopCalls)
        // Second close is treated as a normal session end (only one automatic retry).
        h.lastProtocol().callback.onClosed("视频通道断开")
        h.pump()
        assertEquals(2, h.protocols.protocols.size)
        assertFalse(h.engine.state.value.carLifeRunning)
        assertEquals("视频通道断开", h.engine.state.value.sourceText)
    }

    @Test
    fun baiduRenegotiatesCanvasFromOutputGeometry() = runTest {
        val h = harness()
        h.transport.emitRoute(route())
        h.pump()
        assertTrue(h.engine.state.value.connected)
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.BAIDU_CARLIFE, withInstrument = true, canReconnect = true))
        assertEquals(1, h.protocols.protocols.size)
        assertEquals(1, h.output.sessions.size)
        h.lastProtocol().callback.onVideoInit(1600, 700, 60)
        h.lastProtocol().callback.onVideoFrame(ByteArray(0), 0)
        h.pump()
        assertTrue(h.engine.state.value.pictureReady)

        val session = h.output.sessions.single()
        h.output.emit(session, OutputEvent.Geometry(session.token, 1600, 900))
        h.pump()
        assertTrue(h.engine.state.value.output is OutputState.Negotiating)
        h.advance(1200)
        assertEquals(2, h.protocols.protocols.size)
        assertEquals(1600 to 900, h.lastProtocol().width to h.lastProtocol().height)
        assertTrue(h.logs().any { it.contains("跟随输出尺寸，重新协商 CarLife 1600×900") })
        assertTrue(h.protocols.protocols[0].stopCalls >= 1)
        val input = h.engine.state.value.input
        assertTrue(input is CarLifeState.Starting)
        assertEquals(1600 to 900, (input as CarLifeState.Starting).requestedCanvas)
    }

    @Test
    fun nonBaiduHostKeepsOriginalCanvasOnGeometryMismatch() = runTest {
        val h = harness()
        h.transport.emitRoute(route())
        h.pump()
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = true, canReconnect = true))
        h.lastProtocol().callback.onVideoInit(1600, 700, 60)
        h.lastProtocol().callback.onVideoFrame(ByteArray(0), 0)
        h.pump()
        val session = h.output.sessions.single()
        h.output.emit(session, OutputEvent.Geometry(session.token, 1600, 900))
        h.pump()
        h.advance(1200)
        assertEquals(1, h.protocols.protocols.size)
        assertTrue(h.logs().any { it.contains("当前车联组件保留原画面，按输出区域等比显示") })
    }

    @Test
    fun hotspotConnectRemembersIdentityAndRejectsChangedHotspot() = runTest {
        val h = harness()
        val ssid = "EASYCONN_5G-KYMCO"
        val bssid = "02:11:22:33:44:55"
        val ap = HotspotInfo(
            InstrumentRoute(
                PeerTarget(ssid, bssid),
                "wlan0",
                Inet4Address.getByName("192.168.43.2") as Inet4Address,
                Inet4Address.getByName("192.168.43.1") as Inet4Address,
                null,
            ),
            ssid,
            bssid,
            "192.168.43.1",
        )
        h.hotspot.current = ap
        h.dispatch(ProjectionAction.ConnectHotspot(ap))
        var state = h.engine.state.value
        assertTrue(state.connected)
        assertTrue(state.link is LinkState.Connected)
        assertEquals(LinkKind.HOTSPOT, state.link.kind)
        assertEquals("已选择仪表热点 · $ssid · 网关 192.168.43.1", state.connectionText)
        assertEquals(1, h.transport.disconnects)
        assertEquals("$ssid/02:11:22:33:44:55/192.168.43.1", h.settings.hotspot)

        val changed = ap.copy(bssid = "02:11:22:33:44:66")
        h.hotspot.current = changed
        h.dispatch(ProjectionAction.StartTestPattern)
        state = h.engine.state.value
        assertFalse(state.connected)
        assertEquals("热点已变化，请重新确认仪表网络", state.connectionText)
        assertEquals(0, h.output.sessions.size)

        h.dispatch(ProjectionAction.ConnectHotspot(ap))
        state = h.engine.state.value
        assertFalse(state.connected)
        assertEquals("当前网络已改变，请重新核对热点", state.connectionText)
        assertEquals(changed, state.hotspot)
    }

    @Test
    fun settingsRespectLegacyGuardsAndPersist() = runTest {
        val h = harness()
        h.dispatch(ProjectionAction.SetFps(30))
        assertEquals(30, h.engine.state.value.fps)
        assertEquals(30, h.settings.fpsValue)
        h.dispatch(ProjectionAction.SetFps(45))
        assertEquals(30, h.engine.state.value.fps)
        h.dispatch(ProjectionAction.SetResolutionMode(CarLifeResolutionMode.HD_720))
        assertEquals(1280, h.engine.state.value.resolvedCanvasWidth)
        assertEquals(720, h.engine.state.value.resolvedCanvasHeight)
        assertEquals(CarLifeResolutionMode.HD_720, h.settings.mode)
        h.dispatch(ProjectionAction.SetVehicleLabel("  我的光阳 H150  "))
        assertEquals("我的光阳 H150", h.engine.state.value.vehicleLabel)
        assertEquals("我的光阳 H150", h.settings.label)
        h.dispatch(ProjectionAction.SetShowAllP2pDevices(true))
        assertTrue(h.engine.state.value.showAllP2pDevices)
        assertTrue(h.settings.showAll)
        val area = OutputDisplayArea(10, 12, 14, 16)
        h.dispatch(ProjectionAction.ApplyDisplayArea(area))
        assertEquals(area, h.engine.state.value.displayArea)
        assertEquals(area, h.settings.area)
        h.dispatch(ProjectionAction.SetHostPreference(CarLifeHostCatalog.XIAOMI))
        assertEquals("XIAOMI", h.settings.preferredHost)
        assertEquals("XIAOMI", h.engine.state.value.settings.preferredHostName)

        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = true, canReconnect = true))
        h.transport.emitRoute(route())
        h.pump()
        assertEquals(1, h.output.sessions.size)
        h.dispatch(ProjectionAction.SetFps(20))
        h.dispatch(ProjectionAction.SetResolutionMode(CarLifeResolutionMode.HD_1080))
        h.dispatch(ProjectionAction.ApplyDisplayArea(OutputDisplayArea(400, 400, 0, 0)))
        h.dispatch(ProjectionAction.StartCarLife(null, withInstrument = false, canReconnect = false))
        assertEquals(30, h.engine.state.value.fps)
        assertEquals(CarLifeResolutionMode.HD_720, h.engine.state.value.resolutionMode)
        assertEquals(area, h.engine.state.value.displayArea)
        assertEquals(1, h.protocols.protocols.size)
    }

    @Test
    fun testPatternStartsWithoutInputAndStopsOrReportsFailure() = runTest {
        val h = harness()
        h.dispatch(ProjectionAction.StartTestPattern)
        assertTrue(h.output.sessions.isEmpty())
        h.transport.emitRoute(route())
        h.pump()
        h.dispatch(ProjectionAction.StartTestPattern)
        var state = h.engine.state.value
        assertEquals(1, h.output.sessions.size)
        assertTrue(state.outputRunning)
        assertTrue(state.testPattern)
        assertEquals(OutputSource.TEST_PATTERN, state.output.source)
        assertEquals("正在发送动态测试图", state.outputText)
        assertFalse(state.carLifeRunning)

        val first = h.output.sessions[0]
        h.output.emit(first, OutputEvent.Geometry(first.token, 848, 480))
        h.output.emit(first, OutputEvent.Status(first.token, "发送中 · 来源 20.0 FPS · 编码 20.0 FPS"))
        h.pump()
        state = h.engine.state.value
        assertTrue(state.output is OutputState.Streaming)
        assertTrue(state.outputText.startsWith("发送中"))
        assertTrue(state.testPattern)

        h.dispatch(ProjectionAction.StopTestPattern)
        state = h.engine.state.value
        assertTrue(first.stopped)
        assertTrue(state.testFinished)
        assertFalse(state.testPattern)
        assertFalse(state.outputRunning)
        assertEquals("测试已停止", state.outputText)
        assertTrue(state.output is OutputState.Stopped)
        assertEquals(1, h.foreground.released)

        h.dispatch(ProjectionAction.StartTestPattern)
        assertEquals(2, h.output.sessions.size)
        val second = h.output.sessions[1]
        h.output.emit(second, OutputEvent.Finished(second.token, "会话失败：IllegalStateException / boom"))
        h.pump()
        state = h.engine.state.value
        assertEquals("会话失败：IllegalStateException / boom", state.outputFailure)
        assertTrue(state.output is OutputState.Failed)
        assertFalse(state.outputRunning)
        assertTrue(state.lastError is ProjectionError.Output)
    }

    @Test
    fun pauseAndResumeOutput() = runTest {
        val h = harness()
        h.transport.emitRoute(route())
        h.pump()
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = true, canReconnect = true))
        assertEquals(1, h.output.sessions.size)
        assertTrue(h.lastMedia().outputEnabled)
        h.dispatch(ProjectionAction.PauseOutput)
        var state = h.engine.state.value
        assertTrue(h.output.sessions[0].stopped)
        assertFalse(state.outputRunning)
        assertEquals("投屏已停止", state.outputText)
        assertFalse(h.lastMedia().outputEnabled)

        h.dispatch(ProjectionAction.ResumeOutput(canReconnect = true))
        state = h.engine.state.value
        assertEquals(2, h.output.sessions.size)
        assertTrue(state.outputRunning)
        assertTrue(state.output is OutputState.Starting)
        assertEquals("等待 CarLife 画面", state.outputText)
        assertTrue(h.lastMedia().outputEnabled)
    }

    @Test
    fun instrumentDecoderErrorStopsOutputAndLogs() = runTest {
        val h = harness()
        h.transport.emitRoute(route())
        h.pump()
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = true, canReconnect = true))
        assertEquals(1, h.output.sessions.size)
        h.lastMedia().listener.onInstrumentDecoderError("H264 解码失败")
        h.pump()
        val state = h.engine.state.value
        assertTrue(h.output.sessions[0].stopped)
        assertFalse(state.outputRunning)
        assertEquals("仪表转码失败 · H264 解码失败", state.outputText)
        assertTrue(h.logs().any { it.contains("H264 解码失败") })
    }

    @Test
    fun disconnectInstrumentClearsP2pRouteAndOutput() = runTest {
        val h = harness()
        h.transport.emitRoute(route())
        h.pump()
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = true, canReconnect = true))
        h.pump()
        assertTrue(h.engine.state.value.connected)
        assertTrue(h.engine.state.value.outputRunning)
        h.dispatch(ProjectionAction.DisconnectInstrument)
        val state = h.engine.state.value
        assertFalse(state.connected)
        assertFalse(state.connecting)
        assertFalse(state.outputRunning)
        assertTrue(h.transport.disconnects >= 1)
        assertTrue(h.output.sessions[0].stopped)
        assertTrue(h.logs().none { it.contains("失败") })
    }

    @Test
    fun permissionDeniedIsRecordedAndFlagged() = runTest {
        val h = harness()
        h.dispatch(ProjectionAction.WifiPermissionResult(granted = false, checkOnly = false))
        val state = h.engine.state.value
        assertTrue(state.wifiPermissionDenied)
        assertTrue(h.logs().any { it.contains("请授予附近 Wi-Fi 设备或精确位置权限，然后重新扫描") })
        assertTrue(h.transport.scans.isEmpty())
    }

    @Test
    fun scanStartsDiscoveryAndInspection() = runTest {
        val h = harness()
        h.dispatch(ProjectionAction.ScanPeers)
        assertEquals(1, h.transport.scans.size)
        assertEquals(1, h.transport.inspects.size)
        h.dispatch(ProjectionAction.PauseOutput)
    }

    @Test
    fun scanningFeedbackSurfacesWhileScanningAndClearsWhenConnecting() = runTest {
        val h = harness()
        h.transport.emitScanning(true)
        h.pump()
        var state = h.engine.state.value
        assertTrue(state.peerScanning)
        assertTrue(state.link is LinkState.Disconnected)
        assertTrue((state.link as LinkState.Disconnected).scanning)

        h.transport.emitScanning(false)
        h.pump()
        assertFalse(h.engine.state.value.peerScanning)

        h.transport.emitScanning(true)
        h.pump()
        assertTrue(h.engine.state.value.peerScanning)
        h.dispatch(ProjectionAction.ConnectPeer(PeerDevice("EASYCONN_5G-8F2A", "12:5b:ad:ce:67:54")))
        h.transport.emitStatus("正在查找所选仪表…", connecting = true)
        h.pump()
        state = h.engine.state.value
        assertFalse(state.peerScanning)
        assertTrue(state.link is LinkState.Connecting)
        assertEquals(1, h.transport.connects.size)
    }

    @Test
    fun fullAmapPendingOnlyWhileCarLifeRunsAndClearedByInputEnd() = runTest {
        val h = harness()
        h.dispatch(ProjectionAction.SetFullAmapEnabled(true))
        assertTrue(h.engine.state.value.settings.fullAmap)
        assertTrue(h.settings.fullAmapValue)
        h.dispatch(ProjectionAction.SetFullAmapPending(true))
        assertFalse(h.engine.state.value.fullAmapPending)
        h.dispatch(ProjectionAction.StartCarLife(null, withInstrument = true, canReconnect = true))
        assertTrue(h.engine.state.value.fullAmapPending)
        h.dispatch(ProjectionAction.SetFullAmapPending(false))
        assertFalse(h.engine.state.value.fullAmapPending)
        h.dispatch(ProjectionAction.SetFullAmapEnabled(false))
        assertFalse(h.engine.state.value.settings.fullAmap)
        assertFalse(h.engine.state.value.fullAmapPending)
    }
    private fun apInfo(ssid: String = "DIRECT-go-EASYCONN_5G-827265", bssid: String = "aa:b5:8e:82:72:65"): HotspotInfo =
        HotspotInfo(
            InstrumentRoute(
                PeerTarget("EASYCONN_5G-827265", bssid),
                "wlan0",
                Inet4Address.getByName("192.168.43.2") as Inet4Address,
                Inet4Address.getByName("192.168.43.1") as Inet4Address,
                null,
            ),
            ssid,
            bssid,
            "192.168.43.1",
        )

    @Test
    fun scanHotspotsRequestsPermissionAndPublishesNetworks() = runTest {
        val h = harness()
        h.dispatch(ProjectionAction.ScanHotspots)
        assertEquals(1, h.hotspotConnector.scans)
        assertEquals(HotspotState.Scanning, h.engine.state.value.hotspotState)
        val networks = listOf(
            WifiHotspot("DIRECT-go-EASYCONN_5G-827265", "aa:b5:8e:82:72:65", -48, true),
            WifiHotspot("HomeWiFi", "11:22:33:44:55:66", -70, true),
        )
        h.hotspotConnector.emitHotspots(networks)
        h.pump()
        assertEquals(
            HotspotState.Scanned(listOf(networks.first())),
            h.engine.state.value.hotspotState,
        )
    }

    @Test
    fun hotspotPermissionResultRetriesPendingScanOrConnect() = runTest {
        var deny = true
        val h = harness(permissions = object : PermissionStatus {
            override fun hasWifiPermission(): Boolean = !deny
            override fun hasFineLocation(): Boolean = !deny
        })
        h.dispatch(ProjectionAction.ScanHotspots)
        assertTrue(h.effects.filterIsInstance<ProjectionEffect.RequestHotspotPermission>().isNotEmpty())
        assertEquals(0, h.hotspotConnector.scans)
        h.dispatch(ProjectionAction.HotspotPermissionResult(false))
        assertTrue(h.engine.state.value.hotspotState is HotspotState.Failed)

        val credentials = HotspotCredentials("DIRECT-go-EASYCONN_5G-827265", "12345678")
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(credentials, fromQr = true))
        assertEquals(2, h.effects.filterIsInstance<ProjectionEffect.RequestHotspotPermission>().size)
        assertEquals(0, h.hotspotConnector.connects.size)
        deny = false
        h.dispatch(ProjectionAction.HotspotPermissionResult(true))
        assertEquals(listOf(credentials), h.hotspotConnector.connects)
        assertEquals(HotspotState.Connecting(credentials.ssid, fromQr = true), h.engine.state.value.hotspotState)
    }

    @Test
    fun qrHotspotConnectWaitsForGatewayAndRemembersInstrument() = runTest {
        val h = harness()
        val credentials = HotspotCredentials("DIRECT-go-EASYCONN_5G-827265", "12345678", bssid = "aa:b5:8e:82:72:65")
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(credentials, fromQr = true))
        assertEquals(listOf(credentials), h.hotspotConnector.connects)
        assertEquals(HotspotState.Connecting(credentials.ssid, fromQr = true), h.engine.state.value.hotspotState)

        h.hotspotConnector.emitConnected(credentials.ssid)
        h.pump()
        // Gateway not detected yet: retries on the scheduler.
        assertTrue(h.engine.state.value.hotspotState is HotspotState.Connecting)
        h.hotspot.current = apInfo()
        h.advance(500)
        val state = h.engine.state.value
        assertTrue(state.connected)
        assertEquals(LinkKind.HOTSPOT, state.link.kind)
        assertEquals(HotspotState.Idle, state.hotspotState)
        assertEquals("DIRECT-go-EASYCONN_5G-827265/aa:b5:8e:82:72:65/192.168.43.1", h.settings.hotspot)
        assertEquals("12345678", h.settings.hotspotPassword)
        assertEquals("DIRECT-go-EASYCONN_5G-827265", state.savedConnectionName)
        assertFalse(state.savedConnectionIsP2p)
        assertTrue(h.effects.filterIsInstance<ProjectionEffect.ShowToast>().any { it.text.contains("已连接仪表热点") })
    }

    @Test
    fun hotspotConnectFailureIsExposedAndDisconnectReleasesConnector() = runTest {
        val h = harness()
        h.hotspot.current = apInfo()
        val credentials = HotspotCredentials("EASYCONN_5G-827265", "12345678")
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(credentials))
        val beforeDisconnect = h.hotspotConnector.disconnects
        h.hotspotConnector.emitConnected(credentials.ssid)
        h.pump()
        h.advance(500)
        assertTrue(h.engine.state.value.connected)
        h.dispatch(ProjectionAction.DisconnectInstrument)
        assertFalse(h.engine.state.value.connected)
        assertEquals(beforeDisconnect + 1, h.hotspotConnector.disconnects)
        assertEquals(HotspotState.Idle, h.engine.state.value.hotspotState)

        h.dispatch(ProjectionAction.ConnectHotspotCredentials(credentials))
        h.hotspotConnector.emitConnectionFailed(credentials.ssid, "无法连接热点")
        h.pump()
        assertEquals(HotspotState.Failed("无法连接热点", fromQr = false), h.engine.state.value.hotspotState)
        h.dispatch(ProjectionAction.ResetHotspotState)
        assertEquals(HotspotState.Idle, h.engine.state.value.hotspotState)
    }

    @Test
    fun stoppingWhileHotspotConnectingCancelsConnectorAndIgnoresLateCallbacks() = runTest {
        val h = harness()
        val credentials = HotspotCredentials("EASYCONN_5G-827265", "12345678")
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(credentials, fromQr = true))
        assertTrue(h.engine.state.value.hotspotState is HotspotState.Connecting)
        assertTrue(h.engine.state.value.instrumentConnecting)
        val beforeStop = h.hotspotConnector.disconnects
        h.dispatch(ProjectionAction.StopCarLife)
        h.dispatch(ProjectionAction.DisconnectInstrument)
        h.dispatch(ProjectionAction.ResetHotspotState)
        var state = h.engine.state.value
        assertEquals(HotspotState.Idle, state.hotspotState)
        assertEquals(beforeStop + 1, h.hotspotConnector.disconnects)
        assertFalse(state.instrumentConnecting)
        // Late callbacks from the cancelled Wi-Fi request must not revive the connection.
        h.hotspotConnector.emitConnected(credentials.ssid)
        h.hotspotConnector.emitConnectionFailed(credentials.ssid, "迟到的失败")
        h.pump()
        h.advance(1000)
        state = h.engine.state.value
        assertEquals(HotspotState.Idle, state.hotspotState)
        assertFalse(state.connected)
        assertFalse(state.connecting)
    }

    @Test
    fun stoppingWhileP2pConnectingClearsConnectingFlagImmediately() = runTest {
        val h = harness()
        h.transport.emitStatus("正在连接仪表，请留意系统提示", connecting = true)
        h.pump()
        var state = h.engine.state.value
        assertTrue(state.connecting)
        assertTrue(state.instrumentConnecting)
        h.dispatch(ProjectionAction.DisconnectInstrument)
        state = h.engine.state.value
        assertFalse(state.connecting)
        assertFalse(state.instrumentConnecting)
        assertTrue(h.transport.disconnects >= 1)
    }

    @Test
    fun carLifeStartingIsTrueUntilNegotiated() = runTest {
        val h = harness()
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = false))
        assertTrue(h.engine.state.value.carLifeRunning)
        assertTrue(h.engine.state.value.carLifeStarting)
        h.lastProtocol().callback.onVideoInit(1280, 720, 60)
        h.pump()
        assertFalse(h.engine.state.value.carLifeStarting)
    }

    @Test
    fun reconnectInstrumentConnectsSavedTargetAndStartsStreaming() = runTest {
        val h = harness { client -> client.target = target }
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = false, canReconnect = false))
        assertTrue(h.engine.state.value.carLifeRunning)
        assertFalse(h.engine.state.value.connected)
        assertTrue(h.transport.connects.isEmpty())
        assertTrue(h.output.sessions.isEmpty())

        h.dispatch(ProjectionAction.ReconnectInstrument(canReconnect = true))
        assertEquals(1, h.transport.inspects.size)
        assertEquals(listOf(Triple(target, true, false)), h.transport.connects)

        h.transport.emitRoute(route())
        h.pump()
        val state = h.engine.state.value
        assertTrue(state.connected)
        assertTrue(state.outputRunning)
        assertEquals(1, h.output.sessions.size)
        assertTrue(h.lastMedia().outputEnabled)
    }

    @Test
    fun reconnectInstrumentTearsDownExistingLinkAndStreamsAgain() = runTest {
        val h = harness { client -> client.target = target }
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = true, canReconnect = true))
        h.transport.emitRoute(route())
        h.pump()
        assertTrue(h.engine.state.value.outputRunning)
        assertEquals(1, h.output.sessions.size)

        h.dispatch(ProjectionAction.ReconnectInstrument(canReconnect = true))
        assertTrue(h.output.sessions[0].stopped)
        assertFalse(h.engine.state.value.outputRunning)
        assertTrue(h.transport.disconnects >= 1)
        assertEquals(2, h.transport.connects.size)
        assertEquals(Triple(target, true, false), h.transport.connects.last())

        h.transport.emitRoute(route())
        h.pump()
        val state = h.engine.state.value
        assertTrue(state.connected)
        assertTrue(state.outputRunning)
        assertEquals(2, h.output.sessions.size)
        assertTrue(h.lastMedia().outputEnabled)
    }

    @Test
    fun newHotspotConnectionReplacesSavedP2pWithoutConflict() = runTest {
        val h = harness { client -> client.target = target }
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = true, canReconnect = true))
        h.transport.emitRoute(route())
        h.pump()
        assertTrue(h.engine.state.value.connected)
        assertEquals(LinkKind.P2P, h.engine.state.value.link.kind)
        assertEquals("EASYCONN_5G-ABC", h.engine.state.value.savedConnectionName)
        assertTrue(h.engine.state.value.savedConnectionIsP2p)
        assertEquals(1, h.output.sessions.size)

        val ap = apInfo(ssid = "DIRECT-go-EASYCONN_5G-827265")
        h.hotspot.current = ap
        val credentials = HotspotCredentials("DIRECT-go-EASYCONN_5G-827265", "12345678")
        val disconnectsBefore = h.hotspotConnector.disconnects
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(credentials, fromQr = false))
        // Old P2P route is cleared immediately so the new hotspot join is not blocked.
        assertFalse(h.engine.state.value.connected)
        assertFalse(h.engine.state.value.outputRunning)
        assertTrue(h.output.sessions[0].stopped)
        assertTrue(h.hotspotConnector.disconnects > disconnectsBefore)

        h.hotspotConnector.emitConnected(credentials.ssid)
        h.pump()
        h.advance(500)
        var state = h.engine.state.value
        assertTrue(state.connected)
        assertEquals(LinkKind.HOTSPOT, state.link.kind)
        assertEquals(HotspotState.Idle, state.hotspotState)
        assertNull(h.settings.target)
        assertEquals(
            "DIRECT-go-EASYCONN_5G-827265/aa:b5:8e:82:72:65/192.168.43.1",
            h.settings.hotspot,
        )
        assertEquals("DIRECT-go-EASYCONN_5G-827265", state.savedConnectionName)
        assertFalse(state.savedConnectionIsP2p)
        // Late P2P callbacks from the replaced connection must not tear down the hotspot route.
        h.transport.emitRoute(null)
        h.transport.emitStatus("已断开 P2P", connecting = false)
        h.pump()
        state = h.engine.state.value
        assertTrue(state.connected)
        assertEquals(LinkKind.HOTSPOT, state.link.kind)
    }

    @Test
    fun switchingToAnotherHotspotReplacesRememberedIdentity() = runTest {
        val h = harness()
        val first = HotspotCredentials("DIRECT-go-EASYCONN_5G-111111", "12345678")
        h.hotspot.current = apInfo(ssid = "DIRECT-go-EASYCONN_5G-111111", bssid = "aa:bb:cc:dd:ee:11")
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(first))
        h.hotspotConnector.emitConnected(first.ssid)
        h.pump()
        h.advance(500)
        assertTrue(h.engine.state.value.connected)
        assertEquals("DIRECT-go-EASYCONN_5G-111111", h.engine.state.value.savedConnectionName)

        val second = HotspotCredentials("DIRECT-go-EASYCONN_5G-222222", "12345678")
        h.hotspot.current = apInfo(ssid = "DIRECT-go-EASYCONN_5G-222222", bssid = "aa:bb:cc:dd:ee:22")
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(second, fromQr = true))
        assertFalse(h.engine.state.value.connected)
        h.hotspotConnector.emitConnected(second.ssid)
        h.pump()
        h.advance(500)
        val state = h.engine.state.value
        assertTrue(state.connected)
        assertEquals(LinkKind.HOTSPOT, state.link.kind)
        assertEquals(
            "DIRECT-go-EASYCONN_5G-222222/aa:bb:cc:dd:ee:22/192.168.43.1",
            h.settings.hotspot,
        )
        assertEquals("DIRECT-go-EASYCONN_5G-222222", state.savedConnectionName)
        assertNull(h.settings.target)
    }

    @Test
    fun newP2pConnectionReplacesRememberedHotspot() = runTest {
        val h = harness()
        val credentials = HotspotCredentials("DIRECT-go-EASYCONN_5G-827265", "12345678")
        h.hotspot.current = apInfo()
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(credentials))
        h.hotspotConnector.emitConnected(credentials.ssid)
        h.pump()
        h.advance(500)
        assertEquals("DIRECT-go-EASYCONN_5G-827265", h.engine.state.value.savedConnectionName)

        h.dispatch(ProjectionAction.DisconnectInstrument)
        h.transport.emitRoute(route())
        h.pump()
        val state = h.engine.state.value
        assertTrue(state.connected)
        assertEquals(LinkKind.P2P, state.link.kind)
        assertNull(h.settings.hotspot)
        assertEquals(target, h.settings.target)
        assertEquals("EASYCONN_5G-ABC", state.savedConnectionName)
        assertTrue(state.savedConnectionIsP2p)
    }

    @Test
    fun clearLogsUserNameAndOnboardingPersist() = runTest {
        val h = harness()
        h.dispatch(ProjectionAction.RecordLog("第一条日志"))
        assertTrue(h.logs().any { it.contains("第一条日志") })
        h.dispatch(ProjectionAction.ClearLogs)
        assertEquals(1, h.engine.state.value.logs.size)
        assertTrue(h.logs().single().contains("日志已清空"))

        h.dispatch(ProjectionAction.SetUserName("  小路  "))
        assertEquals("小路", h.engine.state.value.userName)
        assertEquals("小路", h.settings.userNameValue)
        h.dispatch(ProjectionAction.SetUserName("   "))
        assertEquals("骑士", h.engine.state.value.userName)

        assertFalse(h.engine.state.value.onboardingSeen)
        h.dispatch(ProjectionAction.MarkOnboardingSeen)
        assertTrue(h.engine.state.value.onboardingSeen)
        assertTrue(h.settings.onboardingSeenValue)
        h.dispatch(ProjectionAction.ResetOnboarding)
        assertFalse(h.engine.state.value.onboardingSeen)
    }

    @Test
    fun quickStartRecoversFromFailedSessionAndHotspotError() = runTest {
        val h = harness()
        val credentials = HotspotCredentials("EASYCONN_5G-827265", "12345678")
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(credentials))
        h.hotspotConnector.emitConnectionFailed(credentials.ssid, "无法连接热点")
        h.pump()
        assertEquals(HotspotState.Failed("无法连接热点", fromQr = false), h.engine.state.value.hotspotState)

        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = false, canReconnect = false))
        assertEquals(HotspotState.Idle, h.engine.state.value.hotspotState)
        assertTrue(h.engine.state.value.carLifeRunning)
        h.lastProtocol().callback.onVideoInit(4096, 720, 60)
        h.pump()
        var state = h.engine.state.value
        assertTrue(state.input is CarLifeState.Failed)
        assertNotNull(state.lastError)

        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = false, canReconnect = false))
        state = h.engine.state.value
        assertEquals(2, h.protocols.protocols.size)
        assertTrue(state.carLifeRunning)
        assertNull(state.lastError)
        assertNull(state.outputFailure)
    }

    @Test
    fun explicitStartReplacesLingeringTestPatternOutput() = runTest {
        val h = harness()
        h.transport.emitRoute(route())
        h.pump()
        h.dispatch(ProjectionAction.StartTestPattern)
        assertTrue(h.engine.state.value.testPattern)
        val testSession = h.output.sessions.last()
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = false, canReconnect = false))
        val state = h.engine.state.value
        assertTrue(testSession.stopped)
        assertFalse(state.testPattern)
        assertTrue(state.carLifeRunning)
    }

    @Test
    fun explicitStopStopsOutputEvenWithoutCarLifeInput() = runTest {
        val h = harness()
        h.transport.emitRoute(route())
        h.pump()
        h.dispatch(ProjectionAction.StartTestPattern)
        assertTrue(h.engine.state.value.outputRunning)
        assertTrue(h.output.sessions.isNotEmpty())
        h.dispatch(ProjectionAction.StopCarLife)
        val state = h.engine.state.value
        assertFalse(state.outputRunning)
        assertTrue(h.output.sessions.last().stopped)
    }

    @Test
    fun staleP2pConnectingTimesOutAndClearsConnectingState() = runTest {
        val h = harness()
        h.transport.emitStatus("正在连接仪表，请留意系统提示", connecting = true)
        h.pump()
        assertTrue(h.engine.state.value.connecting)

        h.advance(35_000)
        val state = h.engine.state.value
        assertFalse(state.connecting)
        val error = state.lastError
        assertTrue(error is ProjectionError.Connection)
        assertTrue(error?.message.orEmpty().contains("超时"))
        assertTrue(h.transport.disconnects >= 1)
        assertTrue(h.logs().any { it.contains("连接仪表超时") })
        assertTrue(h.effects.filterIsInstance<ProjectionEffect.ShowToast>().any { it.text.contains("超时") })
    }

    @Test
    fun completedP2pConnectionCancelsTimeoutWatchdog() = runTest {
        val h = harness()
        h.transport.emitStatus("正在连接仪表，请留意系统提示", connecting = true)
        h.pump()
        h.advance(10_000)
        h.transport.emitRoute(route())
        h.pump()
        assertTrue(h.engine.state.value.connected)

        h.advance(60_000)
        val state = h.engine.state.value
        assertTrue(state.connected)
        assertFalse(state.connecting)
        assertNull(state.lastError)
    }

    @Test
    fun hotspotConnectThatNeverCompletesTimesOut() = runTest {
        val h = harness()
        val credentials = HotspotCredentials("EASYCONN_5G-827265", "12345678")
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(credentials))
        assertTrue(h.engine.state.value.hotspotState is HotspotState.Connecting)
        val beforeDisconnect = h.hotspotConnector.disconnects

        h.advance(30_000)
        val state = h.engine.state.value
        val failed = state.hotspotState as HotspotState.Failed
        assertTrue(failed.message.contains("超时"))
        assertFalse(state.instrumentConnecting)
        assertTrue(h.hotspotConnector.disconnects > beforeDisconnect)
        assertTrue(h.effects.filterIsInstance<ProjectionEffect.ShowToast>().any { it.text.contains("超时") })
    }

    @Test
    fun qrHotspotGatewayWaitPassesJoinedSsidToDetector() = runTest {
        val h = harness()
        val credentials = HotspotCredentials("DIRECT-go-EASYCONN_5G-827265", "12345678", bssid = "aa:b5:8e:82:72:65")
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(credentials, fromQr = true))
        h.hotspotConnector.emitConnected(credentials.ssid)
        h.pump()
        assertTrue(h.hotspot.expectedSsids.contains(credentials.ssid))
        h.hotspot.current = apInfo()
        h.advance(500)
        assertTrue(h.engine.state.value.connected)
    }

    @Test
    fun successfulP2pConnectionClearsStaleHotspotFailureFromEarlierScan() = runTest {
        val h = harness()
        val credentials = HotspotCredentials("DIRECT-go-EASYCONN_5G-827265", "12345678")
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(credentials, fromQr = true))
        h.advance(5_000)
        h.hotspotConnector.emitConnected(credentials.ssid)
        h.pump()
        repeat(30) { h.advance(500) }
        assertTrue(h.engine.state.value.hotspotState is HotspotState.Failed)

        h.transport.emitRoute(route())
        h.pump()
        val state = h.engine.state.value
        assertTrue(state.connected)
        assertEquals(HotspotState.Idle, state.hotspotState)
        assertNull(state.lastError)
    }

    @Test
    fun hotspotGatewayWaitHasItsOwnTimeoutMessage() = runTest {
        val h = harness()
        val credentials = HotspotCredentials("EASYCONN_5G-827265", "12345678")
        h.dispatch(ProjectionAction.ConnectHotspotCredentials(credentials))
        h.advance(5_000)
        h.hotspotConnector.emitConnected(credentials.ssid)
        h.pump()
        repeat(30) { h.advance(500) }
        val failed = h.engine.state.value.hotspotState as HotspotState.Failed
        assertTrue(failed.message.contains("未检测到仪表网关"))
    }

    @Test
    fun forgetSavedConnectionDisconnectsAndReturnsToInitialState() = runTest {
        val h = harness { it.target = target }
        h.dispatch(ProjectionAction.StartCarLife(CarLifeHostCatalog.OPPO, withInstrument = true, canReconnect = true))
        h.transport.emitRoute(route())
        h.pump()
        assertTrue(h.engine.state.value.connected)
        assertTrue(h.engine.state.value.outputRunning)
        assertEquals("EASYCONN_5G-ABC", h.engine.state.value.savedConnectionName)

        h.dispatch(ProjectionAction.ForgetSavedConnection)
        val state = h.engine.state.value
        assertFalse(state.connected)
        assertFalse(state.connecting)
        assertFalse(state.outputRunning)
        assertNull(state.savedConnectionName)
        assertNull(h.settings.target)
        assertNull(h.settings.hotspot)
        assertTrue(h.effects.filterIsInstance<ProjectionEffect.ShowToast>().any { it.text.contains("已删除连接信息") })
        assertTrue(h.logs().any { it.contains("已删除已保存的连接信息") })
    }

    @Test
    fun forgetSavedHotspotClearsIdentityAndStoredPassword() = runTest {
        val h = harness {
            it.hotspot = "DIRECT-go-EASYCONN_5G-827265/aa:b5:8e:82:72:65/192.168.43.1"
            it.hotspotPassword = "87654321"
        }
        assertEquals("DIRECT-go-EASYCONN_5G-827265", h.engine.state.value.savedConnectionName)
        h.dispatch(ProjectionAction.ForgetSavedConnection)
        val state = h.engine.state.value
        assertNull(state.savedConnectionName)
        assertNull(h.settings.hotspot)
        assertNull(h.settings.hotspotPassword)
        assertTrue(h.effects.filterIsInstance<ProjectionEffect.ShowToast>().any { it.text.contains("已删除连接信息") })
    }

    @Test
    fun connectSavedP2pReconnectsRememberedTargetAndToastsSuccess() = runTest {
        val h = harness { it.target = target }
        h.dispatch(ProjectionAction.ConnectSavedConnection)
        assertEquals(Triple(target, false, false), h.transport.connects.last())
        h.transport.emitRoute(route())
        h.pump()
        val state = h.engine.state.value
        assertTrue(state.connected)
        assertEquals(LinkKind.P2P, state.link.kind)
        assertTrue(
            h.effects.filterIsInstance<ProjectionEffect.ShowToast>()
                .any { it.text.contains("已连接仪表") }
        )
    }

    @Test
    fun connectSavedHotspotRejoinsWithStoredPasswordAndGateways() = runTest {
        val ssid = "DIRECT-go-EASYCONN_5G-827265"
        val h = harness {
            it.hotspot = "$ssid/aa:b5:8e:82:72:65/192.168.43.1"
            it.hotspotPassword = "87654321"
        }
        h.hotspot.current = null
        h.dispatch(ProjectionAction.ConnectSavedConnection)
        assertEquals(listOf(HotspotCredentials(ssid, "87654321")), h.hotspotConnector.connects)
        assertTrue(h.engine.state.value.hotspotState is HotspotState.Connecting)

        h.hotspot.current = apInfo()
        h.hotspotConnector.emitConnected(ssid)
        h.pump()
        val state = h.engine.state.value
        assertTrue(state.connected)
        assertEquals(LinkKind.HOTSPOT, state.link.kind)
        assertEquals(HotspotState.Idle, state.hotspotState)
        assertEquals(listOf(ssid), h.effects.filterIsInstance<ProjectionEffect.ShowToast>()
            .filter { it.text.contains("已连接仪表热点") }
            .map { it.text.substringAfter("· ").trim() })
    }

    @Test
    fun connectSavedHotspotReusesCurrentlyJoinedAccessPoint() = runTest {
        val ssid = "DIRECT-go-EASYCONN_5G-827265"
        val h = harness {
            it.hotspot = "$ssid/aa:b5:8e:82:72:65/192.168.43.1"
            it.hotspotPassword = "87654321"
        }
        h.hotspot.current = apInfo(ssid = ssid)
        h.dispatch(ProjectionAction.ConnectSavedConnection)
        assertTrue(h.hotspotConnector.connects.isEmpty())
        val state = h.engine.state.value
        assertTrue(state.connected)
        assertEquals(LinkKind.HOTSPOT, state.link.kind)
    }

    @Test
    fun p2pFailureShowsToastWithoutLeavingComponentError() = runTest {
        val h = harness()
        h.transport.emitFailure("未找到所选仪表，请开启仪表投屏后重试")
        h.pump()
        val state = h.engine.state.value
        assertNull(state.lastError)
        assertFalse(state.connecting)
        assertNull(state.hotspotState.takeIf { it !is HotspotState.Idle })
        assertTrue(
            h.effects.filterIsInstance<ProjectionEffect.ShowToast>()
                .any { it.text.contains("未找到所选仪表") }
        )
        assertTrue(h.logs().any { it.contains("未找到所选仪表") })
    }

    @Test
    fun savedConnectionSnapshotSurvivesRestart() = runTest {
        val target = PeerTarget("EASYCONN_5G-ABC", "AA:BB:CC:DD:EE:FF")
        val h = harness { it.target = target }
        val state = h.engine.state.value
        assertEquals("EASYCONN_5G-ABC", state.savedConnectionName)
        assertTrue(state.savedConnectionIsP2p)
        assertEquals("aa:bb:cc:dd:ee:ff", state.settings.savedTargetMac)
    }
}
