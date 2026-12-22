package com.example.carwithin.core.session.engine

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** Contract shared by the UI layer and the foreground service shell. */
interface ProjectionClient {
    val state: StateFlow<ProjectionState>
    val effects: SharedFlow<ProjectionEffect>
    fun dispatch(action: ProjectionAction)

    /** Synchronous preview touch forwarding; returns false when no active picture accepts touches. */
    fun touch(action: Int, x: Float, y: Float): Boolean = false
}
