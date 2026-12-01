package com.screenrecorderstudio.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportStoragePolicyTest {
    @Test
    fun requiresSpaceForTempAndPublishedCopyPlusHeadroom() {
        assertEquals(328L * 1024L * 1024L, ExportStoragePolicy.requiredBytes(100L * 1024L * 1024L))
    }

    @Test
    fun acceptsEnoughSpace() {
        assertTrue(ExportStoragePolicy.hasSpace(400L * 1024L * 1024L, 100L * 1024L * 1024L))
    }

    @Test
    fun rejectsInsufficientSpace() {
        assertFalse(ExportStoragePolicy.hasSpace(200L * 1024L * 1024L, 100L * 1024L * 1024L))
    }

    @Test
    fun requiresSpaceOnBothTemporaryAndFinalOutputVolumes() {
        val enough = 400L * 1024L * 1024L
        val short = 200L * 1024L * 1024L
        val source = 100L * 1024L * 1024L
        assertTrue(ExportStoragePolicy.hasSpaceOnBothVolumes(enough, enough, source))
        assertFalse(ExportStoragePolicy.hasSpaceOnBothVolumes(short, enough, source))
        assertFalse(ExportStoragePolicy.hasSpaceOnBothVolumes(enough, short, source))
    }
}
