package com.screenrecorderstudio.app.media

internal data class ResolvedTrimRange(val startMs: Long, val endMs: Long)

internal object VideoTrimRange {
    fun resolve(startMs: Long, endMs: Long, durationMs: Long): ResolvedTrimRange {
        require(durationMs > 0L) { "Video duration must be positive" }
        val start = startMs.coerceIn(0L, durationMs - 1L)
        val end = if (endMs <= 0L) durationMs else endMs.coerceAtMost(durationMs)
        require(end > start) { "Trim end must be after trim start" }
        return ResolvedTrimRange(start, end)
    }
}
