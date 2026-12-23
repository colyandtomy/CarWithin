package com.example.carwithin.core.session.port

import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.model.profile.OutputDisplayArea

/** Typed access to the "projection" preferences (legacy key names preserved). */
interface ProjectionSettings {
    fun fps(): Int
    fun setFps(fps: Int)
    fun resolutionMode(): CarLifeResolutionMode
    fun setResolutionMode(mode: CarLifeResolutionMode)
    fun showAllP2pDevices(): Boolean
    fun setShowAllP2pDevices(enabled: Boolean)
    fun vehicleLabel(): String
    fun setVehicleLabel(label: String)
    fun targetFor(spec: InstrumentSpec): PeerTarget?
    fun rememberTarget(spec: InstrumentSpec, target: PeerTarget)
    fun forgetTarget(spec: InstrumentSpec)
    fun rememberedHotspot(spec: InstrumentSpec): String?
    fun rememberHotspot(spec: InstrumentSpec, identity: String)
    fun rememberedHotspotPassword(spec: InstrumentSpec): String?
    fun rememberHotspotPassword(spec: InstrumentSpec, password: String?)
    fun forgetHotspot(spec: InstrumentSpec)
    fun gateway(spec: InstrumentSpec): String?
    fun setGateway(spec: InstrumentSpec, gateway: String)
    fun displayArea(spec: InstrumentSpec): OutputDisplayArea
    fun setDisplayArea(spec: InstrumentSpec, area: OutputDisplayArea)
}

/** Typed access to "android_navigation" preferences. */
interface NavigationSettings {
    fun fullAmap(): Boolean
    fun setFullAmap(enabled: Boolean)
    fun fullscreenDrawerHintSeen(): Boolean
    fun markFullscreenDrawerHintSeen()
    fun userName(): String
    fun setUserName(name: String)
    fun onboardingSeen(): Boolean
    fun markOnboardingSeen()
    fun resetOnboarding()
}

/** Typed access to the MainActivity host preference file. */
interface HostPreferences {
    fun preferredHostName(): String?
    fun setPreferredHostName(name: String?)
}
