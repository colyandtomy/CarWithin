package com.example.carwithin.core.media.audio

import android.media.AudioAttributes
import com.example.carwithin.core.model.host.CarLifeHostCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioRoutePolicyTest {
    @Test
    fun hostPoliciesMatchVerifiedCarLifeBehaviour() {
        val oppo = AudioRoutePolicy.forHost(CarLifeHostCatalog.OPPO)
        assertTrue(oppo.excludeFromCapture)
        assertTrue(oppo.physicalOutputFirst)
        assertEquals(AudioAttributes.USAGE_MEDIA, oppo.mediaUsage)

        val vivo = AudioRoutePolicy.forHost(CarLifeHostCatalog.VIVO_JOVI)
        assertTrue(vivo.excludeFromCapture)
        assertTrue(vivo.physicalOutputFirst)
        assertEquals(AudioAttributes.USAGE_MEDIA, vivo.mediaUsage)

        val xiaomi = AudioRoutePolicy.forHost(CarLifeHostCatalog.XIAOMI)
        assertTrue(xiaomi.excludeFromCapture)
        assertFalse(xiaomi.physicalOutputFirst)
        assertEquals(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, xiaomi.mediaUsage)

        for (host in listOf(CarLifeHostCatalog.BAIDU_CARLIFE, CarLifeHostCatalog.HONOR, null)) {
            val policy = AudioRoutePolicy.forHost(host)
            assertFalse(policy.excludeFromCapture)
            assertFalse(policy.physicalOutputFirst)
            assertEquals(AudioAttributes.USAGE_MEDIA, policy.mediaUsage)
        }
    }
}
