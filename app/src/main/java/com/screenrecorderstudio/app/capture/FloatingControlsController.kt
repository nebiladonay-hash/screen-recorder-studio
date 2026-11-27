package com.screenrecorderstudio.app.capture

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlin.math.abs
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
    private val onStartRecording: () -> Unit = {},
    private val onDismiss: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(WindowManager::class.java)
    private var window: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var dismissTarget: TextView? = null
    private var dismissTargetParams: WindowManager.LayoutParams? = null
    private var pausedState by mutableStateOf(false)
    private var microphoneMutedState by mutableStateOf(false)
    private var elapsedMsState by mutableStateOf(0L)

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
                    elapsedMs = elapsedMsState,
                    onPause = onPause,
                    onResume = onResume,
                    onStop = onStop,
                    onMicrophoneToggle = onMicrophoneToggle,
                    onMarker = onMark,
                    onStartRecording = onStartRecording,
                    onDragWindow = ::moveWindow,
                    onDragStart = ::showDismissTarget,
                    onDragEnd = ::finishDrag
                )
            }
        }
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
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
            Log.e(TAG, "Unable to attach floating recording controls (${error.javaClass.simpleName})")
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

    fun setElapsedMs(value: Long) {
        elapsedMsState = value
    }

    fun hide() {
        hideDismissTarget()
        val current = window
        lifecycleOwner?.destroy()
        if (current != null) runCatching { windowManager.removeView(current) }
        window = null
        params = null
        lifecycleOwner = null
    }

    private fun showDismissTarget() {
        if (dismissTarget != null) return
        val target = TextView(appContext).apply {
            text = "×   Remove controls"
            textSize = 14f
            setTextColor(android.graphics.Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(android.graphics.Color.rgb(72, 42, 42))
                cornerRadius = dp(28).toFloat()
                setStroke(dp(1), android.graphics.Color.rgb(229, 57, 53))
            }
            setPadding(dp(20), 0, dp(20), 0)
        }
        val targetLayout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            dp(64),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL }
        runCatching {
            windowManager.addView(target, targetLayout)
            dismissTarget = target
            dismissTargetParams = targetLayout
        }.onFailure { Log.w(TAG, "Unable to show overlay removal target (${it.javaClass.simpleName})") }
    }

    private fun finishDrag() {
        val layout = params
        val metrics = appContext.resources.displayMetrics
        val actualWidth = window?.width?.takeIf { it > 0 } ?: dp(if (recording) 204 else 80)
        val actualHeight = window?.height?.takeIf { it > 0 } ?: dp(if (recording) 56 else 80)
        val centerX = (layout?.x ?: 0) + actualWidth / 2
        val bottom = (layout?.y ?: 0) + actualHeight
        val nearBottom = bottom >= metrics.heightPixels - dp(150)
        val nearCenter = abs(centerX - metrics.widthPixels / 2) <= dp(112)
        hideDismissTarget()
        if (nearBottom && nearCenter) {
            hide()
            onDismiss()
        }
    }

    private fun hideDismissTarget() {
        val target = dismissTarget ?: return
        runCatching { windowManager.removeView(target) }
        dismissTarget = null
        dismissTargetParams = null
    }

    private fun moveWindow(deltaX: Int, deltaY: Int) {
        val current = window ?: return
        val layout = params ?: return
        val metrics = appContext.resources.displayMetrics
        val margin = dp(8)
        val width = current.width.takeIf { it > 0 } ?: dp(if (recording) 296 else 80)
        val height = current.height.takeIf { it > 0 } ?: dp(if (recording) 112 else 80)
        val maxX = (metrics.widthPixels - width - margin).coerceAtLeast(margin)
        val maxY = (metrics.heightPixels - height - margin).coerceAtLeast(margin)
        layout.x = (layout.x + deltaX).coerceIn(margin, maxX)
        layout.y = (layout.y + deltaY).coerceIn(margin, maxY)
        runCatching { windowManager.updateViewLayout(current, layout) }
            .onFailure { Log.w(TAG, "Unable to reposition floating controls (${it.javaClass.simpleName})") }
    }

    private fun dp(value: Int): Int =
        (value * appContext.resources.displayMetrics.density).roundToInt()

    companion object {
        private const val TAG = "FloatingControls"
    }
}
