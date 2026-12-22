package com.example.carwithin.core.protocol.route

import com.example.carwithin.core.model.connection.hotspotIdentity

/** A station-mode Wi-Fi network that looks like the instrument's own hotspot. */
data class HotspotInfo(
    val route: InstrumentRoute,
    val ssid: String?,
    val bssid: String?,
    val gateway: String,
) {
    val label get() = "${ssid ?: "名称不可见"} · 网关 $gateway"
    val identity get() = hotspotIdentity(ssid, bssid, gateway)
}
