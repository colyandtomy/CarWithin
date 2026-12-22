package com.example.carwithin.core.protocol.easyconn

import org.json.JSONObject
import java.io.IOException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher

/**
 * RSA-2048 phone identity for KYMCO EasyConn. Keeps the original preference keys and Base64
 * (NO_WRAP) storage format so an existing installation keeps the same phone identity.
 */
class EasyConnIdentity(private val store: InstrumentIdentityStore) {
    lateinit var keys: KeyPair
        private set
    var phoneId: String = ""
        private set

    fun load() {
        synchronized(EasyConnIdentity::class.java) {
            val encoder = Base64.getEncoder()
            val decoder = Base64.getDecoder()
            val pub = store.loadPublic()
            val priv = store.loadPrivate()
            if (pub != null && priv != null) {
                val factory = KeyFactory.getInstance("RSA")
                keys = KeyPair(
                    factory.generatePublic(X509EncodedKeySpec(decoder.decode(pub))),
                    factory.generatePrivate(PKCS8EncodedKeySpec(decoder.decode(priv))),
                )
            } else {
                val generator = KeyPairGenerator.getInstance("RSA")
                generator.initialize(2048)
                keys = generator.generateKeyPair()
            }
            phoneId = store.loadPhoneId() ?: UUID.randomUUID().toString()
            val saved = store.save(
                encoder.encodeToString(keys.public.encoded),
                encoder.encodeToString(keys.private.encoded),
                phoneId,
            )
            if (!saved) throw IOException("无法保存本机仪表身份")
        }
    }

    fun sign(identity: String): String {
        val rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        rsa.init(Cipher.ENCRYPT_MODE, keys.private)
        return Base64.getEncoder().encodeToString(rsa.doFinal(identity.toByteArray(Charsets.UTF_8)))
    }

    fun buildReply(identity: String, descriptor: DeviceDescriptor, wakePackage: String): String {
        val encodedPublic = Base64.getEncoder().encodeToString(keys.public.encoded)
        return JSONObject()
            .put("pxcVersion", "1.0.2")
            .put("phoneUUID", phoneId)
            .put("phoneBrand", descriptor.brand)
            .put("phoneModel", descriptor.model)
            .put("phoneOs", "Android")
            .put("phoneOsVersion", descriptor.osVersion)
            .put("package", wakePackage)
            .put("versionCode", descriptor.versionCode)
            .put("token", 0)
            .put("pubkey", encodedPublic)
            .put("encryptedHUID", sign(identity))
            .put("bluetoothName", "CarWithin")
            .put("supportH264IFrame", true)
            .put("supportFunction", 0)
            .put("appVersionFingerPrint", "carwithin")
            .toString()
    }
}
