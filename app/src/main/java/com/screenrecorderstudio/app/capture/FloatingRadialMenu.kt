package com.screenrecorderstudio.app.capture

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.screenrecorderstudio.app.ui.theme.RecorderPalette

private val RecordRed = RecorderPalette.Primary
private val WaterGlass = Color(0x8038B6C8)
private val ActionSurface = Color(0xFF38383D)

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
    onDragWindow: (localX: Float, localY: Float, handleWidth: Int, handleHeight: Int) -> Unit,
    onDragStart: (localX: Float, localY: Float, handleWidth: Int, handleHeight: Int) -> Unit,
    onDragEnd: () -> Unit
) {
    var facecamOptionsExpanded by remember { mutableStateOf(false) }
    val edgeAlignment = if (dockLeft) Alignment.CenterStart else Alignment.CenterEnd
    val inwardOffset = if (dockLeft) 64.dp else (-64).dp
    val recordingToolbarWidth = if (internalAudioAvailable) 296.dp else 264.dp
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(
            durationMillis = 180,
            easing = androidx.compose.animation.core.FastOutSlowInEasing
        ),
        label = "floatingMenuProgress"
    )
    // Window dimensions and position are owned by FloatingControlsController.
    val dragModifier = Modifier.pointerInput(Unit) {
        detectDragGestures(
            onDragStart = { offset -> onDragStart(offset.x, offset.y, size.width, size.height) },
            onDragEnd = { onDragEnd() },
            onDragCancel = { onDragEnd() }
        ) { change, _ ->
            change.consume()
            onDragWindow(change.position.x, change.position.y, size.width, size.height)
        }
    }

    Box(
        modifier = Modifier.fillMaxSize().background(Color.Transparent),
        contentAlignment = Alignment.Center
    ) {
        if (!recording) {
            // The idle fan contains only the five launcher actions. Drawing is available
            // only in the active recording toolbar.
            val idleActionOffsets = listOf((-76).dp, (-38).dp, 0.dp, 38.dp, 76.dp)
            RadialAction(
                alignment = edgeAlignment,
                offsetX = inwardOffset,
                offsetY = idleActionOffsets[0],
                progress = progress,
                description = "Take screenshot",
                icon = Icons.Filled.CameraAlt,
                background = ActionSurface
            ) {
                onExpandedChange(false)
                onScreenshot()
            }
            RadialAction(
                alignment = edgeAlignment,
                offsetX = inwardOffset,
                offsetY = idleActionOffsets[1],
                progress = progress,
                description = "Open recorder settings",
                icon = Icons.Filled.Settings,
                background = ActionSurface
            ) {
                onExpandedChange(false)
                onOpenSettings()
            }
            RadialAction(
                alignment = edgeAlignment,
                offsetX = inwardOffset,
                offsetY = idleActionOffsets[2],
                progress = progress,
                description = "Start screen recording",
                icon = Icons.Filled.Videocam,
                background = RecordRed
            ) {
                onExpandedChange(false)
                onStartRecordingWithDelay(0)
            }
            RadialAction(
                alignment = edgeAlignment,
                offsetX = inwardOffset,
                offsetY = idleActionOffsets[3],
                progress = progress,
                description = "Open recording library",
                icon = Icons.Filled.VideoLibrary,
                background = ActionSurface
            ) {
                onExpandedChange(false)
                onOpenLibrary()
            }
            RadialAction(
                alignment = edgeAlignment,
                offsetX = inwardOffset,
                offsetY = idleActionOffsets[4],
                progress = progress,
                description = "Close floating controls",
                icon = Icons.Filled.Close,
                background = ActionSurface
            ) {
                onExpandedChange(false)
                onDismiss()
            }
            Surface(
                modifier = Modifier
                    .align(edgeAlignment)
                    .offset { IntOffset(0, launcherOffsetY) }
                    .size(40.dp)
                    .then(dragModifier)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onExpandedChange(!expanded) }
                    .semantics {
                        contentDescription = if (expanded) "Collapse floating controls" else "Expand floating controls"
                    },
                shape = CircleShape,
                color = RecordRed.copy(alpha = if (expanded) 1f else 0.72f),
                shadowElevation = 0.dp,
                tonalElevation = 0.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.Close else Icons.Filled.Videocam,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        } else {
            // Recording toolbar: Mic, Brush, Facecam, Pause/Resume and Stop.
            Surface(
                modifier = Modifier
                    .align(edgeAlignment)
                    .size(width = recordingToolbarWidth, height = 44.dp)
                    .then(dragModifier)
                    .semantics { contentDescription = "Recording controls" },
                shape = RoundedCornerShape(24.dp),
                color = WaterGlass,
                shadowElevation = 0.dp,
                tonalElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatOverlayElapsedTime(elapsedMs),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Spacer(Modifier.size(3.dp))
                    CompactControl(
                        description = if (!microphoneAvailable) "Microphone unavailable" else if (microphoneMuted) "Unmute microphone" else "Mute microphone",
                        icon = if (!microphoneAvailable || microphoneMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        enabled = microphoneAvailable,
                        onClick = onMicrophoneToggle
                    )
                    Spacer(Modifier.size(5.dp))
                    if (internalAudioAvailable) {
                        Spacer(Modifier.size(5.dp))
                        CompactControl(
                            description = if (internalAudioMuted) "Enable device audio" else "Mute device audio",
                            icon = if (internalAudioMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                            onClick = onInternalAudioToggle
                        )
                    }
                    Spacer(Modifier.size(5.dp))
                    CompactControl(
                        description = "Draw on screen",
                        icon = Icons.Filled.Brush,
                        onClick = onDrawScreen
                    )
                    Spacer(Modifier.size(5.dp))
                    CompactControl(
                        description = "Add recording marker",
                        icon = Icons.Filled.Flag,
                        onClick = onMarker
                    )
                    Spacer(Modifier.size(5.dp))
                    Box {
                        CompactControl(
                            description = "Facecam options",
                            icon = Icons.Filled.Videocam,
                            background = if (facecamEnabled) RecordRed else ActionSurface,
                            onClick = { facecamOptionsExpanded = !facecamOptionsExpanded }
                        )
                        DropdownMenu(
                            expanded = facecamOptionsExpanded,
                            onDismissRequest = { facecamOptionsExpanded = false },
                            containerColor = RecorderPalette.LightSurface,
                            shadowElevation = 8.dp
                        ) {
                            DropdownMenuItem(
                                text = { Text("Circle", color = Color(0xFF171717)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = if (FacecamOptionsPolicy.normalizeShape(facecamShape) == FacecamOptionsPolicy.CIRCLE)
                                            RecordRed else Color.Transparent
                                    )
                                },
                                onClick = {
                                    facecamOptionsExpanded = false
                                    onFacecamShapeChanged(FacecamOptionsPolicy.CIRCLE)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Rectangle · 4:3", color = Color(0xFF171717)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = if (FacecamOptionsPolicy.normalizeShape(facecamShape) == FacecamOptionsPolicy.RECTANGLE)
                                            RecordRed else Color.Transparent
                                    )
                                },
                                onClick = {
                                    facecamOptionsExpanded = false
                                    onFacecamShapeChanged(FacecamOptionsPolicy.RECTANGLE)
                                }
                            )
                            if (facecamEnabled) {
                                DropdownMenuItem(
                                    text = { Text("Turn facecam off", color = Color(0xFF171717)) },
                                    onClick = {
                                        facecamOptionsExpanded = false
                                        onFacecamToggle()
                                    }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.size(5.dp))
                    CompactControl(
                        description = if (paused) "Resume recording" else "Pause recording",
                        icon = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        onClick = { if (paused) onResume() else onPause() }
                    )
                    Spacer(Modifier.size(5.dp))
                    CompactControl(
                        description = "Stop and save recording",
                        icon = Icons.Filled.Stop,
                        background = RecordRed,
                        onClick = onStop
                    )
                }
            }
        }
    }
}

private fun formatOverlayElapsedTime(elapsedMs: Long): String {
    val totalSeconds = (elapsedMs.coerceAtLeast(0L) / 1_000L)
    val seconds = (totalSeconds % 60L).toInt()
    val minutes = ((totalSeconds / 60L) % 60L).toInt()
    val hours = totalSeconds / 3_600L
    val mm = minutes.toString().padStart(2, '0')
    val ss = seconds.toString().padStart(2, '0')
    return if (hours > 0L) "${hours.toString().padStart(2, '0')}:$mm:$ss" else "$mm:$ss"
}

@Composable
private fun CompactControl(
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean = true,
    background: Color = ActionSurface,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(28.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        shape = CircleShape,
        color = if (enabled) background else ActionSurface.copy(alpha = 0.45f),
        shadowElevation = 0.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun BoxScope.RadialAction(
    alignment: Alignment = Alignment.Center,
    offsetX: Dp,
    offsetY: Dp,
    progress: Float,
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    background: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .align(alignment)
            .offset(x = offsetX * progress, y = offsetY * progress)
            .graphicsLayer {
                alpha = progress
                scaleX = progress
                scaleY = progress
            }
            .size(38.dp)
            .clickable(enabled = enabled && progress > 0.92f, onClick = onClick)
            .semantics { contentDescription = description },
        shape = CircleShape,
        color = if (enabled) background else ActionSurface.copy(alpha = 0.45f),
        shadowElevation = 5.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}
