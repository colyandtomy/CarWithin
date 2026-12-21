package com.example.carwithin

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P2pScanFilterTest {
    @Test
    fun kymcoMatchesEasyConnPrefix() {
        val model = InstrumentModel.KYMCO_H150
        assertTrue(model.matchesP2p("EASYCONN_5G-827265", false))
        assertTrue(model.matchesP2p("easyconn_5g-006789", false))
        assertFalse(model.matchesP2p("DIRECT-go-SDH-A1B2C3", false))
        assertFalse(model.matchesP2p("EASYCONN_2G-827265", false))
        assertFalse(model.matchesP2p(null, true))
        assertFalse(model.matchesP2p(" ", true))
    }

    @Test
    fun showAllAllowsUnrecognizedNamesForManualSelection() {
        val model = InstrumentModel.KYMCO_H150
        assertFalse(ProjectionState().showAllP2pDevices)
        assertFalse(model.matchesP2p("OtherPeer", false))
        assertTrue(model.matchesP2p("OtherPeer", true))
        assertFalse(model.matchesP2p(" ", true))
    }
}
