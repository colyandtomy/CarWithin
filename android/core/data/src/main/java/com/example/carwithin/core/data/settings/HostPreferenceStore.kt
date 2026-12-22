package com.example.carwithin.core.data.settings

import com.example.carwithin.core.data.store.KeyValueStore
import com.example.carwithin.core.session.port.HostPreferences

class HostPreferenceStore(private val store: KeyValueStore) : HostPreferences {
    override fun preferredHostName(): String? = store.getString(SettingsKeys.CARLIFE_HOST)
    override fun setPreferredHostName(name: String?) = store.putString(SettingsKeys.CARLIFE_HOST, name)
}
