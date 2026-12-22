package com.example.carwithin.feature.projection

import com.example.carwithin.core.model.host.HostSpec

/** One-shot UI side effects executed by the Activity shell or the app-level toast. */
sealed interface ProjectionUiEffect {
    data class ShowToast(val text: String) : ProjectionUiEffect
    data class LaunchHost(val host: HostSpec) : ProjectionUiEffect
    data class OpenUrl(val url: String) : ProjectionUiEffect
    data class OpenSettings(val action: String, val data: String? = null) : ProjectionUiEffect
    data class RequestWifiPermission(val checkOnly: Boolean) : ProjectionUiEffect
    data object RequestLocationPermission : ProjectionUiEffect
    data object RequestHotspotPermission : ProjectionUiEffect
    data object RequestCameraPermission : ProjectionUiEffect
    data class OpenFullAmap(val width: Int, val height: Int, val resumeExisting: Boolean) : ProjectionUiEffect
    data object WarmUpAmap : ProjectionUiEffect
    data class EnterPictureInPicture(val width: Int, val height: Int) : ProjectionUiEffect
    data object OpenAppDetails : ProjectionUiEffect
    data object RefreshEnvironment : ProjectionUiEffect
}
