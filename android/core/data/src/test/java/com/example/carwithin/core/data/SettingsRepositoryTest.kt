package com.example.carwithin.core.data

import com.example.carwithin.core.data.identity.InstrumentIdentityRepository
import com.example.carwithin.core.data.settings.HostPreferenceStore
import com.example.carwithin.core.data.settings.NavigationSettingsRepository
import com.example.carwithin.core.data.settings.ProjectionSettingsRepository
import com.example.carwithin.core.data.settings.SettingsKeys
import com.example.carwithin.core.data.store.KeyValueStore
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.instrument.KymcoH150Spec
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.model.profile.OutputDisplayArea
import com.example.carwithin.core.model.profile.ProjectionDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {
    private class MemoryStore(initial: Map<String, Any> = emptyMap()) : KeyValueStore {
        val values = initial.toMutableMap()
        var lastCommit: Map<String, String>? = null

        override fun getString(key: String): String? = values[key] as String?
        override fun getInt(key: String, defaultValue: Int): Int = values[key] as? Int ?: defaultValue
        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            values[key] as? Boolean ?: defaultValue

        override fun putString(key: String, value: String?) {
            if (value == null) values.remove(key) else values[key] = value
        }

        override fun putInt(key: String, value: Int) {
            values[key] = value
        }

        override fun putBoolean(key: String, value: Boolean) {
            values[key] = value
        }

        override fun commit(values: Map<String, String>): Boolean {
            lastCommit = values
            this.values.putAll(values)
            return true
        }
    }

    @Test
    fun legacySettingsKeysStayUnchanged() {
        assertEquals("projection", SettingsKeys.FILE_PROJECTION)
        assertEquals("android_navigation", SettingsKeys.FILE_NAVIGATION)
        assertEquals("MainActivity", SettingsKeys.FILE_HOST_PREFERENCES)
        assertEquals("zeeho_identity_2048", SettingsKeys.FILE_IDENTITY)
        assertEquals("fps", SettingsKeys.FPS)
        assertEquals("carlife_resolution_mode", SettingsKeys.RESOLUTION_MODE)
        assertEquals("show_all_p2p_devices", SettingsKeys.SHOW_ALL_P2P_DEVICES)
        assertEquals("vehicle_label", SettingsKeys.VEHICLE_LABEL)
        assertEquals("fullscreen_drawer_hint_seen_v2", SettingsKeys.FULLSCREEN_DRAWER_HINT_SEEN)
        assertEquals("carlife_host", SettingsKeys.CARLIFE_HOST)
        assertEquals("target_name_KYMCO_H150", SettingsKeys.targetName("KYMCO_H150"))
        assertEquals("target_mac_KYMCO_H150", SettingsKeys.targetMac("KYMCO_H150"))
        assertEquals("hotspot_KYMCO_H150", SettingsKeys.hotspot("KYMCO_H150"))
        assertEquals("hotspot_password_KYMCO_H150", SettingsKeys.hotspotPassword("KYMCO_H150"))
        assertEquals("gateway_KYMCO_H150", SettingsKeys.gateway("KYMCO_H150"))
        assertEquals("output_area_KYMCO_H150", SettingsKeys.outputArea("KYMCO_H150"))
    }

    @Test
    fun projectionSettingsUseLegacyDefaultsAndFallbacks() {
        val store = MemoryStore()
        val settings = ProjectionSettingsRepository(store)
        assertEquals(ProjectionDefaults.DEFAULT_FPS, settings.fps())
        assertEquals(CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL, settings.resolutionMode())
        assertFalse(settings.showAllP2pDevices())
        assertEquals("", settings.vehicleLabel())
        assertNull(settings.targetFor(KymcoH150Spec))
        assertNull(settings.rememberedHotspot(KymcoH150Spec))
        assertNull(settings.gateway(KymcoH150Spec))
        assertEquals(OutputDisplayArea(), settings.displayArea(KymcoH150Spec))

        val corrupted = MemoryStore(mapOf(
            SettingsKeys.FPS to 45,
            SettingsKeys.RESOLUTION_MODE to "NOT_A_MODE",
            SettingsKeys.targetName(KymcoH150Spec.id) to "KYMCO",
            SettingsKeys.targetMac(KymcoH150Spec.id) to "not-a-mac",
            SettingsKeys.outputArea(KymcoH150Spec.id) to "12,34,56,78",
        ))
        val fallback = ProjectionSettingsRepository(corrupted)
        assertEquals(ProjectionDefaults.DEFAULT_FPS, fallback.fps())
        assertEquals(CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL, fallback.resolutionMode())
        assertNull(fallback.targetFor(KymcoH150Spec))
        // Stored margins are clamped to the profile canvas.
        val area = fallback.displayArea(KymcoH150Spec)
        assertTrue(area.left >= 0 && area.right >= 0 && area.top >= 0 && area.bottom >= 0)
        assertTrue(area.left + area.right + OutputDisplayArea.MIN_SIZE <= KymcoH150Spec.profile.width())
        assertTrue(area.top + area.bottom + OutputDisplayArea.MIN_SIZE <= KymcoH150Spec.profile.height())
    }

    @Test
    fun projectionSettingsRoundTripThroughLegacyKeys() {
        val store = MemoryStore()
        val settings = ProjectionSettingsRepository(store)
        settings.setFps(30)
        settings.setResolutionMode(CarLifeResolutionMode.HD_1080)
        settings.setShowAllP2pDevices(true)
        val rawLabel = "  我的光阳 H150  " + "x".repeat(50)
        settings.setVehicleLabel(rawLabel)
        val target = PeerTarget("KYMCO-H150", "AA:BB:CC:DD:EE:FF")
        settings.rememberTarget(KymcoH150Spec, target)
        settings.rememberHotspot(KymcoH150Spec, "EASYCONN_5G-1234/AA:BB:CC:DD:EE:FF/192.168.1.1")
        settings.rememberHotspotPassword(KymcoH150Spec, "12345678")
        settings.setGateway(KymcoH150Spec, "192.168.1.1")
        settings.setDisplayArea(KymcoH150Spec, OutputDisplayArea(8, 16, 24, 32))

        assertEquals(30, store.values["fps"])
        assertEquals("HD_1080", store.values["carlife_resolution_mode"])
        assertEquals(true, store.values["show_all_p2p_devices"])
        assertEquals(rawLabel.trim().take(40), settings.vehicleLabel())
        assertEquals(40, settings.vehicleLabel().length)
        assertEquals("KYMCO-H150", store.values["target_name_KYMCO_H150"])
        assertEquals("aa:bb:cc:dd:ee:ff", store.values["target_mac_KYMCO_H150"])
        assertEquals("EASYCONN_5G-1234/AA:BB:CC:DD:EE:FF/192.168.1.1", store.values["hotspot_KYMCO_H150"])
        assertEquals("12345678", store.values["hotspot_password_KYMCO_H150"])
        assertEquals("192.168.1.1", store.values["gateway_KYMCO_H150"])
        assertEquals("8,16,24,32", store.values["output_area_KYMCO_H150"])

        assertEquals(30, settings.fps())
        assertEquals(CarLifeResolutionMode.HD_1080, settings.resolutionMode())
        assertTrue(settings.showAllP2pDevices())
        assertEquals(target, settings.targetFor(KymcoH150Spec))
        assertEquals(OutputDisplayArea(8, 16, 24, 32), settings.displayArea(KymcoH150Spec))

        settings.forgetTarget(KymcoH150Spec)
        settings.forgetHotspot(KymcoH150Spec)
        assertEquals(null, settings.targetFor(KymcoH150Spec))
        assertEquals(null, settings.rememberedHotspot(KymcoH150Spec))
        assertEquals(null, settings.rememberedHotspotPassword(KymcoH150Spec))
        assertEquals(null, store.values["target_name_KYMCO_H150"])
        assertEquals(null, store.values["target_mac_KYMCO_H150"])
        assertEquals(null, store.values["hotspot_KYMCO_H150"])
        assertEquals(null, store.values["hotspot_password_KYMCO_H150"])
    }

    @Test
    fun navigationAndHostPreferencesUseLegacyKeys() {
        val store = MemoryStore()
        val navigation = NavigationSettingsRepository(store)
        assertFalse(navigation.fullAmap())
        assertFalse(navigation.fullscreenDrawerHintSeen())
        navigation.setFullAmap(true)
        navigation.markFullscreenDrawerHintSeen()
        assertEquals(true, store.values["full_amap"])
        assertEquals(true, store.values["fullscreen_drawer_hint_seen_v2"])
        assertTrue(navigation.fullAmap())
        assertTrue(navigation.fullscreenDrawerHintSeen())

        val hosts = HostPreferenceStore(store)
        assertNull(hosts.preferredHostName())
        hosts.setPreferredHostName("OPPO")
        assertEquals("OPPO", store.values["carlife_host"])
        assertEquals("OPPO", hosts.preferredHostName())
        hosts.setPreferredHostName(null)
        assertNull(hosts.preferredHostName())

        assertEquals("骑士", navigation.userName())
        assertFalse(navigation.onboardingSeen())
        navigation.setUserName("  小路  ")
        navigation.markOnboardingSeen()
        assertEquals("小路", store.values["user_name"])
        assertEquals("小路", navigation.userName())
        assertTrue(navigation.onboardingSeen())
        navigation.setUserName("   ")
        assertEquals("骑士", navigation.userName())
        navigation.resetOnboarding()
        assertFalse(store.values["onboarding_seen"] as Boolean)
    }

    @Test
    fun identityRepositoryCommitsAllThreeKeysTogether() {
        val store = MemoryStore()
        val repository = InstrumentIdentityRepository(store)
        assertNull(repository.loadPublic())
        assertNull(repository.loadPrivate())
        assertNull(repository.loadPhoneId())

        assertTrue(repository.save("pub", "priv", "phone"))
        assertEquals(mapOf("public" to "pub", "private" to "priv", "phone_id" to "phone"), store.lastCommit)
        assertEquals("pub", repository.loadPublic())
        assertEquals("priv", repository.loadPrivate())
        assertEquals("phone", repository.loadPhoneId())
    }
}
