package com.example.carwithin

import com.example.carwithin.InstrumentModel.KYMCO_H150
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionGuideTest {
    @Test fun onlyTheKymcoPresetRemains() {
        assertEquals(listOf(KYMCO_H150), InstrumentModel.entries)
        assertTrue(KYMCO_H150.isInstrument)
        assertTrue(KYMCO_H150.supportsPeer && KYMCO_H150.supportsAp)
        assertFalse(KYMCO_H150.p2pOnly)
        assertTrue(KYMCO_H150.usesNamedAp)
        assertTrue(KYMCO_H150.usage.contains("光阳"))
    }

    @Test fun kymcoAcceptsOnlyItsNamedHotspotOnAnyGateway() {
        assertTrue(KYMCO_H150.acceptsHotspot("EASYCONN_5G-827265", "192.168.1.1", null))
        assertTrue(KYMCO_H150.acceptsHotspot("easyconn_5g-006789", "10.0.0.1", ""))
        assertFalse(KYMCO_H150.acceptsHotspot("home", "192.168.1.1", null))
        assertFalse(KYMCO_H150.acceptsHotspot(null, "192.168.1.1", null))
        assertFalse(KYMCO_H150.acceptsHotspot("EASYCONN_5G-827265", "", null))
    }

    @Test fun groupOwnerRequiresExactNameAndRealAddress() {
        val name = "DIRECT-9c4hIpQe5"
        val owner = Target(name, "12:34:56:78:90:ab")
        assertTrue(owner.matchesOwner(name, null, owner.mac()))
        assertFalse(owner.matchesOwner(name, null, "12:34:56:78:90:ac"))
        assertFalse(owner.matchesOwner(name.dropLast(1), null, owner.mac()))
        for (address in listOf("02:00:00:00:00:00", "00:00:00:00:00:00", "FF:FF:FF:FF:FF:FF")) {
            assertTrue(runCatching { Target(name, address) }.isFailure)
        }
    }

    @Test fun maskedIdentifiersAreNeverUsableForAutoConnect() {
        val mac = "12:34:56:78:90:ab"
        assertNull(hotspotIdentity(null, mac, "192.168.1.1"))
        assertNull(hotspotIdentity("<unknown ssid>", mac, "192.168.1.1"))
        assertNull(hotspotIdentity("example", "02:00:00:00:00:00", "192.168.1.1"))
        val id = hotspotIdentity("example", mac, "192.168.1.1")
        assertNotNull(id)
        assertNotEquals(id, hotspotIdentity("example", "12:34:56:78:90:ac", "192.168.1.1"))
        assertNotEquals(id, hotspotIdentity("example-2", mac, "192.168.1.1"))
        assertNotEquals(id, hotspotIdentity("example", mac, "192.168.0.1"))
    }
}
