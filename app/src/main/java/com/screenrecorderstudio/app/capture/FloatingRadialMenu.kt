package com.screenrecorderstudio.app.capture

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.screenrecorderstudio.app.ui.theme.RecorderPalette

private val RecordRed = RecorderPalette.Primary
private val MenuSurface = Color(0xFF26262A)
private val ActionSurface = Color(0xFF303137)
private val DrawSurface = Color(0xFF4A292E)

@Composable
fun FloatingRadialMenu(
    recording: Boolean,
    dockLeft: Boolean = false,
    expanded: Boolean = false,
    launcherOffsetY: Int = 0,
    bubbleDimmed: Boolean = false,
    onExpandedChange: (Boolean) -> Unit = {},
    onCollapseAnimationFinished: () -> Unit = {},
    paused: Boolean,
    elapsedMs: Long = 0L,
    microphoneAvailable: Boolean,
    microphoneMuted: Boolean,
    internalAudioAvailable: Boolean = false,
    internalAudioMuted: Boolean = false,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onDiscard: () -> Unit,
    onMicrophoneToggle: () -> Unit,
    onInternalAudioToggle: () -> Unit = {},
    onDrawScreen: () -> Unit = {},
    onFacecamToggle: () -> Unit = {},
    facecamEnabled: Boolean = false,
    facecamShape: String = FacecamOptionsPolicy.CIRCLE,
    onFacecamShapeChanged: (String) -> Unit = {},
    onMarker: () -> Unit,
    onStartRecording: () -> Unit,
    onStartRecordingWithMicrophone: () -> Unit,
    onStartRecordingWithDelay: (Int) -> Unit = { onStartRecording() },
    onStartRecordingWithMicrophoneAndDelay: (Int) -> Unit = { onStartRecordingWithMicrophone() },
    onOpenApp: () -> Unit,
    onScreenshot: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenLibrary: () -> Unit = onOpenApp,
    onOpenLiveStream: () -> Unit = {},
    onDismiss: () -> Unit = {},
    onDragWindow: (deltaX: Int, deltaY: Int) -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
    onWindowSizeChanged: (width: Int, height: Int) -> Unit = { _, _ -> }
) {
    val actionOffsets = FloatingMenuGeometry.radialActionOffsets(72f, dockLeft)
    val elapsedSeconds = elapsedMs.coerceAtLeast(0L) / 1_000L
    val timerLabel = "%02d:%02d".format(elapsedSeconds / 60L, elapsedSeconds % 60L)
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(FloatingMenuMotionPolicy.COLLAPSE_DURATION_MS.toInt(),
            easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "floatingMenuProgress",
        finishedListener = { if (it == 0f) onCollapseAnimationFinished() }
    )
    val bubbleAlpha by animateFloatAsState(
        targetValue = if (bubbleDimmed) FloatingMenuMotionPolicy.BUBBLE_IDLE_ALPHA else 1f,
        animationSpec = tween(FloatingMenuMotionPolicy.BUBBLE_FADE_DURATION_MS.toInt()),
        label = "floatingBubbleIdleAlpha"
    )
    val dragModifier = Modifier.pointerInput(Unit) {
        var remainderX = 0f
        var remainderY = 0f
        detectDragGestures(
            onDragStart = { remainderX = 0f; remainderY = 0f; onDragStart() },
            onDragEnd = onDragEnd,
            onDragCancel = onDragEnd
        ) { change, amount ->
            change.consume()
            remainderX += amount.x
            remainderY += amount.y
            val dx = remainderX.toInt()
            val dy = remainderY.toInt()
            if (dx != 0 || dy != 0) {
                onDragWindow(dx, dy)
                remainderX -= dx
                remainderY -= dy
            }
        }
    }
    // Keep the expanded host alive until the fan has fully converged. Shrinking it
    // at the start of collapse moves the launcher while its actions are still animating.
    val fanVisible = expanded || progress > 0f
    val windowWidth = if (fanVisible) 204.dp else 48.dp
    val windowHeight = if (fanVisible) if (recording) 226.dp else 204.dp else 48.dp
    Box(
        modifier = Modifier.size(width = windowWidth, height = windowHeight)
            .onSizeChanged { onWindowSizeChanged(it.width, it.height) },
        contentAlignment = Alignment.Center
    ) {
        if (recording) {
            RadialAction(0.dp, (-56).dp, progress,
                bubbleAlpha = bubbleAlpha,
                if (paused) "Resume recording" else "Pause recording",
                if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, ActionSurface) {
                onExpandedChange(false); if (paused) onResume() else onPause()
            }
            RadialAction(56.dp, 0.dp, progress, "Stop and save recording", Icons.Filled.Stop, RecordRed, bubbleAlpha = bubbleAlpha) {
                onExpandedChange(false); onStop()
            }
            RadialAction((-56).dp, 0.dp, progress, "Add recording marker", Icons.Filled.Flag, ActionSurface, bubbleAlpha = bubbleAlpha) {
                onExpandedChange(false); onMarker()
            }
            if (microphoneAvailable) {
                RadialAction((-56).dp, (-56).dp, progress,
                bubbleAlpha = bubbleAlpha,
                    if (microphoneMuted) "Unmute microphone" else "Mute microphone",
                    if (microphoneMuted) Icons.Filled.MicOff else Icons.Filled.Mic, ActionSurface) {
                    onExpandedChange(false); onMicrophoneToggle()
                }
            }
            if (internalAudioAvailable) {
                RadialAction(56.dp, (-56).dp, progress,
                bubbleAlpha = bubbleAlpha,
                    if (internalAudioMuted) "Unmute app audio" else "Mute app audio",
                    if (internalAudioMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp, ActionSurface) {
                    onExpandedChange(false); onInternalAudioToggle()
                }
            }
            RadialAction((-80).dp, (-80).dp, progress, "Draw on screen", Icons.Filled.Edit, DrawSurface, bubbleAlpha = bubbleAlpha) {
                onExpandedChange(false); onDrawScreen()
            }
            RadialAction(80.dp, (-80).dp, progress, "Toggle facecam overlay", Icons.Filled.Videocam, ActionSurface, bubbleAlpha = bubbleAlpha) {
                onExpandedChange(false); onFacecamToggle()
            }
            RadialAction(56.dp, 56.dp, progress, "Discard recording", Icons.Filled.Delete, RecordRed, bubbleAlpha = bubbleAlpha) {
                onExpandedChange(false); onDiscard()
            }
            RadialAction(0.dp, 82.dp, progress, "Hide floating controls", Icons.Filled.VisibilityOff, ActionSurface, bubbleAlpha = bubbleAlpha) {
                onExpandedChange(false); onDismiss()
            }
            RadialAction((-56).dp, 56.dp, progress, "Open recording library", Icons.Filled.VideoLibrary, ActionSurface, bubbleAlpha = bubbleAlpha) {
                onExpandedChange(false); onOpenLibrary()
            }
            RadialAction(0.dp, 112.dp, progress, "Take screenshot", Icons.Filled.CameraAlt, ActionSurface, bubbleAlpha = bubbleAlpha) {
                onExpandedChange(false); onScreenshot()
            }
        } else {
            RadialAction(actionOffsets[0].x.dp, actionOffsets[0].y.dp, progress,
                bubbleAlpha = bubbleAlpha,
                "Start screen recording", Icons.Filled.Circle, RecordRed) {
                onExpandedChange(false); onStartRecordingWithDelay(0)
            }
            RadialAction(actionOffsets[1].x.dp, actionOffsets[1].y.dp, progress,
                bubbleAlpha = bubbleAlpha,
                if (microphoneMuted) "Turn microphone on" else "Turn microphone off",
                if (microphoneMuted) Icons.Filled.MicOff else Icons.Filled.Mic, ActionSurface) {
                onExpandedChange(false); onMicrophoneToggle()
            }
            RadialAction(actionOffsets[2].x.dp, actionOffsets[2].y.dp, progress,
                bubbleAlpha = bubbleAlpha,
                if (facecamEnabled) "Turn facecam off" else "Choose facecam shape",
                Icons.Filled.Videocam, ActionSurface) {
                onExpandedChange(false); onFacecamToggle()
            }
            RadialAction(actionOffsets[3].x.dp, actionOffsets[3].y.dp, progress,
                bubbleAlpha = bubbleAlpha,
                "Open settings", Icons.Filled.Settings, ActionSurface) {
                onExpandedChange(false); onOpenSettings()
            }
        }
        Surface(
            modifier = Modifier.size(42.dp)
                .graphicsLayer { alpha = bubbleAlpha }
                .then(dragModifier)
                .clickable { onExpandedChange(!expanded) }
                .semantics { contentDescription = if (expanded) "Close floating controls" else "Open floating controls" },
            shape = CircleShape,
            color = if (recording) MenuSurface else RecordRed,
            shadowElevation = if (bubbleDimmed) 2.dp else 10.dp,
            tonalElevation = 0.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (recording && !expanded) {
                    Text(timerLabel, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                } else {
                    Icon(if (expanded) Icons.Filled.Close else Icons.Filled.Videocam,
                        contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun BoxScope.RadialAction(
    offsetX: Dp,
    offsetY: Dp,
    progress: Float,
    bubbleAlpha: Float = 1f,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    background: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val visual = FloatingMenuMotionPolicy.actionVisuals(progress)
    Surface(
        modifier = Modifier.align(Alignment.Center)
            .offset(x = offsetX * visual.offsetFraction, y = offsetY * visual.offsetFraction)
            .graphicsLayer { alpha = visual.alpha * bubbleAlpha; scaleX = visual.scale; scaleY = visual.scale }
            .size(36.dp)
            .clickable(enabled = enabled && progress > 0.92f, onClick = onClick)
            .semantics { contentDescription = description },
        shape = CircleShape,
        color = if (enabled) background else ActionSurface.copy(alpha = 0.45f),
        shadowElevation = 4.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
        }
    }
}
