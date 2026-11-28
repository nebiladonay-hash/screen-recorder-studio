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
import kotlin.math.hypot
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
    private val onInternalAudioToggle: () -> Unit = {},
    private val internalAudioAvailable: Boolean = false,
    private val onDrawScreen: () -> Unit = {},
    private val onFacecamToggle: () -> Unit = {},
    private val onMark: () -> Unit,
    private val onStop: () -> Unit,
    private val onError: (String, Throwable?) -> Unit = { _, _ -> },
    private val recording: Boolean = true,
    private val onStartRecording: () -> Unit = {},
    private val onStartRecordingWithMicrophone: () -> Unit = onStartRecording,
    private val onOpenApp: () -> Unit = {},
    private val onScreenshot: () -> Unit = {},
    private val onOpenSettings: () -> Unit = {},
    private val onOpenLibrary: () -> Unit = onOpenApp,
    private val onOpenLiveStream: () -> Unit = {},
    private val onDiscard: () -> Unit = {},
    private val onHide: () -> Unit = {},
    private val onDismiss: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(WindowManager::class.java)
    private var window: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var dismissTarget: TextView? = null
    private var dismissTargetBackground: GradientDrawable? = null
    private var pausedState by mutableStateOf(false)
    private var microphoneMutedState by mutableStateOf(false)
    private var internalAudioMutedState by mutableStateOf(false)
    private var elapsedMsState by mutableStateOf(0L)
    private var overlayWidthPx = 0
    private var overlayHeightPx = 0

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
                    internalAudioAvailable = internalAudioAvailable,
                    internalAudioMuted = internalAudioMutedState,
                    elapsedMs = elapsedMsState,
                    onPause = onPause,
                    onResume = onResume,
                    onStop = onStop,
                    onDiscard = onDiscard,
                    onHide = onHide,
                    onMicrophoneToggle = onMicrophoneToggle,
                    onInternalAudioToggle = onInternalAudioToggle,
                    onDrawScreen = onDrawScreen,
                    onFacecamToggle = onFacecamToggle,
                    onMarker = onMark,
                    onStartRecording = onStartRecording,
                    onStartRecordingWithMicrophone = onStartRecordingWithMicrophone,
                    onOpenApp = onOpenApp,
                    onScreenshot = onScreenshot,
                    onOpenSettings = onOpenSettings,
                    onOpenLibrary = onOpenLibrary,
                    onOpenLiveStream = onOpenLiveStream,
                    onDragWindow = ::moveWindow,
                    onDragStart = {},
                    onDragEnd = ::finishDrag,
                    onWindowSizeChanged = ::resizeAroundCenter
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
            x = dp(64)
            y = dp(168)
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

    fun setInternalAudioMuted(value: Boolean) {
        internalAudioMutedState = value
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

    private fun resizeAroundCenter(width: Int, height: Int) {
        val layout = params ?: run {
            overlayWidthPx = width
            overlayHeightPx = height
            return
        }
        val current = window ?: return
        if (overlayWidthPx > 0 && overlayHeightPx > 0 &&
            (width != overlayWidthPx || height != overlayHeightPx)
        ) {
            layout.x -= (width - overlayWidthPx) / 2
            layout.y -= (height - overlayHeightPx) / 2
            clampPosition(layout, width, height)
            runCatching { windowManager.updateViewLayout(current, layout) }
                .onFailure { Log.w(TAG, "Unable to resize floating controls (${it.javaClass.simpleName})") }
        }
        overlayWidthPx = width
        overlayHeightPx = height
    }

    private fun showDismissTarget() {
        if (dismissTarget != null) return
        val background = GradientDrawable().apply {
            setColor(COLOR_REMOVE_IDLE)
            cornerRadius = dp(24).toFloat()
        }
        val target = TextView(appContext).apply {
            text = "Remove"
            textSize = 13f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(android.graphics.Color.WHITE)
            gravity = Gravity.CENTER
            this.background = background
            setPadding(dp(22), 0, dp(22), 0)
            alpha = 0.78f
        }
        val targetLayout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            dp(44),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(52)
        }
        runCatching {
            windowManager.addView(target, targetLayout)
            dismissTarget = target
            dismissTargetBackground = background
        }.onFailure {
            Log.w(TAG, "Unable to show overlay removal target (${it.javaClass.simpleName})")
        }
    }

    private fun updateDismissTarget(centerX: Int, centerY: Int) {
        val target = dismissTarget ?: return
        val metrics = appContext.resources.displayMetrics
        val targetCenterX = metrics.widthPixels / 2.0
        val targetCenterY = (metrics.heightPixels - dp(52) - dp(22)).toDouble()
        val distance = hypot(centerX.toDouble() - targetCenterX, centerY.toDouble() - targetCenterY)
        val proximity = (1.0 - distance / dp(190).toDouble()).toFloat().coerceIn(0f, 1f)
        dismissTargetBackground?.setColor(blendColor(COLOR_REMOVE_IDLE, COLOR_REMOVE_ACTIVE, proximity))
        target.alpha = 0.78f + proximity * 0.22f
    }

    private fun finishDrag() {
        val layout = params
        val metrics = appContext.resources.displayMetrics
        val width = window?.width?.takeIf { it > 0 } ?: overlayWidthPx.takeIf { it > 0 } ?: dp(56)
        val height = window?.height?.takeIf { it > 0 } ?: overlayHeightPx.takeIf { it > 0 } ?: dp(56)
        val centerX = (layout?.x ?: 0) + width / 2
        val centerY = (layout?.y ?: 0) + height / 2
        val targetCenterX = metrics.widthPixels / 2.0
        val targetCenterY = (metrics.heightPixels - dp(52) - dp(22)).toDouble()
        val distance = hypot(centerX.toDouble() - targetCenterX, centerY.toDouble() - targetCenterY)
        val shouldRemove = dismissTarget != null && distance <= dp(76).toDouble()
        hideDismissTarget()
        if (shouldRemove) {
            hide()
            onDismiss()
        }
    }

    private fun hideDismissTarget() {
        val target = dismissTarget ?: return
        runCatching { windowManager.removeView(target) }
        dismissTarget = null
        dismissTargetBackground = null
    }

    private fun moveWindow(deltaX: Int, deltaY: Int) {
        val current = window ?: return
        val layout = params ?: return
        if (deltaY > 0) showDismissTarget()
        val width = current.width.takeIf { it > 0 } ?: overlayWidthPx.takeIf { it > 0 } ?: dp(56)
        val height = current.height.takeIf { it > 0 } ?: overlayHeightPx.takeIf { it > 0 } ?: dp(56)
        layout.x += deltaX
        layout.y += deltaY
        clampPosition(layout, width, height)
        runCatching { windowManager.updateViewLayout(current, layout) }
            .onFailure { Log.w(TAG, "Unable to reposition floating controls (${it.javaClass.simpleName})") }
        if (dismissTarget != null) {
            updateDismissTarget(layout.x + width / 2, layout.y + height / 2)
        }
    }

    private fun clampPosition(layout: WindowManager.LayoutParams, width: Int, height: Int) {
        val metrics = appContext.resources.displayMetrics
        val margin = dp(8)
        val maxX = (metrics.widthPixels - width - margin).coerceAtLeast(margin)
        val maxY = (metrics.heightPixels - height - margin).coerceAtLeast(margin)
        layout.x = layout.x.coerceIn(margin, maxX)
        layout.y = layout.y.coerceIn(margin, maxY)
    }

    private fun dp(value: Int): Int =
        (value * appContext.resources.displayMetrics.density).roundToInt()

    private fun blendColor(from: Int, to: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val start = (from shr shift) and 0xFF
            val end = (to shr shift) and 0xFF
            return (start + (end - start) * f).roundToInt()
        }
        return android.graphics.Color.argb(
            channel(24), channel(16), channel(8), channel(0)
        )
    }

    companion object {
        private const val TAG = "FloatingControls"
        private const val COLOR_REMOVE_IDLE = 0xFF343438.toInt()
        private const val COLOR_REMOVE_ACTIVE = 0xFFE53935.toInt()
    }
}
