package com.screenrecorderstudio.app.capture

internal object StoragePolicy {
    const val MINIMUM_FREE_BYTES = 512L * 1024L * 1024L

    fun hasEnoughSpace(availableBytes: Long): Boolean =
        availableBytes >= MINIMUM_FREE_BYTES
}
