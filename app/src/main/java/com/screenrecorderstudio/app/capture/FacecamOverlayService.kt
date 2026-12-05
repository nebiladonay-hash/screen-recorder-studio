package com.screenrecorderstudio.app.capture

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.StreamConfigurationMap
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.screenrecorderstudio.app.MainActivity
import com.screenrecorderstudio.app.R

/** Front-camera preview bubble that can be placed over the screen being recorded. */
class FacecamOverlayService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val displayManager by lazy { getSystemService(DisplayManager::class.java) }
    private var displayListenerRegistered = false
    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) {
                textureView?.post { applyPreviewTransform() }
            }
        }
    }
    private val cameraManager by lazy { getSystemService(CameraManager::class.java) }
    private val windowManager by lazy { getSystemService(WindowManager::class.java) }
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    private var textureView: TextureView? = null
    private var rootView: FrameLayout? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var attached = false
    private var cameraId: String? = null
    private var facecamShape: String = SHAPE_CIRCLE
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var dragWindowX = 0
    private var dragWindowY = 0
    private var previewBufferWidth = 0
    private var previewBufferHeight = 0
    private var previewSensorOrientationDegrees = 0
    private var previewLensFacing = CameraCharacteristics.LENS_FACING_FRONT

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startFacecam()
            ACTION_STOP -> stopFacecam()
            ACTION_TOGGLE -> if (attached) stopFacecam() else startFacecam()
            ACTION_RECONFIGURE -> reconfigureFacecam()
            ACTION_QUERY_STATE -> {
                sendFacecamState(attached)
                if (!attached) stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun startFacecam() {
        if (attached) return
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED ||
            !android.provider.Settings.canDrawOverlays(this)
        ) {
            sendFacecamError("Allow camera and Display over other apps permissions to use facecam.")
            sendFacecamState(false)
            stopSelf()
            return
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
            selectShape()
        } catch (error: Exception) {
            sendFacecamError(error.message ?: "Facecam could not start.")
            stopFacecam()
        }
    }

    private fun selectShape() {
        try {
            facecamShape = FacecamOptionsPolicy.normalizeShape(
                getSharedPreferences(PREFERENCES, MODE_PRIVATE).getString(KEY_FACECAM_SHAPE, SHAPE_CIRCLE)
            )
            attachBubble()
            val frontId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.LENS_FACING) ==
                    android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT
            } ?: error("No front-facing camera is available")
            cameraId = frontId
            if (textureView?.isAvailable == true) openCamera(frontId)
        } catch (error: Exception) {
            sendFacecamError(error.message ?: "The facecam preview could not be opened.")
            stopFacecam()
        }
    }

    private fun attachBubble() {
        if (attached) return
        // TextureView renders its camera buffer in a separate surface and does not
        // support a background drawable. Keep it background-free; the parent FrameLayout
        // owns the bubble background, outline and clipping (as in the original working
        // facecam implementation).
        val texture = TextureView(this).apply {
            // TextureView is opaque by default and can paint its full rectangular
            // surface even when its parent has a circular outline. Make the camera
            // surface transparent so the parent oval clips the preview cleanly.
            setOpaque(false)
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                applyPreviewTransform()
            }
        }
        textureView = texture
        val scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                resizeFacecam(detector.scaleFactor)
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                persistFacecamSize()
            }
        })
        val root = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(0xFF16161A.toInt())
                if (facecamShape == SHAPE_CIRCLE) {
                    setShape(GradientDrawable.OVAL)
                } else {
                    setShape(GradientDrawable.RECTANGLE)
                    cornerRadius = dp(20).toFloat()
                }
                setStroke(dp(2), 0xCCFFFFFF.toInt())
            }
            clipToOutline = true
            addView(texture, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
            setOnTouchListener { view, event ->
                val params = windowParams ?: return@setOnTouchListener false
                scaleDetector.onTouchEvent(event)
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        dragStartX = event.rawX
                        dragStartY = event.rawY
                        dragWindowX = params.x
                        dragWindowY = params.y
                        true
                    }
                    MotionEvent.ACTION_POINTER_DOWN -> true
                    MotionEvent.ACTION_MOVE -> {
                        if (!scaleDetector.isInProgress && event.pointerCount == 1) {
                            val screen = resources.displayMetrics
                            params.x = (dragWindowX - (event.rawX - dragStartX).toInt())
                                .coerceIn(0, (screen.widthPixels - view.width).coerceAtLeast(0))
                            params.y = (dragWindowY - (event.rawY - dragStartY).toInt())
                                .coerceIn(0, (screen.heightPixels - view.height).coerceAtLeast(0))
                            runCatching { windowManager.updateViewLayout(view, params) }
                        }
                        true
                    }
                    MotionEvent.ACTION_POINTER_UP -> {
                        val remainingPointer = if (event.actionIndex == 0) 1 else 0
                        if (remainingPointer < event.pointerCount) {
                            dragStartX = event.getRawX(remainingPointer)
                            dragStartY = event.getRawY(remainingPointer)
                        }
                        dragWindowX = params.x
                        dragWindowY = params.y
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                    else -> true
                }
            }
        }
        val savedWidthDp = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
            .getInt(KEY_FACECAM_SIZE_DP, FacecamOverlaySizePolicy.DEFAULT_WIDTH_DP)
            .coerceIn(FacecamOverlaySizePolicy.MIN_WIDTH_DP, FacecamOverlaySizePolicy.MAX_WIDTH_DP)
        val frameWidth = dp(savedWidthDp)
        val frameHeight = if (facecamShape == SHAPE_CIRCLE) frameWidth else (frameWidth * 3) / 4
        val params = WindowManager.LayoutParams(
            frameWidth,
            frameHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = dp(16); y = dp(176)
        }
        rootView = root
        windowParams = params
        windowManager.addView(root, params)
        registerDisplayListener()
        attached = true
        sendFacecamState(true)
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                cameraId?.let { openCamera(it) }
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                texture.post { applyPreviewTransform() }
            }
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
        }
    }

    private fun openCamera(id: String) {
        if (cameraDevice != null || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        try {
            cameraManager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    cameraDevice = camera
                    createPreview(camera)
                }
                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                    sendFacecamError("The front camera disconnected.")
                    stopFacecam()
                }
                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                    sendFacecamError("Android could not open the front camera (camera error $error).")
                    stopFacecam()
                }
            }, main)
        } catch (error: Exception) {
            sendFacecamError(error.message ?: "Android could not open the front camera.")
            stopFacecam()
        }
    }

    private fun createPreview(camera: CameraDevice) {
        val preview = textureView ?: return
        val surfaceTexture = preview.surfaceTexture ?: return
        val characteristics = cameraManager.getCameraCharacteristics(camera.id)
        previewSensorOrientationDegrees = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
        previewLensFacing = characteristics.get(CameraCharacteristics.LENS_FACING)
            ?: CameraCharacteristics.LENS_FACING_FRONT
        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val size = choosePreviewSize(map)
        surfaceTexture.setDefaultBufferSize(size.first, size.second)
        previewBufferWidth = size.first
        previewBufferHeight = size.second
        preview.post { applyPreviewTransform() }
        val surface = Surface(surfaceTexture)
        previewSurface = surface
        try {
            val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(surface)
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            }
            camera.createCaptureSession(listOf(surface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    if (cameraDevice !== camera) { session.close(); return }
                    captureSession = session
                    runCatching { session.setRepeatingRequest(request.build(), null, main) }
                        .onFailure {
                            sendFacecamError(it.message ?: "The facecam preview could not start.")
                            stopFacecam()
                        }
                }
                override fun onConfigureFailed(session: CameraCaptureSession) {
                    session.close()
                    sendFacecamError("The camera does not support the selected facecam preview.")
                    stopFacecam()
                }
            }, main)
        } catch (error: Exception) {
            sendFacecamError(error.message ?: "The facecam preview could not be configured.")
            stopFacecam()
        }
    }

    private fun choosePreviewSize(map: StreamConfigurationMap?): Pair<Int, Int> {
        // Convert Android's Java Size[] explicitly to a Kotlin List. Avoid relying on
        // platform-array collection extensions, which vary with Kotlin compiler versions.
        val sizes: List<android.util.Size> =
            map?.getOutputSizes(SurfaceTexture::class.java)?.toList() ?: emptyList()
        if (sizes.size == 0) return 640 to 480

        var best: android.util.Size? = null
        var bestScore = Int.MAX_VALUE
        var bestFourByThree = false
        for (candidate in sizes) {
            val isFourByThree =
                kotlin.math.abs(candidate.width.toFloat() / candidate.height.toFloat() - (4f / 3f)) < 0.02f
            val score = kotlin.math.abs(candidate.width - 640) + kotlin.math.abs(candidate.height - 480)
            if (best == null ||
                (isFourByThree && !bestFourByThree) ||
                (isFourByThree == bestFourByThree && score < bestScore)
            ) {
                best = candidate
                bestScore = score
                bestFourByThree = isFourByThree
            }
        }
        val selected = best ?: return 640 to 480
        return selected.width to selected.height
    }

    @Suppress("DEPRECATION")
    private fun applyPreviewTransform() {
        val preview = textureView ?: return
        val viewWidth = preview.width.toFloat()
        val viewHeight = preview.height.toFloat()
        if (viewWidth <= 0f || viewHeight <= 0f || previewBufferWidth <= 0 || previewBufferHeight <= 0) return

        // TextureView already accounts for the camera sensor orientation. Apply the
        // remaining display rotation and the orientation-aware center-crop scaling.
        val displayRotationDegrees = windowManager.defaultDisplay.rotation * 90
        val transform = FacecamPreviewTransformPolicy.calculate(
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            bufferWidth = previewBufferWidth,
            bufferHeight = previewBufferHeight,
            sensorOrientationDegrees = previewSensorOrientationDegrees,
            displayRotationDegrees = displayRotationDegrees,
            isFrontFacing = previewLensFacing == CameraCharacteristics.LENS_FACING_FRONT
        )
        val centerX = viewWidth / 2f
        val centerY = viewHeight / 2f
        preview.setTransform(Matrix().apply {
            setScale(transform.scaleX, transform.scaleY, centerX, centerY)
            postRotate(-transform.displayRotationDegrees.toFloat(), centerX, centerY)
        })
    }

    private fun registerDisplayListener() {
        if (displayListenerRegistered) return
        displayManager.registerDisplayListener(displayListener, main)
        displayListenerRegistered = true
    }

    private fun unregisterDisplayListener() {
        if (!displayListenerRegistered) return
        runCatching { displayManager.unregisterDisplayListener(displayListener) }
        displayListenerRegistered = false
    }

    private fun resizeFacecam(scaleFactor: Float) {
        val root = rootView ?: return
        val params = windowParams ?: return
        if (!scaleFactor.isFinite() || scaleFactor <= 0f) return
        val oldWidth = params.width
        val oldHeight = params.height
        val density = resources.displayMetrics.density
        val newWidth = FacecamOverlaySizePolicy.scaledWidthPx(oldWidth, scaleFactor, density)
        val newHeight = FacecamOverlaySizePolicy.heightPx(newWidth, facecamShape)
        if (newWidth == oldWidth && newHeight == oldHeight) return

        // Keep the pinch midpoint visually anchored while the window grows or shrinks.
        params.x = FacecamOverlaySizePolicy.centeredOffset(params.x, oldWidth, newWidth)
        params.y = FacecamOverlaySizePolicy.centeredOffset(params.y, oldHeight, newHeight)
        params.width = newWidth
        params.height = newHeight
        val screen = resources.displayMetrics
        params.x = params.x.coerceIn(0, (screen.widthPixels - newWidth).coerceAtLeast(0))
        params.y = params.y.coerceIn(0, (screen.heightPixels - newHeight).coerceAtLeast(0))
        runCatching { windowManager.updateViewLayout(root, params) }
        textureView?.post { applyPreviewTransform() }
    }

    private fun persistFacecamSize() {
        val width = windowParams?.width ?: return
        val widthDp = FacecamOverlaySizePolicy.widthDp(width, resources.displayMetrics.density)
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
            .putInt(KEY_FACECAM_SIZE_DP, widthDp)
            .apply()
    }

    private fun reconfigureFacecam() {
        if (!attached) return
        releasePreviewAndWindow()
        selectShape()
    }

    private fun releasePreviewAndWindow() {
        unregisterDisplayListener()
        runCatching { captureSession?.stopRepeating() }
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { previewSurface?.release() }
        previewSurface = null
        if (attached) runCatching { rootView?.let(windowManager::removeView) }
        rootView = null
        textureView = null
        windowParams = null
        previewBufferWidth = 0
        previewBufferHeight = 0
        previewSensorOrientationDegrees = 0
        previewLensFacing = CameraCharacteristics.LENS_FACING_FRONT
        attached = false
        cameraId = null
    }

    private fun stopFacecam() {
        releasePreviewAndWindow()
        sendFacecamState(false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_record_notification)
        .setContentTitle("Facecam overlay")
        .setContentText("Front camera is active · drag the preview to reposition")
        .setOngoing(true)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setContentIntent(PendingIntent.getActivity(
            this, 430, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        ))
        .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop facecam",
            PendingIntent.getService(this, 431, Intent(this, FacecamOverlayService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        .build()

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Facecam overlay", NotificationManager.IMPORTANCE_LOW)
            )
            manager.createNotificationChannel(
                NotificationChannel(
                    ERROR_CHANNEL_ID,
                    "Facecam alerts",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
    }

    private fun sendFacecamError(message: String) {
        main.post {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            // A Toast is easy to miss when the app is backgrounded. Keep a separate
            // user-visible alert after the camera service has stopped and released
            // its foreground notification.
            val openApp = PendingIntent.getActivity(
                this,
                ERROR_NOTIFICATION_REQUEST_CODE,
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(this, ERROR_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_record_notification)
                .setContentTitle("Facecam could not continue")
                .setContentText(message.take(120))
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            val notificationsAllowed =
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
                    NotificationManagerCompat.from(this).areNotificationsEnabled()
            if (notificationsAllowed) runCatching {
                NotificationManagerCompat.from(this).notify(ERROR_NOTIFICATION_ID, notification)
            }.onFailure {
                android.util.Log.w("FacecamOverlayService", "Facecam error notification could not be shown (${it.javaClass.simpleName})")
            }
        }
        sendBroadcast(
            Intent(ACTION_ERROR).setPackage(packageName)
                .putExtra(EXTRA_ERROR, message)
        )
    }

    private fun sendFacecamState(active: Boolean) {
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
            .putBoolean(KEY_FACECAM_ENABLED, active)
            .apply()
        sendBroadcast(
            Intent(ACTION_STATE_CHANGED).setPackage(packageName)
                .putExtra(EXTRA_ACTIVE, active)
        )
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        stopFacecam()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.screenrecorderstudio.app.capture.FACECAM_START"
        const val ACTION_STOP = "com.screenrecorderstudio.app.capture.FACECAM_STOP"
        const val ACTION_TOGGLE = "com.screenrecorderstudio.app.capture.FACECAM_TOGGLE"
        const val ACTION_RECONFIGURE = "com.screenrecorderstudio.app.capture.FACECAM_RECONFIGURE"
        const val ACTION_QUERY_STATE = "com.screenrecorderstudio.app.capture.FACECAM_QUERY_STATE"
        const val ACTION_STATE_CHANGED = "com.screenrecorderstudio.app.capture.FACECAM_STATE_CHANGED"
        const val ACTION_ERROR = "com.screenrecorderstudio.app.capture.FACECAM_ERROR"
        const val EXTRA_ERROR = "facecam_error"
        const val EXTRA_ACTIVE = "facecam_active"
        private const val PREFERENCES = "recorder_settings"
        private const val KEY_FACECAM_SHAPE = "facecam_shape"
        private const val KEY_FACECAM_ENABLED = "facecam_enabled"
        private const val KEY_FACECAM_SIZE_DP = "facecam_size_dp"
        private const val SHAPE_CIRCLE = "circle"
        private const val SHAPE_RECTANGLE = "rectangle"
        private const val CHANNEL_ID = "facecam_overlay"
        private const val ERROR_CHANNEL_ID = "facecam_alerts"
        private const val NOTIFICATION_ID = 4204
        private const val ERROR_NOTIFICATION_ID = 4205
        private const val ERROR_NOTIFICATION_REQUEST_CODE = 432
    }
}
