package com.screenrecorderstudio.app.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class PauseTimelineTest {
    @Test
    fun removesCompletedPauseDurationsFromMonotonicVideoPts() {
        val timeline = PauseTimeline()
        timeline.pause(3_000_000L)
        timeline.resume(5_000_000L)
        timeline.pause(7_000_000L)
        timeline.resume(8_000_000L)

        assertEquals(
            3_000_000L,
            timeline.adjustPresentationTime(6_000_000L, 1_000_000L, true)
        )
        assertEquals(
            4_000_000L,
            timeline.adjustPresentationTime(9_000_000L, 1_000_000L, true)
        )
    }

    @Test
    fun preservesRelativePtsWhenCodecDoesNotUseMonotonicClock() {
        val timeline = PauseTimeline()
        timeline.pause(3_000_000L)
        timeline.resume(5_000_000L)

        assertEquals(
            2_500_000L,
            timeline.adjustPresentationTime(3_500_000L, 1_000_000L, false)
        )
    }

    @Test
    fun activeElapsedExcludesCompletedAndOngoingPause() {
        val timeline = PauseTimeline()
        timeline.pause(3_000_000L)
        timeline.resume(5_000_000L)
        timeline.pause(7_000_000L)

        assertEquals(4_000L, timeline.activeElapsedMs(1_000_000L, 9_000_000L))
    }

    @Test
    fun repeatedPauseAndResumeCallsAreIdempotent() {
        val timeline = PauseTimeline()
        timeline.pause(2_000_000L)
        timeline.pause(3_000_000L)
        timeline.resume(4_000_000L)
        timeline.resume(5_000_000L)

        assertEquals(
            3_000_000L,
            timeline.adjustPresentationTime(5_000_000L, 1_000_000L, true)
        )
    }
}
