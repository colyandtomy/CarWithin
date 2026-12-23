package com.example.carwithin.core.platform.hotspot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.Inet4Address

class HotspotGatewayTest {
    private fun inet(text: String) = Inet4Address.getByName(text) as Inet4Address

    @Test
    fun derivesFirstHostOfSubnet() {
        assertEquals("192.168.49.1", HotspotGateway.fromSubnet(inet("192.168.49.23"), 24)?.hostAddress)
        assertEquals("10.0.1.1", HotspotGateway.fromSubnet(inet("10.0.1.200"), 24)?.hostAddress)
        assertEquals("192.168.48.1", HotspotGateway.fromSubnet(inet("192.168.49.23"), 23)?.hostAddress)
    }

    @Test
    fun rejectsInvalidPrefix() {
        assertNull(HotspotGateway.fromSubnet(inet("192.168.49.23"), 0))
        assertNull(HotspotGateway.fromSubnet(inet("192.168.49.23"), 31))
        assertNull(HotspotGateway.fromSubnet(inet("192.168.49.23"), 32))
    }

    @Test
    fun rejectsLocalAlreadyAtGatewayAddress() {
        assertNull(HotspotGateway.fromSubnet(inet("192.168.49.1"), 24))
    }

    @Test
    fun skipsUnspecifiedRouteGatewayAndDerivesSubnetGateway() {
        val local = inet("192.168.49.23")
        val gateway = HotspotGateway.resolve(
            local,
            24,
            defaultRouteGateways = listOf(inet("0.0.0.0")),
            routeGateways = listOf(inet("0.0.0.0")),
        )
        assertEquals("192.168.49.1", gateway?.hostAddress)
    }

    @Test
    fun prefersValidDefaultRouteGatewayOverOtherCandidates() {
        val gateway = HotspotGateway.resolve(
            inet("192.168.49.23"),
            24,
            defaultRouteGateways = listOf(null, inet("0.0.0.0"), inet("192.168.49.1")),
            routeGateways = listOf(inet("192.168.49.254")),
        )
        assertEquals("192.168.49.1", gateway?.hostAddress)
    }

    @Test
    fun usesDhcpServerWhenRoutesHaveNoUsableGateway() {
        val gateway = HotspotGateway.resolve(
            inet("10.0.0.5"),
            24,
            defaultRouteGateways = listOf(inet("0.0.0.0")),
            dhcpServers = listOf(inet("10.0.0.1")),
        )
        assertEquals("10.0.0.1", gateway?.hostAddress)
    }

    @Test
    fun rejectsUnusableGatewayCandidates() {
        val local = inet("192.168.49.23")
        assertEquals(false, HotspotGateway.isValidGateway(null, local))
        assertEquals(false, HotspotGateway.isValidGateway(inet("0.0.0.0"), local))
        assertEquals(false, HotspotGateway.isValidGateway(inet("127.0.0.1"), local))
        assertEquals(false, HotspotGateway.isValidGateway(inet("169.254.1.1"), local))
        assertEquals(false, HotspotGateway.isValidGateway(inet("8.8.8.8"), local))
        assertEquals(false, HotspotGateway.isValidGateway(local, local))
        assertEquals(true, HotspotGateway.isValidGateway(inet("192.168.49.1"), local))
    }
}
