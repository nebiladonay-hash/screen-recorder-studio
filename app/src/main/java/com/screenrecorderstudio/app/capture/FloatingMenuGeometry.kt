package com.screenrecorderstudio.app.capture

import kotlin.math.cos
import kotlin.math.sin

/**
 * Computes an expanded transparent overlay frame around a fixed launcher.
 * The collapsed launcher center remains at the same screen coordinate while
 * the overlay grows, shrinks, or is clamped by system-bar safe bounds.
 */
internal object FloatingMenuGeometry {
    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int)
    data class Frame(
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
        val launcherOffsetY: Int
    )
    data class ActionOffset(val x: Float, val y: Float)

    /**
     * Four actions on a symmetric 120-degree fan, with identical radius and
     * 40-degree angular spacing. The fan points inward from the docked edge.
     */
    fun radialActionOffsets(radius: Float, dockLeft: Boolean): List<ActionOffset> {
        require(radius > 0f)
        val inward = if (dockLeft) 1f else -1f
        return (0 until 4).map { index ->
            val angle = Math.toRadians(-60.0 + index * 40.0)
            ActionOffset(
                x = inward * radius * cos(angle).toFloat(),
                y = radius * sin(angle).toFloat()
            )
        }
    }

    fun expandedFrame(
        compactX: Int,
        compactY: Int,
        compactSize: Int,
        launcherSize: Int,
        expandedWidth: Int,
        expandedHeight: Int,
        dockLeft: Boolean,
        bounds: Bounds
    ): Frame {
        require(compactSize > 0 && launcherSize > 0 && launcherSize <= compactSize)
        require(expandedWidth >= compactSize && expandedHeight >= compactSize)
        require(bounds.right > bounds.left && bounds.bottom > bounds.top)

        // In the compact frame the launcher is centered inside the 48dp host.
        // Keep that exact center when the larger frame aligns the launcher to
        // its left or right edge; anchoring the launcher directly to the frame
        // edge introduces a half-inset jump on every collapse.
        val launcherInset = (compactSize - launcherSize) / 2
        val preferredX = if (dockLeft) {
            compactX + launcherInset
        } else {
            compactX + compactSize - launcherInset - expandedWidth
        }
        val maxX = (bounds.right - expandedWidth).coerceAtLeast(bounds.left)
        val x = preferredX.coerceIn(bounds.left, maxX)

        val preferredY = compactY + (compactSize - expandedHeight) / 2
        val maxY = (bounds.bottom - expandedHeight).coerceAtLeast(bounds.top)
        val y = preferredY.coerceIn(bounds.top, maxY)

        val collapsedLauncherTop = compactY + (compactSize - launcherSize) / 2
        val expandedLauncherBaseTop = (expandedHeight - launcherSize) / 2
        val launcherOffsetY = collapsedLauncherTop - y - expandedLauncherBaseTop

        return Frame(x, y, expandedWidth, expandedHeight, launcherOffsetY)
    }
}
