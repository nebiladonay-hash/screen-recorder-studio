package com.screenrecorderstudio.app.capture

internal object CaptureQualityPolicy {
    fun maxShortSide(mode: String, lowMemory: Boolean, thermalLimited: Boolean): Int {
        val constrained = lowMemory || thermalLimited
        return when (mode) {
            "720" -> 720
            "1080" -> if (constrained) 720 else 1080
            else -> if (constrained) 720 else 1080
        }
    }
}
