package com.example.carwithin.core.session.port

import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.protocol.route.HotspotInfo

/** Detects the instrument's station-mode hotspot without attributing unrelated Wi-Fi networks. */
fun interface HotspotDetector {
    fun current(spec: InstrumentSpec): HotspotInfo?
}
