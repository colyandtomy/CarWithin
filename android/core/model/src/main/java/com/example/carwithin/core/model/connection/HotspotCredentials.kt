package com.example.carwithin.core.model.connection

/** Wi-Fi credentials decoded from the instrument's connection QR code. */
data class HotspotCredentials(
    val ssid: String,
    val password: String,
    val auth: String? = null,
    val bssid: String? = null,
    val brand: String? = null,
    val model: String? = null,
)
