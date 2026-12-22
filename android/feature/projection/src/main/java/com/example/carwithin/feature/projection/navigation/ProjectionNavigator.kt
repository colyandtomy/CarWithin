package com.example.carwithin.feature.projection.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class NavigationState(
    val current: Screen = Screen.Home,
    /** +1 push, -1 pop, 0 tab switch (cross-fade). */
    val direction: Int = 0,
    val connectionParent: Screen = Screen.Home,
    val scanParent: Screen = Screen.Home,
    val onboardingParent: Screen = Screen.Home,
    val onboardingManagement: Boolean = false,
    val fullscreenParent: Screen = Screen.Home,
)

/**
 * Lightweight navigation state machine replacing Navigation Compose. It owns the tab/sub-page
 * hierarchy, the onboarding management mode, and the parent of fullscreen so Back always returns
 * to the right place.
 */
class ProjectionNavigator(initial: NavigationState = NavigationState()) {
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<NavigationState> = _state.asStateFlow()

    val current: Screen get() = _state.value.current

    fun openTab(tab: Screen) {
        if (!tab.isTab()) return
        if (tab == current) return
        _state.update { it.copy(current = tab, direction = 0) }
    }

    fun open(screen: Screen) {
        val direction = if (screen.isTab()) 0 else 1
        _state.update { it.copy(current = screen, direction = direction) }
    }

    fun openConnection(parent: Screen) {
        _state.update { it.copy(current = Screen.Connection, connectionParent = parent, direction = 1) }
    }

    fun openScan(parent: Screen) {
        _state.update { it.copy(current = Screen.Scan, scanParent = parent, direction = 1) }
    }

    fun openOnboarding(parent: Screen) {
        _state.update {
            it.copy(
                current = Screen.Welcome,
                onboardingParent = parent,
                onboardingManagement = false,
                direction = 1,
            )
        }
    }

    fun openPermissions(management: Boolean, parent: Screen = Screen.Settings) {
        _state.update {
            it.copy(
                current = Screen.Permissions,
                onboardingParent = if (management) parent else it.onboardingParent,
                onboardingManagement = management,
                direction = 1,
            )
        }
    }

    fun openComponents(management: Boolean, parent: Screen = Screen.Settings) {
        _state.update {
            it.copy(
                current = Screen.Components,
                onboardingParent = if (management) parent else it.onboardingParent,
                onboardingManagement = management,
                direction = 1,
            )
        }
    }

    fun openFullscreen() {
        _state.update {
            val parent = if (it.current.isTab()) it.current else it.fullscreenParent
            it.copy(current = Screen.Fullscreen, fullscreenParent = parent, direction = 1)
        }
    }

    fun finishOnboarding(destination: Screen) {
        _state.update { it.copy(current = destination, direction = -1) }
    }

    fun back() {
        _state.update { state ->
            val destination = when (state.current) {
                Screen.Welcome -> state.onboardingParent
                Screen.Permissions -> if (state.onboardingManagement) state.onboardingParent else Screen.Welcome
                Screen.Components -> if (state.onboardingManagement) state.onboardingParent else Screen.Permissions
                Screen.Connection -> state.connectionParent
                Screen.Scan -> state.scanParent
                Screen.VehicleName, Screen.Sound, Screen.About -> Screen.Settings
                Screen.Fullscreen -> state.fullscreenParent
                Screen.Console, Screen.Settings -> Screen.Home
                Screen.Home -> Screen.Home
            }
            state.copy(current = destination, direction = -1)
        }
    }
}
