package com.screenrecorderstudio.app.capture

import kotlin.math.max

data class FloatingDockTarget(
    val x: Int,
    val y: Int,
    val dockLeft: Boolean
)

/** Pure position policy for stable edge docking and inset-safe vertical placement. */
object FloatingDockPolicy {
    fun target(
        currentX: Int,
        currentY: Int,
        width: Int,
        height: Int,
        boundsLeft: Int,
        boundsTop: Int,
        boundsRight: Int,
        boundsBottom: Int
    ): FloatingDockTarget {
        val safeWidth = max(0, width)
        val safeHeight = max(0, height)
        val centerX = currentX + safeWidth / 2
        val boundsCenterX = boundsLeft + (boundsRight - boundsLeft) / 2
        val dockLeft = centerX < boundsCenterX
        val maxX = max(boundsLeft, boundsRight - safeWidth)
        val maxY = max(boundsTop, boundsBottom - safeHeight)
        return FloatingDockTarget(
            x = if (dockLeft) boundsLeft else maxX,
            y = currentY.coerceIn(boundsTop, maxY),
            dockLeft = dockLeft
        )
    }
}
