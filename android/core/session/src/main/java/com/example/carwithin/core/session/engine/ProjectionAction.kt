package com.example.carwithin.core.session.engine

import android.view.Surface
import com.example.carwithin.core.model.connection.HotspotCredentials
import com.example.carwithin.core.model.connection.PeerDevice
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.model.profile.OutputDisplayArea
import com.example.carwithin.core.protocol.route.HotspotInfo

/** All external mutations of [ProjectionState] flow through this sealed command set. */
sealed interface ProjectionAction {
    data class StartCarLife(
        val host: HostSpec?,
        val withInstrument: Boolean = true,
        val canReconnect: Boolean = false,
    ) : ProjectionAction

    data object StopCarLife : ProjectionAction
    data object StartTestPattern : ProjectionAction
    data object StopTestPattern : ProjectionAction
    data object PauseOutput : ProjectionAction
    data class ResumeOutput(val canReconnect: Boolean) : ProjectionAction
    data object ScanPeers : ProjectionAction
    data class InspectConnections(
        val tryRememberedAp: Boolean = false,
        val requestPermission: Boolean = false,
    ) : ProjectionAction

    data class ConnectPeer(val device: PeerDevice) : ProjectionAction
    data class ReusePeer(val target: PeerTarget) : ProjectionAction
    data class ConnectHotspot(val expected: HotspotInfo?, val gateway: String? = null) : ProjectionAction
    data object ScanHotspots : ProjectionAction
    data class ConnectHotspotCredentials(
        val credentials: HotspotCredentials,
        val fromQr: Boolean = false,
    ) : ProjectionAction
    data class HotspotPermissionResult(val granted: Boolean) : ProjectionAction
    data object ResetHotspotState : ProjectionAction
    data object DisconnectInstrument : ProjectionAction
    data object ConnectSavedConnection : ProjectionAction
    data object ForgetSavedConnection : ProjectionAction
    data class ReconnectInstrument(val canReconnect: Boolean) : ProjectionAction
    data class SetShowAllP2pDevices(val enabled: Boolean) : ProjectionAction
    data class SetFps(val fps: Int) : ProjectionAction
    data class SetResolutionMode(val mode: CarLifeResolutionMode) : ProjectionAction
    data class ApplyDisplayArea(val area: OutputDisplayArea) : ProjectionAction
    data class SetVehicleLabel(val label: String) : ProjectionAction
    data class SetHostPreference(val host: HostSpec?) : ProjectionAction
    data class SetFullAmapEnabled(val enabled: Boolean) : ProjectionAction
    data class SetFullAmapPending(val pending: Boolean) : ProjectionAction
    data class SetPreviewSurface(val surface: Surface?) : ProjectionAction
    data class Touch(val action: Int, val x: Float, val y: Float) : ProjectionAction
    data class WifiPermissionResult(val granted: Boolean, val checkOnly: Boolean) : ProjectionAction
    data class LocationPermissionResult(val granted: Boolean) : ProjectionAction
    data object MarkFullscreenHintSeen : ProjectionAction
    data class SetUserName(val name: String) : ProjectionAction
    data object MarkOnboardingSeen : ProjectionAction
    data object ResetOnboarding : ProjectionAction
    data object ClearLogs : ProjectionAction
    data class RecordLog(val message: String) : ProjectionAction
    data object StopAll : ProjectionAction
}
