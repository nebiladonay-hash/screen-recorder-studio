package com.screenrecorderstudio.app.media

/** Aspect-preserving scale that fits all source pixels inside the target canvas. */
internal object VerticalCompositionLayout {
    fun fitScale(sourceWidth: Int, sourceHeight: Int, canvasWidth: Int, canvasHeight: Int): Float {
        require(sourceWidth > 0 && sourceHeight > 0) { "Source dimensions must be positive" }
        require(canvasWidth > 0 && canvasHeight > 0) { "Canvas dimensions must be positive" }
        return minOf(
            canvasWidth.toFloat() / sourceWidth,
            canvasHeight.toFloat() / sourceHeight
        )
    }
}
