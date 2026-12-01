package com.screenrecorderstudio.app.capture

internal data class CaptureDimensions(val width: Int, val height: Int)

internal object CaptureSizePolicy {
    /** Fit inside edge limits without changing the captured region's aspect ratio. */
    fun fit(sourceWidth: Int, sourceHeight: Int, maxShortSide: Int, maxLongSide: Int, allowUpscale: Boolean = false): CaptureDimensions {
        require(sourceWidth > 0 && sourceHeight > 0)
        require(maxShortSide >= 2 && maxLongSide >= 2)
        val scale = minOf(
            if (allowUpscale) Float.MAX_VALUE else 1f,
            maxShortSide.toFloat() / minOf(sourceWidth, sourceHeight),
            maxLongSide.toFloat() / maxOf(sourceWidth, sourceHeight)
        )
        val width = ((sourceWidth * scale).toInt() / 2) * 2
        val height = ((sourceHeight * scale).toInt() / 2) * 2
        return CaptureDimensions(width.coerceAtLeast(2), height.coerceAtLeast(2))
    }
}
