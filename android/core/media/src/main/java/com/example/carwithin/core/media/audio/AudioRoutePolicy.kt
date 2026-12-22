package com.example.carwithin.core.media.audio

import android.media.AudioAttributes
import com.example.carwithin.core.model.host.CarLifeHostId
import com.example.carwithin.core.model.host.HostSpec

/** Host-derived audio replay policy (physical output priority, capture exclusion, usage). */
data class AudioRoutePolicy(
    val excludeFromCapture: Boolean,
    val physicalOutputFirst: Boolean,
    val mediaUsage: Int,
) {
    companion object {
        fun forHost(host: HostSpec?): AudioRoutePolicy {
            val id = host?.id
            val xiaomi = id == CarLifeHostId.XIAOMI
            val physical = id == CarLifeHostId.VIVO_JOVI || id == CarLifeHostId.OPPO
            return AudioRoutePolicy(
                excludeFromCapture = xiaomi || physical,
                physicalOutputFirst = physical,
                mediaUsage = if (xiaomi) AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE
                else AudioAttributes.USAGE_MEDIA,
            )
        }
    }
}
