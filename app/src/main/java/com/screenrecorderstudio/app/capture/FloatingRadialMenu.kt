package com.screenrecorderstudio.app.capture

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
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

private val RecordRed = Color(0xFFE53935)
private val MenuSurface = Color(0xFF26262A)
private val ActionSurface = Color(0xFF38383D)

@Composable
fun FloatingRadialMenu(
    recording: Boolean,
    paused: Boolean,
    microphoneAvailable: Boolean,
    microphoneMuted: Boolean,
    elapsedMs: Long,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onMicrophoneToggle: () -> Unit,
    onMarker: () -> Unit,
    onStartRecording: () -> Unit,
    onStartRecordingWithMicrophone: () -> Unit,
    onOpenApp: () -> Unit,
    onDragWindow: (deltaX: Int, deltaY: Int) -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
    onWindowSizeChanged: (width: Int, height: Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "radialMenuProgress"
    )
    val mainRotation by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "radialMainRotation"
    )

    val dragModifier = Modifier.pointerInput(recording) {
        detectDragGestures(
            onDragStart = { onDragStart() },
            onDragEnd = onDragEnd,
            onDragCancel = onDragEnd
        ) { change, amount ->
            change.consume()
            onDragWindow(amount.x.toInt(), amount.y.toInt())
        }
    }

    Box(
        modifier = Modifier
            .size(if (expanded) 164.dp else 56.dp)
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
                offsetX = 0.dp,
                offsetY = 56.dp,
                progress = progress,
                description = when {
                    !microphoneAvailable -> "Microphone unavailable"
                    microphoneMuted -> "Unmute microphone"
                    else -> "Mute microphone"
                },
                icon = if (!microphoneAvailable || microphoneMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                background = ActionSurface,
                enabled = microphoneAvailable
            ) {
                onMicrophoneToggle()
                expanded = false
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
            RadialAction(
                offsetX = (-40).dp,
                offsetY = 40.dp,
                progress = progress,
                description = "Open Screen Recorder Studio",
                icon = Icons.Filled.VideoLibrary,
                background = ActionSurface
            ) {
                expanded = false
                onOpenApp()
            }
        } else {
            RadialAction(
                offsetX = 0.dp,
                offsetY = (-56).dp,
                progress = progress,
                description = "Start screen recording",
                icon = Icons.Filled.Circle,
                background = RecordRed
            ) {
                expanded = false
                onStartRecording()
            }
            RadialAction(
                offsetX = 56.dp,
                offsetY = 0.dp,
                progress = progress,
                description = if (microphoneMuted) "Enable microphone for recording" else "Disable microphone for recording",
                icon = if (microphoneMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                background = ActionSurface
            ) {
                onMicrophoneToggle()
                expanded = false
            }
            RadialAction(
                offsetX = 0.dp,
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
                offsetX = (-56).dp,
                offsetY = 0.dp,
                progress = progress,
                description = "Start recording with microphone",
                icon = Icons.Filled.Mic,
                background = ActionSurface
            ) {
                expanded = false
                onStartRecordingWithMicrophone()
            }
        }

        Surface(
            modifier = Modifier
                .align(Alignment.Center)
                .size(48.dp)
                .then(dragModifier)
                .clickable { expanded = !expanded }
                .semantics {
                    contentDescription = if (expanded) "Close floating controls" else "Open floating controls"
                },
            shape = CircleShape,
            color = if (recording) MenuSurface else RecordRed,
            shadowElevation = 10.dp,
            tonalElevation = 2.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (recording && !expanded) {
                    Text(
                        text = formatElapsed(elapsedMs),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.Close else Icons.Filled.Videocam,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(23.dp).rotate(mainRotation)
                    )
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
            .rotate((1f - progress) * -110f)
            .size(40.dp)
            .clickable(enabled = enabled && progress > 0.92f, onClick = onClick)
            .semantics { contentDescription = description },
        shape = CircleShape,
        color = if (enabled) background else ActionSurface.copy(alpha = 0.45f),
        shadowElevation = 6.dp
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

private fun formatElapsed(milliseconds: Long): String {
    val seconds = (milliseconds / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(seconds / 60L, seconds % 60L)
}
