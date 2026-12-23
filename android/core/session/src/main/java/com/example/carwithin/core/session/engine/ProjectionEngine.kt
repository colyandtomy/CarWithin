package com.example.carwithin.core.session.engine

import com.example.carwithin.core.model.connection.HotspotCredentials
import com.example.carwithin.core.model.connection.WifiHotspot
import com.example.carwithin.core.model.error.ProjectionError
import com.example.carwithin.core.model.host.CarLifeHostCatalog
import com.example.carwithin.core.model.instrument.InstrumentCatalog
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.model.profile.CanvasPolicy
import com.example.carwithin.core.model.profile.MediaSize
import com.example.carwithin.core.model.profile.ProjectionDefaults
import com.example.carwithin.core.protocol.port.CarLifeProtocolFactory
import com.example.carwithin.core.protocol.route.InstrumentRoute
import com.example.carwithin.core.session.input.CarLifeInputController
import com.example.carwithin.core.session.input.CarLifeInputSession
import com.example.carwithin.core.session.input.CarLifeState
import com.example.carwithin.core.session.link.HotspotState
import com.example.carwithin.core.session.link.LinkCoordinator
import com.example.carwithin.core.session.output.OutputEvent
import com.example.carwithin.core.session.output.OutputHandle
import com.example.carwithin.core.session.output.OutputSessionFactory
import com.example.carwithin.core.session.output.OutputSource
import com.example.carwithin.core.session.output.OutputState
import com.example.carwithin.core.session.port.CarLifeMediaFactory
import com.example.carwithin.core.session.port.Clock
import com.example.carwithin.core.session.port.DeviceInfo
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executor

data class EngineDeps(
    val settings: ProjectionSettings,
    val navigationSettings: NavigationSettings,
    val hostPreferences: HostPreferences,
    val peerTransport: PeerTransport,
    val hotspotDetector: HotspotDetector,
    val hotspotConnector: HotspotConnector,
    val protocolFactory: CarLifeProtocolFactory,
    val mediaFactory: CarLifeMediaFactory,
    val outputSessionFactory: OutputSessionFactory,
    val testPatternSourceFactory: () -> FrameSource,
    val screenMetrics: ScreenMetrics,
    val permissions: PermissionStatus,
    val foreground: ForegroundSession,
    val clock: Clock,
    val scheduler: Scheduler,
    val logWriter: LogWriter,
    val deviceInfo: DeviceInfo,
    val protocolExecutor: Executor,
    val engineDispatcher: CoroutineDispatcher,
    val spec: InstrumentSpec = InstrumentCatalog.default,
    val previewLog: (String) -> Unit = {},
)

/**
 * Single-writer actor that owns all projection state. Every external input (UI actions, protocol
 * callbacks, transport callbacks, output callbacks, timers) is posted to one serial channel, so
 * controllers never need locks; late callbacks are rejected by session/output tokens.
 */
class ProjectionEngine(
    private val deps: EngineDeps,
    scope: CoroutineScope,
) : ProjectionClient {
    private sealed interface EngineMessage {
        data class Action(val action: ProjectionAction) : EngineMessage
        data class Callback(val block: () -> Unit) : EngineMessage
    }

    private val spec: InstrumentSpec = deps.spec
    private val phone = deps.screenMetrics.size()
    private val initialMode = deps.settings.resolutionMode()
    private val resolved = CanvasPolicy.resolve(initialMode, spec, phone)
    private val initialTarget = deps.settings.targetFor(spec)
    private val initialSettings = SettingsSnapshot(
        fps = deps.settings.fps(),
        resolutionMode = initialMode,
        showAllP2pDevices = deps.settings.showAllP2pDevices(),
        vehicleLabel = deps.settings.vehicleLabel(),
        fullAmap = currentFullAmap(),
        displayArea = deps.settings.displayArea(spec),
        preferredHostName = deps.hostPreferences.preferredHostName(),
        userName = deps.navigationSettings.userName(),
        onboardingSeen = deps.navigationSettings.onboardingSeen(),
        savedTargetName = initialTarget?.name(),
        savedTargetMac = initialTarget?.mac(),
        rememberedHotspot = deps.settings.rememberedHotspot(spec),
    )
    private val messages = Channel<EngineMessage>(Channel.UNLIMITED)
    private val _state = MutableStateFlow(
        ProjectionState(
            spec = spec,
            settings = initialSettings,
            canvas = CanvasSnapshot(
                resolvedWidth = resolved.first,
                resolvedHeight = resolved.second,
            ),
            phoneSize = phone,
        )
    )
    private val _effects = MutableSharedFlow<ProjectionEffect>(extraBufferCapacity = 32)
    private val stampFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT)

    override val state: StateFlow<ProjectionState> = _state.asStateFlow()
    override val effects: SharedFlow<ProjectionEffect> = _effects.asSharedFlow()

    private var autoOutput = false
    private var activeOutputHandle: OutputHandle? = null
    private var activeOutputToken = 0L
    private var activeOutputSource: OutputSource? = null
    private var activeOutputMedia: MediaSize? = null
    private var nextOutputToken = 0L
    private var shutdownStarted = false
    private var pendingHotspotRequest: PendingHotspot? = null
    private var pendingSavedConnect = false
    private var hotspotConnectFromQr = false
    private var hotspotConnectSsid: String? = null
    private var hotspotConnectPassword: String? = null
    private var hotspotRetryToken = 0
    private var hotspotRetries = 0
    private var linkWatchdogToken = 0
    private var linkWatchdogArmed = false
    private var hotspotWatchdogToken = 0

    private sealed interface PendingHotspot {
        data object Scan : PendingHotspot
        data class Connect(val credentials: HotspotCredentials, val fromQr: Boolean) : PendingHotspot
    }

    private val linkCoordinator: LinkCoordinator = LinkCoordinator(
        spec = spec,
        settings = deps.settings,
        hotspotDetector = deps.hotspotDetector,
        transport = deps.peerTransport,
        post = ::post,
        autoOutput = { autoOutput },
        showAll = { _state.value.settings.showAllP2pDevices },
        listener = object : LinkCoordinator.Listener {
            override fun log(message: String) = record(message)
            override fun stateChanged() = publish { it }
            override fun p2pRouteChanged(previous: InstrumentRoute?, next: InstrumentRoute?) {
                if (previous != next) stopOutput()
                val nextOutputText = if (next == null && autoOutput) "等待连接仪表" else null
                publish { current ->
                    current.copy(
                        testFinished = false,
                        outputText = nextOutputText ?: current.outputText,
                        lastError = if (next != null && current.lastError is ProjectionError.Connection) {
                            null
                        } else {
                            current.lastError
                        },
                        // 新的 P2P 连接成功后，上一次失败的热点/扫码连接提示已过期，必须清除，
                        // 否则主页会一直显示“未检测到仪表网关”等旧错误。
                        hotspotState = if (next != null && current.hotspotState is HotspotState.Failed) {
                            HotspotState.Idle
                        } else {
                            current.hotspotState
                        },
                    )
                }
                if (next != null && previous != next) {
                    emit(ProjectionEffect.ShowToast("已连接仪表 · ${next.target.name()}"))
                }
                if (next != null && autoOutput) startOutput(false)
            }

            override fun connectionError(message: String) {
                record(message)
                emit(ProjectionEffect.ShowToast(message))
            }

            override fun hotspotConnected() {
                cancelHotspotWatchdog()
                hotspotConnectPassword?.let { password ->
                    deps.settings.rememberHotspotPassword(spec, password)
                    hotspotConnectPassword = null
                }
                val selected = linkCoordinator.selectedAp
                publish { current ->
                    current.copy(
                        hotspotState = HotspotState.Idle,
                        lastError = if (current.lastError is ProjectionError.Connection) null else current.lastError,
                    )
                }
                record("已连接仪表热点 · ${selected?.label ?: hotspotConnectSsid.orEmpty()}")
                emit(ProjectionEffect.ShowToast("已连接仪表热点 · ${selected?.ssid ?: hotspotConnectSsid.orEmpty()}"))
                if (autoOutput) startOutput(false)
            }

            override fun stopOutput() = this@ProjectionEngine.stopOutput()
        },
    )

    private val inputController: CarLifeInputController = CarLifeInputController(
        spec = spec,
        clock = deps.clock,
        scheduler = deps.scheduler,
        protocolFactory = deps.protocolFactory,
        mediaFactory = deps.mediaFactory,
        protocolExecutor = deps.protocolExecutor,
        post = ::post,
        previewLog = deps.previewLog,
        host = object : CarLifeInputController.Host {
            override fun fps(): Int = _state.value.settings.fps
            override fun resolutionMode() = _state.value.settings.resolutionMode
            override fun displayArea() = deps.settings.displayArea(spec)
            override fun fullAmapEnabled(): Boolean = currentFullAmap()
            override fun phoneSize() = deps.screenMetrics.size()
            override fun canvasWidth(): Int = _state.value.canvas.width
            override fun canvasHeight(): Int = _state.value.canvas.height
            override fun isConnected(): Boolean = _state.value.connected
            override fun isConnecting(): Boolean = _state.value.connecting
            override fun autoOutput(): Boolean = this@ProjectionEngine.autoOutput
            override fun hasActiveOutput(): Boolean = activeOutputHandle != null
            override fun isTestPattern(): Boolean = _state.value.testPattern
            override fun record(message: String) = this@ProjectionEngine.record(message)
            override fun showToast(message: String) = emit(ProjectionEffect.ShowToast(message))
            override fun pictureReadyChanged(ready: Boolean) =
                publish { it.copy(pictureReady = ready) }

            override fun sourceTextChanged(message: String) =
                publish { it.copy(sourceText = message) }

            override fun canvasChanged(width: Int, height: Int) =
                publish { it.copy(canvas = it.canvas.copy(width = width, height = height)) }

            override fun inputStateChanged(state: CarLifeState) {
                publish { current ->
                    val starting = state is CarLifeState.Starting
                    current.copy(
                        input = state,
                        testFinished = if (starting) false else current.testFinished,
                        fullAmapPending = if (starting) false else current.fullAmapPending,
                    )
                }
            }

            override fun inputFinished(
                session: CarLifeInputSession,
                message: String,
                error: ProjectionError?,
            ) = handleInputFinished(session, message, error)

            override fun instrumentDecoderError(session: CarLifeInputSession, message: String) {
                if (inputController.current !== session) return
                stopOutput("仪表转码失败 · $message")
                record(message)
            }
        },
    )

    init {
        deps.hotspotConnector.setListener(object : HotspotConnector.Listener {
            override fun hotspots(networks: List<WifiHotspot>) = post {
                // 只保留名称符合当前车型仪表规则的热点，过滤普通 Wi-Fi
                val candidates = networks.filter { spec.matches(it.ssid) }
                publish { current ->
                    if (current.hotspotState is HotspotState.Scanning) {
                        current.copy(hotspotState = HotspotState.Scanned(candidates))
                    } else {
                        current
                    }
                }
            }

            override fun scanFailed(message: String) = post { onHotspotScanFailed(message) }
            override fun connecting(ssid: String) = post {
                publish { current ->
                    if (current.hotspotState is HotspotState.Connecting) current
                    else current.copy(hotspotState = HotspotState.Connecting(ssid, hotspotConnectFromQr))
                }
            }
            override fun connected(ssid: String) = post {
                if (_state.value.hotspotState is HotspotState.Connecting) onHotspotWifiConnected(ssid)
            }
            override fun connectionFailed(ssid: String, message: String) = post {
                if (_state.value.hotspotState is HotspotState.Connecting) {
                    failHotspotConnect(message.ifBlank { "无法连接热点 $ssid" })
                }
            }
            override fun disconnected(ssid: String, reason: String) = post { onHotspotDisconnected(ssid, reason) }
            override fun log(message: String) = post { record(message) }
        })
    }

    private val job: Job = scope.launch(deps.engineDispatcher) {
        for (message in messages) {
            when (message) {
                is EngineMessage.Action -> handleAction(message.action)
                is EngineMessage.Callback -> message.block()
            }
        }
    }

    override fun dispatch(action: ProjectionAction) {
        if (shutdownStarted) return
        messages.trySend(EngineMessage.Action(action))
    }

    override fun touch(action: Int, x: Float, y: Float): Boolean =
        inputController.touch(action, x, y)

    /** Stops active sessions and releases the peer transport. Queued messages are drained first. */
    fun shutdown(onStopped: () -> Unit = {}) {
        if (shutdownStarted) return
        shutdownStarted = true
        messages.trySend(EngineMessage.Callback {
            stopOutput()
            inputController.stop()
            linkCoordinator.close()
            deps.hotspotConnector.close()
            onStopped()
        })
        messages.close()
    }

    private fun post(block: () -> Unit) {
        messages.trySend(EngineMessage.Callback(block))
    }

    private fun emit(effect: ProjectionEffect) {
        _effects.tryEmit(effect)
    }

    private fun publish(transform: (ProjectionState) -> ProjectionState) {
        val current = _state.value
        val transformed = transform(current)
        val savedTarget = deps.settings.targetFor(spec)
        val withSaved = transformed.copy(
            settings = transformed.settings.copy(
                savedTargetName = savedTarget?.name(),
                savedTargetMac = savedTarget?.mac(),
                rememberedHotspot = deps.settings.rememberedHotspot(spec),
            ),
        )
        val withLink = withSaved.copy(
            link = linkCoordinator.snapshot(withSaved.settings.showAllP2pDevices),
            phase = phaseOf(withSaved),
        )
        _state.value = withLink
        updateLinkWatchdog()
    }

    /** Guards against platform callbacks that never resolve, keeping "连接中" from sticking forever. */
    private fun updateLinkWatchdog() {
        val connecting = linkCoordinator.connecting
        if (connecting && !linkWatchdogArmed) {
            linkWatchdogArmed = true
            val token = ++linkWatchdogToken
            deps.scheduler.postDelayed(LINK_CONNECT_TIMEOUT_MS) {
                post { onLinkConnectTimeout(token) }
            }
        } else if (!connecting && linkWatchdogArmed) {
            linkWatchdogArmed = false
            linkWatchdogToken++
        }
    }

    private fun onLinkConnectTimeout(token: Int) {
        if (token != linkWatchdogToken || !linkCoordinator.connecting) return
        linkWatchdogArmed = false
        linkWatchdogToken++
        val message = "连接仪表超时，已取消本次连接，请检查仪表后重试"
        linkCoordinator.disconnect()
        record(message)
        publish { it.copy(lastError = ProjectionError.Connection(message)) }
        emit(ProjectionEffect.ShowToast(message))
    }

    private fun armHotspotWatchdog(ssid: String, timeoutMs: Long) {
        val token = ++hotspotWatchdogToken
        deps.scheduler.postDelayed(timeoutMs) {
            post { onHotspotConnectTimeout(token, ssid) }
        }
    }

    private fun cancelHotspotWatchdog() {
        hotspotWatchdogToken++
    }

    private fun onHotspotConnectTimeout(token: Int, ssid: String) {
        if (token != hotspotWatchdogToken) return
        val current = _state.value.hotspotState
        if (current !is HotspotState.Connecting || current.ssid != ssid) return
        cancelHotspotWatchdog()
        deps.hotspotConnector.disconnect()
        failHotspotConnect("连接热点 $ssid 超时，请确认热点已开启后重试")
    }

    private fun clearConnectionError() {
        publish { current ->
            if (current.lastError is ProjectionError.Connection) {
                current.copy(lastError = null)
            } else {
                current
            }
        }
    }

    private fun phaseOf(state: ProjectionState): SessionPhase = when {
        state.output is OutputState.Starting || state.output is OutputState.Negotiating ->
            SessionPhase.STARTING
        state.output is OutputState.Streaming -> SessionPhase.OUTPUT_ACTIVE
        state.input is CarLifeState.Starting || state.input is CarLifeState.Connecting ||
            state.link.isConnecting -> SessionPhase.STARTING
        state.input is CarLifeState.Negotiated || state.input is CarLifeState.Streaming ->
            SessionPhase.CARLIFE_ACTIVE
        state.input is CarLifeState.Failed || state.output is OutputState.Failed ||
            state.lastError != null -> SessionPhase.FAILED
        else -> SessionPhase.IDLE
    }

    private fun currentFullAmap(): Boolean =
        deps.deviceInfo.sdkInt >= 29 && deps.navigationSettings.fullAmap()

    private fun record(message: String) {
        if (message.isBlank()) return
        val now = deps.clock.wallTimeMs()
        val line = "${stampFormat.format(Date(now))} $message"
        publish { it.copy(logs = (listOf(LogEntry(now, line)) + it.logs).take(200)) }
        runCatching { deps.logWriter.write(line) }
    }

    private fun handleAction(action: ProjectionAction) {
        when (action) {
            is ProjectionAction.StartCarLife -> startCarLife(action)
            ProjectionAction.StopCarLife -> stopCarLife()
            ProjectionAction.StartTestPattern -> startOutput(true)
            ProjectionAction.StopTestPattern -> {
                if (!_state.value.testPattern) return
                stopOutput("测试已停止")
                publish { it.copy(testFinished = true) }
            }
            ProjectionAction.PauseOutput -> {
                autoOutput = false
                stopOutput()
            }
            is ProjectionAction.ResumeOutput -> {
                if (inputController.current == null || linkCoordinator.route == null ||
                    activeOutputHandle != null
                ) return
                autoOutput = true
                prepareInstrument(action.canReconnect)
            }
            ProjectionAction.ScanPeers -> requestScan()
            is ProjectionAction.InspectConnections -> requestInspect(action)
            is ProjectionAction.ConnectPeer -> {
                clearConnectionError()
                linkCoordinator.connect(action.device)
            }
            is ProjectionAction.ReusePeer -> {
                clearConnectionError()
                linkCoordinator.reusePeer(action.target)
            }
            is ProjectionAction.ConnectHotspot -> {
                clearConnectionError()
                linkCoordinator.connectInstrumentAp(action.expected, action.gateway)
            }
            ProjectionAction.ScanHotspots -> startHotspotScan()
            is ProjectionAction.ConnectHotspotCredentials -> connectHotspotCredentials(action)
            is ProjectionAction.HotspotPermissionResult -> handleHotspotPermissionResult(action)
            ProjectionAction.ResetHotspotState -> resetHotspotState()
            ProjectionAction.DisconnectInstrument -> disconnectInstrument()
            ProjectionAction.ConnectSavedConnection -> connectSavedConnection()
            ProjectionAction.ForgetSavedConnection -> forgetSavedConnection()
            is ProjectionAction.ReconnectInstrument -> reconnectInstrument(action)
            is ProjectionAction.SetShowAllP2pDevices -> {
                deps.settings.setShowAllP2pDevices(action.enabled)
                publish { it.copy(settings = it.settings.copy(showAllP2pDevices = action.enabled)) }
            }
            is ProjectionAction.SetFps -> {
                if (inputController.current != null || activeOutputHandle != null ||
                    action.fps !in ProjectionDefaults.FRAME_RATES
                ) return
                deps.settings.setFps(action.fps)
                publish { it.copy(settings = it.settings.copy(fps = action.fps)) }
            }
            is ProjectionAction.SetResolutionMode -> {
                if (inputController.current != null || activeOutputHandle != null) return
                val currentPhone = deps.screenMetrics.size()
                val size = CanvasPolicy.resolve(action.mode, spec, currentPhone)
                deps.settings.setResolutionMode(action.mode)
                publish {
                    it.copy(
                        settings = it.settings.copy(resolutionMode = action.mode),
                        canvas = it.canvas.copy(
                            resolvedWidth = size.first,
                            resolvedHeight = size.second,
                        ),
                        phoneSize = currentPhone,
                    )
                }
            }
            is ProjectionAction.ApplyDisplayArea -> {
                if (activeOutputHandle != null) return
                val bounded = action.area.bounded(spec.profile.width(), spec.profile.height())
                deps.settings.setDisplayArea(spec, bounded)
                publish { it.copy(settings = it.settings.copy(displayArea = bounded)) }
            }
            is ProjectionAction.SetVehicleLabel -> {
                val label = action.label.trim().take(40)
                deps.settings.setVehicleLabel(label)
                publish { it.copy(settings = it.settings.copy(vehicleLabel = label)) }
            }
            is ProjectionAction.SetHostPreference -> {
                val name = action.host?.id?.name
                deps.hostPreferences.setPreferredHostName(name)
                publish { it.copy(settings = it.settings.copy(preferredHostName = name)) }
            }
            is ProjectionAction.SetFullAmapEnabled -> {
                deps.navigationSettings.setFullAmap(action.enabled)
                val effective = deps.deviceInfo.sdkInt >= 29 && action.enabled
                publish { current ->
                    current.copy(
                        settings = current.settings.copy(fullAmap = effective),
                        fullAmapPending = if (action.enabled) current.fullAmapPending else false,
                    )
                }
            }
            is ProjectionAction.SetFullAmapPending -> {
                publish { it.copy(fullAmapPending = action.pending && it.carLifeRunning) }
            }
            is ProjectionAction.SetPreviewSurface -> inputController.setPreviewSurface(action.surface)
            is ProjectionAction.Touch -> {
                inputController.touch(action.action, action.x, action.y)
            }
            is ProjectionAction.WifiPermissionResult -> handleWifiPermissionResult(action)
            is ProjectionAction.LocationPermissionResult -> {
                if (action.granted && spec.usesNamedAp) linkCoordinator.inspectConnections()
            }
            ProjectionAction.MarkFullscreenHintSeen -> deps.navigationSettings.markFullscreenDrawerHintSeen()
            is ProjectionAction.SetUserName -> {
                deps.navigationSettings.setUserName(action.name)
                val normalized = deps.navigationSettings.userName()
                publish { it.copy(settings = it.settings.copy(userName = normalized)) }
            }
            ProjectionAction.MarkOnboardingSeen -> {
                deps.navigationSettings.markOnboardingSeen()
                publish { it.copy(settings = it.settings.copy(onboardingSeen = true)) }
            }
            ProjectionAction.ResetOnboarding -> {
                deps.navigationSettings.resetOnboarding()
                publish { it.copy(settings = it.settings.copy(onboardingSeen = false)) }
            }
            ProjectionAction.ClearLogs -> {
                publish { it.copy(logs = emptyList()) }
                record("日志已清空")
            }
            is ProjectionAction.RecordLog -> record(action.message)
            ProjectionAction.StopAll -> {
                stopOutput()
                inputController.stop()
            }
        }
    }

    /**
     * Explicit start is unconditional: tear down any lingering session, output or failed link
     * attempt first so other component states can never block a fresh start.
     */
    private fun startCarLife(action: ProjectionAction.StartCarLife) {
        if (inputController.current != null) return
        if (_state.value.instrumentConnecting) disconnectInstrument()
        stopOutput()
        deps.foreground.ensureRunning()
        autoOutput = action.withInstrument
        inputController.resetForStart()
        publish { current ->
            current.copy(
                lastError = null,
                outputFailure = null,
                testFinished = false,
                hotspotState = if (current.hotspotState is HotspotState.Failed) {
                    HotspotState.Idle
                } else {
                    current.hotspotState
                },
            )
        }
        val retryStarterRestart = action.host == CarLifeHostCatalog.BAIDU_CARLIFE &&
            deps.deviceInfo.manufacturer.equals("samsung", ignoreCase = true)
        inputController.start(action.host, retryStarterRestart)
        if (action.withInstrument) prepareInstrument(action.canReconnect)
        if (action.withInstrument) {
            val fullAmap = currentFullAmap()
            publish { it.copy(fullAmapPending = fullAmap && it.carLifeRunning) }
            if (fullAmap && !deps.deviceInfo.isIgnoringBatteryOptimizations()) {
                record("省电策略未设为无限制，锁屏后 CarLife 会断流")
            }
            if (action.host == CarLifeHostCatalog.XIAOMI && fullAmap) emit(ProjectionEffect.WarmUpAmap)
            if (action.host == null) {
                record("请手动打开系统车联组件或独立百度 CarLife+")
            } else {
                emit(ProjectionEffect.LaunchCarLifeHost(action.host))
            }
        }
    }

    /** Explicit stop always stops output and input, even if only one side is still active. */
    private fun stopCarLife() {
        stopOutput()
        inputController.stop()
        publish { current ->
            if (current.lastError == null && current.outputFailure == null) {
                current
            } else {
                current.copy(lastError = null, outputFailure = null)
            }
        }
    }

    private fun requestScan() {
        pendingSavedConnect = false
        if (!spec.supportsPeer || linkCoordinator.route != null || _state.value.connecting) return
        if (!deps.permissions.hasWifiPermission()) {
            emit(ProjectionEffect.RequestWifiPermission(checkOnly = false))
            return
        }
        publish { if (it.wifiPermissionDenied) it.copy(wifiPermissionDenied = false) else it }
        linkCoordinator.scan()
    }

    private fun requestInspect(action: ProjectionAction.InspectConnections) {
        if (!spec.supportsPeer || linkCoordinator.route != null || _state.value.connecting) return
        if (action.requestPermission && !deps.permissions.hasWifiPermission()) {
            emit(ProjectionEffect.RequestWifiPermission(checkOnly = true))
            return
        }
        if (action.requestPermission) {
            publish { if (it.wifiPermissionDenied) it.copy(wifiPermissionDenied = false) else it }
        }
        linkCoordinator.inspectConnections(action.tryRememberedAp)
    }

    private fun handleWifiPermissionResult(action: ProjectionAction.WifiPermissionResult) {
        if (action.granted) {
            publish { it.copy(wifiPermissionDenied = false) }
            if (action.checkOnly) {
                linkCoordinator.inspectConnections()
            } else if (pendingSavedConnect) {
                pendingSavedConnect = false
                connectSavedConnection()
            } else {
                if (!spec.supportsPeer || linkCoordinator.route != null || _state.value.connecting) return
                linkCoordinator.scan()
            }
        } else {
            record("请授予附近 Wi-Fi 设备或精确位置权限，然后重新扫描")
            publish { it.copy(wifiPermissionDenied = true) }
        }
    }

    private fun reconnectInstrument(action: ProjectionAction.ReconnectInstrument) {
        if (inputController.current == null) return
        stopOutput("正在重新连接仪表")
        autoOutput = true
        val hadLink = linkCoordinator.route != null || linkCoordinator.connecting ||
            _state.value.hotspotState is HotspotState.Connecting
        if (hadLink) {
            disconnectInstrument()
            // 等旧链路断开回调处理完再重新检测/连接，避免复用已失效的路由
            post { if (inputController.current != null) prepareInstrument(action.canReconnect) }
        } else {
            prepareInstrument(action.canReconnect)
        }
    }

    /**
     * Reconnects the saved instrument link without re-scanning:
     * P2P uses the remembered target, hotspot joins the saved SSID with its saved password
     * (or reuses the current matching Wi-Fi registration when already joined).
     */
    private fun connectSavedConnection() {
        val current = _state.value
        if (current.connected || current.instrumentConnecting) return
        clearConnectionError()
        val target = deps.settings.targetFor(spec)
        if (target != null) {
            if (!spec.supportsPeer || !spec.matchesP2p(target.name(), current.settings.showAllP2pDevices)) {
                emit(ProjectionEffect.ShowToast("已保存的连接与当前仪表不匹配，请重新扫描连接"))
                return
            }
            if (!deps.permissions.hasWifiPermission()) {
                pendingSavedConnect = true
                emit(ProjectionEffect.RequestWifiPermission(checkOnly = false))
                return
            }
            pendingSavedConnect = false
            record("正在重连已保存的仪表 · ${target.name()}")
            linkCoordinator.connectSavedTarget(target)
            return
        }
        val identity = deps.settings.rememberedHotspot(spec) ?: run {
            emit(ProjectionEffect.ShowToast("尚未保存连接信息"))
            return
        }
        val ssid = identity.substringBefore("/")
        if (!spec.supportsAp || ssid.isBlank()) {
            emit(ProjectionEffect.ShowToast("已保存的连接信息不可用，请重新扫描连接"))
            return
        }
        val credentials = HotspotCredentials(
            ssid = ssid,
            password = deps.settings.rememberedHotspotPassword(spec) ?: spec.apPassword,
        )
        if (!hotspotPermissionsGranted()) {
            pendingHotspotRequest = PendingHotspot.Connect(credentials, fromQr = false)
            emit(ProjectionEffect.RequestHotspotPermission)
            return
        }
        pendingHotspotRequest = null
        val ap = deps.hotspotDetector.current(spec, ssid)
        if (ap != null && ap.identity == identity) {
            linkCoordinator.connectInstrumentAp(ap)
            if (linkCoordinator.apRoute && linkCoordinator.route != null) return
            val message = _state.value.link.message
                .takeIf { it.isNotBlank() && it != "仪表未连接" }
                ?: "无法连接仪表热点，请重新扫描连接"
            record(message)
            emit(ProjectionEffect.ShowToast(message))
            return
        }
        // 不在已保存热点上时，用保存的凭证重新加入该热点。
        beginHotspotConnect(credentials, fromQr = false)
    }

    private fun forgetSavedConnection() {
        val hadSaved = deps.settings.targetFor(spec) != null ||
            deps.settings.rememberedHotspot(spec) != null
        pendingSavedConnect = false
        if (_state.value.connected || _state.value.instrumentConnecting) {
            disconnectInstrument()
        }
        hotspotRetryToken++
        cancelHotspotWatchdog()
        pendingHotspotRequest = null
        hotspotRetries = 0
        hotspotConnectPassword = null
        deps.hotspotConnector.disconnect()
        deps.settings.forgetTarget(spec)
        deps.settings.forgetHotspot(spec)
        if (linkCoordinator.route == null && !linkCoordinator.connecting) {
            linkCoordinator.setConnectionMessage("仪表未连接")
        }
        publish { current ->
            current.copy(
                hotspotState = if (current.hotspotState is HotspotState.Idle) {
                    current.hotspotState
                } else {
                    HotspotState.Idle
                },
                lastError = if (current.lastError is ProjectionError.Connection) null else current.lastError,
            )
        }
        record("已删除已保存的连接信息")
        if (hadSaved) emit(ProjectionEffect.ShowToast("已删除连接信息"))
    }

    private fun disconnectInstrument() {
        pendingSavedConnect = false
        hotspotConnectPassword = null
        publish {
            it.copy(
                testFinished = false,
                outputFailure = null,
                lastError = if (it.lastError is ProjectionError.Connection) null else it.lastError,
            )
        }
        val wasAp = linkCoordinator.apRoute
        val hotspotConnecting = _state.value.hotspotState is HotspotState.Connecting
        linkCoordinator.disconnect()
        if (wasAp || hotspotConnecting) {
            hotspotRetryToken++
            cancelHotspotWatchdog()
            pendingHotspotRequest = null
            hotspotRetries = 0
            deps.hotspotConnector.disconnect()
            publish { current ->
                if (current.hotspotState is HotspotState.Idle) current
                else current.copy(hotspotState = HotspotState.Idle)
            }
        }
    }

    // ---- Station-mode hotspot scanning and joining ----

    private fun hotspotPermissionsGranted(): Boolean =
        deps.permissions.hasWifiPermission() && deps.permissions.hasFineLocation()

    private fun startHotspotScan() {
        if (!spec.supportsAp) return
        if (!hotspotPermissionsGranted()) {
            pendingHotspotRequest = PendingHotspot.Scan
            emit(ProjectionEffect.RequestHotspotPermission)
            return
        }
        pendingHotspotRequest = null
        publish { it.copy(hotspotState = HotspotState.Scanning) }
        deps.hotspotConnector.scan()
    }

    private fun connectHotspotCredentials(action: ProjectionAction.ConnectHotspotCredentials) {
        if (!spec.supportsAp) return
        if (!hotspotPermissionsGranted()) {
            pendingHotspotRequest = PendingHotspot.Connect(action.credentials, action.fromQr)
            emit(ProjectionEffect.RequestHotspotPermission)
            return
        }
        pendingHotspotRequest = null
        clearConnectionError()
        beginHotspotConnect(action.credentials, action.fromQr)
    }

    private fun handleHotspotPermissionResult(action: ProjectionAction.HotspotPermissionResult) {
        val pending = pendingHotspotRequest
        pendingHotspotRequest = null
        if (!action.granted) {
            val message = "请授予附近 Wi-Fi 与精确定位权限后扫描并连接热点"
            record(message)
            publish {
                it.copy(
                    hotspotState = HotspotState.Failed(
                        message,
                        fromQr = pending is PendingHotspot.Connect && pending.fromQr,
                    )
                )
            }
            emit(ProjectionEffect.ShowToast(message))
            return
        }
        if (!hotspotPermissionsGranted()) {
            val message = "权限仍未授予，请到系统设置中允许附近设备与精确定位"
            record(message)
            publish { it.copy(hotspotState = HotspotState.Failed(message)) }
            emit(ProjectionEffect.ShowToast(message))
            return
        }
        when (pending) {
            PendingHotspot.Scan -> startHotspotScan()
            is PendingHotspot.Connect -> beginHotspotConnect(pending.credentials, pending.fromQr)
            null -> Unit
        }
    }

    private fun resetHotspotState() {
        pendingHotspotRequest = null
        hotspotRetryToken++
        cancelHotspotWatchdog()
        hotspotRetries = 0
        hotspotConnectPassword = null
        publish { current ->
            if (current.hotspotState is HotspotState.Idle) current
            else current.copy(hotspotState = HotspotState.Idle)
        }
    }

    private fun beginHotspotConnect(credentials: HotspotCredentials, fromQr: Boolean) {
        pendingHotspotRequest = null
        hotspotRetryToken++
        hotspotRetries = 0
        hotspotConnectFromQr = fromQr
        hotspotConnectSsid = credentials.ssid
        hotspotConnectPassword = credentials.password
        val hadRoute = linkCoordinator.route != null
        if (hadRoute) {
            stopOutput()
            linkCoordinator.disconnect()
        }
        // Release any previous hotspot join request / scan callbacks before joining a new AP so
        // replacing a saved connection does not keep the old network bound or deliver late events.
        deps.hotspotConnector.disconnect()
        record("正在连接热点 ${credentials.ssid}")
        publish { it.copy(hotspotState = HotspotState.Connecting(credentials.ssid, fromQr)) }
        armHotspotWatchdog(credentials.ssid, HOTSPOT_CONNECT_TIMEOUT_MS)
        deps.hotspotConnector.connect(credentials)
    }

    private fun onHotspotScanFailed(message: String) {
        record(message)
        publish { it.copy(hotspotState = HotspotState.Failed(message)) }
        emit(ProjectionEffect.ShowToast(message))
    }

    private fun onHotspotWifiConnected(ssid: String) {
        hotspotRetries = 0
        hotspotConnectSsid = ssid
        val token = ++hotspotRetryToken
        // Wi-Fi 已加入，改由网关等待超时约束后续阶段，避免整段连接 watchdog 过早触发。
        armHotspotWatchdog(ssid, HOTSPOT_GATEWAY_TIMEOUT_MS)
        record("已连接 Wi-Fi 热点 $ssid，等待仪表网关")
        awaitHotspotGateway(ssid, token)
    }

    private fun awaitHotspotGateway(ssid: String, token: Int) {
        if (token != hotspotRetryToken) return
        val ap = deps.hotspotDetector.current(spec, ssid)
        if (ap != null) {
            linkCoordinator.connectInstrumentAp(ap)
            if (!linkCoordinator.apRoute || linkCoordinator.route == null) {
                val message = _state.value.link.message
                    .takeIf { it.isNotBlank() && it != "仪表未连接" }
                    ?: "无法确认仪表热点，请核对热点名称"
                failHotspotConnect(message)
            }
            return
        }
        if (hotspotRetries >= MAX_HOTSPOT_RETRIES) {
            failHotspotConnect("已连接 Wi-Fi 热点 $ssid，但未检测到仪表网关，请核对热点后重试")
            return
        }
        hotspotRetries++
        deps.scheduler.postDelayed(HOTSPOT_RETRY_MS) { post { awaitHotspotGateway(ssid, token) } }
    }

    private fun failHotspotConnect(message: String) {
        hotspotRetryToken++
        cancelHotspotWatchdog()
        hotspotConnectPassword = null
        record(message)
        publish { it.copy(hotspotState = HotspotState.Failed(message, hotspotConnectFromQr)) }
        emit(ProjectionEffect.ShowToast(message))
    }

    private fun onHotspotDisconnected(ssid: String, reason: String) {
        if (!linkCoordinator.apRoute && _state.value.hotspotState !is HotspotState.Connecting) return
        cancelHotspotWatchdog()
        hotspotConnectPassword = null
        val detail = reason.takeIf { it.isNotBlank() }?.let { "热点连接已断开 · $it" } ?: "热点连接已断开"
        record("Wi-Fi 热点 $ssid 已断开")
        if (linkCoordinator.apRoute) {
            stopOutput()
            linkCoordinator.disconnect()
        }
        publish { it.copy(hotspotState = HotspotState.Failed(detail)) }
    }

    private fun prepareInstrument(canReconnect: Boolean) {
        if (linkCoordinator.route != null) {
            startOutput(false)
            return
        }
        val showAll = _state.value.settings.showAllP2pDevices
        val target = deps.settings.targetFor(spec)?.takeIf { spec.matchesP2p(it.name(), showAll) }
        val message = when {
            _state.value.connecting -> "等待连接仪表"
            target == null -> "请到连接设置选择仪表 · ${spec.connectionMethod}"
            !canReconnect -> "请在当前输出中授权并连接仪表"
            else -> "正在重连上次的仪表"
        }
        publish { it.copy(outputText = message) }
        record("CarLife 自动输出 · $message")
        if (linkCoordinator.route == null && !_state.value.connecting && spec.supportsPeer) {
            linkCoordinator.inspectConnections(tryRememberedAp = true) {
                if (autoOutput && target != null && canReconnect) {
                    linkCoordinator.automaticConnect(target)
                }
            }
        }
    }

    private fun startOutput(testPattern: Boolean) {
        val route = linkCoordinator.route ?: return
        if (linkCoordinator.apRoute) {
            val selected = linkCoordinator.selectedAp
            if (selected == null ||
                selected != deps.hotspotDetector.current(spec, selected.ssid)
            ) {
                disconnectInstrument()
                linkCoordinator.setConnectionMessage("热点已变化，请重新确认仪表网络")
                return
            }
        }
        if ((!testPattern && inputController.current == null) || activeOutputHandle != null) return
        val profile = spec.profile
        val displayArea = deps.settings.displayArea(spec)
        val source = if (testPattern) OutputSource.TEST_PATTERN else OutputSource.CARLIFE
        val frameSource = if (testPattern) deps.testPatternSourceFactory()
        else inputController.frameSource(profile, displayArea) ?: return
        deps.foreground.ensureRunning()
        val token = ++nextOutputToken
        activeOutputToken = token
        activeOutputSource = source
        activeOutputMedia = null
        publish {
            it.copy(
                output = OutputState.Starting(source, route),
                outputText = if (testPattern) "正在发送动态测试图" else "等待 CarLife 画面",
                outputStartedMs = deps.clock.elapsedMs(),
                lastReplyMs = 0,
                testFinished = false,
                outputFailure = null,
                lastError = null,
            )
        }
        if (!testPattern) inputController.setInstrumentEnabled(true)
        activeOutputHandle = deps.outputSessionFactory.start(
            token = token,
            route = route,
            profile = profile,
            source = frameSource,
            onEvent = { event -> post { handleOutputEvent(token, event) } },
        )
    }

    private fun handleOutputEvent(token: Long, event: OutputEvent) {
        if (token != activeOutputToken) return
        when (event) {
            is OutputEvent.Geometry -> {
                val source = activeOutputSource ?: return
                val media = MediaSize(event.width, event.height)
                activeOutputMedia = media
                publish { current ->
                    val next = if (current.output is OutputState.Streaming) {
                        (current.output as OutputState.Streaming).copy(media = media)
                    } else {
                        OutputState.Negotiating(source, media)
                    }
                    current.copy(output = next)
                }
                if (source == OutputSource.CARLIFE && !currentFullAmap() &&
                    (event.width != spec.profile.width() || event.height != spec.profile.height())
                ) {
                    val area = deps.settings.displayArea(spec)
                    inputController.scheduleCanvas(
                        CanvasPolicy.instrumentCanvas(spec.profile, area, event.width, event.height)
                    )
                }
            }
            is OutputEvent.Status -> publish { current ->
                val next = if (event.text.startsWith("发送中") && activeOutputMedia != null) {
                    val media = activeOutputMedia!!
                    val out = current.output
                    when (out) {
                        is OutputState.Starting -> OutputState.Streaming(
                            activeOutputSource ?: out.source,
                            current.canvas.width to current.canvas.height,
                            media,
                        )
                        is OutputState.Negotiating -> OutputState.Streaming(
                            activeOutputSource ?: out.source,
                            current.canvas.width to current.canvas.height,
                            media,
                        )
                        is OutputState.Streaming -> out.copy(media = media)
                        else -> out
                    }
                } else current.output
                current.copy(outputText = event.text, output = next)
            }
            is OutputEvent.Log -> record(event.message)
            is OutputEvent.Acknowledged -> publish { it.copy(lastReplyMs = event.elapsedMs) }
            is OutputEvent.TransportLost -> stopOutput(event.reason)
            is OutputEvent.Finished -> {
                stopOutput(event.message)
                val error = ProjectionError.Output(event.message)
                publish {
                    it.copy(
                        outputFailure = event.message,
                        output = OutputState.Failed(error, event.message),
                        lastError = error,
                    )
                }
            }
            is OutputEvent.Stats -> publish { it.copy(stats = event.report) }
        }
    }

    private fun stopOutput(message: String = "投屏已停止") {
        val handle = activeOutputHandle ?: return
        activeOutputHandle = null
        val source = activeOutputSource
        activeOutputToken = 0L
        activeOutputSource = null
        activeOutputMedia = null
        inputController.cancelCanvasResize()
        handle.stop()
        inputController.setInstrumentEnabled(false)
        publish { current ->
            current.copy(
                output = OutputState.Stopped(source ?: OutputSource.CARLIFE, message),
                outputText = message,
                outputStartedMs = 0,
                lastReplyMs = 0,
            )
        }
        releaseForegroundIfIdle()
    }

    private fun handleInputFinished(
        session: CarLifeInputSession,
        message: String,
        error: ProjectionError?,
    ) {
        autoOutput = false
        linkCoordinator.invalidateInspection()
        if (_state.value.instrumentConnecting) disconnectInstrument()
        val testPattern = _state.value.testPattern
        if (!testPattern) {
            stopOutput()
            publish { it.copy(outputText = "投屏已停止", outputFailure = null) }
        }
        session.close()
        publish { current ->
            current.copy(
                input = if (error != null) CarLifeState.Failed(error) else CarLifeState.Idle,
                pictureReady = false,
                fullAmapPending = false,
                sourceText = message,
                lastError = error,
            )
        }
        record(message)
        releaseForegroundIfIdle()
    }

    private fun releaseForegroundIfIdle() {
        if (inputController.current == null && activeOutputHandle == null) {
            deps.foreground.releaseIfIdle()
        }
    }

    private companion object {
        const val HOTSPOT_RETRY_MS = 500L
        const val MAX_HOTSPOT_RETRIES = 24
        const val LINK_CONNECT_TIMEOUT_MS = 35_000L
        const val HOTSPOT_CONNECT_TIMEOUT_MS = 30_000L
        const val HOTSPOT_GATEWAY_TIMEOUT_MS = 15_000L
    }
}
