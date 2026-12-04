package com.screenrecorderstudio.app.capture

/**
 * Computes an expanded transparent overlay frame around a fixed launcher.
 * The collapsed window origin is the source of truth; the launcher never moves
 * when the action fan expands, including when the expanded frame is clamped by
 * status-bar or navigation-bar safe bounds.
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

        val preferredX = if (dockLeft) compactX else compactX + compactSize - expandedWidth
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
