package com.screenrecorderstudio.app.media

internal object ExportStoragePolicy {
    const val MINIMUM_HEADROOM_BYTES = 128L * 1024L * 1024L

    fun requiredBytes(sourceBytes: Long): Long {
        val safeSourceBytes = sourceBytes.coerceAtLeast(0L)
        return if (safeSourceBytes > (Long.MAX_VALUE - MINIMUM_HEADROOM_BYTES) / 2L) {
            Long.MAX_VALUE
        } else {
            safeSourceBytes * 2L + MINIMUM_HEADROOM_BYTES
        }
    }

    fun hasSpace(availableBytes: Long, sourceBytes: Long): Boolean =
        availableBytes >= requiredBytes(sourceBytes)

    fun hasSpaceOnBothVolumes(
        temporaryAvailableBytes: Long,
        destinationAvailableBytes: Long,
        estimatedSourceBytes: Long
    ): Boolean {
        val required = requiredBytes(estimatedSourceBytes)
        return temporaryAvailableBytes >= required && destinationAvailableBytes >= required
    }
}
