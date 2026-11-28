package com.screenrecorderstudio.app.capture

internal object OrientationLockPolicy {
    const val AUTO_ROTATE_ENABLED = 1
    const val AUTO_ROTATE_DISABLED = 0
    fun normalizeRotation(value: Int): Int = value.coerceIn(0, 3)
    fun normalizeAutoRotate(value: Int): Int =
        if (value == AUTO_ROTATE_ENABLED) AUTO_ROTATE_ENABLED else AUTO_ROTATE_DISABLED
}
