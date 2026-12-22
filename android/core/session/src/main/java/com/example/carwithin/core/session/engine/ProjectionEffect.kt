package com.example.carwithin.core.session.engine

import com.example.carwithin.core.model.host.HostSpec

/** One-shot side effects executed by the app layer (never stored in state). */
sealed interface ProjectionEffect {
    data class ShowToast(val text: String) : ProjectionEffect
    data class LaunchCarLifeHost(val host: HostSpec) : ProjectionEffect
    data class OpenExternalUrl(val url: String) : ProjectionEffect
    data class OpenSettings(val action: String, val data: String? = null) : ProjectionEffect
    data class RequestWifiPermission(val checkOnly: Boolean = false) : ProjectionEffect
    data object RequestLocationPermission : ProjectionEffect
    data object RequestHotspotPermission : ProjectionEffect
    data class OpenFullAmap(val width: Int, val height: Int, val resumeExisting: Boolean) : ProjectionEffect
    data object WarmUpAmap : ProjectionEffect
}
