package com.example.carwithin.feature.projection

import com.example.carwithin.core.model.host.CarLifeHostCatalog
import com.example.carwithin.core.model.profile.CanvasPolicy
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.session.engine.ProjectionState
import com.example.carwithin.core.session.link.HotspotState

/** Maps engine state plus app environment into a single immutable UI state. */
object ProjectionUiMapper {
    fun map(
        bound: Boolean,
        session: ProjectionState,
        environment: ProjectionEnvironment,
        preferredHostName: String?,
        resumed: Boolean,
        floatingPreview: Boolean,
    ): ProjectionUiState {
        val preferredHost = CarLifeHostCatalog.byName(preferredHostName)
        val selectedHost = CarLifeHostCatalog.resolve(preferredHost, environment.installedHosts)
        val hostLabel = if (preferredHost != null && preferredHost in environment.installedHosts) {
            selectedHost?.title ?: "自动"
        } else {
            selectedHost?.let { "自动 · ${it.title}" } ?: "自动"
        }
        val model = session.model
        val options = CarLifeResolutionMode.entries.map { mode ->
            ResolutionOption(
                mode = mode,
                label = StatusTextMapper.resolutionMenuLabel(
                    mode,
                    CanvasPolicy.resolve(mode, model, session.phoneSize),
                ),
            )
        }
        val hotspotState = session.hotspotState
        return ProjectionUiState(
            bound = bound,
            session = session,
            environment = environment,
            preferredHost = preferredHost,
            selectedHost = selectedHost,
            hostLabel = hostLabel,
            resumed = resumed,
            floatingPreview = floatingPreview,
            idle = bound && !session.carLifeRunning && !session.outputRunning && !session.connecting &&
                hotspotState !is HotspotState.Connecting,
            homeState = StatusTextMapper.homeConnectionState(session),
            connectionBadge = StatusTextMapper.connectionBadge(session),
            connectionBadgeActive = StatusTextMapper.connectionBadgeActive(session),
            savedConnectionName = session.savedConnectionName,
            savedConnectionKind = StatusTextMapper.savedConnectionKind(session),
            serviceRunning = session.carLifeRunning || session.outputRunning,
            hotspotNetworks = StatusTextMapper.hotspotItems(session, model),
            hotspotScanning = hotspotState is HotspotState.Scanning,
            peerScanning = session.peerScanning,
            hotspotConnectingSsid = (hotspotState as? HotspotState.Connecting)?.ssid,
            hotspotError = (hotspotState as? HotspotState.Failed)?.message,
            hotspotErrorFromQr = (hotspotState as? HotspotState.Failed)?.fromQr == true,
            homeStatus = StatusTextMapper.homeStatus(session, selectedHost, environment),
            instrumentPrompt = StatusTextMapper.instrumentPrompt(session),
            instrumentSetupHint = StatusTextMapper.instrumentSetupHint(session),
            instrumentFlowDetail = StatusTextMapper.instrumentFlowDetail(session),
            outputGuide = StatusTextMapper.outputGuide(session),
            resolutionOptions = options,
            resolutionValue = StatusTextMapper.resolutionValue(
                session.resolutionMode,
                session.resolvedCanvasWidth to session.resolvedCanvasHeight,
            ),
            vehicleDisplayName = StatusTextMapper.vehicleDisplayName(session),
        )
    }
}
