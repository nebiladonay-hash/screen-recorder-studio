package com.screenrecorderstudio.app.capture

import kotlin.math.roundToInt

/** Pure sizing rules for a user-resizable floating facecam window. */
internal object FacecamOverlaySizePolicy {
    const val DEFAULT_WIDTH_DP = 180
    const val MIN_WIDTH_DP = 112
    const val MAX_WIDTH_DP = 280

    fun scaledWidthPx(currentWidthPx: Int, scaleFactor: Float, density: Float): Int {
        if (currentWidthPx <= 0 || !scaleFactor.isFinite() || scaleFactor <= 0f || density <= 0f) {
            return currentWidthPx
        }
        val scaledDp = (currentWidthPx * scaleFactor / density).roundToInt()
            .coerceIn(MIN_WIDTH_DP, MAX_WIDTH_DP)
        return (scaledDp * density).roundToInt()
    }

    fun heightPx(widthPx: Int, shape: String): Int =
        if (FacecamOptionsPolicy.normalizeShape(shape) == FacecamOptionsPolicy.CIRCLE) {
            widthPx
        } else {
            (widthPx * 3) / 4
        }

    fun centeredOffset(currentOffset: Int, oldSizePx: Int, newSizePx: Int): Int =
        currentOffset - (newSizePx - oldSizePx) / 2

    fun widthDp(widthPx: Int, density: Float): Int {
        if (widthPx <= 0 || density <= 0f) return DEFAULT_WIDTH_DP
        return (widthPx / density).roundToInt().coerceIn(MIN_WIDTH_DP, MAX_WIDTH_DP)
    }
}
