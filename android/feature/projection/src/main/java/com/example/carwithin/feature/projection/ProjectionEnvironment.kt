package com.example.carwithin.feature.projection

import com.example.carwithin.core.model.host.HostSpec

/** Device/application facts gathered by the app shell and refreshed on lifecycle events. */
data class ProjectionEnvironment(
    val sdkInt: Int = 33,
    val versionName: String = "",
    val versionCode: Int = 0,
    val installedHosts: List<HostSpec> = emptyList(),
    val honorAdapterNeedsHost: Boolean = false,
    val wifiPermissionGranted: Boolean = false,
    val fineLocationGranted: Boolean = false,
    val wifiEnabled: Boolean = true,
    val cameraPermissionGranted: Boolean = false,
    val unrestricted: Boolean = true,
    val hasPictureInPicture: Boolean = true,
    val fullscreenDrawerHintSeen: Boolean = false,
)
