package com.screenrecorderstudio.app.capture

import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.animation.ValueAnimator
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.widget.TextView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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

private class FloatingOverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun start() {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun destroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }
}

/**
 * Owns the one application-overlay window used by both idle and recording controls.
 *
 * The compact launcher origin is the source of truth. Expanded frames are calculated
 * from that origin before Compose changes size, so resizing never moves the launcher.
 * Normal collapse restores the exact compact frame; docking happens only after drag.
 */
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
    private val mainHandler = Handler(Looper.getMainLooper())

    private var overlay: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lifecycleOwner: FloatingOverlayLifecycleOwner? = null
    private var configurationRegistered = false

    private var compactX = 0
    private var compactY = 0
    private var frameWidth = 0
    private var frameHeight = 0
    private var launcherOffsetY by mutableIntStateOf(0)
    private var dockLeft by mutableStateOf(false)
    private var expandedState by mutableStateOf(false)
    private var collapsing = false
    private var snapAfterCollapse = false
    private var dragging = false

    private var paused by mutableStateOf(false)
    private var elapsedMsState by mutableStateOf(initialElapsedMs.coerceAtLeast(0L))
    private var microphoneMutedState by mutableStateOf(false)
    private var internalAudioMutedState by mutableStateOf(false)
    private var facecamActive by mutableStateOf(facecamEnabled)
    private var facecamShapeState by mutableStateOf(FacecamOptionsPolicy.normalizeShape(facecamShape))
    private var bubbleDimmed by mutableStateOf(false)

    private var dimRunnable: Runnable? = null
    private var hideRunnable: Runnable? = null
    private var dragFramePending = false
    private var pendingDragX = 0
    private var pendingDragY = 0
    private var snapAnimator: ValueAnimator? = null
    private var dismissTarget: TextView? = null
    private var dismissBackground: GradientDrawable? = null

    private val dragFrameCallback = Choreographer.FrameCallback {
        dragFramePending = false
        applyPendingDrag()
    }

    private val componentCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            overlay?.post { restoreWithinCurrentBounds() }
        }
        override fun onLowMemory() = Unit
    }

    fun show(): Boolean {
        if (overlay?.isAttachedToWindow == true) return true
        if (overlay != null) hide()

        if (!Settings.canDrawOverlays(appContext)) {
            onError("Allow Screen Recorder Studio to display over other apps to show the floating controls.", null)
            return false
        }

        dockLeft = appContext.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_DOCK_LEFT, false)
        val compactSize = dp(COMPACT_SIZE_DP)
        val origin = readRestingOrigin(compactSize)
        compactX = origin.first
        compactY = origin.second
        frameWidth = compactSize
        frameHeight = compactSize
        launcherOffsetY = 0
        expandedState = false
        collapsing = false
        snapAfterCollapse = false
        bubbleDimmed = false

        val owner = FloatingOverlayLifecycleOwner()
        val view = ComposeView(appContext).apply {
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
                    dockLeft = dockLeft,
                    paused = paused,
                    elapsedMsState = elapsedMsState,
                    microphoneAvailable = microphoneAvailable,
                    microphoneMutedState = microphoneMutedState,
                    internalAudioAvailable = internalAudioAvailable,
                    internalAudioMutedState = internalAudioMutedState,
                    expandedState = expandedState,
                    bubbleDimmed = bubbleDimmed,
                    launcherOffsetY = launcherOffsetY,
                    onExpandedChange = ::setExpanded,
                    onPause = onPause,
                    onResume = onResume,
                    onStop = onStop,
                    onDiscard = onDiscard,
                    onMicrophoneToggle = onMicrophoneToggle,
                    onInternalAudioToggle = onInternalAudioToggle,
                    onDrawScreen = onDrawScreen,
                    onFacecamToggle = onFacecamToggle,
                    facecamEnabled = facecamActive,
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
                    onCollapseAnimationFinished = ::finishCollapse,
                    onWindowSizeChanged = { _, _ -> }
                )
            }
        }

        val params = WindowManager.LayoutParams(
            compactSize,
            compactSize,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = compactX
            y = compactY
            dimAmount = 0f
        }

        return try {
            owner.start()
            windowManager.addView(view, params)
            overlay = view
            layoutParams = params
            lifecycleOwner = owner
            appContext.registerComponentCallbacks(componentCallbacks)
            configurationRegistered = true
            view.alpha = 0f
            view.animate().alpha(1f).setDuration(180L).start()
            view.post {
                if (overlay === view && view.isAttachedToWindow) {
                    if (recording) setExpanded(true) else scheduleIdleDim()
                }
            }
            true
        } catch (error: Exception) {
            owner.destroy()
            Log.e(TAG, "Unable to attach floating controls", error)
            overlay = null
            layoutParams = null
            lifecycleOwner = null
            frameWidth = 0
            frameHeight = 0
            onError("Android could not display the floating controls: ${error.message ?: error.javaClass.simpleName}", error)
            false
        }
    }

    fun isVisible(): Boolean = overlay?.isAttachedToWindow == true
    fun setPaused(value: Boolean) { paused = value }
    fun setElapsedMs(value: Long) { elapsedMsState = value.coerceAtLeast(0L) }
    fun setMicrophoneMuted(value: Boolean) { microphoneMutedState = value }
    fun setInternalAudioMuted(value: Boolean) { internalAudioMutedState = value }
    fun setFacecamEnabled(value: Boolean) { facecamActive = value }
    fun setFacecamShape(value: String) { facecamShapeState = FacecamOptionsPolicy.normalizeShape(value) }

    fun collapseThenHide(onHidden: (() -> Unit)? = null) {
        val view = overlay
        if (view == null || !view.isAttachedToWindow || !expandedState) {
            hide(onHidden)
            return
        }
        hideRunnable?.let { view.removeCallbacks(it) }
        setExpanded(false)
        val finish = Runnable {
            hideRunnable = null
            hide(onHidden)
        }
        hideRunnable = finish
        view.postDelayed(finish, FloatingMenuMotionPolicy.COLLAPSE_DURATION_MS + COLLAPSE_FRAME_ALLOWANCE_MS)
    }

    fun hide(onRemoved: (() -> Unit)? = null) {
        val view = overlay
        cancelPendingWork()
        hideDismissTarget()
        if (configurationRegistered) {
            runCatching { appContext.unregisterComponentCallbacks(componentCallbacks) }
            configurationRegistered = false
        }
        val owner = lifecycleOwner
        overlay = null
        layoutParams = null
        lifecycleOwner = null
        frameWidth = 0
        frameHeight = 0
        expandedState = false
        collapsing = false

        if (view != null && view.isAttachedToWindow) {
            view.animate().cancel()
            view.animate().alpha(0f).setDuration(150L).withEndAction {
                owner?.destroy()
                runCatching { if (view.isAttachedToWindow) windowManager.removeView(view) }
                onRemoved?.invoke()
            }.start()
        } else {
            owner?.destroy()
            onRemoved?.invoke()
        }
    }

    private fun setExpanded(value: Boolean) {
        val view = overlay ?: return
        if (!view.isAttachedToWindow || (value && hideRunnable != null)) return
        if (value == expandedState) return

        if (value) {
            revealBubble()
            snapAnimator?.cancel()
            snapAnimator = null
            val frame = calculateExpandedFrame()
            launcherOffsetY = frame.launcherOffsetY
            applyFrame(frame.x, frame.y, frame.width, frame.height)
            collapsing = false
            expandedState = true
        } else {
            dimRunnable?.let { view.removeCallbacks(it) }
            dimRunnable = null
            bubbleDimmed = false
            collapsing = true
            expandedState = false
        }
    }

    private fun calculateExpandedFrame(): FloatingMenuGeometry.Frame {
        val compact = dp(COMPACT_SIZE_DP)
        val launcher = dp(LAUNCHER_SIZE_DP)
        val width = dp(if (recording) RECORDING_WIDTH_DP else RADIAL_FRAME_DP)
        val height = dp(if (recording) RECORDING_HEIGHT_DP else RADIAL_FRAME_DP)
        val bounds = safeBounds()
        return FloatingMenuGeometry.expandedFrame(
            compactX = compactX,
            compactY = compactY,
            compactSize = compact,
            launcherSize = launcher,
            expandedWidth = width,
            expandedHeight = height,
            dockLeft = dockLeft,
            bounds = FloatingMenuGeometry.Bounds(bounds.left, bounds.top, bounds.right, bounds.bottom)
        )
    }

    private fun finishCollapse() {
        if (!collapsing || expandedState) return
        collapsing = false
        launcherOffsetY = 0
        val compact = dp(COMPACT_SIZE_DP)
        applyFrame(compactX, compactY, compact, compact)
        if (snapAfterCollapse) {
            snapAfterCollapse = false
            snapToNearestEdge()
        } else {
            scheduleIdleDim()
        }
    }

    private fun applyFrame(x: Int, y: Int, width: Int, height: Int) {
        val params = layoutParams ?: return
        val view = overlay ?: return
        if (width <= 0 || height <= 0) return
        params.x = x
        params.y = y
        params.width = width
        params.height = height
        frameWidth = width
        frameHeight = height
        runCatching { windowManager.updateViewLayout(view, params) }
            .onFailure { Log.e(TAG, "Unable to update floating overlay frame", it) }
    }

    private fun updateCompactAnchorFromFrame() {
        val params = layoutParams ?: return
        val compact = dp(COMPACT_SIZE_DP)
        compactX = if (dockLeft) params.x else params.x + frameWidth - compact
        val launcherCenterY = params.y + frameHeight / 2 + launcherOffsetY
        compactY = launcherCenterY - compact / 2
    }

    private fun startDrag() {
        revealBubble()
        dragging = true
        snapAnimator?.cancel()
        snapAnimator = null
        overlay?.animate()?.cancel()
        overlay?.alpha = 1f
        if (expandedState) setExpanded(false)
        showDismissTarget()
    }

    private fun finishDrag() {
        dragging = false
        applyPendingDrag()
        val compact = dp(COMPACT_SIZE_DP)
        val centerX = compactX + compact / 2
        val centerY = compactY + compact / 2
        val targetCenterX = appContext.resources.displayMetrics.widthPixels / 2
        val targetCenterY = appContext.resources.displayMetrics.heightPixels - dp(74)
        val distance = hypot((centerX - targetCenterX).toDouble(), (centerY - targetCenterY).toDouble())
        val remove = dismissTarget != null && distance <= dp(76).toDouble()
        hideDismissTarget()
        if (remove) {
            hide()
            onDismiss()
            return
        }
        if (collapsing) snapAfterCollapse = true else snapToNearestEdge()
    }

    private fun moveWindow(deltaX: Int, deltaY: Int) {
        if (overlay == null || (deltaX == 0 && deltaY == 0)) return
        pendingDragX += deltaX
        pendingDragY += deltaY
        if (!dragFramePending) {
            dragFramePending = true
            Choreographer.getInstance().postFrameCallback(dragFrameCallback)
        }
    }

    private fun applyPendingDrag() {
        val view = overlay ?: return
        val params = layoutParams ?: return
        val dx = pendingDragX
        val dy = pendingDragY
        pendingDragX = 0
        pendingDragY = 0
        if (dx == 0 && dy == 0) return

        val bounds = safeBounds()
        val maxX = (bounds.right - frameWidth).coerceAtLeast(bounds.left)
        val maxY = (bounds.bottom - frameHeight).coerceAtLeast(bounds.top)
        params.x = (params.x + dx).coerceIn(bounds.left, maxX)
        params.y = (params.y + dy).coerceIn(bounds.top, maxY)
        runCatching { windowManager.updateViewLayout(view, params) }
            .onFailure { Log.w(TAG, "Unable to move floating controls", it) }

        if (expandedState || collapsing) updateCompactAnchorFromFrame()
        else {
            compactX = params.x
            compactY = params.y
        }
        updateDismissTarget()
    }

    private fun snapToNearestEdge() {
        val view = overlay ?: return
        val params = layoutParams ?: return
        if (!view.isAttachedToWindow || expandedState || collapsing) {
            snapAfterCollapse = true
            return
        }

        val compact = dp(COMPACT_SIZE_DP)
        val bounds = safeBounds()
        val target = FloatingDockPolicy.target(
            currentX = compactX,
            currentY = compactY,
            width = compact,
            height = compact,
            boundsLeft = bounds.left,
            boundsTop = bounds.top,
            boundsRight = bounds.right,
            boundsBottom = bounds.bottom
        )
        dockLeft = target.dockLeft
        snapAnimator?.cancel()
        val startX = params.x
        val startY = params.y
        val dx = target.x - startX
        val dy = target.y - startY
        if (dx == 0 && dy == 0) {
            compactX = target.x
            compactY = target.y
            persistPosition(bounds)
            return
        }

        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = DOCK_DURATION_MS
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { animation ->
                if (overlay !== view || !view.isAttachedToWindow) {
                    cancel()
                    return@addUpdateListener
                }
                val fraction = animation.animatedValue as Float
                params.x = startX + (dx * fraction).roundToInt()
                params.y = startY + (dy * fraction).roundToInt()
                compactX = params.x
                compactY = params.y
                runCatching { windowManager.updateViewLayout(view, params) }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (snapAnimator !== this@apply || overlay !== view) return
                    params.x = target.x
                    params.y = target.y
                    compactX = target.x
                    compactY = target.y
                    runCatching { windowManager.updateViewLayout(view, params) }
                    persistPosition(bounds)
                    snapAnimator = null
                }
            })
        }
        snapAnimator = animator
        animator.start()
    }

    private fun persistPosition(bounds: Rect) {
        val compact = dp(COMPACT_SIZE_DP)
        val horizontalRange = (bounds.width() - compact).coerceAtLeast(1)
        val verticalRange = (bounds.height() - compact).coerceAtLeast(1)
        appContext.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_DOCK_LEFT, dockLeft)
            .putFloat(KEY_X_FRACTION, ((compactX - bounds.left).toFloat() / horizontalRange).coerceIn(0f, 1f))
            .putFloat(KEY_Y_FRACTION, ((compactY - bounds.top).toFloat() / verticalRange).coerceIn(0f, 1f))
            .apply()
    }

    private fun readRestingOrigin(size: Int): Pair<Int, Int> {
        val bounds = safeBounds()
        val prefs = appContext.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE)
        val defaultX = if (dockLeft) 0f else 1f
        val fx = prefs.getFloat(KEY_X_FRACTION, defaultX).coerceIn(0f, 1f)
        val fy = prefs.getFloat(KEY_Y_FRACTION, 0.38f).coerceIn(0f, 1f)
        val maxX = (bounds.right - size).coerceAtLeast(bounds.left)
        val maxY = (bounds.bottom - size).coerceAtLeast(bounds.top)
        val x = bounds.left + ((maxX - bounds.left).coerceAtLeast(0) * fx).roundToInt()
        val y = bounds.top + ((maxY - bounds.top).coerceAtLeast(0) * fy).roundToInt()
        return x.coerceIn(bounds.left, maxX) to y.coerceIn(bounds.top, maxY)
    }

    private fun restoreWithinCurrentBounds() {
        val compact = dp(COMPACT_SIZE_DP)
        val bounds = safeBounds()
        val maxX = (bounds.right - compact).coerceAtLeast(bounds.left)
        val maxY = (bounds.bottom - compact).coerceAtLeast(bounds.top)
        compactX = compactX.coerceIn(bounds.left, maxX)
        compactY = compactY.coerceIn(bounds.top, maxY)
        if (expandedState || collapsing) {
            val frame = calculateExpandedFrame()
            launcherOffsetY = frame.launcherOffsetY
            applyFrame(frame.x, frame.y, frame.width, frame.height)
        } else {
            applyFrame(compactX, compactY, compact, compact)
        }
    }

    private fun scheduleIdleDim() {
        dimRunnable?.let { overlay?.removeCallbacks(it) }
        dimRunnable = null
        if (recording || expandedState || collapsing || dragging) {
            bubbleDimmed = false
            return
        }
        val view = overlay ?: return
        val task = Runnable {
            dimRunnable = null
            if (overlay === view && view.isAttachedToWindow && !expandedState && !dragging) {
                bubbleDimmed = true
            }
        }
        dimRunnable = task
        view.postDelayed(task, FloatingMenuMotionPolicy.BUBBLE_IDLE_DIM_DELAY_MS)
    }

    private fun revealBubble() {
        dimRunnable?.let { overlay?.removeCallbacks(it) }
        dimRunnable = null
        bubbleDimmed = false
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
        val params = WindowManager.LayoutParams(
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
            windowManager.addView(target, params)
            dismissTarget = target
            dismissBackground = background
        }.onFailure { Log.w(TAG, "Unable to show floating-control removal target", it) }
    }

    private fun updateDismissTarget() {
        val target = dismissTarget ?: return
        val background = dismissBackground ?: return
        val compact = dp(COMPACT_SIZE_DP)
        val centerX = compactX + compact / 2.0
        val centerY = compactY + compact / 2.0
        val metrics = appContext.resources.displayMetrics
        val targetX = metrics.widthPixels / 2.0
        val targetY = metrics.heightPixels - dp(74).toDouble()
        val distance = hypot(centerX - targetX, centerY - targetY)
        val proximity = (1.0 - distance / dp(190).toDouble()).toFloat().coerceIn(0f, 1f)
        background.setColor(blendColor(COLOR_REMOVE_IDLE, COLOR_REMOVE_ACTIVE, proximity))
        target.alpha = 0.78f + proximity * 0.22f
    }

    private fun hideDismissTarget() {
        val target = dismissTarget ?: return
        runCatching { if (target.isAttachedToWindow) windowManager.removeView(target) }
        dismissTarget = null
        dismissBackground = null
    }

    private fun cancelPendingWork() {
        dimRunnable?.let { overlay?.removeCallbacks(it) }
        hideRunnable?.let { overlay?.removeCallbacks(it) }
        dimRunnable = null
        hideRunnable = null
        snapAnimator?.cancel()
        snapAnimator = null
        if (dragFramePending) Choreographer.getInstance().removeFrameCallback(dragFrameCallback)
        dragFramePending = false
        pendingDragX = 0
        pendingDragY = 0
        dragging = false
        snapAfterCollapse = false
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

    private fun dp(value: Int): Int = (value * appContext.resources.displayMetrics.density).roundToInt()

    private fun blendColor(from: Int, to: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            val a = (from shr shift) and 0xFF
            val b = (to shr shift) and 0xFF
            return (a + (b - a) * f).roundToInt()
        }
        return android.graphics.Color.argb(channel(24), channel(16), channel(8), channel(0))
    }

    companion object {
        private const val TAG = "FloatingControls"
        private const val POSITION_PREFS = "floating_control_position"
        private const val KEY_DOCK_LEFT = "snap_left"
        private const val KEY_X_FRACTION = "horizontal_fraction"
        private const val KEY_Y_FRACTION = "vertical_fraction"
        private const val COMPACT_SIZE_DP = 48
        private const val LAUNCHER_SIZE_DP = 42
        private const val RADIAL_FRAME_DP = 204
        private const val RECORDING_WIDTH_DP = 210
        private const val RECORDING_HEIGHT_DP = 48
        private const val DOCK_DURATION_MS = 220L
        private const val COLLAPSE_FRAME_ALLOWANCE_MS = 48L
        private const val COLOR_REMOVE_IDLE = 0xFF343438.toInt()
        private const val COLOR_REMOVE_ACTIVE = 0xFFE53935.toInt()
    }
}
