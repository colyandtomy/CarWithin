package com.example.carwithin.feature.projection

import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.session.engine.ProjectionState

data class ResolutionOption(
    val mode: CarLifeResolutionMode,
    val label: String,
)

/** Flattened, presentation-ready state consumed by every Compose screen. */
data class ProjectionUiState(
    val bound: Boolean = false,
    val session: ProjectionState = ProjectionState(),
    val environment: ProjectionEnvironment = ProjectionEnvironment(),
    val preferredHost: HostSpec? = null,
    val selectedHost: HostSpec? = null,
    val hostLabel: String = "自动",
    val resumed: Boolean = false,
    val floatingPreview: Boolean = false,
    val idle: Boolean = false,
    val homeStatus: String = "",
    val instrumentPrompt: String = "",
    val instrumentSetupHint: String? = null,
    val instrumentFlowDetail: String? = null,
    val outputGuide: String = "",
    val resolutionOptions: List<ResolutionOption> = emptyList(),
    val resolutionValue: String = "",
    val vehicleDisplayName: String = "",
) {
    val model: InstrumentSpec get() = session.model
    val vehicleLabel: String get() = session.vehicleLabel
    val fullAmapEnabled: Boolean get() = session.settings.fullAmap
    val fullAmapSupported: Boolean get() = environment.sdkInt >= 29
    val fullAmapPending: Boolean get() = session.fullAmapPending
    val pictureReady: Boolean get() = session.pictureReady
    val unrestricted: Boolean get() = environment.unrestricted
    val wifiPermissionDenied: Boolean get() = session.wifiPermissionDenied
    val hasPip: Boolean get() = environment.hasPictureInPicture
    val versionName: String get() = environment.versionName
    val versionCode: Int get() = environment.versionCode
}
