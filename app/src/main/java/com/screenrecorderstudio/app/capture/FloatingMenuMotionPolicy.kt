package com.screenrecorderstudio.app.capture

/**
 * Shared timing and visual interpolation for the idle floating action fan.
 * Actions travel back to the launcher, shrink and fade while the transparent
 * overlay host contracts around the launcher's pinned screen position.
 */
internal object FloatingMenuMotionPolicy {
    data class ActionVisuals(
        val offsetFraction: Float,
        val scale: Float,
        val alpha: Float
    )

    const val COLLAPSE_DURATION_MS = 340L
    const val BUBBLE_IDLE_DIM_DELAY_MS = 60_000L
    const val BUBBLE_IDLE_ALPHA = 0.62f
    const val BUBBLE_FADE_DURATION_MS = 280L

    fun actionVisuals(progress: Float): ActionVisuals {
        val fraction = progress.coerceIn(0f, 1f)
        return ActionVisuals(
            offsetFraction = fraction,
            scale = 0.55f + (0.45f * fraction),
            alpha = fraction * fraction
        )
    }
}
