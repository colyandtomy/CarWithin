package com.example.carwithin.core.model.instrument

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P2pScanFilterTest {
    @Test
    fun kymcoMatchesEasyConnPrefix() {
        val spec = KymcoH150Spec
        assertTrue(spec.matchesP2p("EASYCONN_5G-827265", false))
        assertTrue(spec.matchesP2p("easyconn_5g-006789", false))
        assertFalse(spec.matchesP2p("DIRECT-go-SDH-A1B2C3", false))
        assertFalse(spec.matchesP2p("EASYCONN_2G-827265", false))
        assertFalse(spec.matchesP2p(null, true))
        assertFalse(spec.matchesP2p(" ", true))
    }

    @Test
    fun showAllAllowsUnrecognizedNamesForManualSelection() {
        val spec = KymcoH150Spec
        assertFalse(spec.matchesP2p("OtherPeer", false))
        assertTrue(spec.matchesP2p("OtherPeer", true))
        assertFalse(spec.matchesP2p(" ", true))
    }
}
