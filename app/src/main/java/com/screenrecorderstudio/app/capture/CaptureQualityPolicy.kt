package com.screenrecorderstudio.app.capture

/**
 * Centralized capture constraints. Explicit presets remain subject to a conservative
 * device-memory and thermal fallback before the encoder is configured.
 */
internal object CaptureQualityPolicy {
    fun maxShortSide(mode: String, lowMemory: Boolean, thermalLimited: Boolean): Int {
        val constrained = lowMemory || thermalLimited
        return when (mode) {
            "480" -> 480
            "720" -> 720
            "1080" -> if (constrained) 720 else 1080
            "4k" -> if (constrained) 720 else 2160
            else -> 720
        }
    }

    fun maxLongSide(mode: String, lowMemory: Boolean, thermalLimited: Boolean): Int {
        val constrained = lowMemory || thermalLimited
        return when (mode) {
            "480" -> 1066
            "720", "auto" -> 1600
            "1080" -> if (constrained) 1600 else 2400
            "4k" -> if (constrained) 1600 else 4800
            else -> 1600
        }
    }

    fun normalizeFrameRate(value: Int): Int = when (value) {
        24, 60 -> value
        else -> 30
    }

    fun bitrate(width: Int, height: Int, frameRate: Int, mode: String): Int {
        val manual = when (mode) {
            "4" -> 4_000_000L
            "8" -> 8_000_000L
            "12" -> 12_000_000L
            "16" -> 16_000_000L
            // Preserve detail in text-heavy screen recordings. The previous
            // pixels-per-second / 8 rate was too conservative for 720p capture.
            else -> width.toLong() * height.toLong() * normalizeFrameRate(frameRate) / 5L
        }
        return manual.coerceIn(750_000L, 50_000_000L).toInt()
    }
}
