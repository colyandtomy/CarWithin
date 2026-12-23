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
}
