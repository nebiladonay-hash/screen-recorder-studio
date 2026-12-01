package com.screenrecorderstudio.app.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RtmpStreamPolicyTest {
    @Test fun acceptsRtmpAndRtmpsEndpoints() {
        assertTrue(RtmpStreamPolicy.isValidEndpoint("rtmp://live.example.com/app/stream-key"))
        assertTrue(RtmpStreamPolicy.isValidEndpoint("rtmps://live.example.com:443/app/stream-key"))
    }
    @Test fun rejectsUnsupportedOrMalformedEndpoints() {
        assertFalse(RtmpStreamPolicy.isValidEndpoint(""))
        assertFalse(RtmpStreamPolicy.isValidEndpoint("https://example.com/live/key"))
        assertFalse(RtmpStreamPolicy.isValidEndpoint("rtmp:///live/key"))
        assertFalse(RtmpStreamPolicy.isValidEndpoint("rtmp://live.example.com"))
        assertFalse(RtmpStreamPolicy.isValidEndpoint("rtmp://live.example.com/live/key with spaces"))
        assertFalse(RtmpStreamPolicy.isValidEndpoint("rtmp://live.example.com/live/key?token=unexpected"))
        assertFalse(RtmpStreamPolicy.isValidEndpoint("rtmp://live.example.com/live/key#fragment"))
    }
    @Test fun requestsAudioPermissionsOnlyForAudioModes() {
        assertFalse(RtmpStreamPolicy.requiresMicrophonePermission(RtmpStreamPolicy.AUDIO_NONE))
        assertTrue(RtmpStreamPolicy.requiresMicrophonePermission(RtmpStreamPolicy.AUDIO_INTERNAL))
        assertTrue(RtmpStreamPolicy.requiresMicrophoneForegroundService(RtmpStreamPolicy.AUDIO_MIX))
        assertFalse(RtmpStreamPolicy.requiresMicrophoneForegroundService(RtmpStreamPolicy.AUDIO_INTERNAL))
    }
    @Test fun streamResolutionIsEvenAndCapped() {
        assertEquals(720 to 1280, StreamResolutionPolicy.dimensions(1080, 1920))
        assertEquals(1280 to 720, StreamResolutionPolicy.dimensions(1920, 1080))
        val (width, height) = StreamResolutionPolicy.dimensions(1440, 3040)
        assertTrue(width % 2 == 0 && height % 2 == 0)
        assertEquals(1280, maxOf(width, height))
    }
    @Test fun composesServerUrlAndSeparateStreamKey() {
        assertEquals(
            "rtmps://live.example.com:443/app/my-secret-key",
            RtmpStreamPolicy.composeEndpoint("rtmps://live.example.com:443/app/", "my-secret-key")
        )
        assertEquals(
            "rtmp://live.example.com/live/key",
            RtmpStreamPolicy.composeEndpoint("rtmp://live.example.com/live", "key")
        )
    }

    @Test fun rejectsMissingOrMalformedStreamKey() {
        assertNull(RtmpStreamPolicy.composeEndpoint("rtmp://live.example.com/app", ""))
        assertNull(RtmpStreamPolicy.composeEndpoint("https://live.example.com/app", "key"))
        assertNull(RtmpStreamPolicy.composeEndpoint("rtmp://live.example.com/app", "key with spaces"))
        assertNull(RtmpStreamPolicy.composeEndpoint("rtmp://live.example.com/app", "/key"))
        assertNull(RtmpStreamPolicy.composeEndpoint("rtmp://live.example.com/app", "key?token=unexpected"))
        assertNull(RtmpStreamPolicy.composeEndpoint("rtmp://live.example.com/app", "key#fragment"))
    }

}
