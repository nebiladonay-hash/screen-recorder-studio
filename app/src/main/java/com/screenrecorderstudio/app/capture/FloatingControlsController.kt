package com.screenrecorderstudio.app.capture

import android.content.Context
import android.graphics.PixelFormat
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.roundToInt

private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle
        get() = registry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    fun start() {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun destroy() {
        registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }
}

class FloatingControlsController(
    context: Context,
    private val microphoneAvailable: Boolean,
    private val onPause: () -> Unit,
    private val onResume: () -> Unit,
    private val onMicrophoneToggle: () -> Unit,
    private val onMark: () -> Unit,
    private val onStop: () -> Unit,
    private val onError: (String, Throwable?) -> Unit = { _, _ -> },
    private val recording: Boolean = true,
    private val onStartRecording: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(WindowManager::class.java)
    private var window: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var pausedState by mutableStateOf(false)
    private var microphoneMutedState by mutableStateOf(false)

    fun show(): Boolean {
        if (window != null) return true
        if (!Settings.canDrawOverlays(appContext)) {
            onError("Allow Screen Recorder Studio to display over other apps to show the floating controls.", null)
            return false
        }

        val owner = OverlayLifecycleOwner()
        val overlay = ComposeView(appContext).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FloatingRadialMenu(
                    recording = recording,
                    paused = pausedState,
                    microphoneAvailable = microphoneAvailable,
                    microphoneMuted = microphoneMutedState,
                    onPause = onPause,
                    onResume = onResume,
                    onStop = onStop,
                    onMicrophoneToggle = onMicrophoneToggle,
                    onMarker = onMark,
                    onStartRecording = onStartRecording,
                    onDragWindow = ::moveWindow
                )
            }
        }
        val windowSize = if (recording) dp(224) else dp(80)
        val layout = WindowManager.LayoutParams(
            windowSize,
            if (recording) dp(212) else dp(80),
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

        return try {
            owner.start()
            windowManager.addView(overlay, layout)
            window = overlay
            params = layout
            lifecycleOwner = owner
            true
        } catch (error: Exception) {
            owner.destroy()
            Log.e(TAG, "Unable to attach floating recording controls", error)
            window = null
            params = null
            lifecycleOwner = null
            onError(
                "Android could not display the floating controls: ${error.message ?: error.javaClass.simpleName}",
                error
            )
            false
        }
    }

    fun setPaused(value: Boolean) {
        pausedState = value
    }

    fun setMicrophoneMuted(value: Boolean) {
        microphoneMutedState = value
    }

    fun hide() {
        val current = window
        lifecycleOwner?.destroy()
        if (current != null) {
            runCatching { windowManager.removeView(current) }
        }
        window = null
        params = null
        lifecycleOwner = null
    }

    private fun moveWindow(deltaX: Int, deltaY: Int) {
        val current = window ?: return
        val layout = params ?: return
        val metrics = appContext.resources.displayMetrics
        val margin = dp(8)
        val width = current.width.takeIf { it > 0 } ?: if (recording) dp(224) else dp(80)
        val height = current.height.takeIf { it > 0 } ?: if (recording) dp(212) else dp(80)
        val maxX = (metrics.widthPixels - width - margin).coerceAtLeast(margin)
        val maxY = (metrics.heightPixels - height - margin).coerceAtLeast(margin)
        layout.x = (layout.x + deltaX).coerceIn(margin, maxX)
        layout.y = (layout.y + deltaY).coerceIn(margin, maxY)
        runCatching { windowManager.updateViewLayout(current, layout) }
            .onFailure { Log.w(TAG, "Unable to reposition floating controls", it) }
    }

    private fun dp(value: Int): Int =
        (value * appContext.resources.displayMetrics.density).roundToInt()

    companion object {
        private const val TAG = "FloatingControls"
    }
}
