package com.screenrecorderstudio.app.capture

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
import android.view.MotionEvent
import android.view.Choreographer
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
    private var dragFrameScheduled = false
    private var collapseResize: Runnable? = null
    private var hideAfterCollapse: Runnable? = null
    private var compactX = 0
    private var compactY = 0
    private var menuExpandedState by mutableStateOf(false)
    private var bubbleDimmedState by mutableStateOf(false)
    private var bubbleDimRunnable: Runnable? = null
    private var launcherOffsetYState by mutableStateOf(0)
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

        dockLeftState = appContext.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SNAP_LEFT, false)
        menuExpandedState = false
        bubbleDimmedState = false
        bubbleDimRunnable = null
        launcherOffsetYState = 0
        val initialWidth = dp(COMPACT_WINDOW_SIZE_DP)
        val initialHeight = dp(COMPACT_WINDOW_SIZE_DP)
        val origin = restingOrigin(initialWidth, initialHeight)
        compactX = origin.first
        compactY = origin.second
        overlayWidthPx = initialWidth
        overlayHeightPx = initialHeight

        val owner = OverlayLifecycleOwner()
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
                    expanded = menuExpandedState,
                    launcherOffsetY = launcherOffsetYState,
                    bubbleDimmed = bubbleDimmedState,
                    onExpandedChange = ::setMenuExpanded,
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
                    onCollapseAnimationFinished = ::finishCollapseAnimation
                )
            }
            setOnTouchListener { _, event ->
                if (recording) {
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> revealRecordingBubble()
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> scheduleRecordingBubbleDim()
                    }
                }
                false
            }
        }
        val layout = WindowManager.LayoutParams(
            initialWidth,
            initialHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            dimAmount = 0f
            flags = flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
            x = origin.first
            y = origin.second
        }

        return try {
            owner.start()
            windowManager.addView(overlay, layout)
            appContext.registerComponentCallbacks(configurationCallbacks)
            configurationCallbacksRegistered = true
            window = overlay
            overlay.alpha = 0f
            params = layout
            lifecycleOwner = owner
            overlay.animate().alpha(1f).setDuration(160L).start()
            if (recording) {
                overlay.post {
                    if (window === overlay && overlay.isAttachedToWindow) setMenuExpanded(true)
                }
            }
            true
        } catch (error: Exception) {
            owner.destroy()
            Log.e(TAG, "Unable to attach floating recording controls (" + error.javaClass.simpleName + ")", error)
            window = null
            params = null
            lifecycleOwner = null
            overlayWidthPx = 0
            overlayHeightPx = 0
            onError("Android could not display the floating controls: " + (error.message ?: error.javaClass.simpleName), error)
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

    fun collapseThenHide(onHidden: (() -> Unit)? = null) {
        val current = window
        if (current == null || !current.isAttachedToWindow || !menuExpandedState) {
            hide(onHidden)
            return
        }
        hideAfterCollapse?.let { current.removeCallbacks(it) }
        setMenuExpanded(false)
        val finish = Runnable {
            hideAfterCollapse = null
            hide(onHidden)
        }
        hideAfterCollapse = finish
        current.postDelayed(finish, MENU_COLLAPSE_DURATION_MS + COLLAPSE_FRAME_ALLOWANCE_MS)
    }

    fun hide(onRemoved: (() -> Unit)? = null) {
        val current = window
        collapseResize?.let { current?.removeCallbacks(it) }
        collapseResize = null
        bubbleDimRunnable?.let { current?.removeCallbacks(it) }
        bubbleDimRunnable = null
        bubbleDimmedState = false
        hideAfterCollapse?.let { current?.removeCallbacks(it) }
        hideAfterCollapse = null
        Choreographer.getInstance().removeFrameCallback(dragFrameCallback)
        dragFrameScheduled = false
        pendingDragX = 0
        pendingDragY = 0
        setBackgroundDimmed(false)
        menuExpandedState = false
        launcherOffsetYState = 0
        hideDismissTarget()
        if (configurationCallbacksRegistered) {
            runCatching { appContext.unregisterComponentCallbacks(configurationCallbacks) }
            configurationCallbacksRegistered = false
        }
        val owner = lifecycleOwner
        window = null
        params = null
        lifecycleOwner = null
        overlayWidthPx = 0
        overlayHeightPx = 0
        if (current != null && current.isAttachedToWindow) {
            current.animate().cancel()
            current.animate()
                .alpha(0f)
                .setDuration(140L)
                .withEndAction {
                    owner?.destroy()
                    runCatching { if (current.isAttachedToWindow) windowManager.removeView(current) }
                    onRemoved?.invoke()
                }
                .start()
        } else {
            owner?.destroy()
            onRemoved?.invoke()
        }
    }

    private fun revealRecordingBubble() {
        bubbleDimRunnable?.let { window?.removeCallbacks(it) }
        bubbleDimRunnable = null
        bubbleDimmedState = false
    }

    private fun scheduleRecordingBubbleDim() {
        bubbleDimRunnable?.let { window?.removeCallbacks(it) }
        bubbleDimRunnable = null
        if (!recording) return
        val current = window ?: return
        val dim = Runnable {
            bubbleDimRunnable = null
            if (window === current && current.isAttachedToWindow && !menuExpandedState) {
                bubbleDimmedState = true
            }
        }
        bubbleDimRunnable = dim
        current.postDelayed(dim, FloatingMenuMotionPolicy.BUBBLE_IDLE_DIM_DELAY_MS)
    }

    private fun startDrag() {
        // The finger owns the position; releasing must never trigger edge snapping.
        revealRecordingBubble()
        val current = window
        val wasCollapsing = collapseResize != null
        collapseResize?.let { current?.removeCallbacks(it) }
        collapseResize = null
        current?.animate()?.cancel()
        current?.alpha = 1f

        val compactSize = dp(COMPACT_WINDOW_SIZE_DP)
        if (wasCollapsing || menuExpandedState || overlayWidthPx > compactSize || overlayHeightPx > compactSize) {
            setBackgroundDimmed(false, updateWindow = false)
            applyFrame(compactX, compactY, compactSize, compactSize)
            launcherOffsetYState = 0
            menuExpandedState = false
        }
        pendingDragX = 0
        pendingDragY = 0
        showDismissTarget()
    }

    private fun setMenuExpanded(expand: Boolean) {
        val current = window ?: return
        if (!current.isAttachedToWindow) return
        if (expand && hideAfterCollapse != null) return

        if (expand) {
            revealRecordingBubble()
            collapseResize?.let { current.removeCallbacks(it) }
            collapseResize = null
            setBackgroundDimmed(false, updateWindow = false)
            val safe = safeBounds()
            val expandedWidth = dp(if (recording) RECORDING_TOOLBAR_WIDTH_DP else EXPANDED_WINDOW_WIDTH_DP)
            val expandedHeight = dp(if (recording) RECORDING_TOOLBAR_HEIGHT_DP else EXPANDED_WINDOW_HEIGHT_DP)
            val frame = FloatingMenuGeometry.expandedFrame(
                compactX = compactX,
                compactY = compactY,
                compactSize = dp(COMPACT_WINDOW_SIZE_DP),
                launcherSize = dp(LAUNCHER_SIZE_DP),
                expandedWidth = expandedWidth,
                expandedHeight = expandedHeight,
                dockLeft = dockLeftState,
                bounds = FloatingMenuGeometry.Bounds(safe.left, safe.top, safe.right, safe.bottom)
            )
            applyFrame(frame.x, frame.y, frame.width, frame.height)
            launcherOffsetYState = frame.launcherOffsetY
            menuExpandedState = true
            scheduleRecordingBubbleDim()
        } else if (menuExpandedState) {
            bubbleDimRunnable?.let { current.removeCallbacks(it) }
            bubbleDimRunnable = null
            bubbleDimmedState = false
            menuExpandedState = false
            // Keep the expanded WindowManager host stationary while Compose fades
            // and contracts the toolbar. Resize the host only after that animation.
            collapseResize?.let { current.removeCallbacks(it) }
            val compactSize = dp(COMPACT_WINDOW_SIZE_DP)
            val finishCollapse = Runnable {
                if (window !== current || !current.isAttachedToWindow || menuExpandedState) {
                    collapseResize = null
                    return@Runnable
                }
                applyFrame(compactX, compactY, compactSize, compactSize)
                launcherOffsetYState = 0
                collapseResize = null
                scheduleRecordingBubbleDim()
            }
            // Compose reports the actual end of its collapse animation.
            // Resize the WindowManager host only after the visual content is finished.
            collapseResize = finishCollapse
        }
    }

    private fun finishCollapseAnimation() {
        // The callback is animation-driven, not timer-driven. The Runnable also
        // acts as a cancellation token for drag, hide, and configuration changes.
        collapseResize?.run()
    }

    private fun setBackgroundDimmed(@Suppress("UNUSED_PARAMETER") dimmed: Boolean, updateWindow: Boolean = true) {
        // Do not dim the apps or Android System UI behind this application overlay.
        val layout = params ?: return
        val current = window
        val nextFlags = layout.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
        if (layout.flags == nextFlags && layout.dimAmount == 0f) return

        layout.flags = nextFlags
        layout.dimAmount = 0f
        if (updateWindow && current?.isAttachedToWindow == true) {
            runCatching { windowManager.updateViewLayout(current, layout) }
                .onFailure { Log.w(TAG, "Unable to clear floating-menu background dim", it) }
        }
    }

    private fun applyFrame(x: Int, y: Int, width: Int, height: Int) {
        val layout = params ?: return
        val current = window ?: return
        if (width <= 0 || height <= 0) return
        layout.x = x
        layout.y = y
        layout.width = width
        layout.height = height
        overlayWidthPx = width
        overlayHeightPx = height
        runCatching { windowManager.updateViewLayout(current, layout) }
            .onFailure { Log.e(TAG, "Unable to update floating controls window frame", it) }
    }

    private fun restingOrigin(width: Int, height: Int): Pair<Int, Int> {
        val bounds = safeBounds()
        val preferences = appContext.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE)
        val dockLeft = preferences.getBoolean(KEY_SNAP_LEFT, false)
        val horizontalFraction = preferences.getFloat(
            KEY_HORIZONTAL_FRACTION,
            if (dockLeft) 0f else 1f
        ).coerceIn(0f, 1f)
        val verticalFraction = preferences.getFloat(KEY_VERTICAL_FRACTION, 0.38f).coerceIn(0f, 1f)
        val maxX = (bounds.right - width).coerceAtLeast(bounds.left)
        val maxY = (bounds.bottom - height).coerceAtLeast(bounds.top)
        val x = bounds.left + ((maxX - bounds.left).coerceAtLeast(0) * horizontalFraction).roundToInt()
        val y = bounds.top + ((maxY - bounds.top).coerceAtLeast(0) * verticalFraction).roundToInt()
        return x.coerceIn(bounds.left, maxX) to y.coerceIn(bounds.top, maxY)
    }

    private fun restorePositionAndClamp() {
        collapseResize?.let { pending -> window?.removeCallbacks(pending) }
        collapseResize = null
        val width = dp(COMPACT_WINDOW_SIZE_DP)
        val height = dp(COMPACT_WINDOW_SIZE_DP)
        val origin = restingOrigin(width, height)
        compactX = origin.first
        compactY = origin.second
        if (menuExpandedState) {
            val safe = safeBounds()
            val frame = FloatingMenuGeometry.expandedFrame(
                compactX = compactX,
                compactY = compactY,
                compactSize = dp(COMPACT_WINDOW_SIZE_DP),
                launcherSize = dp(LAUNCHER_SIZE_DP),
                expandedWidth = dp(if (recording) RECORDING_TOOLBAR_WIDTH_DP else EXPANDED_WINDOW_WIDTH_DP),
                expandedHeight = dp(if (recording) RECORDING_TOOLBAR_HEIGHT_DP else EXPANDED_WINDOW_HEIGHT_DP),
                dockLeft = dockLeftState,
                bounds = FloatingMenuGeometry.Bounds(safe.left, safe.top, safe.right, safe.bottom)
            )
            launcherOffsetYState = frame.launcherOffsetY
            applyFrame(frame.x, frame.y, frame.width, frame.height)
        } else {
            launcherOffsetYState = 0
            applyFrame(compactX, compactY, width, height)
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
        if (params == null) return
        val current = window ?: return
        val bounds = safeBounds()
        val width = overlayWidthPx.takeIf { it > 0 } ?: dp(COMPACT_WINDOW_SIZE_DP)
        val height = overlayHeightPx.takeIf { it > 0 } ?: dp(COMPACT_WINDOW_SIZE_DP)
        val centerX = compactX + width / 2
        val centerY = compactY + height / 2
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

        // Keep the exact release coordinates. Dock side only controls which
        // direction the menu opens; it must never move the user's bubble.
        dockLeftState = centerX < bounds.left + bounds.width() / 2
        val horizontalRange = (bounds.width() - width).coerceAtLeast(1)
        val verticalRange = (bounds.height() - height).coerceAtLeast(1)
        val horizontalFraction = ((compactX - bounds.left).toFloat() / horizontalRange).coerceIn(0f, 1f)
        val verticalFraction = ((compactY - bounds.top).toFloat() / verticalRange).coerceIn(0f, 1f)
        appContext.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SNAP_LEFT, dockLeftState)
            .putFloat(KEY_HORIZONTAL_FRACTION, horizontalFraction)
            .putFloat(KEY_VERTICAL_FRACTION, verticalFraction)
            .apply()

        if (recording && hideAfterCollapse == null) {
            current.post {
                if (window === current && current.isAttachedToWindow) setMenuExpanded(true)
            }
        }
    }

    private fun hideDismissTarget() {
        val target = dismissTarget ?: return
        runCatching { windowManager.removeView(target) }
        dismissTarget = null
        dismissTargetBackground = null
    }

    private fun moveWindow(deltaX: Int, deltaY: Int) {
        if (window == null || (deltaX == 0 && deltaY == 0)) return
        pendingDragX += deltaX
        pendingDragY += deltaY
        if (!dragFrameScheduled) {
            dragFrameScheduled = true
            Choreographer.getInstance().postFrameCallback(dragFrameCallback)
        }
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
        val width = overlayWidthPx.takeIf { it > 0 } ?: dp(COMPACT_WINDOW_SIZE_DP)
        val height = overlayHeightPx.takeIf { it > 0 } ?: dp(COMPACT_WINDOW_SIZE_DP)
        val bounds = safeBounds()
        compactX = (compactX + deltaX).coerceIn(
            bounds.left,
            (bounds.right - width).coerceAtLeast(bounds.left)
        )
        compactY = (compactY + deltaY).coerceIn(
            bounds.top,
            (bounds.bottom - height).coerceAtLeast(bounds.top)
        )
        layout.x = compactX
        layout.y = compactY
        runCatching { windowManager.updateViewLayout(current, layout) }
            .onFailure { Log.w(TAG, "Unable to reposition floating controls", it) }
        if (dismissTarget != null) {
            val (centerX, centerY) = launcherCenter(layout, width, height)
            updateDismissTarget(centerX, centerY)
        }
    }

    private fun launcherCenter(layout: WindowManager.LayoutParams, width: Int, height: Int): Pair<Int, Int> {
        val compactSize = dp(COMPACT_WINDOW_SIZE_DP)
        val centerX = if (dockLeftState) {
            layout.x + dp(LAUNCHER_SIZE_DP) / 2
        } else {
            layout.x + width - dp(LAUNCHER_SIZE_DP) / 2
        }
        val centerY = if (height <= compactSize) {
            layout.y + height / 2
        } else {
            layout.y + height / 2 + launcherOffsetYState
        }
        return centerX to centerY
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
        private const val KEY_HORIZONTAL_FRACTION = "horizontal_fraction"
        private const val COMPACT_WINDOW_SIZE_DP = 48
        private const val LAUNCHER_SIZE_DP = 40
        private const val EXPANDED_WINDOW_WIDTH_DP = 180
        private const val EXPANDED_WINDOW_HEIGHT_DP = 196
        private const val RECORDING_TOOLBAR_WIDTH_DP = 224
        private const val RECORDING_TOOLBAR_HEIGHT_DP = 64
        private const val MENU_COLLAPSE_DURATION_MS = FloatingMenuMotionPolicy.COLLAPSE_DURATION_MS
        private const val COLLAPSE_FRAME_ALLOWANCE_MS = 40L
        private const val COLOR_REMOVE_IDLE = 0xFF343438.toInt()
        private const val COLOR_REMOVE_ACTIVE = 0xFFE53935.toInt()
    }
}
