package com.example.carwithin.feature.projection

import android.view.Surface
import com.example.carwithin.core.model.connection.HotspotCredentials
import com.example.carwithin.core.model.connection.PeerDevice
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.connection.WifiHotspot
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.model.profile.OutputDisplayArea
import com.example.carwithin.core.protocol.route.HotspotInfo
import com.example.carwithin.feature.projection.navigation.Screen

/** State queries and input forwarding used by the SurfaceView preview. */
interface PreviewCallbacks {
    fun attachPreview(surface: Surface)
    fun detachPreview(surface: Surface)
    fun touch(action: Int, x: Float, y: Float): Boolean
    fun isFullAmapEnabled(): Boolean
    fun isPictureReady(): Boolean
    fun isFullAmapPending(): Boolean
    fun openFullMapFromPreview()
}

/** Commands emitted by screens; implemented by [ProjectionViewModel]. */
interface ProjectionActions : PreviewCallbacks {
    // Navigation
    fun selectTab(tab: Screen)
    fun openConnectionFromHome()
    fun openConnectionFromSettings()
    fun openConnectionFromConsole()
    fun openScan()
    fun finishOnboarding()
    fun skipOnboarding()
    fun openPermissionsOnboarding()
    fun openComponentsOnboarding()
    fun openPermissionsManagement()
    fun openComponentsManagement()
    fun replayOnboarding()
    fun openVehicleName()
    fun openSound()
    fun openAbout()
    fun openFullscreen()
    fun back()

    // Home / connection management
    fun startCarLife()
    fun stopCarLife()
    fun startPreviewOnly()
    fun reconnectInstrument()
    fun quickStop()
    fun cancelConnection()
    fun scanHotspots()
    fun connectHotspotNetwork(network: WifiHotspot)
    fun connectScannedHotspot(credentials: HotspotCredentials)
    fun resetHotspotState()
    fun checkExistingConnections()
    fun inspectConnections()
    fun scanPeers()
    fun connectPeer(device: PeerDevice)
    fun reusePeer(target: PeerTarget)
    fun connectHotspot(ap: HotspotInfo?)
    fun disconnectInstrument()
    fun connectSavedConnection()
    fun forgetSavedConnection()
    fun setShowAllP2pDevices(enabled: Boolean)

    // Console
    fun startCast()
    fun stopCast()
    fun startTestPattern()
    fun stopTestPattern()
    fun startCarLifeOnly()
    fun clearLogs()
    fun openFullMap()
    fun openAppDetails()

    // Settings
    fun selectFps(fps: Int)
    fun selectResolutionMode(mode: CarLifeResolutionMode)
    fun saveDisplayArea(area: OutputDisplayArea)
    fun setVehicleLabel(label: String)
    fun setHostPreference(host: HostSpec?)
    fun setFullAmap(enabled: Boolean)
    fun setUserName(name: String)

    // Platform requests
    fun requestWifiPermission()
    fun requestLocationPermission()
    fun requestCameraPermission()
    fun requestHotspotLocationPermission()
    fun openWifiSettings()
    fun openUrl(url: String)
    fun enterPictureInPicture()
    fun markFullscreenHintSeen()
    fun refreshEnvironment()
    fun showToast(text: String)
}
