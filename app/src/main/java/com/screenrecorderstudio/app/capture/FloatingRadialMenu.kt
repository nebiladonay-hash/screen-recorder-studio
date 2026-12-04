package com.screenrecorderstudio.app.capture

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import com.screenrecorderstudio.app.ui.theme.RecorderPalette

private val RecordRed = RecorderPalette.Primary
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
    onDragWindow: (deltaX: Int, deltaY: Int) -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit
) {
    val edgeAlignment = if (dockLeft) Alignment.CenterStart else Alignment.CenterEnd
    val inward = if (dockLeft) 1 else -1
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(
            FloatingMenuMotionPolicy.COLLAPSE_DURATION_MS.toInt(),
            easing = androidx.compose.animation.core.FastOutSlowInEasing
        ),
        label = "floatingMenuProgress"
    )
    val launcherScale by animateFloatAsState(
        targetValue = if (expanded) 1f else 0.94f,
        animationSpec = tween(FloatingMenuMotionPolicy.COLLAPSE_DURATION_MS.toInt()),
        label = "floatingLauncherScale"
    )
    val launcherAlpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0.68f,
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

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        RadialAction(edgeAlignment, (inward * 48).dp, (-66).dp, progress,
            if (recording) if (paused) "Resume recording" else "Pause recording" else "Start screen recording",
            when { !recording -> Icons.Filled.FiberManualRecord; paused -> Icons.Filled.PlayArrow; else -> Icons.Filled.Pause },
            RecordRed) {
            onExpandedChange(false)
            if (!recording) onStartRecordingWithDelay(0) else if (paused) onResume() else onPause()
        }
        RadialAction(edgeAlignment, (inward * 88).dp, (-30).dp, progress,
            "Stop recording", Icons.Filled.Stop, ActionSurface, enabled = recording) {
            onExpandedChange(false)
            onStop()
        }
        RadialAction(edgeAlignment, (inward * 88).dp, 30.dp, progress,
            "Open settings", Icons.Filled.Settings, ActionSurface) {
            onExpandedChange(false)
            onOpenSettings()
        }
        if (recording) {
            RadialAction(edgeAlignment, (inward * 88).dp, 0.dp, progress,
                "Draw on screen", Icons.Filled.Edit, ActionSurface) {
                onExpandedChange(false)
                onDrawScreen()
            }
        }
        RadialAction(edgeAlignment, (inward * 48).dp, 66.dp, progress,
            "Open home", Icons.Filled.Home, ActionSurface) {
            onExpandedChange(false)
            onOpenApp()
        }
        Row(
            modifier = Modifier.align(edgeAlignment).offset { IntOffset(0, launcherOffsetY) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!dockLeft && recording) RecordingTimer(elapsedMs)
            Surface(
                modifier = Modifier.size(40.dp)
                    .graphicsLayer {
                        scaleX = launcherScale
                        scaleY = launcherScale
                        alpha = launcherAlpha
                    }
                    .then(dragModifier)
                    .clickable { onExpandedChange(!expanded) }
                    .semantics { contentDescription = if (expanded) "Collapse floating controls" else "Expand floating controls" },
                shape = CircleShape,
                color = RecordRed,
                shadowElevation = 0.dp,
                tonalElevation = 0.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Videocam, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            if (dockLeft && recording) RecordingTimer(elapsedMs)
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


@Composable
private fun RecordingTimer(elapsedMs: Long) {
    val totalSeconds = (elapsedMs.coerceAtLeast(0L) / 1_000L)
    val label = "%02d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
    Surface(
        color = ActionSurface,
        shape = RoundedCornerShape(10.dp),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            color = Color.White,
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}
