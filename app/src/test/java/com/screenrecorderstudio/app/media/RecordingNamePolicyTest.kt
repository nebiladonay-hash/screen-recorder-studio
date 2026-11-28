package com.screenrecorderstudio.app.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordingNamePolicyTest {
    @Test
    fun addsMp4Extension() {
        assertEquals("My recording.mp4", RecordingNamePolicy.toDisplayName("My recording"))
    }

    @Test
    fun removesExistingExtensionWithoutDuplicatingIt() {
        assertEquals("Launch capture.mp4", RecordingNamePolicy.toDisplayName("Launch capture.MP4"))
    }

    @Test
    fun replacesUnsafePathAndFilenameCharacters() {
        assertEquals("Family Trip.mp4", RecordingNamePolicy.toDisplayName("Family/Trip"))
        assertEquals("Screen capture.mp4", RecordingNamePolicy.toDisplayName("Screen:capture"))
    }

    @Test
    fun rejectsBlankNames() {
        assertNull(RecordingNamePolicy.toDisplayName("   "))
        assertNull(RecordingNamePolicy.toDisplayName("////"))
    }

    @Test
    fun limitsBaseNameLength() {
        val result = RecordingNamePolicy.toDisplayName("a".repeat(120))
        assertEquals(84, result?.length)
        assertEquals(".mp4", result?.takeLast(4))
    }
}
