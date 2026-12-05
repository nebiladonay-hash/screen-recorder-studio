package com.screenrecorderstudio.app.capture

/**
 * Motion values shared by the radial action fan, idle bubble and edge docking.
 * The launcher itself is anchored by FloatingMenuGeometry; only action controls
 * animate, so the operating-system window never chases a moving Compose centre.
 */
internal object FloatingMenuMotionPolicy {
    data class ActionVisuals(
        val offsetFraction: Float,
        val scale: Float,
        val alpha: Float
    )

    const val COLLAPSE_DURATION_MS = 300L
    const val BUBBLE_IDLE_DIM_DELAY_MS = 60_000L
    const val BUBBLE_IDLE_ALPHA = 0.62f
    const val BUBBLE_FADE_DURATION_MS = 260L

    fun actionVisuals(progress: Float): ActionVisuals {
        val fraction = progress.coerceIn(0f, 1f)
        return ActionVisuals(
            offsetFraction = fraction,
            scale = 0.72f + (0.28f * fraction),
            alpha = fraction * fraction
        )
    }
}
