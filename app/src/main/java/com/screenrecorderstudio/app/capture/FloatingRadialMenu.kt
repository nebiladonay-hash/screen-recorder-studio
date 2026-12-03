package com.screenrecorderstudio.app.capture

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.screenrecorderstudio.app.ui.theme.RecorderPalette

private val RecordRed = RecorderPalette.Primary
private val WaterGlass = Color(0x8038B6C8)
private val ActionSurface = Color(0xFF38383D)

@Composable
fun FloatingRadialMenu(
    recording: Boolean,
    paused: Boolean,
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
    facecamShape: String = FacecamOptionsPolicy.RECTANGLE,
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
    onWindowSizeChanged: (width: Int, height: Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var pendingDockAfterCollapse by remember { mutableStateOf(false) }
    var facecamOptionsExpanded by remember { mutableStateOf(false) }
    val dragScale by animateFloatAsState(
        targetValue = if (dragging) 1.18f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "floatingDragScale"
    )
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "floatingMenuProgress"
    )
    val launcherSize by animateDpAsState(
        targetValue = if (expanded) 48.dp else 40.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "floatingLauncherSize"
    )
    LaunchedEffect(progress, pendingDockAfterCollapse) {
        if (pendingDockAfterCollapse && !expanded && progress <= 0.001f) {
            pendingDockAfterCollapse = false
            onDragEnd()
        }
    }
    // Keep overlay bounds stable during transitions. Animate content, not the Android window.
    // Per-frame WRAP_CONTENT changes trigger WindowManager relayouts and cause visible jitter.
    val containerWidth = if (recording) 188.dp else if (expanded) 180.dp else 48.dp
    val containerHeight = if (recording) 44.dp else if (expanded) 156.dp else 48.dp

    val dragModifier = Modifier.pointerInput(Unit) {
        var remainderX = 0f
        var remainderY = 0f
        detectDragGestures(
            onDragStart = {
                remainderX = 0f
                remainderY = 0f
                dragging = true
                onDragStart()
            },
            onDragEnd = {
                dragging = false
                if (expanded) {
                    pendingDockAfterCollapse = true
                    expanded = false
                } else {
                    onDragEnd()
                }
            },
            onDragCancel = {
                dragging = false
                if (expanded) {
                    pendingDockAfterCollapse = true
                    expanded = false
                } else {
                    onDragEnd()
                }
            }
        ) { change, amount ->
            change.consume()
            remainderX += amount.x
            remainderY += amount.y
            val deltaX = remainderX.toInt()
            val deltaY = remainderY.toInt()
            if (deltaX != 0 || deltaY != 0) {
                onDragWindow(deltaX, deltaY)
                remainderX -= deltaX
                remainderY -= deltaY
            }
        }
    }

    Box(
        modifier = Modifier
            .size(width = containerWidth, height = containerHeight)
            .onSizeChanged { onWindowSizeChanged(it.width, it.height) },
        contentAlignment = Alignment.Center
    ) {
        if (!recording) {
            // Keep only the three frequent idle actions: screenshot, record and library.
            RadialAction(
                offsetX = (-64).dp,
                offsetY = (-48).dp,
                progress = progress,
                description = "Take screenshot",
                icon = Icons.Filled.CameraAlt,
                background = ActionSurface
            ) {
                expanded = false
                onScreenshot()
            }
            RadialAction(
                offsetX = 0.dp,
                offsetY = (-58).dp,
                progress = progress,
                description = "Start screen recording",
                icon = Icons.Filled.Videocam,
                background = RecordRed
            ) {
                expanded = false
                onStartRecordingWithDelay(0)
            }
            RadialAction(
                offsetX = 64.dp,
                offsetY = (-48).dp,
                progress = progress,
                description = "Open recording library",
                icon = Icons.Filled.VideoLibrary,
                background = ActionSurface
            ) {
                expanded = false
                onOpenLibrary()
            }
            RadialAction(
                offsetX = 0.dp,
                offsetY = 54.dp,
                progress = progress,
                description = "Draw on screen",
                icon = Icons.Filled.Brush,
                background = ActionSurface
            ) {
                expanded = false
                onDrawScreen()
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(launcherSize)
                    .graphicsLayer {
                        scaleX = dragScale
                        scaleY = dragScale
                    }
                    .then(dragModifier)
                    .clickable { expanded = !expanded }
                    .semantics {
                        contentDescription = if (expanded) "Collapse floating controls" else "Expand floating controls"
                    },
                shape = CircleShape,
                color = RecordRed.copy(alpha = if (expanded) 1f else 0.72f),
                shadowElevation = if (expanded) 7.dp else 2.dp,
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
                    .align(Alignment.Center)
                    .graphicsLayer {
                        scaleX = dragScale
                        scaleY = dragScale
                    }
                    .then(dragModifier)
                    .semantics { contentDescription = "Recording controls" },
                shape = RoundedCornerShape(24.dp),
                color = WaterGlass,
                shadowElevation = 3.dp,
                tonalElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactControl(
                        description = if (!microphoneAvailable) "Microphone unavailable" else if (microphoneMuted) "Unmute microphone" else "Mute microphone",
                        icon = if (!microphoneAvailable || microphoneMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        enabled = microphoneAvailable,
                        onClick = onMicrophoneToggle
                    )
                    Spacer(Modifier.size(5.dp))
                    CompactControl(
                        description = "Draw on screen",
                        icon = Icons.Filled.Brush,
                        onClick = onDrawScreen
                    )
                    Spacer(Modifier.size(5.dp))
                    Box {
                        CompactControl(
                            description = "Facecam options",
                            icon = Icons.Filled.Videocam,
                            background = if (facecamEnabled) RecordRed else ActionSurface,
                            onClick = { facecamOptionsExpanded = true }
                        )
                        DropdownMenu(
                            expanded = facecamOptionsExpanded,
                            onDismissRequest = { facecamOptionsExpanded = false },
                            containerColor = RecorderPalette.LightSurface,
                            shadowElevation = 8.dp
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (facecamEnabled) "Turn facecam off" else "Turn facecam on",
                                        color = Color(0xFF171717)
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (facecamEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                                        contentDescription = null,
                                        tint = RecordRed
                                    )
                                },
                                onClick = {
                                    facecamOptionsExpanded = false
                                    onFacecamToggle()
                                }
                            )
                            HorizontalDivider(color = Color(0xFFE7E7E7))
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
            .align(Alignment.Center)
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
