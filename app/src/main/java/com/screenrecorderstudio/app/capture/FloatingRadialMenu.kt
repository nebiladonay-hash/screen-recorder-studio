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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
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
private val MenuSurface = Color(0xFF292929)

@Composable
fun FloatingRadialMenu(
    paused: Boolean,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onMarker: () -> Unit,
    onDragWindow: (deltaX: Int, deltaY: Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 45f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "recordFabRotation"
    )
    val springSpec = spring<androidx.compose.ui.unit.Dp>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMedium
    )

    Box(Modifier.size(216.dp)) {
        RadialAction(
            Modifier.offset(
                x = animateDpAsState(if (expanded) 8.dp else 80.dp, springSpec, label = "stopX").value,
                y = animateDpAsState(if (expanded) 22.dp else 80.dp, springSpec, label = "stopY").value
            ),
            expanded, "Stop recording",
            { Icon(Icons.Filled.Stop, contentDescription = null, tint = Color.White) }
        ) { expanded = false; onStop() }

        RadialAction(
            Modifier.offset(
                x = animateDpAsState(if (expanded) 84.dp else 80.dp, springSpec, label = "pauseX").value,
                y = animateDpAsState(if (expanded) 4.dp else 80.dp, springSpec, label = "pauseY").value
            ),
            expanded, if (paused) "Resume recording" else "Pause recording",
            {
                Icon(
                    if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = null,
                    tint = Color.White
                )
            }
        ) { expanded = false; if (paused) onResume() else onPause() }

        RadialAction(
            Modifier.offset(
                x = animateDpAsState(if (expanded) 160.dp else 80.dp, springSpec, label = "markerX").value,
                y = animateDpAsState(if (expanded) 22.dp else 80.dp, springSpec, label = "markerY").value
            ),
            expanded, "Add recording marker",
            { Icon(Icons.Filled.Flag, contentDescription = null, tint = Color.White) }
        ) { expanded = false; onMarker() }

        FloatingActionButton(
            onClick = { expanded = !expanded },
            modifier = Modifier
                .offset(80.dp, 80.dp)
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

@Composable
private fun RadialAction(
    modifier: Modifier,
    visible: Boolean,
    description: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        if (visible) 1f else 0.45f,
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
            .clickable(enabled = visible, onClick = onClick)
            .semantics { contentDescription = description },
        shape = CircleShape,
        color = MenuSurface,
        shadowElevation = 6.dp,
        tonalElevation = 2.dp
    ) {
        Box(contentAlignment = Alignment.Center) { icon() }
    }
}
