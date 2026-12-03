package com.screenrecorderstudio.app.capture

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.ComponentCallbacks
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.Choreographer
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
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
    private val facecamEnabled: Boolean = false,
    private val facecamShape: String = FacecamOptionsPolicy.CIRCLE,
    private val onFacecamShapeChanged: (String) -> Unit = {},
    private val onMark: () -> Unit,
    private val onStop: () -> Unit,
    private val onError: (String, Throwable?) -> Unit = { _, _ -> },
    private val recording: Boolean = true,
    initialElapsedMs: Long = 0L,
    private val onStartRecording: () -> Unit = {},
    private val onStartRecordingWithMicrophone: () -> Unit = onStartRecording,
    private val onStartRecordingWithDelay: (Int) -> Unit = { onStartRecording() },
    private val onStartRecordingWithMicrophoneAndDelay: (Int) -> Unit = { onStartRecordingWithMicrophone() },
    private val onOpenApp: () -> Unit = {},
    private val onScreenshot: () -> Unit = {},
    private val onOpenSettings: () -> Unit = {},
    private val onOpenLibrary: () -> Unit = onOpenApp,
    private val onOpenLiveStream: () -> Unit = {},
    private val onDiscard: () -> Unit = {},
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
    private var elapsedMsState by mutableStateOf(initialElapsedMs.coerceAtLeast(0L))
    private var microphoneMutedState by mutableStateOf(false)
    private var internalAudioMutedState by mutableStateOf(false)
    private var facecamEnabledState by mutableStateOf(facecamEnabled)
    private var facecamShapeState by mutableStateOf(FacecamOptionsPolicy.normalizeShape(facecamShape))
    private var overlayWidthPx = 0
    private var overlayHeightPx = 0
    private var configurationCallbacksRegistered = false
    private var pendingDragX = 0
    private var pendingDragY = 0
    private var lastRawPointerX = 0
    private var lastRawPointerY = 0
    private var dragFrameScheduled = false
    private var snapAnimator: ValueAnimator? = null
    private var collapsedAnchorX: Int? = null
    private var collapsedAnchorY: Int? = null
    private var dockLeftState by mutableStateOf(false)
    private val dragFrameCallback = Choreographer.FrameCallback { applyPendingDrag() }
    private val configurationCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            window?.post { restorePositionAndClamp() }
        }
        override fun onLowMemory() = Unit
    }

    fun show(): Boolean {
        if (window?.isAttachedToWindow == true) return true
        if (window != null) hide()
        if (!Settings.canDrawOverlays(appContext)) {
            onError("Allow Screen Recorder Studio to display over other apps to show the floating controls.", null)
            return false
        }

        val owner = OverlayLifecycleOwner()
        dockLeftState = appContext.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SNAP_LEFT, false)
        val overlay = ComposeView(appContext).apply {
            background = ColorDrawable(android.graphics.Color.TRANSPARENT)
            clipToOutline = false
            clipChildren = false
            clipToPadding = false
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                FloatingRadialMenu(
                    recording = recording,
                    dockLeft = dockLeftState,
                    paused = pausedState,
                    elapsedMs = elapsedMsState,
                    microphoneAvailable = microphoneAvailable,
                    microphoneMuted = microphoneMutedState,
                    internalAudioAvailable = internalAudioAvailable,
                    internalAudioMuted = internalAudioMutedState,
                    onPause = onPause,
                    onResume = onResume,
                    onStop = onStop,
                    onDiscard = onDiscard,
                    onMicrophoneToggle = onMicrophoneToggle,
                    onInternalAudioToggle = onInternalAudioToggle,
                    onDrawScreen = onDrawScreen,
                    onFacecamToggle = onFacecamToggle,
                    facecamEnabled = facecamEnabledState,
                    facecamShape = facecamShapeState,
                    onFacecamShapeChanged = onFacecamShapeChanged,
                    onMarker = onMark,
                    onStartRecording = onStartRecording,
                    onStartRecordingWithMicrophone = onStartRecordingWithMicrophone,
                    onStartRecordingWithDelay = onStartRecordingWithDelay,
                    onStartRecordingWithMicrophoneAndDelay = onStartRecordingWithMicrophoneAndDelay,
                    onOpenApp = onOpenApp,
                    onScreenshot = onScreenshot,
                    onOpenSettings = onOpenSettings,
                    onOpenLibrary = onOpenLibrary,
                    onOpenLiveStream = onOpenLiveStream,
                    onDismiss = onDismiss,
                    onDragWindow = ::moveWindow,
                    onDragStart = ::startDrag,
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
            dimAmount = 0f
            flags = flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
            x = safeBounds().left + dp(8)
            y = safeBounds().top + dp(168)
        }

        return try {
            owner.start()
            windowManager.addView(overlay, layout)
            appContext.registerComponentCallbacks(configurationCallbacks)
            configurationCallbacksRegistered = true
            window = overlay
            overlay.alpha = 1f
            params = layout
            lifecycleOwner = owner
            overlay.post { restorePositionAndClamp() }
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

    fun isVisible(): Boolean = window?.isAttachedToWindow == true

    fun setPaused(value: Boolean) {
        pausedState = value
    }

    fun setElapsedMs(value: Long) {
        elapsedMsState = value.coerceAtLeast(0L)
    }

    fun setMicrophoneMuted(value: Boolean) {
        microphoneMutedState = value
    }

    fun setInternalAudioMuted(value: Boolean) {
        internalAudioMutedState = value
    }

    fun setFacecamEnabled(value: Boolean) {
        facecamEnabledState = value
    }

    fun setFacecamShape(value: String) {
        facecamShapeState = FacecamOptionsPolicy.normalizeShape(value)
    }

    fun hide() {
        snapAnimator?.cancel()
        snapAnimator = null
        Choreographer.getInstance().removeFrameCallback(dragFrameCallback)
        dragFrameScheduled = false
        pendingDragX = 0
        pendingDragY = 0
        collapsedAnchorX = null
        collapsedAnchorY = null
        hideDismissTarget()
        if (configurationCallbacksRegistered) {
            runCatching { appContext.unregisterComponentCallbacks(configurationCallbacks) }
            configurationCallbacksRegistered = false
        }
        val current = window
        lifecycleOwner?.destroy()
        if (current != null) runCatching { windowManager.removeView(current) }
        window = null
        params = null
        lifecycleOwner = null
    }

    private fun startDrag(localX: Float, localY: Float, handleWidth: Int, handleHeight: Int) {
        snapAnimator?.cancel()
        snapAnimator = null
        window?.animate()?.cancel()
        window?.alpha = 1f
        pointerScreenPosition(localX, localY, handleWidth, handleHeight)?.let { (x, y) ->
            lastRawPointerX = x
            lastRawPointerY = y
        }
        showDismissTarget()
    }

    private fun restorePositionAndClamp() {
        val layout = params ?: return
        val current = window ?: return
        val bounds = safeBounds()
        val prefs = appContext.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE)
        val fraction = prefs.getFloat(KEY_VERTICAL_FRACTION, 0.38f).coerceIn(0f, 1f)
        val left = prefs.getBoolean(KEY_SNAP_LEFT, false)
        val width = current.width.takeIf { it > 0 } ?: dp(48)
        val height = current.height.takeIf { it > 0 } ?: dp(48)
        layout.x = if (left) bounds.left else (bounds.right - width)
        layout.y = bounds.top + ((bounds.height() - height).coerceAtLeast(0) * fraction).roundToInt()
        clampPosition(layout, width, height)
        runCatching { windowManager.updateViewLayout(current, layout) }
    }

    private fun resizeAroundCenter(width: Int, height: Int) {
        val layout = params ?: run {
            overlayWidthPx = width
            overlayHeightPx = height
            return
        }
        val current = window ?: return
        if (width <= 0 || height <= 0) return
        // Compose can report the same measured size more than once. Avoid
        // redundant WindowManager updates, which can make the overlay shimmer.
        if (width == overlayWidthPx && height == overlayHeightPx) return

        // Keep the compact launcher at the same screen coordinate while the
        // menu grows inward from its saved edge. Remember its collapsed origin
        // so an inset clamp cannot permanently shift the next collapse.
        if (overlayWidthPx > 0 && overlayHeightPx > 0) {
            val compactSize = dp(48)
            val wasExpanded = overlayWidthPx > compactSize || overlayHeightPx > compactSize
            val isExpanded = width > compactSize || height > compactSize
            val dockLeft = appContext.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_SNAP_LEFT, false)
            if (!wasExpanded && isExpanded) {
                collapsedAnchorX = layout.x
                collapsedAnchorY = layout.y
            }
            if (wasExpanded && !isExpanded) {
                layout.x = collapsedAnchorX ?: layout.x
                layout.y = collapsedAnchorY ?: layout.y
                collapsedAnchorX = null
                collapsedAnchorY = null
            } else {
                val origin = FloatingOverlayAnchorPolicy.resizedOrigin(
                    currentX = layout.x,
                    currentY = layout.y,
                    oldWidth = overlayWidthPx,
                    oldHeight = overlayHeightPx,
                    newWidth = width,
                    newHeight = height,
                    dockLeft = dockLeft
                )
                layout.x = origin.x
                layout.y = origin.y
            }
        }
        overlayWidthPx = width
        overlayHeightPx = height
        // Keep the compact launcher anchored while its action fan expands.
        // Clamping the expanded window vertically used to pull the launcher inward.
        // Only the compact state is clamped; the expanded fan may be partially clipped.
        if (width <= dp(48) && height <= dp(48)) {
            clampPosition(layout, width, height)
        }

        current.post {
            if (window === current && current.isAttachedToWindow) {
                runCatching { windowManager.updateViewLayout(current, layout) }
                    .onFailure { Log.w(TAG, "Unable to resize floating controls (layout update failed)") }
            }
        }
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
        Choreographer.getInstance().removeFrameCallback(dragFrameCallback)
        dragFrameScheduled = false
        applyPendingDrag()
        val layout = params ?: return
        val current = window ?: return
        val bounds = safeBounds()
        val width = current.width.takeIf { it > 0 } ?: overlayWidthPx.takeIf { it > 0 } ?: dp(48)
        val height = current.height.takeIf { it > 0 } ?: overlayHeightPx.takeIf { it > 0 } ?: dp(48)
        val (centerX, centerY) = launcherCenter(layout, width, height)
        val screen = appContext.resources.displayMetrics
        val targetCenterX = screen.widthPixels / 2.0
        val targetCenterY = (screen.heightPixels - dp(52) - dp(22)).toDouble()
        val distance = hypot(centerX.toDouble() - targetCenterX, centerY.toDouble() - targetCenterY)
        val shouldRemove = dismissTarget != null && distance <= dp(76).toDouble()
        hideDismissTarget()
        if (shouldRemove) {
            hide()
            onDismiss()
            return
        }

        // Dock to the nearest vertical screen edge and preserve the user's
        // release height. Do not force the bubble into a corner.
        val dockTarget = FloatingDockPolicy.target(
            currentX = layout.x,
            currentY = layout.y,
            width = width,
            height = height,
            boundsLeft = bounds.left,
            boundsTop = bounds.top,
            boundsRight = bounds.right,
            boundsBottom = bounds.bottom
        )
        val snapLeft = dockTarget.dockLeft
        val targetX = dockTarget.x
        val targetY = dockTarget.y
        val startX = layout.x
        val startY = layout.y
        current.animate().cancel()
        snapAnimator?.cancel()
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 260L
            interpolator = DecelerateInterpolator()
            addUpdateListener { value ->
                if (window !== current || !current.isAttachedToWindow) return@addUpdateListener
                val fraction = value.animatedValue as Float
                layout.x = (startX + ((targetX - startX) * fraction).roundToInt())
                    .coerceIn(bounds.left, (bounds.right - width).coerceAtLeast(bounds.left))
                layout.y = (startY + ((targetY - startY) * fraction).roundToInt())
                    .coerceIn(bounds.top, (bounds.bottom - height).coerceAtLeast(bounds.top))
                runCatching { windowManager.updateViewLayout(current, layout) }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (snapAnimator !== animation || window !== current || !current.isAttachedToWindow) return
                    layout.x = targetX
                    layout.y = targetY
                    runCatching { windowManager.updateViewLayout(current, layout) }
                    val verticalRange = (bounds.height() - height).coerceAtLeast(1)
                    val verticalFraction = ((targetY - bounds.top).toFloat() / verticalRange).coerceIn(0f, 1f)
                    appContext.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE).edit()
                        .putBoolean(KEY_SNAP_LEFT, snapLeft)
                        .putFloat(KEY_VERTICAL_FRACTION, verticalFraction)
                        .apply()
                    dockLeftState = snapLeft
                    snapAnimator = null
                }
            })
        }
        snapAnimator = animator
        animator.start()
    }

    private fun hideDismissTarget() {
        val target = dismissTarget ?: return
        runCatching { windowManager.removeView(target) }
        dismissTarget = null
        dismissTargetBackground = null
    }

    private fun moveWindow(localX: Float, localY: Float, handleWidth: Int, handleHeight: Int) {
        if (window == null) return
        val layout = params ?: return
        // Resolve local pointer coordinates against the draggable surface's position
        // inside the changing overlay window, then calculate screen-space displacement.
        val pointer = pointerScreenPosition(localX, localY, handleWidth, handleHeight) ?: return
        val deltaX = pointer.first - lastRawPointerX
        val deltaY = pointer.second - lastRawPointerY
        lastRawPointerX = pointer.first
        lastRawPointerY = pointer.second
        if (deltaX == 0 && deltaY == 0) return
        pendingDragX += deltaX
        pendingDragY += deltaY
        if (!dragFrameScheduled) {
            dragFrameScheduled = true
            Choreographer.getInstance().postFrameCallback(dragFrameCallback)
        }
    }

    private fun pointerScreenPosition(
        localX: Float,
        localY: Float,
        handleWidth: Int,
        handleHeight: Int
    ): Pair<Int, Int>? {
        val layout = params ?: return null
        val current = window ?: return null
        val rootWidth = current.width.takeIf { it > 0 } ?: overlayWidthPx
        val rootHeight = current.height.takeIf { it > 0 } ?: overlayHeightPx
        if (rootWidth <= 0 || rootHeight <= 0) return null
        val horizontalOffset = if (dockLeftState) 0 else (rootWidth - handleWidth).coerceAtLeast(0)
        val verticalOffset = ((rootHeight - handleHeight) / 2).coerceAtLeast(0)
        return (
            layout.x + horizontalOffset + localX.roundToInt()
        ) to (
            layout.y + verticalOffset + localY.roundToInt()
        )
    }

    private fun applyPendingDrag() {
        dragFrameScheduled = false
        val current = window ?: return
        val layout = params ?: return
        val deltaX = pendingDragX
        val deltaY = pendingDragY
        pendingDragX = 0
        pendingDragY = 0
        if (deltaX == 0 && deltaY == 0) return
        val width = current.width.takeIf { it > 0 } ?: overlayWidthPx.takeIf { it > 0 } ?: dp(48)
        val height = current.height.takeIf { it > 0 } ?: overlayHeightPx.takeIf { it > 0 } ?: dp(48)
        val previousX = layout.x
        val previousY = layout.y
        layout.x += deltaX
        layout.y += deltaY
        clampPosition(layout, width, height)
        val appliedX = layout.x - previousX
        val appliedY = layout.y - previousY
        collapsedAnchorX = collapsedAnchorX?.plus(appliedX)
        collapsedAnchorY = collapsedAnchorY?.plus(appliedY)
        runCatching { windowManager.updateViewLayout(current, layout) }
            .onFailure { Log.w(TAG, "Unable to reposition floating controls (${it.javaClass.simpleName})") }
        if (dismissTarget != null) {
            val (centerX, centerY) = launcherCenter(layout, width, height)
            updateDismissTarget(centerX, centerY)
        }
    }

    private fun launcherCenter(layout: WindowManager.LayoutParams, width: Int, height: Int): Pair<Int, Int> {
        val dockLeft = appContext.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SNAP_LEFT, false)
        val centerX = if (dockLeft) layout.x + dp(24) else layout.x + width - dp(24)
        return centerX to (layout.y + height / 2)
    }

    private fun safeBounds(): Rect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.maximumWindowMetrics
            val insets = metrics.windowInsets.getInsets(
                android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()
            )
            return Rect(
                metrics.bounds.left + insets.left,
                metrics.bounds.top + insets.top,
                metrics.bounds.right - insets.right,
                metrics.bounds.bottom - insets.bottom
            )
        }
        val metrics = appContext.resources.displayMetrics
        val statusId = appContext.resources.getIdentifier("status_bar_height", "dimen", "android")
        val navId = appContext.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val top = if (statusId > 0) appContext.resources.getDimensionPixelSize(statusId) else dp(24)
        val bottom = if (navId > 0) appContext.resources.getDimensionPixelSize(navId) else dp(24)
        return Rect(0, top, metrics.widthPixels, (metrics.heightPixels - bottom).coerceAtLeast(top + dp(48)))
    }

    private fun clampPosition(layout: WindowManager.LayoutParams, width: Int, height: Int) {
        val bounds = safeBounds()
        val maxX = (bounds.right - width).coerceAtLeast(bounds.left)
        val maxY = (bounds.bottom - height).coerceAtLeast(bounds.top)
        layout.x = layout.x.coerceIn(bounds.left, maxX)
        layout.y = layout.y.coerceIn(bounds.top, maxY)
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
        private const val POSITION_PREFS = "floating_control_position"
        private const val KEY_SNAP_LEFT = "snap_left"
        private const val KEY_VERTICAL_FRACTION = "vertical_fraction"
        private const val COLOR_REMOVE_IDLE = 0xFF343438.toInt()
        private const val COLOR_REMOVE_ACTIVE = 0xFFE53935.toInt()
    }
}
