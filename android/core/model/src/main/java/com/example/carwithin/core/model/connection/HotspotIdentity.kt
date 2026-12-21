package com.example.carwithin.core.model.connection

// WifiManager.UNKNOWN_SSID is public from API 30. Earlier Android versions return the same sentinel.
const val UNKNOWN_NETWORK = "<unknown ssid>"

/** Never remember an AP by a common gateway, SSID prefix or interface alone. */
fun hotspotIdentity(ssid: String?, bssid: String?, gateway: String): String? {
    if (ssid.isNullOrBlank() || ssid == UNKNOWN_NETWORK || gateway.isBlank()) return null
    if (bssid.isNullOrBlank()) return null
    return runCatching { PeerTarget(ssid, bssid) }.getOrNull()?.let { "$ssid/${it.mac()}/$gateway" }
}
