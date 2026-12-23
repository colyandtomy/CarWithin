package com.example.carwithin.feature.projection

import android.provider.Settings
import android.view.Surface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.carwithin.core.model.connection.HotspotCredentials
import com.example.carwithin.core.model.connection.PeerDevice
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.connection.WifiHotspot
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.model.profile.OutputDisplayArea
import com.example.carwithin.core.protocol.route.HotspotInfo
import com.example.carwithin.core.session.engine.ProjectionAction
import com.example.carwithin.core.session.engine.ProjectionClient
import com.example.carwithin.core.session.engine.ProjectionEffect
import com.example.carwithin.core.session.engine.ProjectionState
import com.example.carwithin.feature.projection.navigation.NavigationState
import com.example.carwithin.feature.projection.navigation.ProjectionNavigator
import com.example.carwithin.feature.projection.navigation.Screen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * MVVM/MVI bridge between Compose screens and the single-writer [ProjectionClient].
 * Screens only observe [uiState]/[navigation] and call [ProjectionActions]; the ViewModel maps
 * them to engine actions, maps engine state to presentation state and forwards one-shot effects.
 */
class ProjectionViewModel(
    initialEnvironment: ProjectionEnvironment,
) : ViewModel(), ProjectionActions {
    private val navigator = ProjectionNavigator()
    val navigation: StateFlow<NavigationState> = navigator.state

    private var client: ProjectionClient? = null
    private var environment: ProjectionEnvironment = initialEnvironment
    private var resumed = false
    private var floatingPreview = false
    private var attachedSurface: Surface? = null
    private var collectJob: Job? = null
    private var fullAmapJob: Job? = null
    private var onboardingSynced = false
    private var scanAwaiting = false
    private var lastScannedSsid: String? = null

    private val _uiState = MutableStateFlow(
        ProjectionUiMapper.map(
            bound = false,
            session = ProjectionState(),
            environment = initialEnvironment,
            preferredHostName = null,
            resumed = false,
            floatingPreview = false,
        )
    )
    val uiState: StateFlow<ProjectionUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<ProjectionUiEffect>(extraBufferCapacity = 32)
    val effects: SharedFlow<ProjectionUiEffect> = _effects.asSharedFlow()

    val isBound: Boolean get() = client != null

    fun bind(newClient: ProjectionClient) {
        if (client === newClient) return
        collectJob?.cancel()
        fullAmapJob?.cancel()
        fullAmapJob = null
        client = newClient
        onboardingSynced = false
        refreshUi()
        collectJob = viewModelScope.launch {
            launch {
                newClient.state.collect {
                    refreshUi()
                    updateFullAmapTrigger()
                }
            }
            launch {
                newClient.effects.collect { effect -> forwardEngineEffect(effect) }
            }
        }
    }

    fun unbind() {
        collectJob?.cancel()
        collectJob = null
        fullAmapJob?.cancel()
        fullAmapJob = null
        client = null
        attachedSurface = null
        onboardingSynced = false
        scanAwaiting = false
        refreshUi()
    }

    fun updateEnvironment(updated: ProjectionEnvironment) {
        environment = updated
        refreshUi()
    }

    fun setResumed(value: Boolean) {
        resumed = value
        refreshUi()
        updateFullAmapTrigger()
    }

    fun setFloatingPreview(value: Boolean) {
        if (floatingPreview == value) return
        floatingPreview = value
        refreshUi()
    }

    fun onWifiPermissionResult(granted: Boolean, checkOnly: Boolean) {
        environment = environment.copy(wifiPermissionGranted = granted)
        refreshUi()
        client?.dispatch(ProjectionAction.WifiPermissionResult(granted, checkOnly))
    }

    fun onLocationPermissionResult(granted: Boolean) {
        environment = environment.copy(fineLocationGranted = granted)
        refreshUi()
        client?.dispatch(ProjectionAction.LocationPermissionResult(granted))
    }

    fun onHotspotPermissionResult(granted: Boolean) {
        if (granted) {
            environment = environment.copy(wifiPermissionGranted = true, fineLocationGranted = true)
            refreshUi()
        }
        client?.dispatch(ProjectionAction.HotspotPermissionResult(granted))
    }

    fun recordLog(message: String) {
        client?.dispatch(ProjectionAction.RecordLog(message))
    }

    private fun refreshUi() {
        val session = client?.state?.value ?: ProjectionState()
        _uiState.value = ProjectionUiMapper.map(
            bound = client != null,
            session = session,
            environment = environment,
            preferredHostName = if (client != null) session.settings.preferredHostName else null,
            resumed = resumed,
            floatingPreview = floatingPreview,
        )
        if (client != null && !onboardingSynced) {
            onboardingSynced = true
            if (!session.onboardingSeen) {
                navigator.openOnboarding(Screen.Home)
            }
        }
        val page = navigator.current
        if (scanAwaiting && session.connected && (page == Screen.Scan || page == Screen.Connection)) {
            scanAwaiting = false
            val name = lastScannedSsid ?: session.savedConnectionName.orEmpty()
            emit(ProjectionUiEffect.ShowToast("连接成功 · $name"))
            navigator.openTab(Screen.Home)
        }
    }

    private fun emit(effect: ProjectionUiEffect) {
        _effects.tryEmit(effect)
    }

    private fun forwardEngineEffect(effect: ProjectionEffect) {
        when (effect) {
            is ProjectionEffect.ShowToast -> emit(ProjectionUiEffect.ShowToast(effect.text))
            is ProjectionEffect.LaunchCarLifeHost -> emit(ProjectionUiEffect.LaunchHost(effect.host))
            is ProjectionEffect.OpenExternalUrl -> emit(ProjectionUiEffect.OpenUrl(effect.url))
            is ProjectionEffect.OpenSettings -> emit(ProjectionUiEffect.OpenSettings(effect.action, effect.data))
            is ProjectionEffect.RequestWifiPermission ->
                emit(ProjectionUiEffect.RequestWifiPermission(effect.checkOnly))
            ProjectionEffect.RequestLocationPermission -> emit(ProjectionUiEffect.RequestLocationPermission)
            ProjectionEffect.RequestHotspotPermission -> emit(ProjectionUiEffect.RequestHotspotPermission)
            is ProjectionEffect.OpenFullAmap ->
                emit(ProjectionUiEffect.OpenFullAmap(effect.width, effect.height, effect.resumeExisting))
            ProjectionEffect.WarmUpAmap -> emit(ProjectionUiEffect.WarmUpAmap)
        }
    }

    private fun updateFullAmapTrigger() {
        val current = client?.state?.value
        if (resumed && current != null && current.pictureReady && current.fullAmapPending) {
            if (fullAmapJob?.isActive == true) return
            fullAmapJob = viewModelScope.launch {
                delay(2_500)
                val latest = client?.state?.value ?: return@launch
                if (!resumed || !latest.pictureReady || !latest.fullAmapPending) return@launch
                client?.dispatch(ProjectionAction.SetFullAmapPending(false))
                emit(ProjectionUiEffect.OpenFullAmap(latest.width, latest.height, resumeExisting = false))
            }
        } else {
            fullAmapJob?.cancel()
            fullAmapJob = null
        }
    }

    private fun dispatch(action: ProjectionAction) {
        client?.dispatch(action)
    }

    // ---- Navigation ----

    override fun selectTab(tab: Screen) = navigator.openTab(tab)
    override fun openConnectionFromHome() = navigator.openConnection(Screen.Home)
    override fun openConnectionFromSettings() = navigator.openConnection(Screen.Settings)
    override fun openConnectionFromConsole() = navigator.openConnection(Screen.Console)
    override fun openScan() = navigator.openScan(
        if (navigator.current == Screen.Connection) Screen.Connection else Screen.Home
    )

    override fun finishOnboarding() {
        dispatch(ProjectionAction.MarkOnboardingSeen)
        navigator.finishOnboarding(navigator.state.value.onboardingParent)
    }

    override fun skipOnboarding() {
        dispatch(ProjectionAction.MarkOnboardingSeen)
        navigator.finishOnboarding(navigator.state.value.onboardingParent)
    }

    override fun openPermissionsOnboarding() = navigator.openPermissions(management = false)
    override fun openComponentsOnboarding() = navigator.openComponents(management = false)

    override fun openPermissionsManagement() =
        navigator.openPermissions(management = true, parent = Screen.Settings)

    override fun openComponentsManagement() =
        navigator.openComponents(management = true, parent = Screen.Settings)

    override fun replayOnboarding() {
        dispatch(ProjectionAction.ResetOnboarding)
        navigator.openOnboarding(parent = Screen.Settings)
    }

    override fun openVehicleName() = navigator.open(Screen.VehicleName)
    override fun openSound() = navigator.open(Screen.Sound)
    override fun openAbout() = navigator.open(Screen.About)
    override fun openFullscreen() = navigator.openFullscreen()
    override fun back() = navigator.back()

    // ---- Home / connection ----

    override fun startCarLife() {
        dispatch(
            ProjectionAction.StartCarLife(
                host = _uiState.value.selectedHost,
                withInstrument = true,
                canReconnect = environment.wifiPermissionGranted,
            )
        )
    }

    override fun stopCarLife() = dispatch(ProjectionAction.StopCarLife)

    override fun startPreviewOnly() {
        dispatch(ProjectionAction.StartCarLife(host = null, withInstrument = false, canReconnect = false))
        navigator.openTab(Screen.Console)
    }

    override fun retryConnection() {
        val state = client?.state?.value
        if (state?.carLifeRunning == true) {
            dispatch(ProjectionAction.ResumeOutput(environment.wifiPermissionGranted))
        } else {
            startCarLife()
        }
    }

    override fun reconnectInstrument() {
        val state = client?.state?.value ?: return
        if (state.carLifeRunning) {
            dispatch(ProjectionAction.ReconnectInstrument(environment.wifiPermissionGranted))
        } else {
            startCarLife()
        }
    }

    override fun quickStop() {
        scanAwaiting = false
        lastScannedSsid = null
        dispatch(ProjectionAction.StopCarLife)
        dispatch(ProjectionAction.DisconnectInstrument)
        dispatch(ProjectionAction.ResetHotspotState)
    }

    override fun cancelConnection() {
        scanAwaiting = false
        lastScannedSsid = null
        dispatch(ProjectionAction.StopCarLife)
        dispatch(ProjectionAction.DisconnectInstrument)
        dispatch(ProjectionAction.ResetHotspotState)
    }

    override fun scanHotspots() = dispatch(ProjectionAction.ScanHotspots)

    override fun connectHotspotNetwork(network: WifiHotspot) {
        scanAwaiting = true
        lastScannedSsid = network.ssid
        val credentials = HotspotCredentials(
            ssid = network.ssid,
            password = _uiState.value.model.apPassword,
        )
        dispatch(ProjectionAction.ConnectHotspotCredentials(credentials, fromQr = false))
    }

    override fun connectScannedHotspot(credentials: HotspotCredentials) {
        scanAwaiting = true
        lastScannedSsid = credentials.ssid
        dispatch(ProjectionAction.ConnectHotspotCredentials(credentials, fromQr = true))
    }

    override fun resetHotspotState() {
        scanAwaiting = false
        lastScannedSsid = null
        dispatch(ProjectionAction.ResetHotspotState)
    }

    override fun inspectConnections() =
        dispatch(ProjectionAction.InspectConnections(tryRememberedAp = false, requestPermission = false))

    override fun checkExistingConnections() =
        dispatch(ProjectionAction.InspectConnections(tryRememberedAp = false, requestPermission = true))

    override fun scanPeers() = dispatch(ProjectionAction.ScanPeers)
    override fun connectPeer(device: PeerDevice) = dispatch(ProjectionAction.ConnectPeer(device))
    override fun reusePeer(target: PeerTarget) = dispatch(ProjectionAction.ReusePeer(target))
    override fun connectHotspot(ap: HotspotInfo?) = dispatch(ProjectionAction.ConnectHotspot(ap))
    override fun disconnectInstrument() = dispatch(ProjectionAction.DisconnectInstrument)
    override fun setShowAllP2pDevices(enabled: Boolean) =
        dispatch(ProjectionAction.SetShowAllP2pDevices(enabled))

    // ---- Console ----

    override fun startCast() {
        val state = client?.state?.value ?: return
        if (state.carLifeRunning) {
            dispatch(ProjectionAction.ResumeOutput(environment.wifiPermissionGranted))
        } else {
            startCarLife()
        }
    }

    override fun stopCast() = dispatch(ProjectionAction.PauseOutput)
    override fun startTestPattern() = dispatch(ProjectionAction.StartTestPattern)
    override fun stopTestPattern() = dispatch(ProjectionAction.StopTestPattern)

    override fun startCarLifeOnly() =
        dispatch(ProjectionAction.StartCarLife(host = null, withInstrument = false, canReconnect = false))

    override fun clearLogs() = dispatch(ProjectionAction.ClearLogs)

    override fun openFullMap() {
        val state = client?.state?.value ?: return
        emit(ProjectionUiEffect.OpenFullAmap(state.width, state.height, resumeExisting = true))
    }

    override fun openAppDetails() = emit(ProjectionUiEffect.OpenAppDetails)

    // ---- Settings ----

    override fun selectFps(fps: Int) = dispatch(ProjectionAction.SetFps(fps))
    override fun selectResolutionMode(mode: CarLifeResolutionMode) =
        dispatch(ProjectionAction.SetResolutionMode(mode))

    override fun saveDisplayArea(area: OutputDisplayArea) =
        dispatch(ProjectionAction.ApplyDisplayArea(area))

    override fun setVehicleLabel(label: String) =
        dispatch(ProjectionAction.SetVehicleLabel(label))

    override fun setHostPreference(host: HostSpec?) =
        dispatch(ProjectionAction.SetHostPreference(host))

    override fun setFullAmap(enabled: Boolean) =
        dispatch(ProjectionAction.SetFullAmapEnabled(enabled))

    override fun setUserName(name: String) = dispatch(ProjectionAction.SetUserName(name))

    // ---- Platform requests ----

    override fun requestWifiPermission() = emit(ProjectionUiEffect.RequestWifiPermission(checkOnly = false))
    override fun requestLocationPermission() = emit(ProjectionUiEffect.RequestLocationPermission)
    override fun requestCameraPermission() = emit(ProjectionUiEffect.RequestCameraPermission)
    override fun requestHotspotLocationPermission() =
        emit(ProjectionUiEffect.RequestLocationPermission)

    override fun openWifiSettings() =
        emit(ProjectionUiEffect.OpenSettings(Settings.ACTION_WIFI_SETTINGS))

    override fun openUrl(url: String) = emit(ProjectionUiEffect.OpenUrl(url))

    override fun enterPictureInPicture() {
        val state = client?.state?.value ?: return
        emit(ProjectionUiEffect.EnterPictureInPicture(state.width, state.height))
    }

    override fun markFullscreenHintSeen() {
        environment = environment.copy(fullscreenDrawerHintSeen = true)
        refreshUi()
        dispatch(ProjectionAction.MarkFullscreenHintSeen)
    }

    override fun refreshEnvironment() = emit(ProjectionUiEffect.RefreshEnvironment)
    override fun showToast(text: String) = emit(ProjectionUiEffect.ShowToast(text))

    // ---- Preview bridge ----

    override fun attachPreview(surface: Surface) {
        attachedSurface = surface
        dispatch(ProjectionAction.SetPreviewSurface(surface))
    }

    override fun detachPreview(surface: Surface) {
        if (attachedSurface !== surface) return
        attachedSurface = null
        dispatch(ProjectionAction.SetPreviewSurface(null))
    }

    override fun touch(action: Int, x: Float, y: Float): Boolean =
        client?.touch(action, x, y) ?: false

    override fun isFullAmapEnabled(): Boolean = _uiState.value.fullAmapEnabled
    override fun isPictureReady(): Boolean = _uiState.value.pictureReady
    override fun isFullAmapPending(): Boolean = _uiState.value.fullAmapPending

    override fun openFullMapFromPreview() {
        val state = client?.state?.value ?: return
        if (state.fullAmapPending) return
        emit(ProjectionUiEffect.OpenFullAmap(state.width, state.height, resumeExisting = true))
    }

    class Factory(
        private val environment: ProjectionEnvironment,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ProjectionViewModel(environment) as T
    }
}
