package com.example.carwithin.feature.projection.navigation

/** Destinations of the single-activity UI: three tabs, onboarding, and pushed sub-pages. */
sealed interface Screen {
    val key: String

    data object Home : Screen { override val key: String = "HOME" }
    data object Console : Screen { override val key: String = "CONSOLE" }
    data object Settings : Screen { override val key: String = "SETTINGS" }
    data object Welcome : Screen { override val key: String = "WELCOME" }
    data object Permissions : Screen { override val key: String = "PERMISSIONS" }
    data object Components : Screen { override val key: String = "COMPONENTS" }
    data object Connection : Screen { override val key: String = "CONNECTION" }
    data object Scan : Screen { override val key: String = "SCAN" }
    data object VehicleName : Screen { override val key: String = "VEHICLE_NAME" }
    data object Sound : Screen { override val key: String = "SOUND" }
    data object About : Screen { override val key: String = "ABOUT" }
    data object Fullscreen : Screen { override val key: String = "FULLSCREEN" }
}

val TAB_SCREENS: List<Screen> = listOf(Screen.Home, Screen.Console, Screen.Settings)

fun Screen.isTab(): Boolean = this in TAB_SCREENS

fun Screen.isOnboarding(): Boolean = this == Screen.Welcome || this == Screen.Permissions || this == Screen.Components
