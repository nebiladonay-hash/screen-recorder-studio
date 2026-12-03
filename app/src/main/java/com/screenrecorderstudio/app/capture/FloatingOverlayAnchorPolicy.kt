package com.screenrecorderstudio.app.capture

/** Window movement policy that keeps the collapsed launcher pinned to its chosen edge. */
internal object FloatingOverlayAnchorPolicy {
    data class Origin(val x: Int, val y: Int)

    fun resizedOrigin(
        currentX: Int,
        currentY: Int,
        oldWidth: Int,
        oldHeight: Int,
        newWidth: Int,
        newHeight: Int,
        dockLeft: Boolean
    ): Origin {
        val widthDelta = newWidth - oldWidth
        val heightDelta = newHeight - oldHeight
        return Origin(
            x = if (dockLeft) currentX else currentX - widthDelta,
            y = currentY - heightDelta / 2
        )
    }
}
