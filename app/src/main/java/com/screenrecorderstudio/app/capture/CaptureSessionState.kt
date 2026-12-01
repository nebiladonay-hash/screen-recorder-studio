package com.screenrecorderstudio.app.capture

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-process source of truth for the current capture session.
 * ScreenCaptureService publishes; Activity and overlay UI observe.
 */
data class CaptureSessionSnapshot(
    val active: Boolean = false,
    val paused: Boolean = false,
    val stopping: Boolean = false,
    val elapsedMs: Long = 0L
)

object CaptureSessionState {
    private val mutableState = MutableStateFlow(CaptureSessionSnapshot())
    val state: StateFlow<CaptureSessionSnapshot> = mutableState.asStateFlow()

    fun publish(active: Boolean, paused: Boolean, stopping: Boolean, elapsedMs: Long) {
        mutableState.value = CaptureSessionSnapshot(
            active = active,
            paused = paused,
            stopping = stopping,
            elapsedMs = elapsedMs.coerceAtLeast(0L)
        )
    }
}
