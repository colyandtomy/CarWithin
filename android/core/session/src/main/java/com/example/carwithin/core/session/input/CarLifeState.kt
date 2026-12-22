package com.example.carwithin.core.session.input

import com.example.carwithin.core.model.error.ProjectionError
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.profile.CanvasSize

/** Negotiated frame rates advertised in the live UI (periodic 1s statistics). */
data class FrameRate(val received: Double = 0.0, val preview: Double = 0.0)

/** Explicit state machine of the phone-side CarLife input session. */
sealed interface CarLifeState {
    data object Idle : CarLifeState
    data class Starting(val host: HostSpec?, val requestedCanvas: CanvasSize) : CarLifeState
    data class Connecting(val host: HostSpec?, val requestedCanvas: CanvasSize) : CarLifeState
    data class Negotiated(val canvas: CanvasSize, val fps: Int) : CarLifeState
    data class Streaming(val canvas: CanvasSize, val fps: Int, val rate: FrameRate = FrameRate()) : CarLifeState
    data class Recovering(
        val target: CanvasSize,
        val fallback: CanvasSize?,
        val reason: ProjectionError,
    ) : CarLifeState
    data class Failed(val error: ProjectionError) : CarLifeState
}

val CarLifeState.isActive: Boolean
    get() = this is CarLifeState.Starting || this is CarLifeState.Connecting ||
        this is CarLifeState.Negotiated || this is CarLifeState.Streaming ||
        this is CarLifeState.Recovering
