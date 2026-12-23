package com.example.carwithin.feature.projection

import com.example.carwithin.core.model.connection.WifiHotspot
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.session.engine.ProjectionState

data class ResolutionOption(
    val mode: CarLifeResolutionMode,
    val label: String,
)

/** Coarse connection state machine driving the home quick-start card. */
enum class HomeConnectionState {
    UNCONFIGURED,
    IDLE,
    CONNECTING,
    CONNECTED,
    RUNNING_UNLINKED,
    FAILED,
}

data class HotspotScanItem(
    val network: WifiHotspot,
    val isInstrument: Boolean,
    val signalText: String,
)

/** Flattened, presentation-ready state consumed by every Compose screen. */
data class ProjectionUiState(
    val bound: Boolean = false,
    val session: ProjectionState = ProjectionState(),
    val environment: ProjectionEnvironment = ProjectionEnvironment(),
    val preferredHost: HostSpec? = null,
    val selectedHost: HostSpec? = null,
    val hostLabel: String = "自动",
    val resumed: Boolean = false,
    val floatingPreview: Boolean = false,
    val idle: Boolean = false,
    val homeState: HomeConnectionState = HomeConnectionState.UNCONFIGURED,
    val connectionBadge: String = "未连接",
    val connectionBadgeActive: Boolean = false,
    val savedConnectionName: String? = null,
    val savedConnectionKind: String? = null,
    val serviceRunning: Boolean = false,
    val hotspotNetworks: List<HotspotScanItem> = emptyList(),
    val hotspotScanning: Boolean = false,
    val peerScanning: Boolean = false,
    val hotspotConnectingSsid: String? = null,
    val hotspotError: String? = null,
    val hotspotErrorFromQr: Boolean = false,
    val homeStatus: String = "",
    val instrumentPrompt: String = "",
    val instrumentSetupHint: String? = null,
    val instrumentFlowDetail: String? = null,
    val outputGuide: String = "",
    val resolutionOptions: List<ResolutionOption> = emptyList(),
    val resolutionValue: String = "",
    val vehicleDisplayName: String = "",
) {
    val model: InstrumentSpec get() = session.model
    val vehicleLabel: String get() = session.vehicleLabel
    val fullAmapEnabled: Boolean get() = session.settings.fullAmap
    val fullAmapSupported: Boolean get() = environment.sdkInt >= 29
    val fullAmapPending: Boolean get() = session.fullAmapPending
    val pictureReady: Boolean get() = session.pictureReady
    val unrestricted: Boolean get() = environment.unrestricted
    val wifiPermissionDenied: Boolean get() = session.wifiPermissionDenied
    val hasPip: Boolean get() = environment.hasPictureInPicture
    val versionName: String get() = environment.versionName
    val versionCode: Int get() = environment.versionCode
    val userName: String get() = session.userName
    val onboardingSeen: Boolean get() = session.onboardingSeen
    val hostTitle: String get() = selectedHost?.title ?: "自动"
    val hostBadge: String get() = if (selectedHost != null) "系统级" else "未检测"
    val configured: Boolean get() = savedConnectionName != null
    val savedConnectionLabel: String?
        get() = savedConnectionName?.let { name -> savedConnectionKind?.let { "$it · $name" } ?: name }
}
