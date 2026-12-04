package com.screenrecorderstudio.app.media

/** Quality presets for a user-requested MP4 export. The source aspect ratio is preserved. */
internal object VideoExportQualityPolicy {
    const val P720 = "720"
    const val P1080 = "1080"
    const val P2K = "2k"
    const val P4K = "4k"

    data class Output(
        val width: Int,
        val height: Int,
        val bitrate: Int,
        val label: String
    )

    fun output(sourceWidth: Int, sourceHeight: Int, preset: String): Output {
        require(sourceWidth > 0 && sourceHeight > 0) { "Source video dimensions must be positive." }
        val targetShortEdge = when (preset) {
            P720 -> 720
            P1080 -> 1080
            P2K -> 1440
            P4K -> 2160
            else -> throw IllegalArgumentException("Choose 720p, 1080p, 2K, or 4K.")
        }
        val scale = targetShortEdge.toDouble() / minOf(sourceWidth, sourceHeight).toDouble()
        val width = even((sourceWidth * scale).toInt())
        val height = even((sourceHeight * scale).toInt())
        val bitrate = when (preset) {
            P720 -> 8_000_000
            P1080 -> 12_000_000
            P2K -> 24_000_000
            else -> 40_000_000
        }
        val label = when (preset) {
            P720 -> "720p"
            P1080 -> "1080p"
            P2K -> "2K"
            else -> "4K"
        }
        return Output(width, height, bitrate, label)
    }

    /** 720p is the included baseline; every larger export preset requires one reward. */
    fun requiresReward(preset: String): Boolean = preset != P720

    fun isStrictlyIncreasing(outputs: List<Output>): Boolean =
        outputs.zipWithNext().all { (a, b) ->
            b.width.toLong() * b.height > a.width.toLong() * a.height &&
                b.bitrate > a.bitrate
        }

    private fun even(value: Int): Int = (value.coerceAtLeast(2) / 2) * 2
}
