package com.example.carwithin.feature.projection

import android.view.Surface
import com.example.carwithin.core.model.connection.PeerDevice
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.model.profile.OutputDisplayArea
import com.example.carwithin.core.protocol.route.HotspotInfo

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
    fun startCarLife()
    fun stopCarLife()
    fun startCarLifeOnly()
    fun startTestPattern()
    fun stopTestPattern()
    fun pauseOutput()
    fun resumeOutput()
    fun disconnectInstrument()
    fun scanPeers()
    fun inspectConnections()
    fun checkExistingConnections()
    fun connectPeer(device: PeerDevice)
    fun reusePeer(target: PeerTarget)
    fun connectHotspot(ap: HotspotInfo?)
    fun setShowAllP2pDevices(enabled: Boolean)
    fun selectFps(fps: Int)
    fun selectResolutionMode(mode: CarLifeResolutionMode)
    fun saveDisplayArea(area: OutputDisplayArea)
    fun setVehicleLabel(label: String)
    fun setHostPreference(host: HostSpec?)
    fun setFullAmap(enabled: Boolean)
    fun requestHotspotLocationPermission()
    fun openWifiSettings()
    fun openAppDetails()
    fun openUrl(url: String)
    fun openFullMap()
    fun enterPictureInPicture()
    fun markFullscreenHintSeen()

    fun openSettings()
    fun openOutputFromHome()
    fun openOutputFromSettings()
    fun openSound()
    fun openVehicleName()
    fun openAbout()
    fun openDiagnostics()
    fun openFullscreen()
    fun back()
}
