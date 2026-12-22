package com.example.carwithin.core.protocol.easyconn

/** Persistence contract for the phone's EasyConn identity (file/keys preserved for upgrades). */
interface InstrumentIdentityStore {
    fun loadPublic(): String?
    fun loadPrivate(): String?
    fun loadPhoneId(): String?
    fun save(publicKey: String, privateKey: String, phoneId: String): Boolean
}
