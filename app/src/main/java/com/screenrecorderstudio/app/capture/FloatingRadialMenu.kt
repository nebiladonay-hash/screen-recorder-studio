package com.screenrecorderstudio.app.capture

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.screenrecorderstudio.app.ui.theme.RecorderPalette

private val RecordRed = RecorderPalette.Primary
private val ActionSurface = Color(0xFF303137)
private val DrawSurface = Color(0xFF4A292E)

@Composable
fun FloatingRadialMenu(
    recording: Boolean,
    dockLeft: Boolean = false,
    expanded: Boolean = false,
    launcherOffsetY: Int = 0,
    onExpandedChange: (Boolean) -> Unit = {},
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
    onDragEnd: () -> Unit
) {
    val edgeAlignment = if (dockLeft) Alignment.CenterStart else Alignment.CenterEnd
    val actionOffsets = FloatingMenuGeometry.radialActionOffsets(radius = 88f, dockLeft = dockLeft)
    val elapsedSeconds = elapsedMs.coerceAtLeast(0L) / 1_000L
    val timerLabel = "%02d:%02d".format(elapsedSeconds / 60L, elapsedSeconds % 60L)
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(
            FloatingMenuMotionPolicy.COLLAPSE_DURATION_MS.toInt(),
            easing = androidx.compose.animation.core.FastOutSlowInEasing
        ),
        label = "floatingMenuProgress"
    )
    val actionProgress = ((progress - 0.72f) / 0.28f).coerceIn(0f, 1f)
    val launcherScale by animateFloatAsState(
        targetValue = if (expanded) 1.06f else 0.94f,
        animationSpec = tween(FloatingMenuMotionPolicy.COLLAPSE_DURATION_MS.toInt()),
        label = "floatingLauncherScale"
    )
    val launcherAlpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0.76f,
        animationSpec = tween(FloatingMenuMotionPolicy.COLLAPSE_DURATION_MS.toInt()),
        label = "floatingLauncherAlpha"
    )
    val dragModifier = Modifier.pointerInput(Unit) {
        var remainderX = 0f
        var remainderY = 0f
        detectDragGestures(
            onDragStart = {
                remainderX = 0f
                remainderY = 0f
                onDragStart()
            },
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

    if (recording) {
        val toolbarWidth = 40.dp + 184.dp * progress
        val toolbarHeight = 40.dp + 24.dp * progress
        Box(Modifier.fillMaxSize()) {
            Surface(
                modifier = Modifier.align(edgeAlignment)
                    .offset { IntOffset(0, launcherOffsetY) }
                    .width(toolbarWidth)
                    .height(toolbarHeight)
                    .graphicsLayer {
                        alpha = 0.76f + progress * 0.24f
                        scaleX = 0.94f + progress * 0.06f
                        scaleY = 0.94f + progress * 0.06f
                    }
                    .then(dragModifier)
                    .semantics {
                        contentDescription = if (expanded) "Recording toolbar" else "Recording timer $timerLabel"
                    },
                shape = RoundedCornerShape(28.dp),
                color = lerp(RecordRed, ActionSurface, progress),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f * progress)),
                shadowElevation = 8.dp * progress,
                tonalElevation = 0.dp
            ) {
                Box(Modifier.fillMaxSize()) {
                    // The timer moves from the compact bubble into the toolbar header.
                    Text(
                        timerLabel,
                        modifier = Modifier.align(Alignment.Center)
                            .width(48.dp)
                            .clickable { onExpandedChange(!expanded) }
                            .graphicsLayer { alpha = (1f - progress * 2f).coerceIn(0f, 1f) }
                            .semantics { contentDescription = "Recording time $timerLabel. Toggle toolbar." },
                        color = Color.White,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                    Text(
                        timerLabel,
                        modifier = Modifier.align(Alignment.TopCenter)
                            .padding(top = 2.dp)
                            .width(56.dp)
                            .graphicsLayer {
                                alpha = progress
                                scaleX = 0.9f + 0.1f * progress
                                scaleY = 0.9f + 0.1f * progress
                            }
                            .semantics { contentDescription = "Recording time $timerLabel" },
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }
            }
            Row(
                modifier = Modifier.align(edgeAlignment)
                    .offset(y = 6.dp)
                    .offset { IntOffset(0, launcherOffsetY) }
                    .width(160.dp + 64.dp * actionProgress)
                    .height(48.dp)
                    .padding(start = 8.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ToolbarAction(
                    icon = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    description = if (paused) "Resume recording" else "Pause recording",
                    tint = Color.White,
                    progress = actionProgress,
                    onClick = if (paused) onResume else onPause
                )
                ToolbarAction(
                    icon = Icons.Filled.Edit,
                    description = "Draw on screen",
                    tint = Color(0xFFFFB4AB),
                    background = DrawSurface,
                    progress = actionProgress,
                    onClick = onDrawScreen
                )
                ToolbarAction(
                    icon = Icons.Filled.Close,
                    description = "Stop recording",
                    tint = RecordRed,
                    progress = actionProgress,
                    onClick = onStop
                )
            }
        }
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            RadialAction(edgeAlignment, actionOffsets[0].x.dp, actionOffsets[0].y.dp, progress,
                "Start screen recording", Icons.Filled.FiberManualRecord, RecordRed) {
                onExpandedChange(false)
                onStartRecordingWithDelay(0)
            }
            RadialAction(edgeAlignment, actionOffsets[1].x.dp, actionOffsets[1].y.dp, progress,
                if (microphoneMuted) "Turn microphone on" else "Turn microphone off",
                Icons.Filled.Mic, ActionSurface) {
                onExpandedChange(false)
                onMicrophoneToggle()
            }
            RadialAction(edgeAlignment, actionOffsets[2].x.dp, actionOffsets[2].y.dp, progress,
                if (facecamEnabled) "Turn facecam off" else "Choose facecam shape",
                Icons.Filled.Videocam, ActionSurface) {
                onExpandedChange(false)
                onFacecamToggle()
            }
            RadialAction(edgeAlignment, actionOffsets[3].x.dp, actionOffsets[3].y.dp, progress,
                "Open settings", Icons.Filled.Settings, ActionSurface) {
                onExpandedChange(false)
                onOpenSettings()
            }
            Surface(
                modifier = Modifier.align(edgeAlignment)
                    .offset { IntOffset(0, launcherOffsetY) }
                    .size(40.dp)
                    .graphicsLayer {
                        scaleX = launcherScale
                        scaleY = launcherScale
                        alpha = launcherAlpha
                    }
                    .then(dragModifier)
                    .clickable { onExpandedChange(!expanded) }
                    .semantics {
                        contentDescription = if (expanded) "Collapse floating controls" else "Expand floating controls"
                    },
                shape = CircleShape,
                color = RecordRed,
                shadowElevation = 0.dp,
                tonalElevation = 0.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Videocam, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun ToolbarAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color,
    progress: Float,
    background: Color = Color.Transparent,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier.size(48.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.size(48.dp)
                .graphicsLayer {
                    alpha = progress
                    scaleX = progress
                    scaleY = progress
                }
                .clickable(enabled = progress > 0.9f, onClick = onClick)
                .semantics { contentDescription = description },
            shape = CircleShape,
            color = background,
            shadowElevation = 0.dp,
            tonalElevation = 0.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun BoxScope.RadialAction(
    alignment: Alignment,
    offsetX: Dp,
    offsetY: Dp,
    progress: Float,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    background: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val visuals = FloatingMenuMotionPolicy.actionVisuals(progress)
    Surface(
        modifier = Modifier.align(alignment)
            .offset(
                x = offsetX * visuals.offsetFraction,
                y = offsetY * visuals.offsetFraction
            )
            .graphicsLayer {
                alpha = visuals.alpha
                scaleX = visuals.scale
                scaleY = visuals.scale
            }
            .size(38.dp)
            .clickable(enabled = enabled && progress > 0.92f, onClick = onClick)
            .semantics { contentDescription = description },
        shape = CircleShape,
        color = if (enabled) background else ActionSurface.copy(alpha = 0.45f),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
        }
    }
}
