package com.screenrecorderstudio.app.capture

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val RecordRed = Color(0xFFE53935)
private val PillSurface = Color(0xF21C1C1E)
private val ActionSurface = Color(0xFF343438)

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
    onDragWindow: (deltaX: Int, deltaY: Int) -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "pillChevronRotation"
    )
    val dragModifier = Modifier.pointerInput(recording) {
        detectDragGestures(
            onDragStart = { onDragStart() },
            onDragEnd = { onDragEnd() },
            onDragCancel = { onDragEnd() }
        ) { change, amount ->
            change.consume()
            onDragWindow(amount.x.toInt(), amount.y.toInt())
        }
    }

    if (!recording) {
        Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
            FloatingActionButton(
                onClick = onStartRecording,
                modifier = Modifier.size(56.dp).then(dragModifier)
                    .semantics { contentDescription = "Start screen recording" },
                shape = CircleShape,
                containerColor = RecordRed,
                contentColor = Color.White
            ) {
                Icon(Icons.Filled.Videocam, contentDescription = null)
            }
        }
    } else {
        Surface(
            modifier = Modifier
                .width(if (expanded) 280.dp else 204.dp)
                .animateContentSize(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium))
                .then(dragModifier)
                .clickable { expanded = !expanded }
                .semantics { contentDescription = if (expanded) "Collapse recording controls" else "Expand recording controls" },
            shape = RoundedCornerShape(32.dp),
            color = PillSurface,
            shadowElevation = 12.dp,
            tonalElevation = 2.dp
        ) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier.size(9.dp)
                            .then(Modifier),
                    ) {
                        Surface(Modifier.size(9.dp), shape = CircleShape, color = if (paused) Color(0xFFFFB74D) else RecordRed) {}
                    }
                    Text(
                        text = if (paused) "PAUSED" else "REC",
                        color = Color.White.copy(alpha = 0.88f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        text = formatElapsed(elapsedMs),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.weight(1f))
                    Icon(
                        Icons.Filled.ExpandMore,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.82f),
                        modifier = Modifier.size(22.dp).rotate(rotation)
                    )
                }
                if (expanded) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OverlayAction(
                            description = if (paused) "Resume recording" else "Pause recording",
                            icon = { Icon(if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause, null) },
                            onClick = { if (paused) onResume() else onPause() }
                        )
                        OverlayAction(
                            description = "Stop recording",
                            background = Color(0xFF8F2927),
                            icon = { Icon(Icons.Filled.Stop, null) },
                            onClick = onStop
                        )
                        OverlayAction(
                            description = if (!microphoneAvailable || microphoneMuted) "Microphone muted" else "Mute microphone",
                            enabled = microphoneAvailable,
                            icon = { Icon(if (!microphoneAvailable || microphoneMuted) Icons.Filled.MicOff else Icons.Filled.Mic, null) },
                            onClick = onMicrophoneToggle
                        )
                        OverlayAction(
                            description = "Add recording marker",
                            icon = { Icon(Icons.Filled.Flag, null) },
                            onClick = onMarker
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayAction(
    description: String,
    background: Color = ActionSurface,
    enabled: Boolean = true,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .size(48.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        shape = CircleShape,
        color = if (enabled) background else ActionSurface.copy(alpha = 0.45f),
        shadowElevation = 3.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            androidx.compose.material3.ProvideTextStyle(
                value = androidx.compose.material3.MaterialTheme.typography.titleMedium.copy(color = Color.White),
                content = icon
            )
        }
    }
}

private fun formatElapsed(milliseconds: Long): String {
    val seconds = (milliseconds / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(seconds / 60L, seconds % 60L)
}
