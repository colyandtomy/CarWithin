package com.example.carwithin.feature.projection

/** Window-level side effects owned by the Activity shell (immersive, orientation, IME focus). */
interface ProjectionWindowEffects {
    fun updateImmersiveFullscreen(enabled: Boolean)
    fun updateOrientation(landscape: Boolean)
    fun updatePreviewImeProtection(enabled: Boolean)
}

object NoOpProjectionWindowEffects : ProjectionWindowEffects {
    override fun updateImmersiveFullscreen(enabled: Boolean) = Unit
    override fun updateOrientation(landscape: Boolean) = Unit
    override fun updatePreviewImeProtection(enabled: Boolean) = Unit
}
