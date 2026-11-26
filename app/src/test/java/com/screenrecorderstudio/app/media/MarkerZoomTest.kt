package com.screenrecorderstudio.app.media

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkerZoomTest {
    @Test
    fun noMarkerKeepsOriginalScale() {
        assertEquals(1f, MarkerZoom.factor(500L, emptyList()), 0.0001f)
    }

    @Test
    fun markerZoomEasesInHoldsAndEasesOut() {
        val markers = listOf(1_000L)
        assertEquals(1f, MarkerZoom.factor(1_000L, markers), 0.0001f)
        assertEquals(1.25f, MarkerZoom.factor(1_250L, markers), 0.0001f)
        assertEquals(1.25f, MarkerZoom.factor(2_000L, markers), 0.0001f)
        assertEquals(1f, MarkerZoom.factor(3_400L, markers), 0.0001f)
    }

    @Test
    fun overlappingMarkerWindowsUseMaximumZoomRatherThanCompoundZoom() {
        assertEquals(1.25f, MarkerZoom.factor(1_500L, listOf(1_000L, 1_200L)), 0.0001f)
    }
}
