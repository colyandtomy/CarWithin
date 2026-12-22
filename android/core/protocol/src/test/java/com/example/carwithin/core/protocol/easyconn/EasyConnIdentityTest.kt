package com.example.carwithin.core.protocol.easyconn

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher

class EasyConnIdentityTest {
    private class MemoryStore : InstrumentIdentityStore {
        val values = mutableMapOf<String, String>()
        override fun loadPublic(): String? = values["public"]
        override fun loadPrivate(): String? = values["private"]
        override fun loadPhoneId(): String? = values["phone_id"]
        override fun save(publicKey: String, privateKey: String, phoneId: String): Boolean {
            values["public"] = publicKey
            values["private"] = privateKey
            values["phone_id"] = phoneId
            return true
        }
    }

    @Test
    fun loadGeneratesRsa2048IdentityWithPhoneIdAndPersistsIt() {
        val store = MemoryStore()
        val first = EasyConnIdentity(store)
        first.load()
        assertEquals("RSA", first.keys.public.algorithm)
        assertEquals(2048, (first.keys.public as java.security.interfaces.RSAPublicKey).modulus.bitLength())
        assertTrue(store.values.containsKey("public"))
        assertTrue(store.values.containsKey("private"))
        assertTrue(store.values.containsKey("phone_id"))

        val second = EasyConnIdentity(store)
        second.load()
        assertEquals(first.phoneId, second.phoneId)
        assertTrue(first.keys.public.encoded.contentEquals(second.keys.public.encoded))
        assertTrue(first.keys.private.encoded.contentEquals(second.keys.private.encoded))
    }

    @Test
    fun replyContainsLegacyFieldsAndSignatureVerifiesWithPublicKey() {
        val store = MemoryStore()
        val identity = EasyConnIdentity(store)
        identity.load()
        val descriptor = DeviceDescriptor("Google", "Pixel 8", "14", "com.xmz28.carwithin", 12)
        val reply = JSONObject(identity.buildReply("HUID-42", descriptor, "com.sundirohonda.app"))

        assertEquals("1.0.2", reply.getString("pxcVersion"))
        assertEquals(identity.phoneId, reply.getString("phoneUUID"))
        assertEquals("Google", reply.getString("phoneBrand"))
        assertEquals("Pixel 8", reply.getString("phoneModel"))
        assertEquals("Android", reply.getString("phoneOs"))
        assertEquals("14", reply.getString("phoneOsVersion"))
        assertEquals("com.sundirohonda.app", reply.getString("package"))
        assertEquals(12, reply.getInt("versionCode"))
        assertEquals(0, reply.getInt("token"))
        assertEquals("CarWithin", reply.getString("bluetoothName"))
        assertTrue(reply.getBoolean("supportH264IFrame"))
        assertEquals(0, reply.getInt("supportFunction"))
        assertEquals("carwithin", reply.getString("appVersionFingerPrint"))

        val publicKey = KeyFactory.getInstance("RSA")
            .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(reply.getString("pubkey"))))
        val rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        rsa.init(Cipher.DECRYPT_MODE, publicKey)
        val decrypted = rsa.doFinal(Base64.getDecoder().decode(reply.getString("encryptedHUID")))
        assertEquals("HUID-42", String(decrypted, Charsets.UTF_8))
    }
}
