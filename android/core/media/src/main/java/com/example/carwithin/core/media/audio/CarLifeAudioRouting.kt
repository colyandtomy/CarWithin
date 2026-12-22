package com.example.carwithin.core.media.audio

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import com.example.carwithin.core.model.host.HostSpec

/** Owns the media/navigation audio players, route refresh callback and playback policy. */
class CarLifeAudioRouting(
    host: HostSpec?,
    private val audioManager: AudioManager?,
    handler: Handler?,
    physicalOutput: (() -> AudioDeviceInfo?)? = null,
) : AutoCloseable {
    private val policy = AudioRoutePolicy.forHost(host)
    private val outputProvider: (() -> AudioDeviceInfo?)? =
        if (!policy.physicalOutputFirst) null
        else physicalOutput ?: audioManager?.let { manager -> { carWithPhysicalOutput(manager) } }

    private val mediaAudio = CarLifeAudioPlayer(
        navigation = false,
        excludeFromCapture = policy.excludeFromCapture,
        physicalOutput = outputProvider,
        phoneUsage = policy.mediaUsage,
    )
    private val navigationAudio = CarLifeAudioPlayer(
        navigation = true,
        excludeFromCapture = policy.excludeFromCapture,
        physicalOutput = outputProvider,
    )

    private val devices = object : AudioDeviceCallback() {
        private fun refresh() {
            mediaAudio.refreshRoute()
            navigationAudio.refreshRoute()
        }

        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = refresh()
    }

    private val routingRegistered: Boolean =
        if (outputProvider == null) false
        else runCatching {
            val manager = audioManager ?: return@runCatching false
            manager.registerAudioDeviceCallback(devices, handler)
            true
        }.getOrDefault(false)

    private fun player(navigation: Boolean): CarLifeAudioPlayer =
        if (navigation) navigationAudio else mediaAudio

    fun configure(navigation: Boolean, rate: Int, channels: Int, format: Int) =
        player(navigation).configure(rate, channels, format)

    fun accept(navigation: Boolean, data: ByteArray, aac: Boolean) =
        player(navigation).accept(data, aac)

    fun stopped(navigation: Boolean, pause: Boolean) {
        val audio = player(navigation)
        when {
            pause -> audio.pause()
            navigation -> audio.endPrompt()
            else -> audio.reset()
        }
    }

    fun refreshRoute() {
        mediaAudio.refreshRoute()
        navigationAudio.refreshRoute()
    }

    override fun close() {
        if (routingRegistered) {
            runCatching { audioManager?.unregisterAudioDeviceCallback(devices) }
        }
        // Keep the verified order: media then navigation.
        mediaAudio.close()
        navigationAudio.close()
    }

    companion object {
        private val EXTERNAL_TYPES = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET,
        )

        /** Physical output preferred for OPPO/vivo loopback replay (same selection as baseline). */
        fun carWithPhysicalOutput(audioManager: AudioManager): AudioDeviceInfo? {
            val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val external = outputs.filter { it.type in EXTERNAL_TYPES }
            // With multiple devices respect the system's route instead of guessing from enumeration order.
            return if (external.isEmpty()) outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            } else {
                external.singleOrNull()
            }
        }
    }
}
