package com.screenrecorderstudio.app.capture

/**
 * Shared timing and visual interpolation for the idle floating action fan.
 * Actions travel back to the launcher, shrink slightly, and fade before the
 * overlay host returns to its compact bounds.
 */
internal object FloatingMenuMotionPolicy {
    data class ActionVisuals(
        val offsetFraction: Float,
        val scale: Float,
        val alpha: Float
    )

    const val COLLAPSE_DURATION_MS = 260L
    const val COLLAPSE_FRAME_ALLOWANCE_MS = 40L

    fun actionVisuals(progress: Float): ActionVisuals {
        val fraction = progress.coerceIn(0f, 1f)
        return ActionVisuals(
            offsetFraction = fraction,
            scale = 0.55f + (0.45f * fraction),
            alpha = fraction * fraction
        )
    }
}
