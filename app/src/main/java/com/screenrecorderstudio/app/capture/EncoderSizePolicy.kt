package com.screenrecorderstudio.app.capture

import kotlin.math.abs

/** Pure sizing helpers shared by hardware encoder selection and JVM tests. */
internal object EncoderSizePolicy {
    fun alignDown(value: Int, alignment: Int): Int {
        require(value > 0)
        require(alignment > 0)
        return (value / alignment) * alignment
    }

    /**
     * Returns only the encoder-aligned form of the requested dimensions.
     * It never scales the selected preset down to a different quality tier.
     */
    fun alignedRequestedSize(
        width: Int,
        height: Int,
        widthAlignment: Int,
        heightAlignment: Int,
        tolerance: Double = 0.03
    ): Pair<Int, Int>? {
        require(width > 0 && height > 0)
        val alignedWidth = alignDown(width, widthAlignment)
        val alignedHeight = alignDown(height, heightAlignment)
        if (alignedWidth < 2 || alignedHeight < 2) return null
        if (!preservesAspectRatio(width, height, alignedWidth, alignedHeight, tolerance)) return null
        return alignedWidth to alignedHeight
    }

    /** Reject materially distorted downscaled candidates; the explicit safe fallback is separate. */
    fun preservesAspectRatio(
        sourceWidth: Int,
        sourceHeight: Int,
        candidateWidth: Int,
        candidateHeight: Int,
        tolerance: Double = 0.03
    ): Boolean {
        require(sourceWidth > 0 && sourceHeight > 0)
        require(candidateWidth > 0 && candidateHeight > 0)
        val sourceAspect = sourceWidth.toDouble() / sourceHeight
        val candidateAspect = candidateWidth.toDouble() / candidateHeight
        return abs(candidateAspect / sourceAspect - 1.0) <= tolerance
    }
}
