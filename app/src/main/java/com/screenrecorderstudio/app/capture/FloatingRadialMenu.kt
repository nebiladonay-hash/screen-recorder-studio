package com.screenrecorderstudio.app.capture

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private val RecordRed = Color(0xFFE53935)
private val MenuSurface = Color(0xFF242424)

@Composable
fun FloatingRadialMenu(
    recording: Boolean,
    paused: Boolean,
    microphoneAvailable: Boolean,
    microphoneMuted: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onMicrophoneToggle: () -> Unit,
    onMarker: () -> Unit,
    onStartRecording: () -> Unit,
    onDragWindow: (deltaX: Int, deltaY: Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "recordFabRotation"
    )
    val springSpec = spring<androidx.compose.ui.unit.Dp>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMedium
    )

    if (!recording) {
        Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
            FloatingActionButton(
                onClick = onStartRecording,
                modifier = Modifier
                    .size(56.dp)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onDragWindow(dragAmount.x.toInt(), dragAmount.y.toInt())
                        }
                    }
                    .semantics { contentDescription = "Open Screen Recorder Studio to start recording" },
                shape = CircleShape,
                containerColor = RecordRed,
                contentColor = Color.White
            ) {
                Icon(Icons.Filled.Videocam, contentDescription = null)
            }
        }
    } else {
        Box(Modifier.size(width = 224.dp, height = 212.dp)) {
            RadialAction(
                modifier = Modifier.offset(
                    x = animateDpAsState(if (expanded) 0.dp else 88.dp, springSpec, label = "stopX").value,
                    y = animateDpAsState(if (expanded) 76.dp else 152.dp, springSpec, label = "stopY").value
                ),
                visible = expanded,
                enabled = true,
                description = "Stop recording",
                icon = { Icon(Icons.Filled.Stop, contentDescription = null, tint = Color.White) },
                onClick = { expanded = false; onStop() }
            )
            RadialAction(
                modifier = Modifier.offset(
                    x = animateDpAsState(if (expanded) 48.dp else 88.dp, springSpec, label = "pauseX").value,
                    y = animateDpAsState(if (expanded) 20.dp else 152.dp, springSpec, label = "pauseY").value
                ),
                visible = expanded,
                enabled = true,
                description = if (paused) "Resume recording" else "Pause recording",
                icon = {
                    Icon(
                        if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                        contentDescription = null,
                        tint = Color.White
                    )
                },
                onClick = { if (paused) onResume() else onPause() }
            )
            RadialAction(
                modifier = Modifier.offset(
                    x = animateDpAsState(if (expanded) 128.dp else 88.dp, springSpec, label = "microphoneX").value,
                    y = animateDpAsState(if (expanded) 20.dp else 152.dp, springSpec, label = "microphoneY").value
                ),
                visible = expanded,
                enabled = microphoneAvailable,
                description = when {
                    !microphoneAvailable -> "Microphone was not enabled for this recording"
                    microphoneMuted -> "Unmute microphone"
                    else -> "Mute microphone"
                },
                icon = {
                    Icon(
                        if (!microphoneAvailable || microphoneMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        contentDescription = null,
                        tint = if (microphoneAvailable) Color.White else Color(0xFF969696)
                    )
                },
                onClick = onMicrophoneToggle
            )
            RadialAction(
                modifier = Modifier.offset(
                    x = animateDpAsState(if (expanded) 176.dp else 88.dp, springSpec, label = "markerX").value,
                    y = animateDpAsState(if (expanded) 76.dp else 152.dp, springSpec, label = "markerY").value
                ),
                visible = expanded,
                enabled = true,
                description = "Add recording marker",
                icon = { Icon(Icons.Filled.Flag, contentDescription = null, tint = Color.White) },
                onClick = onMarker
            )

            FloatingActionButton(
                onClick = { expanded = !expanded },
                modifier = Modifier
                    .offset(84.dp, 148.dp)
                    .size(56.dp)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onDragWindow(dragAmount.x.toInt(), dragAmount.y.toInt())
                        }
                    }
                    .semantics {
                        contentDescription = if (expanded) "Collapse recording controls" else "Expand recording controls"
                    },
                shape = CircleShape,
                containerColor = RecordRed,
                contentColor = Color.White
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.graphicsLayer { rotationZ = rotation })
            }
        }
    }
}

@Composable
private fun RadialAction(
    modifier: Modifier,
    visible: Boolean,
    enabled: Boolean,
    description: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        if (visible) 1f else 0.42f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "radialActionScale"
    )
    val alpha by animateFloatAsState(
        if (visible) 1f else 0f,
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "radialActionAlpha"
    )
    Surface(
        modifier = modifier
            .size(48.dp)
            .scale(scale)
            .alpha(alpha)
            .clickable(enabled = visible && enabled, onClick = onClick)
            .semantics { contentDescription = description },
        shape = CircleShape,
        color = if (enabled) MenuSurface else Color(0xFF555555),
        shadowElevation = 6.dp,
        tonalElevation = 2.dp
    ) {
        Box(contentAlignment = Alignment.Center) { icon() }
    }
}
