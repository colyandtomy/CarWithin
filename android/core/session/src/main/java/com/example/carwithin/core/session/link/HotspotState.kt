package com.example.carwithin.core.session.link

import com.example.carwithin.core.model.connection.WifiHotspot

/** State of the station-mode hotspot scan / join flow. */
sealed interface HotspotState {
    data object Idle : HotspotState
    data object Scanning : HotspotState
    data class Scanned(val networks: List<WifiHotspot> = emptyList()) : HotspotState
    data class Connecting(val ssid: String, val fromQr: Boolean = false) : HotspotState
    data class Failed(val message: String, val fromQr: Boolean = false) : HotspotState
}
