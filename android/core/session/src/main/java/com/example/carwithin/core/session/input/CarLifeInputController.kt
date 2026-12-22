package com.example.carwithin.core.session.input

import android.view.Surface
import com.example.carwithin.core.model.error.ProjectionError
import com.example.carwithin.core.model.host.CarLifeHostCatalog
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.model.profile.CanvasPolicy
import com.example.carwithin.core.model.profile.CanvasSize
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.model.profile.OutputDisplayArea
import com.example.carwithin.core.model.profile.ProjectionDefaults
import com.example.carwithin.core.model.profile.StreamProfile
import com.example.carwithin.core.protocol.port.CarLifeProtocolFactory
import com.example.carwithin.core.session.port.Cancellable
import com.example.carwithin.core.session.port.CarLifeMediaFactory
import com.example.carwithin.core.session.port.Clock
import com.example.carwithin.core.session.port.FrameSource
import com.example.carwithin.core.session.port.Scheduler
import java.util.concurrent.Executor

/**
 * Lifecycle and state machine of the CarLife input session:
 * start/stop, connection timeout, +5s keyframe request, +30s first-frame failure, Baidu fallback,
 * Samsung restart retry, canvas renegotiation throttling and first-picture notifications.
 */
class CarLifeInputController(
    private val spec: InstrumentSpec,
    private val clock: Clock,
    private val scheduler: Scheduler,
    private val protocolFactory: CarLifeProtocolFactory,
    private val mediaFactory: CarLifeMediaFactory,
    private val protocolExecutor: Executor,
    private val post: (() -> Unit) -> Unit,
    private val previewLog: (String) -> Unit,
    private val host: Host,
) {
    interface Host {
        fun fps(): Int
        fun resolutionMode(): CarLifeResolutionMode
        fun displayArea(): OutputDisplayArea
        fun fullAmapEnabled(): Boolean
        fun phoneSize(): CanvasSize
        fun canvasWidth(): Int
        fun canvasHeight(): Int
        fun isConnected(): Boolean
        fun isConnecting(): Boolean
        fun autoOutput(): Boolean
        fun hasActiveOutput(): Boolean
        fun isTestPattern(): Boolean
        fun record(message: String)
        fun showToast(message: String)
        fun pictureReadyChanged(ready: Boolean)
        fun sourceTextChanged(message: String)
        fun canvasChanged(width: Int, height: Int)
        fun inputStateChanged(state: CarLifeState)
        fun inputFinished(session: CarLifeInputSession, message: String, error: ProjectionError?)
        fun instrumentDecoderError(session: CarLifeInputSession, message: String)
    }

    @Volatile
    var current: CarLifeInputSession? = null
        private set

    private var nextSessionId = 0L
    private var previewSurface: Surface? = null
    private var rejectedCanvas: CanvasSize? = null
    private var wantedCanvas: CanvasSize? = null
    private var resizeTask: Cancellable? = null
    private var lastResize = -10000L
    private var promptedForInstrument = false

    fun resetForStart() {
        rejectedCanvas = null
        wantedCanvas = null
        lastResize = -10000L
        promptedForInstrument = false
        resizeTask?.cancel()
        resizeTask = null
    }

    fun start(host: HostSpec?, retryStarterRestart: Boolean) {
        connectCarLifeSource(host, retryStarterRestart, target = null, fallback = null)
    }

    fun stop(message: String = "CarLife 已停止") {
        current?.let { finishSession(it, message, null) }
    }

    fun setPreviewSurface(surface: Surface?) {
        val session = current
        if (surface == null) {
            previewSurface = null
            session?.attach(null)
            return
        }
        previewSurface = surface
        if (session != null) {
            session.attach(surface)
            protocolExecutor.execute { session.requestFrame() }
        }
    }

    fun setInstrumentEnabled(enabled: Boolean) {
        current?.setInstrumentEnabled(enabled)
    }

    fun cancelCanvasResize() {
        wantedCanvas = null
        resizeTask?.cancel()
        resizeTask = null
    }

    fun frameSource(profile: StreamProfile, displayArea: OutputDisplayArea): FrameSource? =
        current?.media?.frameSource(profile, displayArea)

    fun touch(action: Int, x: Float, y: Float): Boolean {
        val session = current ?: return false
        val width = session.link.canvasWidth
        val height = session.link.canvasHeight
        if (!session.hasPicture || width <= 0 || height <= 0) return false
        return session.touch(action, (x * width).toInt(), (y * height).toInt())
    }

    private fun connectCarLifeSource(
        hostSpec: HostSpec?,
        retryStarterRestart: Boolean,
        target: CanvasSize?,
        fallback: CanvasSize?,
    ) {
        val previous = current?.takeIf { target != null }
        val fullAmap = host.fullAmapEnabled()
        val size = target ?: CanvasPolicy.preferredCanvas(
            spec,
            host.resolutionMode(),
            fullAmap,
            host.displayArea(),
            host.phoneSize(),
        )
        val recoverySize = fallback ?: if (target == null &&
            hostSpec == CarLifeHostCatalog.BAIDU_CARLIFE &&
            size != (ProjectionDefaults.WIDTH to ProjectionDefaults.HEIGHT) && !fullAmap
        ) ProjectionDefaults.WIDTH to ProjectionDefaults.HEIGHT else null
        val session = CarLifeInputSession(
            id = ++nextSessionId,
            host = hostSpec,
            retryStarterRestart = retryStarterRestart,
            fallback = recoverySize,
            requestedWidth = size.first,
            requestedHeight = size.second,
            fps = host.fps(),
            profile = spec.profile,
            protocolFactory = protocolFactory,
            mediaFactory = mediaFactory,
            clock = clock,
            protocolExecutor = protocolExecutor,
            post = post,
            previewLog = previewLog,
            events = object : CarLifeInputSession.Events {
                override fun onState(session: CarLifeInputSession, message: String) =
                    handleState(session, message)

                override fun onVideoInit(session: CarLifeInputSession, width: Int, height: Int, fps: Int) =
                    handleVideoInit(session, width, height, fps)

                override fun onFirstPicture(session: CarLifeInputSession) =
                    handleFirstPicture(session)

                override fun onVideoStats(
                    session: CarLifeInputSession,
                    description: String,
                    width: Int,
                    height: Int,
                    receivedFps: Double,
                    previewFps: Double,
                ) = handleVideoStats(session, description, width, height, receivedFps, previewFps)

                override fun onUnsupportedCanvas(session: CarLifeInputSession, width: Int, height: Int) {
                    val message = "收到不支持的 CarLife 画布 ${width}×${height}"
                    finishSession(session, message, ProjectionError.Input(message))
                }

                override fun onFormatError(session: CarLifeInputSession, message: String) =
                    finishSession(session, message, ProjectionError.Input(message))

                override fun onClosed(session: CarLifeInputSession, reason: String) =
                    handleClosed(session, reason)

                override fun onInstrumentDecoderError(session: CarLifeInputSession, message: String) {
                    if (current !== session) return
                    host.instrumentDecoderError(session, message)
                }
            },
        )
        current = session
        previous?.close()
        session.attach(previewSurface)
        val hostLabel = hostSpec?.title ?: "车联组件"
        val connectTimeout = if (hostSpec == CarLifeHostCatalog.VIVO_JOVI) 60_000L else 45_000L
        host.sourceTextChanged("等待 ${hostLabel} 的本机 CarLife 连接")
        host.inputStateChanged(CarLifeState.Starting(hostSpec, size))
        host.pictureReadyChanged(false)
        if (previous == null) {
            launchConnect(session, connectTimeout)
        } else {
            scheduler.postDelayed(850) {
                post { if (current === session) launchConnect(session, connectTimeout) }
            }
        }
        if (fallback != null) {
            scheduler.postDelayed(8000) {
                post { if (current === session && !session.hasPicture) restoreCanvas(session) }
            }
        }
        if (host.hasActiveOutput() && !host.isTestPattern()) session.setInstrumentEnabled(true)
        scheduler.postDelayed(connectTimeout + 5000) {
            post {
                if (current === session && !session.hasPicture) {
                    protocolExecutor.execute { if (current === session) session.requestFrame() }
                }
            }
        }
        scheduler.postDelayed(connectTimeout + 30_000) {
            post {
                if (current === session && !session.hasPicture) {
                    if (recoverySize != null) {
                        restoreCanvas(session)
                    } else {
                        val message = "等待 CarLife 首帧超时，请检查 ${hostLabel} 版本和连接界面"
                        finishSession(session, message, ProjectionError.Input(message))
                    }
                }
            }
        }
    }

    private fun launchConnect(session: CarLifeInputSession, timeoutMs: Long) {
        host.inputStateChanged(CarLifeState.Connecting(session.host, session.requested))
        protocolExecutor.execute { if (!session.link.isClosed) session.link.connect(timeoutMs) }
    }

    private fun restoreCanvas(session: CarLifeInputSession) {
        val fallback = session.fallback ?: return
        if (current !== session || session.hasPicture) return
        host.record("目标尺寸未出画，回退至 ${fallback.first}×${fallback.second}")
        rejectedCanvas = session.requested
        connectCarLifeSource(session.host, false, fallback, null)
    }

    private fun handleState(session: CarLifeInputSession, message: String) {
        if (current !== session) return
        host.sourceTextChanged(message)
        host.record(message)
    }

    private fun handleVideoInit(session: CarLifeInputSession, width: Int, height: Int, fps: Int) {
        if (current !== session) return
        host.canvasChanged(width, height)
        host.inputStateChanged(CarLifeState.Negotiated(width to height, fps))
        val message = "CarLife 已协商 ${width}×${height} · $fps FPS，等待画面"
        host.sourceTextChanged(message)
        host.record(message)
    }

    private fun handleFirstPicture(session: CarLifeInputSession) {
        if (current !== session) return
        host.pictureReadyChanged(true)
        host.record("CarLife 已接收首个完整关键帧")
        if (host.autoOutput() && !promptedForInstrument && !host.isConnected() && !host.isConnecting()) {
            promptedForInstrument = true
            host.showToast("手机已有画面，回到 CarWithin 完成仪表连接")
        }
        val width = session.canvasWidth()
        val height = session.canvasHeight()
        if (session.requested != (width to height)) host.record("宿主调整画布，实际使用 ${width}×${height}")
        wantedCanvas?.let { scheduleCanvas(it, firstFrame = true) }
        host.inputStateChanged(
            CarLifeState.Streaming(width to height, session.negotiatedFps(), FrameRate())
        )
    }

    private fun handleVideoStats(
        session: CarLifeInputSession,
        description: String,
        width: Int,
        height: Int,
        receivedFps: Double,
        previewFps: Double,
    ) {
        if (current !== session) return
        host.sourceTextChanged(description)
        host.canvasChanged(width, height)
        host.inputStateChanged(
            CarLifeState.Streaming(
                width to height,
                session.negotiatedFps(),
                FrameRate(receivedFps, previewFps),
            )
        )
    }

    private fun handleClosed(session: CarLifeInputSession, reason: String) {
        if (current !== session) return
        val starterRestarted = session.retryStarterRestart &&
            clock.elapsedMs() - session.startedAtMs < 15_000 &&
            reason.startsWith("视频通道断开")
        when {
            session.fallback != null && !session.hasPicture && session.isInitialized -> restoreCanvas(session)
            starterRestarted -> {
                host.record("三星 CarLife 启动后重置连接，正在重连一次")
                current = null
                session.close()
                connectCarLifeSource(session.host, retryStarterRestart = false, target = null, fallback = null)
            }
            else -> finishSession(session, reason, ProjectionError.Input(reason))
        }
    }

    private fun finishSession(session: CarLifeInputSession, message: String, error: ProjectionError?) {
        if (current !== session) return
        current = null
        wantedCanvas = null
        resizeTask?.cancel()
        resizeTask = null
        host.inputFinished(session, message, error)
    }

    fun scheduleCanvas(size: CanvasSize, firstFrame: Boolean = false) {
        val session = current ?: return
        if (!firstFrame && wantedCanvas == size) return
        wantedCanvas = size
        resizeTask?.cancel()
        val task = Runnable {
            if (current !== session || !session.hasPicture || wantedCanvas != size) return@Runnable
            val actual = host.canvasWidth() to host.canvasHeight()
            if (size == rejectedCanvas || !CanvasPolicy.needsCanvasChange(actual, size) || session.requested == size) {
                return@Runnable
            }
            if (session.host != CarLifeHostCatalog.BAIDU_CARLIFE) {
                host.record("当前车联组件保留原画面，按输出区域等比显示")
                return@Runnable
            }
            lastResize = clock.elapsedMs()
            host.record("跟随输出尺寸，重新协商 CarLife ${size.first}×${size.second}")
            connectCarLifeSource(session.host, false, size, actual)
        }
        resizeTask = scheduler.postDelayed(maxOf(1200L, lastResize + 5000L - clock.elapsedMs())) {
            post { task.run() }
        }
    }
}
