package com.example.carwithin.core.data.settings

import com.example.carwithin.core.data.store.KeyValueStore
import com.example.carwithin.core.session.port.NavigationSettings

class NavigationSettingsRepository(private val store: KeyValueStore) : NavigationSettings {
    override fun fullAmap(): Boolean = store.getBoolean(SettingsKeys.FULL_AMAP, false)
    override fun setFullAmap(enabled: Boolean) = store.putBoolean(SettingsKeys.FULL_AMAP, enabled)
    override fun fullscreenDrawerHintSeen(): Boolean =
        store.getBoolean(SettingsKeys.FULLSCREEN_DRAWER_HINT_SEEN, false)

    override fun markFullscreenDrawerHintSeen() =
        store.putBoolean(SettingsKeys.FULLSCREEN_DRAWER_HINT_SEEN, true)
}
