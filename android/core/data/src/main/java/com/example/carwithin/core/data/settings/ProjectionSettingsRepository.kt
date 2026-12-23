package com.example.carwithin.core.data.settings

import com.example.carwithin.core.data.store.KeyValueStore
import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.model.profile.CanvasPolicy
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.model.profile.OutputDisplayArea
import com.example.carwithin.core.model.profile.ProjectionDefaults
import com.example.carwithin.core.session.port.ProjectionSettings

class ProjectionSettingsRepository(private val store: KeyValueStore) : ProjectionSettings {
    override fun fps(): Int =
        store.getInt(SettingsKeys.FPS, ProjectionDefaults.DEFAULT_FPS)
            .takeIf { it in ProjectionDefaults.FRAME_RATES } ?: ProjectionDefaults.DEFAULT_FPS

    override fun setFps(fps: Int) = store.putInt(SettingsKeys.FPS, fps)

    override fun resolutionMode(): CarLifeResolutionMode =
        store.getString(SettingsKeys.RESOLUTION_MODE)?.let { saved ->
            CarLifeResolutionMode.entries.firstOrNull { it.name == saved }
        } ?: ProjectionDefaults.DEFAULT_RESOLUTION_MODE

    override fun setResolutionMode(mode: CarLifeResolutionMode) =
        store.putString(SettingsKeys.RESOLUTION_MODE, mode.name)

    override fun showAllP2pDevices(): Boolean =
        store.getBoolean(SettingsKeys.SHOW_ALL_P2P_DEVICES, false)

    override fun setShowAllP2pDevices(enabled: Boolean) =
        store.putBoolean(SettingsKeys.SHOW_ALL_P2P_DEVICES, enabled)

    override fun vehicleLabel(): String = store.getString(SettingsKeys.VEHICLE_LABEL) ?: ""

    override fun setVehicleLabel(label: String) =
        store.putString(SettingsKeys.VEHICLE_LABEL, label.trim().take(40))

    override fun targetFor(spec: InstrumentSpec): PeerTarget? {
        val name = store.getString(SettingsKeys.targetName(spec.id)) ?: return null
        val mac = store.getString(SettingsKeys.targetMac(spec.id)) ?: return null
        return runCatching { PeerTarget(name, mac) }.getOrNull()
    }

    override fun rememberTarget(spec: InstrumentSpec, target: PeerTarget) {
        store.putString(SettingsKeys.targetName(spec.id), target.name())
        store.putString(SettingsKeys.targetMac(spec.id), target.mac())
    }

    override fun forgetTarget(spec: InstrumentSpec) {
        store.putString(SettingsKeys.targetName(spec.id), null)
        store.putString(SettingsKeys.targetMac(spec.id), null)
    }

    override fun rememberedHotspot(spec: InstrumentSpec): String? =
        store.getString(SettingsKeys.hotspot(spec.id))

    override fun rememberHotspot(spec: InstrumentSpec, identity: String) =
        store.putString(SettingsKeys.hotspot(spec.id), identity)

    override fun rememberedHotspotPassword(spec: InstrumentSpec): String? =
        store.getString(SettingsKeys.hotspotPassword(spec.id))

    override fun rememberHotspotPassword(spec: InstrumentSpec, password: String?) =
        store.putString(SettingsKeys.hotspotPassword(spec.id), password)

    override fun forgetHotspot(spec: InstrumentSpec) {
        store.putString(SettingsKeys.hotspot(spec.id), null)
        store.putString(SettingsKeys.hotspotPassword(spec.id), null)
    }

    override fun gateway(spec: InstrumentSpec): String? = store.getString(SettingsKeys.gateway(spec.id))

    override fun setGateway(spec: InstrumentSpec, gateway: String) =
        store.putString(SettingsKeys.gateway(spec.id), gateway)

    override fun displayArea(spec: InstrumentSpec): OutputDisplayArea {
        val profile = spec.profile
        return OutputDisplayArea.decode(store.getString(SettingsKeys.outputArea(spec.id)))
            .bounded(profile.width(), profile.height())
    }

    override fun setDisplayArea(spec: InstrumentSpec, area: OutputDisplayArea) {
        val profile = spec.profile
        val bounded = area.bounded(profile.width(), profile.height())
        store.putString(SettingsKeys.outputArea(spec.id), bounded.encode())
    }
}
