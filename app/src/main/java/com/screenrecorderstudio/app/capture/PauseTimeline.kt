package com.screenrecorderstudio.app.capture

/**
 * Converts monotonic timestamps into a pause-free recording timeline.
 * Kept Android-free so timestamp behavior can be unit tested.
 */
internal class PauseTimeline {
    private data class Interval(val startUs: Long, val endUs: Long)

    private val intervals = mutableListOf<Interval>()
    private var activePauseStartUs: Long? = null

    val isPaused: Boolean get() = activePauseStartUs != null

    fun pause(atUs: Long) {
        if (activePauseStartUs == null) activePauseStartUs = atUs
    }

    fun resume(atUs: Long) {
        val start = activePauseStartUs ?: return
        intervals += Interval(start, atUs.coerceAtLeast(start))
        activePauseStartUs = null
    }

    fun finish(atUs: Long) {
        resume(atUs)
    }

    fun adjustPresentationTime(
        presentationTimeUs: Long,
        firstPresentationTimeUs: Long,
        usesMonotonicClock: Boolean
    ): Long {
        val normalized = presentationTimeUs - firstPresentationTimeUs
        if (!usesMonotonicClock) return normalized.coerceAtLeast(0L)
        val removedPauseUs = intervals
            .filter { presentationTimeUs >= it.endUs }
            .sumOf { it.endUs - it.startUs }
        return (normalized - removedPauseUs).coerceAtLeast(0L)
    }

    fun activeElapsedMs(startUs: Long, nowUs: Long): Long {
        val boundedNow = nowUs.coerceAtLeast(startUs)
        val completedPauseUs = intervals.sumOf { interval ->
            val end = minOf(interval.endUs, boundedNow)
            (end - interval.startUs).coerceAtLeast(0L)
        }
        val ongoingPauseUs = activePauseStartUs?.let {
            (boundedNow - it).coerceAtLeast(0L)
        } ?: 0L
        return ((boundedNow - startUs - completedPauseUs - ongoingPauseUs).coerceAtLeast(0L)) / 1_000L
    }
}
