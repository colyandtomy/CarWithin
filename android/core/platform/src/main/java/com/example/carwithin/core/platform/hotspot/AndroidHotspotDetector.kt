package com.example.carwithin.core.platform.hotspot

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.connection.hotspotIdentity
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.protocol.route.HotspotInfo
import com.example.carwithin.core.protocol.route.InstrumentRoute
import com.example.carwithin.core.session.port.HotspotDetector
import java.net.Inet4Address

/** Station-mode Wi-Fi detection migrated from the verified InstrumentHotspot implementation. */
class AndroidHotspotDetector(private val context: Context) : HotspotDetector {
    @Suppress("DEPRECATION")
    override fun current(spec: InstrumentSpec): HotspotInfo? {
        if (!spec.supportsAp) return null
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val wifi = cm.allNetworks.mapNotNull { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@mapNotNull null
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_WIFI_P2P)
            ) return@mapNotNull null
            val link = cm.getLinkProperties(network) ?: return@mapNotNull null
            val iface = link.interfaceName ?: return@mapNotNull null
            if (iface.contains("p2p", ignoreCase = true)) return@mapNotNull null
            Triple(network, caps, link)
        }
        // A global WifiInfo cannot identify one of several simultaneous station networks.
        val (network, caps, link) = wifi.singleOrNull() ?: return null
        val gateway = link.routes.firstNotNullOfOrNull {
            if (it.isDefaultRoute) it.gateway as? Inet4Address else null
        } ?: return null
        val local = link.linkAddresses.firstNotNullOfOrNull { it.address as? Inet4Address } ?: return null
        if (!gateway.isSiteLocalAddress || !local.isSiteLocalAddress || gateway == local) return null
        val info = if (Build.VERSION.SDK_INT >= 29) caps.transportInfo as? WifiInfo else null
        val visible = if (info?.ssid != null && info.ssid != UNKNOWN_SSID) info else
            runCatching { context.applicationContext.getSystemService(WifiManager::class.java)?.connectionInfo }
                .getOrNull()
                ?.takeIf { wifiInfo ->
                    // Do not attribute a different station's connectionInfo to this Network.
                    local.address.withIndex().all { (index, byte) ->
                        ((wifiInfo.ipAddress ushr (index * 8)) and 255) == (byte.toInt() and 255)
                    }
                }
        val ssid = visible?.ssid?.removeSurrounding("\"")?.takeUnless { it == UNKNOWN_SSID || it.isBlank() }
        val bssid = visible?.bssid
        val address = gateway.hostAddress ?: return null
        // Do not report an unrelated station network (home/office Wi-Fi) as the instrument hotspot.
        if (!spec.acceptsHotspot(ssid, address, address)) return null
        val identityValid = hotspotIdentity(ssid, bssid, address) != null
        val peer = if (identityValid) {
            runCatching { PeerTarget(ssid!!, bssid!!) }.getOrNull()
        } else null
        val route = InstrumentRoute(peer, link.interfaceName, local, gateway, network)
        return HotspotInfo(route, ssid, bssid, address)
    }

    private companion object {
        const val UNKNOWN_SSID = "<unknown ssid>"
    }
}
