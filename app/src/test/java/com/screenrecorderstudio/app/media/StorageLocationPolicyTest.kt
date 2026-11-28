package com.screenrecorderstudio.app.media

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageLocationPolicyTest {
    @Test
    fun defaultsToMoviesForUnknownValues() {
        assertEquals("Movies/Screen Recorder Studio", StorageLocationPolicy.relativePath("unknown"))
    }

    @Test
    fun selectsDcimFolder() {
        assertEquals("DCIM/Screen Recorder Studio", StorageLocationPolicy.relativePath(StorageLocationPolicy.DCIM))
    }

    @Test
    fun normalizesCaseAndQuerySlash() {
        assertEquals("dcim", StorageLocationPolicy.normalize("DCIM"))
        assertEquals("Movies/Screen Recorder Studio/", StorageLocationPolicy.queryPath(StorageLocationPolicy.MOVIES))
    }
}
