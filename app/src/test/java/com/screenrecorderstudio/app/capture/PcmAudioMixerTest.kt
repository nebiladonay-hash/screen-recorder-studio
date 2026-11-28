package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class PcmAudioMixerTest {
    @Test fun mixesBothSources() {
        assertArrayEquals(shortArrayOf(1500, 500), PcmAudioMixer.mix(shortArrayOf(1000, -1000), shortArrayOf(2000, 2000), true, true))
    }
    @Test fun microphoneMuteKeepsAppAudio() {
        assertArrayEquals(shortArrayOf(2000), PcmAudioMixer.mix(shortArrayOf(10000), shortArrayOf(2000), false, true))
    }
    @Test fun silentAppAudioDoesNotReduceMicrophoneVolume() {
        assertArrayEquals(shortArrayOf(1000, -1000), PcmAudioMixer.mix(shortArrayOf(1000, -1000), shortArrayOf(0, 0), true, true))
    }
    @Test fun preservesSingleSourceLevel() {
        assertArrayEquals(shortArrayOf(12000), PcmAudioMixer.mix(shortArrayOf(12000), null, true, false))
        assertArrayEquals(shortArrayOf(-12000), PcmAudioMixer.mix(null, shortArrayOf(-12000), false, true))
    }
    @Test fun disabledSourcesProduceNoSamples() {
        assertArrayEquals(shortArrayOf(), PcmAudioMixer.mix(shortArrayOf(1), shortArrayOf(2), false, false))
    }
}
