package com.example.carwithin.core.session.port

import com.example.carwithin.core.model.connection.HotspotCredentials
import com.example.carwithin.core.model.connection.WifiHotspot

/**
 * Station-mode Wi-Fi hotspot support used to scan nearby networks and join the instrument's
 * hotspot (either from the QR payload or the default password).
 */
interface HotspotConnector {
    interface Listener {
        fun hotspots(networks: List<WifiHotspot>)
        fun scanFailed(message: String)
        fun connecting(ssid: String)
        fun connected(ssid: String)
        fun connectionFailed(ssid: String, message: String)
        fun disconnected(ssid: String, reason: String)
        fun log(message: String)
    }

    fun setListener(listener: Listener)
    fun scan()
    fun connect(credentials: HotspotCredentials)
    fun disconnect()
    fun close()
}
