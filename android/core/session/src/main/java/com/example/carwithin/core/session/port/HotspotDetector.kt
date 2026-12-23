package com.example.carwithin.core.session.port

import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.protocol.route.HotspotInfo

/** Detects the instrument's station-mode hotspot without attributing unrelated Wi-Fi networks. */
interface HotspotDetector {
    fun current(spec: InstrumentSpec): HotspotInfo?

    /**
     * Same as [current], but when the system redacts the visible SSID for the network the app
     * just joined, implementations may fall back to [expectedSsid] while validating the bound
     * local-only network.
     */
    fun current(spec: InstrumentSpec, expectedSsid: String?): HotspotInfo? = current(spec)
}
