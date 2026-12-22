package com.example.carwithin.feature.projection.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class NavigationState(
    val current: Screen = Screen.Home,
    val outputParent: Screen = Screen.Home,
)

/**
 * Lightweight navigation state machine replacing Navigation Compose: it keeps the current
 * destination plus the parent of the output settings page so Back returns to the right place.
 */
class ProjectionNavigator(initial: NavigationState = NavigationState()) {
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<NavigationState> = _state.asStateFlow()

    val current: Screen get() = _state.value.current

    fun open(screen: Screen) {
        _state.update { it.copy(current = screen) }
    }

    fun showOutput(parent: Screen) {
        _state.update { it.copy(current = Screen.Output, outputParent = parent) }
    }

    fun back() {
        _state.update { state ->
            val destination = when (state.current) {
                Screen.About, Screen.Diagnostics, Screen.VehicleName, Screen.Sound -> Screen.Settings
                Screen.Output -> state.outputParent
                else -> Screen.Home
            }
            state.copy(current = destination)
        }
    }

    fun depth(screen: Screen, outputParent: Screen = _state.value.outputParent): Int =
        screen.depth(outputParent)
}
