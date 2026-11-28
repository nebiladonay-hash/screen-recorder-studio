package com.screenrecorderstudio.app.capture

internal object TouchIndicatorPolicy {
    const val SETTING_NAME = "show_touches"
    const val ENABLED = 1
    const val DISABLED = 0

    fun normalizeOriginalValue(value: Int): Int =
        if (value == ENABLED) ENABLED else DISABLED
}
