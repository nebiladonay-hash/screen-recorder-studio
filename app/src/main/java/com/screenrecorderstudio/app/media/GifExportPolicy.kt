package com.screenrecorderstudio.app.media

internal data class GifExportRange(val startMs: Long, val endMs: Long) {
    val durationMs: Long get() = endMs - startMs
}

internal object GifExportPolicy {
    const val MAX_DURATION_MS = 10_000L
    const val FRAME_INTERVAL_MS = 200L
    const val MAX_FRAME_LONG_EDGE = 640

    fun resolveRange(startMs: Long, endMs: Long, sourceDurationMs: Long): GifExportRange? {
        if (sourceDurationMs <= 0L || endMs <= startMs) return null
        val start = startMs.coerceIn(0L, sourceDurationMs - 1L)
        val end = minOf(endMs, sourceDurationMs, start + MAX_DURATION_MS)
        return if (end - start >= FRAME_INTERVAL_MS) GifExportRange(start, end) else null
    }

    fun frameTimes(range: GifExportRange): List<Long> =
        if (range.durationMs <= 0L) emptyList()
        else generateSequence(range.startMs) { t -> (t + FRAME_INTERVAL_MS).takeIf { it < range.endMs } }.toList()

    fun outputSize(sourceWidth: Int, sourceHeight: Int): Pair<Int, Int> {
        require(sourceWidth > 0 && sourceHeight > 0)
        val scale = minOf(1f, MAX_FRAME_LONG_EDGE.toFloat() / maxOf(sourceWidth, sourceHeight))
        val w = (sourceWidth * scale).toInt().coerceAtLeast(2)
        val h = (sourceHeight * scale).toInt().coerceAtLeast(2)
        return (w / 2 * 2) to (h / 2 * 2)
    }
}
