package com.screenrecorderstudio.app.capture

import kotlin.math.abs

/** Pure sizing helpers shared by hardware encoder selection and JVM tests. */
internal object EncoderSizePolicy {
    fun alignDown(value: Int, alignment: Int): Int {
        require(value > 0)
        require(alignment > 0)
        return (value / alignment) * alignment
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
