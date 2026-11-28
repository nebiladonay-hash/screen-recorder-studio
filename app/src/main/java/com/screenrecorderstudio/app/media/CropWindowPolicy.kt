package com.screenrecorderstudio.app.media

internal data class CropWindow(val left: Float, val right: Float, val bottom: Float, val top: Float)

internal object CropWindowPolicy {
    const val TARGET_ASPECT_RATIO = 9f / 16f

    /** Horizontal position is 0=left, 1=right; vertical position is 0=top, 1=bottom. */
    fun calculate(
        sourceWidth: Int,
        sourceHeight: Int,
        horizontalPosition: Float = 0.5f,
        verticalPosition: Float = 0.5f
    ): CropWindow {
        require(sourceWidth > 0 && sourceHeight > 0)
        val sourceAspect = sourceWidth.toFloat() / sourceHeight.toFloat()
        val visibleWidth = if (sourceAspect > TARGET_ASPECT_RATIO) TARGET_ASPECT_RATIO / sourceAspect else 1f
        val visibleHeight = if (sourceAspect < TARGET_ASPECT_RATIO) sourceAspect / TARGET_ASPECT_RATIO else 1f
        val halfWidth = visibleWidth.coerceIn(0.01f, 1f)
        val halfHeight = visibleHeight.coerceIn(0.01f, 1f)
        val x = horizontalPosition.coerceIn(0f, 1f)
        val y = verticalPosition.coerceIn(0f, 1f)
        val centerX = -1f + halfWidth + (2f - 2f * halfWidth) * x
        val centerY = 1f - halfHeight - (2f - 2f * halfHeight) * y
        return CropWindow(centerX - halfWidth, centerX + halfWidth, centerY - halfHeight, centerY + halfHeight)
    }
}
