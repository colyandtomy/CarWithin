package com.example.carwithin.core.session.engine

import com.example.carwithin.core.model.connection.PeerDevice
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.error.ProjectionError
import com.example.carwithin.core.model.instrument.InstrumentCatalog
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.model.profile.CanvasSize
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.model.profile.OutputDisplayArea
import com.example.carwithin.core.model.profile.ProjectionDefaults
import com.example.carwithin.core.protocol.route.HotspotInfo
import com.example.carwithin.core.session.input.CarLifeState
import com.example.carwithin.core.session.input.isActive
import com.example.carwithin.core.session.link.HotspotState
import com.example.carwithin.core.session.link.LinkState
import com.example.carwithin.core.session.output.OutputState
import com.example.carwithin.core.session.output.StreamStatsReport
import com.example.carwithin.core.session.output.isActive
import com.example.carwithin.core.session.output.isCarLifeActive
import com.example.carwithin.core.session.output.isTestPattern

enum class SessionPhase { IDLE, STARTING, CARLIFE_ACTIVE, OUTPUT_ACTIVE, FAILED }

data class SettingsSnapshot(
    val fps: Int = ProjectionDefaults.DEFAULT_FPS,
    val resolutionMode: CarLifeResolutionMode = ProjectionDefaults.DEFAULT_RESOLUTION_MODE,
    val showAllP2pDevices: Boolean = false,
    val vehicleLabel: String = "",
    val fullAmap: Boolean = false,
    val displayArea: OutputDisplayArea = OutputDisplayArea(),
    val preferredHostName: String? = null,
    val userName: String = ProjectionDefaults.DEFAULT_USER_NAME,
    val onboardingSeen: Boolean = false,
    val savedTargetName: String? = null,
    val savedTargetMac: String? = null,
    val rememberedHotspot: String? = null,
)

data class CanvasSnapshot(
    val width: Int = ProjectionDefaults.WIDTH,
    val height: Int = ProjectionDefaults.HEIGHT,
    val resolvedWidth: Int = ProjectionDefaults.WIDTH,
    val resolvedHeight: Int = ProjectionDefaults.HEIGHT,
)

data class LogEntry(val wallTimeMs: Long, val line: String)

/** Immutable snapshot published to UI and service. All writes happen on the engine actor thread. */
data class ProjectionState(
    val spec: InstrumentSpec = InstrumentCatalog.default,
    val phase: SessionPhase = SessionPhase.IDLE,
    val input: CarLifeState = CarLifeState.Idle,
    val link: LinkState = LinkState.Disconnected(),
    val output: OutputState = OutputState.Idle,
    val canvas: CanvasSnapshot = CanvasSnapshot(),
    val settings: SettingsSnapshot = SettingsSnapshot(),
    val phoneSize: CanvasSize = ProjectionDefaults.WIDTH to ProjectionDefaults.HEIGHT,
    val fullAmapPending: Boolean = false,
    val stats: StreamStatsReport? = null,
    val logs: List<LogEntry> = emptyList(),
    val lastError: ProjectionError? = null,
    val sourceText: String = "CarLife 未连接",
    val outputText: String = "投屏未开始",
    val pictureReady: Boolean = false,
    val testFinished: Boolean = false,
    val outputFailure: String? = null,
    val outputStartedMs: Long = 0,
    val lastReplyMs: Long = 0,
    val wifiPermissionDenied: Boolean = false,
    val hotspotState: HotspotState = HotspotState.Idle,
) {
    val model: InstrumentSpec get() = spec
    val connectionText: String get() = link.message
    val connected: Boolean get() = link.isConnected
    val connecting: Boolean get() = link.isConnecting
    val peerScanning: Boolean get() = link.scanning
    val peers: List<PeerDevice> get() = link.peers
    val existingPeer: PeerTarget? get() = link.existingPeer
    val hotspot: HotspotInfo? get() = link.hotspot
    val fps: Int get() = settings.fps
    val resolutionMode: CarLifeResolutionMode get() = settings.resolutionMode
    val showAllP2pDevices: Boolean get() = settings.showAllP2pDevices
    val vehicleLabel: String get() = settings.vehicleLabel
    val displayArea: OutputDisplayArea get() = settings.displayArea
    val width: Int get() = canvas.width
    val height: Int get() = canvas.height
    val resolvedCanvasWidth: Int get() = canvas.resolvedWidth
    val resolvedCanvasHeight: Int get() = canvas.resolvedHeight
    val carLifeRunning: Boolean get() = input.isActive
    val carLifeStarting: Boolean
        get() = input is CarLifeState.Starting || input is CarLifeState.Connecting
    val instrumentConnecting: Boolean
        get() = connecting || hotspotState is HotspotState.Connecting
    val outputRunning: Boolean get() = output.isActive
    val testPattern: Boolean get() = output.isTestPattern
    val userName: String get() = settings.userName
    val onboardingSeen: Boolean get() = settings.onboardingSeen
    val savedConnectionName: String?
        get() = settings.savedTargetName
            ?: settings.rememberedHotspot?.substringBefore("/")?.takeIf { it.isNotBlank() }
    val savedConnectionIsP2p: Boolean get() = settings.savedTargetName != null
    val carLifeCasting: Boolean get() = output.isCarLifeActive
}
