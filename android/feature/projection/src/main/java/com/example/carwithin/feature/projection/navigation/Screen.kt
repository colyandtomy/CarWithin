package com.example.carwithin.feature.projection.navigation

/** Destinations of the single-activity UI. */
sealed interface Screen {
    val key: String

    data object Home : Screen {
        override val key: String = "HOME"
    }

    data object Settings : Screen {
        override val key: String = "SETTINGS"
    }

    data object Output : Screen {
        override val key: String = "OUTPUT"
    }

    data object VehicleName : Screen {
        override val key: String = "VEHICLE_NAME"
    }

    data object Sound : Screen {
        override val key: String = "SOUND"
    }

    data object About : Screen {
        override val key: String = "ABOUT"
    }

    data object Diagnostics : Screen {
        override val key: String = "DIAGNOSTICS"
    }

    data object Fullscreen : Screen {
        override val key: String = "FULLSCREEN"
    }
}

/** Nesting depth used to choose the slide direction; mirrors the original Page.depth rules. */
fun Screen.depth(outputParent: Screen): Int = when (this) {
    Screen.Home -> 0
    Screen.Output -> if (outputParent == Screen.Settings) 2 else 1
    Screen.Settings, Screen.Fullscreen -> 1
    Screen.About, Screen.Diagnostics, Screen.VehicleName, Screen.Sound -> 2
}
