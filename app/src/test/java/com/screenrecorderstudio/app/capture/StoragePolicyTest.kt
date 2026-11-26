package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoragePolicyTest {
    @Test
    fun allowsRecordingAboveMinimumFreeSpace() {
        assertTrue(StoragePolicy.hasEnoughSpace(StoragePolicy.MINIMUM_FREE_BYTES + 1L))
    }

    @Test
    fun blocksRecordingBelowMinimumFreeSpace() {
        assertFalse(StoragePolicy.hasEnoughSpace(StoragePolicy.MINIMUM_FREE_BYTES - 1L))
    }
}
