package com.screenrecorderstudio.app.media

internal object MarkerZoom {
    fun factor(
        timeMs: Long,
        markerTimesMs: List<Long>,
        windowMs: Long = 2_400L,
        transitionMs: Long = 250L,
        maxZoom: Float = 1.25f
    ): Float {
        if (windowMs <= 0L || transitionMs <= 0L || maxZoom <= 1f) return 1f
        var intensity = 0f
        for (markerMs in markerTimesMs) {
            val elapsed = timeMs - markerMs
            if (elapsed < 0L || elapsed > windowMs) continue
            val rampIn = (elapsed.toFloat() / transitionMs).coerceIn(0f, 1f)
            val rampOut = ((windowMs - elapsed).toFloat() / transitionMs).coerceIn(0f, 1f)
            intensity = maxOf(intensity, minOf(rampIn, rampOut))
        }
        return 1f + (maxZoom - 1f) * intensity
    }
}
