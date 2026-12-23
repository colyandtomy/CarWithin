package com.example.carwithin.core.platform.hotspot

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.connection.hotspotIdentity
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.protocol.route.HotspotInfo
import com.example.carwithin.core.protocol.route.InstrumentRoute
import com.example.carwithin.core.session.port.HotspotDetector
import java.net.Inet4Address

/** Station-mode Wi-Fi detection migrated from the verified InstrumentHotspot implementation. */
class AndroidHotspotDetector(private val context: Context) : HotspotDetector {
    override fun current(spec: InstrumentSpec): HotspotInfo? = current(spec, null)

    @Suppress("DEPRECATION")
    override fun current(spec: InstrumentSpec, expectedSsid: String?): HotspotInfo? {
        if (!spec.supportsAp) return null
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val bound = runCatching { cm.boundNetworkForProcess }.getOrNull()
        val networks = LinkedHashSet<Network>()
        // Some OEM builds omit local-only request networks from getAllNetworks(); include the
        // bound/active network explicitly so the freshly joined instrument hotspot is inspected.
        bound?.let(networks::add)
        runCatching { cm.activeNetwork }.getOrNull()?.let(networks::add)
        runCatching { cm.allNetworks }.getOrNull()?.forEach(networks::add)

        val candidates = networks.mapNotNull { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@mapNotNull null
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_WIFI_P2P)
            ) return@mapNotNull null
            val link = cm.getLinkProperties(network) ?: return@mapNotNull null
            val iface = link.interfaceName ?: return@mapNotNull null
            if (iface.contains("p2p", ignoreCase = true)) return@mapNotNull null
            Candidate(network, caps, link)
        }
        if (candidates.isEmpty()) {
            Log.d(TAG, "no Wi-Fi candidate networks (bound=$bound, expectedSsid=$expectedSsid)")
            return null
        }
        // WifiNetworkSpecifier may keep an existing station connection alongside the requested
        // hotspot, so multiple Wi-Fi networks can coexist. Prefer the process-bound network.
        val ordered = candidates.sortedByDescending { it.network == bound }
        for (candidate in ordered) {
            val hotspot = resolve(candidate, spec, expectedSsid, bound = candidate.network == bound)
            if (hotspot != null) {
                Log.d(
                    TAG,
                    "hotspot=${hotspot.ssid} gateway=${hotspot.gateway} iface=${candidate.link.interfaceName}",
                )
                return hotspot
            }
        }
        Log.d(
            TAG,
            "no instrument hotspot among ${candidates.size} Wi-Fi network(s), " +
                "bound=$bound, expectedSsid=$expectedSsid",
        )
        return null
    }

    @Suppress("DEPRECATION")
    private fun resolve(
        candidate: Candidate,
        spec: InstrumentSpec,
        expectedSsid: String?,
        bound: Boolean,
    ): HotspotInfo? {
        val (network, caps, link) = candidate
        val linkAddress = link.linkAddresses.firstOrNull { it.address is Inet4Address } ?: run {
            Log.d(TAG, "network=${candidate.network} has no IPv4 link address")
            return null
        }
        val local = linkAddress.address as Inet4Address
        if (!local.isSiteLocalAddress) {
            Log.d(TAG, "network=${candidate.network} local=$local is not site-local")
            return null
        }
        val routes = link.routes
        val defaultRouteGateways = routes.filter { it.isDefaultRoute }
            .map { it.gateway as? Inet4Address }
        val routeGateways = routes.filterNot { it.isDefaultRoute }
            .map { it.gateway as? Inet4Address }
        val gateway = HotspotGateway.resolve(
            local,
            linkAddress.prefixLength,
            defaultRouteGateways,
            routeGateways,
            emptyList(),
        )
        if (gateway == null || !gateway.isSiteLocalAddress || gateway == local) {
            Log.d(TAG, "network=${candidate.network} no gateway (local=$local, routes=$routes)")
            return null
        }
        val info = if (Build.VERSION.SDK_INT >= 29) caps.transportInfo as? WifiInfo else null
        val global = runCatching {
            context.applicationContext.getSystemService(WifiManager::class.java)?.connectionInfo
        }.getOrNull()?.takeIf { matchesLocalAddress(it, local) }
        val visible = listOfNotNull(info, global)
            .firstOrNull { !it.ssid.isNullOrBlank() && it.ssid != UNKNOWN_SSID }
        val visibleSsid = visible?.ssid
            ?.removeSurrounding("\"")
            ?.takeUnless { it == UNKNOWN_SSID || it.isBlank() }
        val trustedExpected = expectedSsid
            ?.trim()
            ?.removeSurrounding("\"")
            ?.takeIf { it.isNotBlank() }
        // Only trust the known SSID for the network we actually joined (bound by the process or
        // a local-only request network without INTERNET capability), never for an unrelated
        // home/office network.
        val canUseExpected = bound || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val ssid = visibleSsid ?: trustedExpected?.takeIf { canUseExpected }
        val bssid = visible?.bssid
            ?.takeUnless { it.isBlank() || it == REDACTED_BSSID }
            ?: info?.bssid?.takeUnless { it.isBlank() || it == REDACTED_BSSID }
        val address = gateway.hostAddress ?: return null
        // Do not report an unrelated station network (home/office Wi-Fi) as the instrument hotspot.
        if (!spec.acceptsHotspot(ssid, address, address)) {
            Log.d(
                TAG,
                "network=${candidate.network} rejected: ssid=$ssid gateway=$address local=$local " +
                    "visibleSsid=$visibleSsid expected=$trustedExpected bound=$bound",
            )
            return null
        }
        val identityValid = hotspotIdentity(ssid, bssid, address) != null
        val peer = if (identityValid) {
            runCatching { PeerTarget(ssid!!, bssid!!) }.getOrNull()
        } else null
        val route = InstrumentRoute(peer, link.interfaceName, local, gateway, network)
        return HotspotInfo(route, ssid, bssid, address)
    }

    /** WifiInfo.ipAddress byte order differs across Android versions/OEMs; accept either. */
    private fun matchesLocalAddress(wifiInfo: WifiInfo, local: Inet4Address): Boolean {
        val ip = wifiInfo.ipAddress
        if (ip == 0) return false
        val octets = local.address.map { it.toInt() and 255 }
        val littleEndian = octets.indices.all { index ->
            ((ip ushr (index * 8)) and 255) == octets[index]
        }
        val bigEndian = octets.indices.all { index ->
            ((ip ushr ((3 - index) * 8)) and 255) == octets[index]
        }
        return littleEndian || bigEndian
    }

    private data class Candidate(
        val network: Network,
        val caps: NetworkCapabilities,
        val link: LinkProperties,
    )

    private companion object {
        const val UNKNOWN_SSID = "<unknown ssid>"
        const val REDACTED_BSSID = "02:00:00:00:00:00"
        const val TAG = "CarWithinHotspot"
    }
}
