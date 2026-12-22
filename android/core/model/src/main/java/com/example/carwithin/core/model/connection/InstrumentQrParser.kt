package com.example.carwithin.core.model.connection

import java.io.ByteArrayOutputStream

/**
 * Parses a KYMCO instrument Wi-Fi QR code. The QR payload is a Wi-Fi configuration link, e.g.
 * `http://www.carbit.com.cn/down6/652/653/_kymco?ssid=DIRECT-go-EASYCONN_5G-827265&pwd=...&mac=...`.
 */
object InstrumentQrParser {
    private const val EASYCONN_PREFIX = "EASYCONN_5G-"
    private const val DIRECT_PREFIX = "DIRECT-go-"
    private val MAC = Regex("(?:[0-9a-f]{2}:){5}[0-9a-f]{2}")

    fun parse(raw: String): HotspotCredentials? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val query = text.substringAfter('?', text)
        val params = LinkedHashMap<String, String>()
        query.split('&').forEach { pair ->
            if (pair.isEmpty()) return@forEach
            val index = pair.indexOf('=')
            val key = decode(if (index >= 0) pair.substring(0, index) else pair).trim().lowercase()
            val value = decode(if (index >= 0) pair.substring(index + 1) else "").trim()
            if (key.isNotEmpty()) params[key] = value
        }
        val ssid = params["ssid"]?.takeIf { it.isNotBlank() }
            ?: params["name"]?.takeIf { it.isNotBlank() }
            ?: return null
        val password = params["pwd"] ?: params["password"] ?: return null
        val brand = params["carbrand"]?.takeIf { it.isNotBlank() }
        val modelName = params["name"]?.takeIf { it.isNotBlank() }
        if (!isInstrumentQr(ssid, modelName, brand)) return null
        val bssid = params["mac"]?.trim()?.lowercase()?.takeIf { MAC.matches(it) }
        val auth = params["auth"]?.takeIf { it.isNotBlank() }
        return HotspotCredentials(
            ssid = ssid.removeSurrounding("\""),
            password = password.removeSurrounding("\""),
            auth = auth,
            bssid = bssid,
            brand = brand,
            model = params["carmode"]?.takeIf { it.isNotBlank() },
        )
    }

    private fun isInstrumentQr(ssid: String, name: String?, brand: String?): Boolean {
        if (brand != null && brand.equals("KYMCO", ignoreCase = true)) return true
        return looksLikeInstrument(ssid) || (name != null && looksLikeInstrument(name))
    }

    private fun looksLikeInstrument(value: String): Boolean {
        val normalized = value.removeSurrounding("\"").let {
            if (it.startsWith(DIRECT_PREFIX, ignoreCase = true)) it.substring(DIRECT_PREFIX.length) else it
        }
        return normalized.startsWith(EASYCONN_PREFIX, ignoreCase = true)
    }

    /** Percent-decodes without treating '+' as a space, so SSIDs keep literal plus signs. */
    private fun decode(value: String): String {
        if ('%' !in value) return value
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '%' && i + 2 < value.length) {
                val byte = value.substring(i + 1, i + 3).toIntOrNull(16)
                if (byte != null) {
                    out.write(byte)
                    i += 3
                    continue
                }
            }
            val bytes = c.toString().toByteArray(Charsets.UTF_8)
            out.write(bytes, 0, bytes.size)
            i++
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }
}
