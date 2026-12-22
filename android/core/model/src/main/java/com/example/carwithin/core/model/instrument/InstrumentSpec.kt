package com.example.carwithin.core.model.instrument

import com.example.carwithin.core.model.profile.StreamProfile

/**
 * Declarative instrument specification. Adding a new KYMCO model only requires a new
 * object and an entry in [InstrumentCatalog]; orchestration code stays untouched.
 */
interface InstrumentSpec {
    /** Stable identifier used in preference keys (for example target_name_KYMCO_H150). */
    val id: String
    val title: String
    val profile: StreamProfile
    val connectionMethod: String
    val setup: String
    val usage: String
    val supportsPeer: Boolean get() = true
    val supportsAp: Boolean get() = true
    val usesNamedAp: Boolean get() = false
    val usesManualGateway: Boolean get() = false
    val apGateway: String? get() = null

    /** Factory default password for station-mode hotspots when the user connects manually. */
    val apPassword: String get() = "12345678"

    fun matches(name: String?): Boolean

    fun matchesP2p(name: String?, showAll: Boolean): Boolean =
        supportsPeer && !name.isNullOrBlank() && (showAll || matches(name))

    fun acceptsHotspot(ssid: String?, gateway: String, requested: String?): Boolean =
        supportsAp && (!usesNamedAp || matches(ssid)) && gateway.isNotBlank() &&
            (if (usesManualGateway) !requested.isNullOrBlank() && gateway == requested
            else apGateway == null || gateway == apGateway)
}
