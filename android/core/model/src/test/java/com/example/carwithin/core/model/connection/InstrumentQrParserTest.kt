package com.example.carwithin.core.model.connection

import com.example.carwithin.core.model.instrument.KymcoH150Spec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstrumentQrParserTest {
    private val kymcoUrl = "http://www.carbit.com.cn/down6/652/653/_kymco?modelid=66660523&action=9" +
        "&ssid=DIRECT-go-EASYCONN_5G-827265&pwd=12345678&auth=WPA" +
        "&mac=aa%3Ab5%3A8e%3A82%3A72%3A65&name=EASYCONN_5G-827265&bm=&carbrand=KYMCO&carmode=JY125"

    @Test
    fun parsesRecordedKymcoQrPayload() {
        val credentials = InstrumentQrParser.parse(kymcoUrl)
        assertEquals("DIRECT-go-EASYCONN_5G-827265", credentials?.ssid)
        assertEquals("12345678", credentials?.password)
        assertEquals("WPA", credentials?.auth)
        assertEquals("aa:b5:8e:82:72:65", credentials?.bssid)
        assertEquals("KYMCO", credentials?.brand)
        assertEquals("JY125", credentials?.model)
    }

    @Test
    fun acceptsPayloadWithoutBrandWhenSsidLooksLikeInstrument() {
        val credentials = InstrumentQrParser.parse("ssid=EASYCONN_5G-ABC&pwd=12345678")
        assertEquals("EASYCONN_5G-ABC", credentials?.ssid)
        assertEquals("12345678", credentials?.password)
    }

    @Test
    fun rejectsUnrelatedQrPayloads() {
        assertNull(InstrumentQrParser.parse(""))
        assertNull(InstrumentQrParser.parse("https://example.com/hello"))
        assertNull(InstrumentQrParser.parse("ssid=HomeWiFi&pwd=12345678"))
        assertNull(InstrumentQrParser.parse("ssid=DIRECT-go-SDH-A1B2C3&pwd=12345678&carbrand=OTHER"))
    }

    @Test
    fun decodesPercentEncodedSsidAndIgnoresLiteralPlus() {
        val credentials = InstrumentQrParser.parse(
            "ssid=DIRECT-go-EASYCONN_5G-1%2B2&pwd=12345678&mac=not-a-mac&carbrand=KYMCO"
        )
        assertEquals("DIRECT-go-EASYCONN_5G-1+2", credentials?.ssid)
        assertNull(credentials?.bssid)
    }

    @Test
    fun hotspotPrefixMatchesDirectGoInstrumentSsid() {
        assertTrue(KymcoH150Spec.matches("DIRECT-go-EASYCONN_5G-827265"))
        assertTrue(KymcoH150Spec.matches("direct-go-easyconn_5g-827265"))
        assertFalse(KymcoH150Spec.matches("DIRECT-go-SDH-A1B2C3"))
        assertTrue(KymcoH150Spec.matches("EASYCONN_5G-827265"))
        assertEquals("12345678", KymcoH150Spec.apPassword)
    }
}
