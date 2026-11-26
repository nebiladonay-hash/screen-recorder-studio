package com.screenrecorderstudio.app.media

internal data class ResolvedTrimRange(val startMs: Long, val endMs: Long)

internal object VideoTrimRange {
    private const val MIN_TRIM_DURATION_MS = 34L
    fun resolve(startMs: Long, endMs: Long, durationMs: Long): ResolvedTrimRange {
        require(durationMs > 0L) { "Video duration must be positive" }
        val start = startMs.coerceIn(0L, durationMs - 1L)
        val end = if (endMs <= 0L) durationMs else endMs.coerceAtMost(durationMs)
        require(end - start >= MIN_TRIM_DURATION_MS) { "Trim range must contain at least one 30 fps frame" }
        return ResolvedTrimRange(start, end)
    }
}
