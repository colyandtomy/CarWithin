package com.example.carwithin.core.model.connection

/** Domain view of a discovered Wi-Fi Direct peer (status is the platform WifiP2pDevice status). */
data class PeerDevice(val name: String, val address: String, val status: Int = 0)
