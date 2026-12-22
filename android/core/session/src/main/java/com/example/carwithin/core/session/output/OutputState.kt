package com.example.carwithin.core.session.output

import com.example.carwithin.core.model.error.ProjectionError
import com.example.carwithin.core.model.profile.CanvasSize
import com.example.carwithin.core.model.profile.MediaSize
import com.example.carwithin.core.protocol.route.InstrumentRoute

enum class OutputSource { CARLIFE, TEST_PATTERN }

/** Explicit state machine of the KYMCO instrument output session. */
sealed interface OutputState {
    val source: OutputSource?

    data object Idle : OutputState {
        override val source: OutputSource? = null
    }

    data class Starting(override val source: OutputSource, val route: InstrumentRoute) : OutputState

    data class Negotiating(
        override val source: OutputSource,
        val media: MediaSize? = null,
    ) : OutputState

    data class Streaming(
        override val source: OutputSource,
        val geometry: CanvasSize,
        val media: MediaSize,
    ) : OutputState

    data class Stopped(override val source: OutputSource, val reason: String? = null) : OutputState

    data class Failed(val error: ProjectionError, val message: String) : OutputState {
        override val source: OutputSource? = null
    }
}

val OutputState.isActive: Boolean
    get() = this is OutputState.Starting || this is OutputState.Negotiating || this is OutputState.Streaming

val OutputState.isTestPattern: Boolean
    get() = source == OutputSource.TEST_PATTERN && isActive

val OutputState.isCarLifeActive: Boolean
    get() = source == OutputSource.CARLIFE && isActive
