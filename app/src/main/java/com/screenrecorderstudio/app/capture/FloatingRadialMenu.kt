package com.screenrecorderstudio.app.capture

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Circle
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
import androidx.compose.ui.platform.LocalDensity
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
    val launcherAlignment = if (dockLeft) Alignment.CenterStart else Alignment.CenterEnd
    val launcherOffsetX = if (dockLeft) 3.dp else (-3).dp
    // Action surfaces are 36dp versus the 42dp launcher, so compensate by
    // half their 6dp size difference to keep every action centered on it.
    val actionAnchorOffsetX = if (dockLeft) 6.dp else (-6).dp
    // Controller geometry is calculated in physical pixels; convert it once here.
    val launcherOffsetYDp = with(LocalDensity.current) { launcherOffsetY.toDp() }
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
        targetValue = if (!recording && bubbleDimmed) FloatingMenuMotionPolicy.BUBBLE_IDLE_ALPHA else 1f,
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
    val windowWidth = if (fanVisible) if (recording) 210.dp else 204.dp else 48.dp
    val windowHeight = if (fanVisible) if (recording) 48.dp else 204.dp else 48.dp
    Box(
        modifier = Modifier.size(width = windowWidth, height = windowHeight)
            .onSizeChanged { onWindowSizeChanged(it.width, it.height) },
        contentAlignment = Alignment.Center
    ) {
        if (recording) {
            if (expanded || progress > 0f) {
                Surface(
                    modifier = Modifier
                        .size(width = 202.dp, height = 42.dp)
                        .then(dragModifier)
                        .clickable { onExpandedChange(false) },
                    shape = RoundedCornerShape(30.dp),
                    color = MenuSurface,
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            timerLabel,
                            color = Color.White,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(28.dp)
                        )
                        PillAction(Icons.Filled.Pause.takeIf { !paused } ?: Icons.Filled.PlayArrow,
                            if (paused) "Resume recording" else "Pause recording") {
                            onExpandedChange(false)
                            if (paused) onResume() else onPause()
                        }
                        PillAction(Icons.Filled.Stop, "Stop and save recording", RecordRed) {
                            onExpandedChange(false); onStop()
                        }
                        PillAction(Icons.Filled.Edit, "Draw on screen", DrawSurface) {
                            onExpandedChange(false); onDrawScreen()
                        }
                        PillAction(Icons.Filled.CameraAlt, "Take screenshot") {
                            onExpandedChange(false); onScreenshot()
                        }
                        PillAction(
                            if (microphoneMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            if (microphoneMuted) "Unmute microphone" else "Mute microphone"
                        ) {
                            onExpandedChange(false); onMicrophoneToggle()
                        }
                    }
                }
            }
        } else {
            RadialAction(actionOffsets[0].x.dp, actionOffsets[0].y.dp, progress, launcherAlignment, actionAnchorOffsetX, launcherOffsetYDp,
                "Start screen recording", Icons.Filled.Circle, RecordRed, bubbleAlpha = bubbleAlpha) {
                onExpandedChange(false); onStartRecordingWithDelay(0)
            }
            RadialAction(actionOffsets[1].x.dp, actionOffsets[1].y.dp, progress, launcherAlignment, actionAnchorOffsetX, launcherOffsetYDp,
                if (microphoneMuted) "Turn microphone on" else "Turn microphone off",
                if (microphoneMuted) Icons.Filled.MicOff else Icons.Filled.Mic, ActionSurface, bubbleAlpha = bubbleAlpha) {
                onExpandedChange(false); onMicrophoneToggle()
            }
            RadialAction(actionOffsets[2].x.dp, actionOffsets[2].y.dp, progress, launcherAlignment, actionAnchorOffsetX, launcherOffsetYDp,
                if (facecamEnabled) "Turn facecam off" else "Choose facecam shape",
                Icons.Filled.Videocam, ActionSurface, bubbleAlpha = bubbleAlpha) {
                onExpandedChange(false); onFacecamToggle()
            }
            RadialAction(actionOffsets[3].x.dp, actionOffsets[3].y.dp, progress, launcherAlignment, actionAnchorOffsetX, launcherOffsetYDp,
                "Open settings", Icons.Filled.Settings, ActionSurface, bubbleAlpha = bubbleAlpha) {
                onExpandedChange(false); onOpenSettings()
            }
        }
        if (!recording || (!expanded && progress <= 0f)) Surface(
            modifier = Modifier.align(launcherAlignment).offset(x = launcherOffsetX, y = launcherOffsetYDp)
                .size(42.dp)
                .then(dragModifier)
                .clickable { onExpandedChange(!expanded) }
                .semantics { contentDescription = if (expanded) "Close floating controls" else "Open floating controls" },
            shape = CircleShape,
            color = (if (recording) MenuSurface else RecordRed).copy(alpha = bubbleAlpha),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (recording && !expanded) {
                    Text(timerLabel, color = Color.White.copy(alpha = bubbleAlpha), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Filled.Videocam,
                        contentDescription = null, tint = Color.White.copy(alpha = bubbleAlpha), modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}


@Composable
private fun PillAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    background: Color = ActionSurface,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(30.dp)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        shape = CircleShape,
        color = background,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun BoxScope.RadialAction(
    offsetX: Dp,
    offsetY: Dp,
    progress: Float,
    launcherAlignment: Alignment,
    launcherOffsetX: Dp,
    launcherOffsetY: Dp,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    background: Color,
    enabled: Boolean = true,
    bubbleAlpha: Float = 1f,
    onClick: () -> Unit
) {
    val visual = FloatingMenuMotionPolicy.actionVisuals(progress)
    Surface(
        modifier = Modifier.align(launcherAlignment)
            .offset(
                x = launcherOffsetX + offsetX * visual.offsetFraction,
                y = launcherOffsetY + offsetY * visual.offsetFraction
            )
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
