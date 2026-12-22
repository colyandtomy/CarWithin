package com.example.carwithin.core.data.identity

import com.example.carwithin.core.data.settings.SettingsKeys
import com.example.carwithin.core.data.store.KeyValueStore
import com.example.carwithin.core.protocol.easyconn.InstrumentIdentityStore

/** Keeps the original "zeeho_identity_2048" preference file and keys for upgrade compatibility. */
class InstrumentIdentityRepository(private val store: KeyValueStore) : InstrumentIdentityStore {
    override fun loadPublic(): String? = store.getString(SettingsKeys.IDENTITY_PUBLIC)
    override fun loadPrivate(): String? = store.getString(SettingsKeys.IDENTITY_PRIVATE)
    override fun loadPhoneId(): String? = store.getString(SettingsKeys.IDENTITY_PHONE_ID)

    override fun save(publicKey: String, privateKey: String, phoneId: String): Boolean =
        store.commit(
            mapOf(
                SettingsKeys.IDENTITY_PUBLIC to publicKey,
                SettingsKeys.IDENTITY_PRIVATE to privateKey,
                SettingsKeys.IDENTITY_PHONE_ID to phoneId,
            )
        )
}
