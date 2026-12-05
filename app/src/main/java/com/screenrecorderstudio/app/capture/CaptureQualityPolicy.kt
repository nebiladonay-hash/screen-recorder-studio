package com.screenrecorderstudio.app.capture

/**
 * Centralized capture preset constraints. A preset defines the desired maximum dimensions;
 * the encoder selection stage adapts those dimensions and frame rate to the device's capabilities.
 */
/**
 * Minimum physical RAM required before offering the explicit 4K capture preset.
 * Shared by the quality policy and capture engine.
 */
internal const val MIN_4K_RAM_BYTES = 8L * 1024L * 1024L * 1024L

internal object CaptureQualityPolicy {
    const val KEY_HIGH_QUALITY_REWARD_PENDING = "capture_high_quality_reward_pending"
    const val KEY_HIGH_QUALITY_SESSION_ACTIVE = "capture_high_quality_session_active"
    fun maxShortSide(mode: String): Int {
        return when (mode) {
            "480" -> 480
            "720", "auto" -> 720
            "1080" -> 1080
            "2k" -> 1440
            "4k" -> 2160
            else -> 720
        }
    }

    fun maxLongSide(mode: String): Int {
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

    fun normalizeFrameRate(value: Int): Int = when (value) {
        24, 60 -> value
        else -> 30
    }

    fun availableQualityModes(canRecord4k: Boolean): Set<String> =
        if (canRecord4k) setOf("auto", "480", "720", "1080", "2k", "4k")
        else setOf("auto", "480", "720", "1080", "2k")

    fun requiresHighQualityReward(qualityMode: String, frameRate: Int): Boolean =
        qualityMode == "2k" || qualityMode == "4k" || normalizeFrameRate(frameRate) == 60

    fun canStartFromOverlay(
        qualityMode: String,
        frameRate: Int,
        hasPendingReward: Boolean
    ): Boolean = !requiresHighQualityReward(qualityMode, frameRate) || hasPendingReward

    fun bitrate(width: Int, height: Int, frameRate: Int, mode: String): Int {
        val manual = when (mode) {
            "4" -> 4_000_000L
            "8" -> 8_000_000L
            "12" -> 12_000_000L
            "16" -> 16_000_000L
            // A 10 Mbps 720p30 baseline, scaled for encoded pixels and frame rate.
            else -> (
                10_000_000L * width.toLong() * height.toLong() * normalizeFrameRate(frameRate) /
                    (720L * 1280L * 30L)
                )
        }
        return manual.coerceIn(750_000L, 50_000_000L).toInt()
    }
}
