package com.example.carwithin.core.platform.hotspot

import java.net.Inet4Address
import java.net.InetAddress

/** Gateway helpers for station-mode Wi-Fi networks, including local-only requestNetwork links. */
internal object HotspotGateway {
    /**
     * Pick the instrument gateway from candidate addresses (default route, other route gateways,
     * DHCP servers) and fall back to deriving the conventional first host of the phone's subnet.
     *
     * Connected routes commonly report a `0.0.0.0` gateway; those must be skipped instead of
     * being treated as the gateway, otherwise local-only networks created by WifiNetworkSpecifier
     * never reach the subnet fallback and are rejected as "no gateway".
     */
    fun resolve(
        local: Inet4Address,
        prefixLength: Int,
        defaultRouteGateways: List<Inet4Address?> = emptyList(),
        routeGateways: List<Inet4Address?> = emptyList(),
        dhcpServers: List<Inet4Address?> = emptyList(),
    ): Inet4Address? {
        val candidates = defaultRouteGateways + routeGateways + dhcpServers
        candidates.firstOrNull { isValidGateway(it, local) }?.let { return it }
        return fromSubnet(local, prefixLength)?.takeIf { it.isSiteLocalAddress && it != local }
    }

    fun isValidGateway(candidate: Inet4Address?, local: Inet4Address): Boolean {
        if (candidate == null || candidate == local) return false
        if (candidate.isAnyLocalAddress || candidate.isLoopbackAddress ||
            candidate.isLinkLocalAddress || candidate.isMulticastAddress
        ) return false
        return candidate.isSiteLocalAddress
    }

    /**
     * Derive the conventional gateway (first usable host in the subnet) from the phone's local
     * address. Used when the link has no route carrying an explicit gateway (for example a
     * local-only network created by WifiNetworkSpecifier without INTERNET capability).
     */
    fun fromSubnet(local: Inet4Address, prefixLength: Int): Inet4Address? {
        if (prefixLength !in 1..30) return null
        val localValue = toInt(local)
        val mask = (-1 shl (32 - prefixLength))
        val gatewayValue = (localValue and mask) + 1
        if (gatewayValue == localValue) return null
        return toInet4(gatewayValue)
    }

    private fun toInt(address: Inet4Address): Int {
        val bytes = address.address
        return ((bytes[0].toInt() and 0xff) shl 24) or
            ((bytes[1].toInt() and 0xff) shl 16) or
            ((bytes[2].toInt() and 0xff) shl 8) or
            (bytes[3].toInt() and 0xff)
    }

    private fun toInet4(value: Int): Inet4Address = InetAddress.getByAddress(
        byteArrayOf(
            (value ushr 24).toByte(),
            (value ushr 16).toByte(),
            (value ushr 8).toByte(),
            value.toByte(),
        )
    ) as Inet4Address
}
