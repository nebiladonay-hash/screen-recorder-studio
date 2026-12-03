package com.screenrecorderstudio.app.capture

/**
 * Centralized capture constraints. Explicit presets remain subject to a conservative
 * device-memory and thermal fallback before the encoder is configured.
 */
/**
 * Minimum physical RAM required before offering the explicit 4K capture preset.
 * Shared by the quality policy and capture engine.
 */
internal const val MIN_4K_RAM_BYTES = 8L * 1024L * 1024L * 1024L

internal object CaptureQualityPolicy {
    fun maxShortSide(mode: String, lowMemory: Boolean, thermalLimited: Boolean): Int {
        return when (mode) {
            "480" -> 480
            "720", "auto" -> 720
            "1080" -> 1080
            "2k" -> 1440
            "4k" -> 2160
            else -> 720
        }
    }

    fun maxLongSide(mode: String, lowMemory: Boolean, thermalLimited: Boolean): Int {
        return when (mode) {
            "480" -> 1066
            "720", "auto" -> 1600
            "1080" -> 2400
            "2k" -> 3200
            "4k" -> 4800
            else -> 1600
        }
    }

    fun unavailableReason(mode: String, lowMemory: Boolean, thermalLimited: Boolean, totalRamBytes: Long): String? {
        return when {
            mode == "1080" && (lowMemory || thermalLimited) ->
                "1080p is unavailable while this device is low on memory or thermally constrained. Choose 720p."
            mode == "2k" && (lowMemory || thermalLimited) ->
                "2K recording is temporarily unavailable while the device is low on memory or thermally constrained. Choose 1080p."
            mode == "4k" && totalRamBytes < MIN_4K_RAM_BYTES ->
                "4K recording requires at least 8 GB RAM. Choose 1080p on this device."
            mode == "4k" && lowMemory ->
                "4K recording is temporarily unavailable because available memory is low. Close other apps and try again, or choose 1080p."
            mode == "4k" && thermalLimited ->
                "4K recording is temporarily unavailable because the device is too hot. Let it cool or choose 1080p."
            else -> null
        }
    }

    fun nativeResolutionUnavailableReason(mode: String, actualShortSide: Int): String? {
        val requestedShortSide = when (mode) {
            "480" -> 480
            "720" -> 720
            "1080" -> 1080
            "2k" -> 1440
            else -> return null
        }
        if (actualShortSide >= requestedShortSide) return null
        return "This display cannot provide the selected ${requestedShortSide}p capture resolution. Choose a lower preset or Auto."
    }

    fun normalizeFrameRate(value: Int): Int = when (value) {
        24, 60 -> value
        else -> 30
    }

    fun availableQualityModes(canRecord4k: Boolean): Set<String> =
        if (canRecord4k) setOf("auto", "480", "720", "1080", "2k", "4k")
        else setOf("auto", "480", "720", "1080", "2k")

    fun requiresHighQualityReward(qualityMode: String, frameRate: Int): Boolean =
        qualityMode == "4k" || normalizeFrameRate(frameRate) == 60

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
