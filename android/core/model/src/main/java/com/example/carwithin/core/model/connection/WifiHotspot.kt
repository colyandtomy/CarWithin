package com.example.carwithin.core.model.connection

/** One nearby Wi-Fi network returned by the station-mode hotspot scanner. */
data class WifiHotspot(
    val ssid: String,
    val bssid: String? = null,
    val rssi: Int = Int.MIN_VALUE,
    val secured: Boolean = true,
) {
    /** 0..4 buckets matching the system Wi-Fi icon levels. */
    val signalLevel: Int
        get() = when {
            rssi == Int.MIN_VALUE -> 0
            rssi >= -55 -> 4
            rssi >= -67 -> 3
            rssi >= -78 -> 2
            rssi >= -90 -> 1
            else -> 0
        }
}
