package com.example.carwithin.core.model.instrument

import com.example.carwithin.core.model.profile.StreamProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 光阳 H150（25 款，实验档）。完全复用 NS150GX（25 款）的 EasyConn/PXC 输出方案：
 * 1600×700、30 FPS、4 Mbps、NS150GX_TCP。实车 P2P 热点名称为 EASYCONN_5G-XXXXXX。
 */
class KymcoH150Test {
    @Test
    fun presetReusesNs150gxOutputProfile() {
        val profile = KymcoH150Spec.profile
        assertEquals("光阳 H150（25 款）", KymcoH150Spec.title)
        assertEquals(1600, profile.width())
        assertEquals(700, profile.height())
        assertEquals(30, profile.fps())
        assertEquals(4000000, profile.bitrate())
        assertEquals(StreamProfile.Transport.NS150GX_TCP, profile.transport())
        assertTrue(profile.easyConn())
        assertTrue(profile.hondaWake())
        assertTrue(KymcoH150Spec.usesNamedAp)
        assertTrue(KymcoH150Spec.supportsAp)
    }

    @Test
    fun matchesKymcoEasyConnHotspotName() {
        assertTrue(KymcoH150Spec.matches("EASYCONN_5G-827265"))
        assertTrue(KymcoH150Spec.matches("easyconn_5g-006789"))
        assertFalse(KymcoH150Spec.matches("DIRECT-go-SDH-A1B2C3"))
        assertFalse(KymcoH150Spec.matches("EASYCONN_2G-827265"))
        assertFalse(KymcoH150Spec.matches(null))
    }

    @Test
    fun guideTextIsSpecificToKymco() {
        assertEquals("P2P 或仪表热点", KymcoH150Spec.connectionMethod)
        assertTrue(KymcoH150Spec.setup.contains("光阳原厂应用"))
        assertTrue(KymcoH150Spec.usage.contains("光阳"))
        assertEquals(listOf(KymcoH150Spec), InstrumentCatalog.entries)
    }
}
