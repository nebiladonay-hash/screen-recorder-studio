package com.screenrecorderstudio.app.capture

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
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
import androidx.compose.ui.draw.rotate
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
import kotlinx.coroutines.delay
import com.screenrecorderstudio.app.ui.theme.RecorderPalette

private val RecordRed = RecorderPalette.Primary
private val WaterGlass = Color(0x8038B6C8)
private val MenuSurface = Color(0xFF26262A)
private val ActionSurface = Color(0xFF38383D)

@Composable
fun FloatingRadialMenu(
    recording: Boolean,
    paused: Boolean,
    microphoneAvailable: Boolean,
    microphoneMuted: Boolean,
    internalAudioAvailable: Boolean = false,
    internalAudioMuted: Boolean = false,
    elapsedMs: Long,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onDiscard: () -> Unit,
    onHide: () -> Unit,
    onMicrophoneToggle: () -> Unit,
    onInternalAudioToggle: () -> Unit = {},
    onDrawScreen: () -> Unit = {},
    onFacecamToggle: () -> Unit = {},
    onMarker: () -> Unit,
    onStartRecording: () -> Unit,
    onStartRecordingWithMicrophone: () -> Unit,
    onOpenApp: () -> Unit,
    onScreenshot: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenLibrary: () -> Unit = onOpenApp,
    onOpenLiveStream: () -> Unit = {},
    onDragWindow: (deltaX: Int, deltaY: Int) -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
    onWindowSizeChanged: (width: Int, height: Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var faded by remember { mutableStateOf(false) }
    var activityTick by remember { mutableStateOf(0) }
    var startDelaySeconds by remember { mutableStateOf(0) }
    var countdownRemaining by remember { mutableStateOf<Int?>(null) }
    var countdownStartsWithMicrophone by remember { mutableStateOf(false) }
    fun registerInteraction() {
        faded = false
        activityTick += 1
    }
    LaunchedEffect(countdownRemaining) {
        val remaining = countdownRemaining ?: return@LaunchedEffect
        if (remaining <= 0) {
            countdownRemaining = null
            if (countdownStartsWithMicrophone) {
                countdownStartsWithMicrophone = false
                onStartRecordingWithMicrophone()
            } else {
                onStartRecording()
            }
        } else {
            delay(1_000L)
            countdownRemaining = remaining - 1
        }
    }
    LaunchedEffect(recording) {
        if (recording) countdownRemaining = null
    }
    LaunchedEffect(recording, expanded, activityTick) {
        if (recording && !expanded) {
            delay(3_000)
            faded = true
        } else {
            faded = false
        }
    }
    val overlayAlpha by animateFloatAsState(
        targetValue = if (faded && recording && !expanded) 0.2f else 1f,
        animationSpec = androidx.compose.animation.core.tween(durationMillis = 220),
        label = "floatingControlIdleAlpha"
    )
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(
            durationMillis = 160,
            easing = androidx.compose.animation.core.FastOutSlowInEasing
        ),
        label = "radialMenuProgress"
    )

    val dragModifier = Modifier.pointerInput(recording) {
        var remainderX = 0f
        var remainderY = 0f
        detectDragGestures(
            onDragStart = {
                remainderX = 0f
                remainderY = 0f
                registerInteraction()
                onDragStart()
            },
            onDragEnd = onDragEnd,
            onDragCancel = onDragEnd
        ) { change, amount ->
            change.consume()
            remainderX += amount.x
            remainderY += amount.y
            val deltaX = remainderX.toInt()
            val deltaY = remainderY.toInt()
            if (deltaX != 0 || deltaY != 0) {
                registerInteraction()
                onDragWindow(deltaX, deltaY)
                remainderX -= deltaX
                remainderY -= deltaY
            }
        }
    }

    Box(
        modifier = Modifier
            .size(
                width = if (recording) if (expanded) 244.dp else 156.dp else if (expanded) 224.dp else 56.dp,
                height = if (recording && expanded) 272.dp else if (expanded) 264.dp else 56.dp
            )
            .graphicsLayer { alpha = overlayAlpha }
            .onSizeChanged { onWindowSizeChanged(it.width, it.height) },
        contentAlignment = Alignment.Center
    ) {
        if (recording) {
            RadialAction(
                offsetX = 0.dp,
                offsetY = (-56).dp,
                progress = progress,
                description = if (paused) "Resume recording" else "Pause recording",
                icon = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                background = ActionSurface
            ) {
                if (paused) onResume() else onPause()
                expanded = false
            }
            RadialAction(
                offsetX = 56.dp,
                offsetY = 0.dp,
                progress = progress,
                description = "Stop and save recording",
                icon = Icons.Filled.Stop,
                background = RecordRed
            ) {
                expanded = false
                onStop()
            }
            RadialAction(
                offsetX = (-56).dp,
                offsetY = 0.dp,
                progress = progress,
                description = "Add recording marker",
                icon = Icons.Filled.Flag,
                background = ActionSurface
            ) {
                onMarker()
                expanded = false
            }
            if (microphoneAvailable) {
                RadialAction(
                    offsetX = (-56).dp,
                    offsetY = (-56).dp,
                    progress = progress,
                    description = if (microphoneMuted) "Unmute microphone" else "Mute microphone",
                    icon = if (microphoneMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                    background = ActionSurface
                ) {
                    onMicrophoneToggle()
                    expanded = false
                }
            }
            if (internalAudioAvailable) {
                RadialAction(
                    offsetX = 56.dp,
                    offsetY = (-56).dp,
                    progress = progress,
                    description = if (internalAudioMuted) "Unmute app audio" else "Mute app audio",
                    icon = if (internalAudioMuted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                    background = ActionSurface
                ) {
                    onInternalAudioToggle()
                    expanded = false
                }
            }
            RadialAction(
                offsetX = 80.dp,
                offsetY = (-80).dp,
                progress = progress,
                description = "Toggle facecam overlay",
                icon = Icons.Filled.Videocam,
                background = ActionSurface
            ) {
                expanded = false
                onFacecamToggle()
            }
            RadialAction(
                offsetX = (-80).dp,
                offsetY = (-80).dp,
                progress = progress,
                description = "Draw on screen",
                icon = Icons.Filled.Edit,
                background = ActionSurface
            ) {
                expanded = false
                onDrawScreen()
            }
            RadialAction(
                offsetX = 56.dp,
                offsetY = 56.dp,
                progress = progress,
                description = "Discard recording",
                icon = Icons.Filled.Delete,
                background = RecordRed
            ) {
                expanded = false
                onDiscard()
            }
            RadialAction(
                offsetX = 0.dp,
                offsetY = 80.dp,
                progress = progress,
                description = "Hide floating controls",
                icon = Icons.Filled.VisibilityOff,
                background = ActionSurface
            ) {
                expanded = false
                onHide()
            }
            RadialAction(
                offsetX = (-56).dp,
                offsetY = 56.dp,
                progress = progress,
                description = "Open Screen Recorder Studio",
                icon = Icons.Filled.VideoLibrary,
                background = ActionSurface
            ) {
                expanded = false
                onOpenApp()
            }
            RadialAction(
                offsetX = 0.dp,
                offsetY = 112.dp,
                progress = progress,
                description = "Take screenshot",
                icon = Icons.Filled.CameraAlt,
                background = ActionSurface
            ) {
                expanded = false
                onScreenshot()
            }
        } else {
            // Idle controls fan out as an upper semicircle, keeping the trigger bubble
            // visible as the anchor just like dedicated screen-recorder utilities.
            RadialAction(
                offsetX = (-72).dp,
                offsetY = (-28).dp,
                progress = progress,
                description = "Take screenshot",
                icon = Icons.Filled.CameraAlt,
                background = ActionSurface
            ) {
                expanded = false
                onScreenshot()
            }
            RadialAction(
                offsetX = (-56).dp,
                offsetY = (-72).dp,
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
                offsetY = (-76).dp,
                progress = progress,
                description = if (countdownRemaining != null) "Cancel recording countdown" else "Start screen recording",
                icon = Icons.Filled.Circle,
                background = RecordRed,
                label = countdownRemaining?.toString() ?: if (startDelaySeconds > 0) "${startDelaySeconds}s" else null
            ) {
                expanded = false
                if (countdownRemaining != null) {
                    countdownRemaining = null
                } else if (startDelaySeconds > 0) {
                    countdownRemaining = startDelaySeconds
                } else {
                    onStartRecording()
                }
            }
            RadialAction(
                offsetX = 0.dp,
                offsetY = (-120).dp,
                progress = progress,
                description = "Recording start timer: ${if (startDelaySeconds == 0) "off" else "$startDelaySeconds seconds"}. Tap to change.",
                icon = Icons.Filled.Timer,
                background = if (startDelaySeconds == 0) ActionSurface else RecordRed
            ) {
                startDelaySeconds = when (startDelaySeconds) {
                    0 -> 3
                    3 -> 5
                    5 -> 10
                    else -> 0
                }
                countdownRemaining = null
                countdownStartsWithMicrophone = false
            }
            RadialAction(
                offsetX = (-72).dp,
                offsetY = 28.dp,
                progress = progress,
                description = "Start recording with microphone",
                icon = Icons.Filled.Mic,
                background = ActionSurface
            ) {
                expanded = false
                if (startDelaySeconds > 0) {
                    countdownStartsWithMicrophone = true
                    countdownRemaining = startDelaySeconds
                } else {
                    onStartRecordingWithMicrophone()
                }
            }
            RadialAction(
                offsetX = 56.dp,
                offsetY = (-72).dp,
                progress = progress,
                description = "Open settings",
                icon = Icons.Filled.Settings,
                background = ActionSurface
            ) {
                expanded = false
                onOpenSettings()
            }
            RadialAction(
                offsetX = 72.dp,
                offsetY = (-28).dp,
                progress = progress,
                description = "Set up live stream",
                icon = Icons.Filled.Cast,
                background = ActionSurface
            ) {
                expanded = false
                onOpenLiveStream()
            }
            RadialAction(
                offsetX = 0.dp,
                offsetY = 76.dp,
                progress = progress,
                description = "Hide floating controls",
                icon = Icons.Filled.Close,
                background = ActionSurface
            ) {
                expanded = false
                onHide()
            }
        }

        if (recording && !expanded) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .then(dragModifier)
                    .semantics { contentDescription = "Recording controls" },
                shape = RoundedCornerShape(28.dp),
                color = WaterGlass,
                shadowElevation = 4.dp,
                tonalElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier.padding(start = 13.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatElapsed(elapsedMs),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            registerInteraction()
                            expanded = true
                        }
                    )
                    Spacer(Modifier.size(10.dp))
                    Surface(
                        modifier = Modifier.size(34.dp).clickable {
                            registerInteraction()
                            if (paused) onResume() else onPause()
                        },
                        shape = CircleShape,
                        color = ActionSurface
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                contentDescription = if (paused) "Resume recording" else "Pause recording",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Spacer(Modifier.size(7.dp))
                    Surface(
                        modifier = Modifier.size(34.dp).clickable {
                            registerInteraction()
                            onStop()
                        },
                        shape = CircleShape,
                        color = RecordRed
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Stop,
                                contentDescription = "Stop and save recording",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        } else {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(46.dp)
                    .then(dragModifier)
                    .clickable {
                        registerInteraction()
                        if (countdownRemaining != null) {
                            countdownRemaining = null
                            countdownStartsWithMicrophone = false
                        } else {
                            expanded = !expanded
                        }
                    }
                    .semantics {
                        contentDescription = if (expanded) "Close floating controls" else "Open floating controls"
                    },
                shape = CircleShape,
                color = if (recording) WaterGlass else RecordRed,
                shadowElevation = if (recording) 3.dp else 6.dp,
                tonalElevation = 0.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (recording) {
                        Text(
                            text = formatElapsed(elapsedMs),
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else if (countdownRemaining != null) {
                        Text(
                            text = countdownRemaining.toString(),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Icon(
                            imageVector = if (expanded) Icons.Filled.Close else Icons.Filled.Videocam,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(23.dp)
                        )
                    }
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
    description: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    background: Color,
    enabled: Boolean = true,
    label: String? = null,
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
            .size(40.dp)
            .clickable(enabled = enabled && progress > 0.92f, onClick = onClick)
            .semantics { contentDescription = description },
        shape = CircleShape,
        color = if (enabled) background else ActionSurface.copy(alpha = 0.45f),
        shadowElevation = 6.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (label != null) {
                Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

private fun formatElapsed(milliseconds: Long): String {
    val seconds = (milliseconds / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(seconds / 60L, seconds % 60L)
}
