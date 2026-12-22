package com.example.carwithin.core.data.settings

import com.example.carwithin.core.data.store.KeyValueStore
import com.example.carwithin.core.model.profile.ProjectionDefaults
import com.example.carwithin.core.session.port.NavigationSettings

class NavigationSettingsRepository(private val store: KeyValueStore) : NavigationSettings {
    override fun fullAmap(): Boolean = store.getBoolean(SettingsKeys.FULL_AMAP, false)
    override fun setFullAmap(enabled: Boolean) = store.putBoolean(SettingsKeys.FULL_AMAP, enabled)
    override fun fullscreenDrawerHintSeen(): Boolean =
        store.getBoolean(SettingsKeys.FULLSCREEN_DRAWER_HINT_SEEN, false)

    override fun markFullscreenDrawerHintSeen() =
        store.putBoolean(SettingsKeys.FULLSCREEN_DRAWER_HINT_SEEN, true)

    override fun userName(): String =
        store.getString(SettingsKeys.USER_NAME)?.takeIf { it.isNotBlank() }
            ?: ProjectionDefaults.DEFAULT_USER_NAME

    override fun setUserName(name: String) {
        val normalized = name.trim().take(20)
        if (normalized.isEmpty()) store.putString(SettingsKeys.USER_NAME, null)
        else store.putString(SettingsKeys.USER_NAME, normalized)
    }

    override fun onboardingSeen(): Boolean = store.getBoolean(SettingsKeys.ONBOARDING_SEEN, false)

    override fun markOnboardingSeen() = store.putBoolean(SettingsKeys.ONBOARDING_SEEN, true)

    override fun resetOnboarding() = store.putBoolean(SettingsKeys.ONBOARDING_SEEN, false)
}
