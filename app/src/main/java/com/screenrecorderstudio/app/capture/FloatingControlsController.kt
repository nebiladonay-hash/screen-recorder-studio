package com.screenrecorderstudio.app.capture

import android.content.Context
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

class FloatingControlsController(
    context: Context,
    private val microphoneAvailable: Boolean,
    private val onPause: () -> Unit,
    private val onResume: () -> Unit,
    private val onMicrophoneToggle: () -> Unit,
    private val onMark: () -> Unit,
    private val onStop: () -> Unit
) {
    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(WindowManager::class.java)
    private var window: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private var pausedState by mutableStateOf(false)
    private var microphoneMutedState by mutableStateOf(false)

    fun show() {
        if (window != null || !Settings.canDrawOverlays(appContext)) return
        val overlay = ComposeView(appContext).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                FloatingRadialMenu(
                    paused = pausedState,
                    microphoneAvailable = microphoneAvailable,
                    microphoneMuted = microphoneMutedState,
                    onPause = onPause,
                    onResume = onResume,
                    onStop = onStop,
                    onMicrophoneToggle = onMicrophoneToggle,
                    onMarker = onMark,
                    onDragWindow = ::moveWindow
                )
            }
        }
        val layout = WindowManager.LayoutParams(
            dp(224),
            dp(212),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(160)
        }
        try {
            windowManager.addView(overlay, layout)
            window = overlay
            params = layout
        } catch (_: SecurityException) {
            window = null
            params = null
        } catch (_: IllegalStateException) {
            window = null
            params = null
        }
    }

    fun setPaused(value: Boolean) {
        pausedState = value
    }

    fun setMicrophoneMuted(value: Boolean) {
        microphoneMutedState = value
    }

    fun hide() {
        val current = window ?: return
        runCatching { windowManager.removeView(current) }
        window = null
        params = null
    }

    private fun moveWindow(deltaX: Int, deltaY: Int) {
        val current = window ?: return
        val layout = params ?: return
        val metrics = appContext.resources.displayMetrics
        val margin = dp(8)
        val width = current.width.takeIf { it > 0 } ?: dp(224)
        val height = current.height.takeIf { it > 0 } ?: dp(212)
        val maxX = (metrics.widthPixels - width - margin).coerceAtLeast(margin)
        val maxY = (metrics.heightPixels - height - margin).coerceAtLeast(margin)
        layout.x = (layout.x + deltaX).coerceIn(margin, maxX)
        layout.y = (layout.y + deltaY).coerceIn(margin, maxY)
        runCatching { windowManager.updateViewLayout(current, layout) }
    }

    private fun dp(value: Int): Int =
        (value * appContext.resources.displayMetrics.density).roundToInt()
}
