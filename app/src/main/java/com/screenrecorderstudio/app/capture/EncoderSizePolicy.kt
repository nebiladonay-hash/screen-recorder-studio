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
     * Returns the exact encoder-aligned form of the requested dimensions.
     * Hardware selection separately walks progressively smaller, aspect-safe sizes.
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

    /**
     * Candidate sizes are ordered from closest to requested to smallest. Dimensions only
     * decrease and aspect ratio is retained within encoder alignment tolerance.
     */
    fun fallbackSizes(width: Int, height: Int, widthAlignment: Int, heightAlignment: Int): List<Pair<Int, Int>> {
        require(width > 0 && height > 0)
        val scales = doubleArrayOf(1.0, 0.98, 0.95, 0.90, 0.85, 0.80, 0.75, 0.70, 0.65, 0.60, 0.55, 0.50, 0.45, 0.40, 0.33, 0.25)
        return scales.map { scale ->
            alignedRequestedSize(
                (width * scale).toInt().coerceAtLeast(2),
                (height * scale).toInt().coerceAtLeast(2),
                widthAlignment,
                heightAlignment,
                tolerance = 0.02
            )
        }.filterNotNull()
            .distinct()
            .sortedByDescending { candidate -> candidate.first.toLong() * candidate.second.toLong() }
    }

    /** Lower frame rates are a last-resort adaptation, never the first response. */
    fun fallbackFrameRates(requestedFrameRate: Int): List<Int> = when (requestedFrameRate) {
        60 -> listOf(60, 30, 24)
        30 -> listOf(30, 24)
        else -> listOf(24)
    }

    /** Reject materially distorted candidates. */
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
