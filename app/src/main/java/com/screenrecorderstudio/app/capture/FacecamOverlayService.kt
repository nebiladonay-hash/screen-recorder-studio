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
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.StreamConfigurationMap
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.screenrecorderstudio.app.MainActivity
import com.screenrecorderstudio.app.R

/** Front-camera preview bubble that can be placed over the screen being recorded. */
class FacecamOverlayService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val cameraManager by lazy { getSystemService(CameraManager::class.java) }
    private val windowManager by lazy { getSystemService(WindowManager::class.java) }
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    private var textureView: TextureView? = null
    private var rootView: FrameLayout? = null
    private var shapeChooserView: View? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var attached = false
    private var cameraId: String? = null
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var dragWindowX = 0
    private var dragWindowY = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startFacecam()
            ACTION_STOP -> stopFacecam()
            ACTION_TOGGLE -> if (attached || shapeChooserView != null) stopFacecam() else startFacecam()
            ACTION_QUERY_STATE -> {
                sendFacecamState(attached || shapeChooserView != null)
                if (!attached && shapeChooserView == null) stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun startFacecam() {
        if (attached || shapeChooserView != null) return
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
            selectShape(SHAPE_CIRCLE)
        } catch (error: Exception) {
            sendFacecamError(error.message ?: "Facecam could not start.")
            stopFacecam()
        }
    }

    private fun showShapeChooser() {
        val chooser = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(0xF21D1D22.toInt())
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), 0x66FFFFFF)
            }
            addView(TextView(this@FacecamOverlayService).apply {
                text = "Facecam shape"
                textSize = 14f
                setTextColor(0xFFFFFFFF.toInt())
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(2), dp(8), dp(10))
            })
            val choices = LinearLayout(this@FacecamOverlayService).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            choices.addView(shapeChoice("Circle") { selectShape(SHAPE_CIRCLE) },
                LinearLayout.LayoutParams(dp(104), dp(42)).apply { marginEnd = dp(8) })
            choices.addView(shapeChoice("Rectangle") { selectShape(SHAPE_RECTANGLE) },
                LinearLayout.LayoutParams(dp(104), dp(42)))
            addView(choices)
            addView(TextView(this@FacecamOverlayService).apply {
                text = "Cancel"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(0xFFBDBDC5.toInt())
                setPadding(dp(12), dp(8), dp(12), dp(2))
                setOnClickListener { stopFacecam() }
            })
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(112)
        }
        windowManager.addView(chooser, params)
        shapeChooserView = chooser
    }

    private fun shapeChoice(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        setTextColor(0xFFFFFFFF.toInt())
        background = GradientDrawable().apply {
            setColor(0xFF3B3B42.toInt())
            cornerRadius = dp(12).toFloat()
        }
        setOnClickListener { onClick() }
    }

    private fun selectShape(shape: String) {
        dismissShapeChooser()
        try {
            attachBubble(shape)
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

    private fun dismissShapeChooser() {
        shapeChooserView?.let { runCatching { windowManager.removeView(it) } }
        shapeChooserView = null
    }

    private fun attachBubble(shape: String) {
        if (attached) return
        val texture = TextureView(this)
        textureView = texture
        val root = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(0xFF16161A.toInt())
                // Use the Java setter explicitly; the enclosing service also has a `shape` value.
                if (shape == SHAPE_CIRCLE) this.setShape(GradientDrawable.OVAL)
                else cornerRadius = dp(18).toFloat()
                setStroke(dp(2), 0xCCFFFFFF.toInt())
            }
            clipToOutline = true
            addView(texture, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
            val close = TextView(this@FacecamOverlayService).apply {
                text = "×"
                textSize = 20f
                gravity = Gravity.CENTER
                setTextColor(0xFFFFFFFF.toInt())
                background = GradientDrawable().apply {
                    this.setShape(GradientDrawable.OVAL)
                    setColor(0xCC222222.toInt())
                }
                setOnClickListener { stopFacecam() }
            }
            addView(close, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(6); marginEnd = dp(6)
            })
            setOnTouchListener { view, event ->
                val params = windowParams ?: return@setOnTouchListener false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        dragStartX = event.rawX; dragStartY = event.rawY
                        dragWindowX = params.x; dragWindowY = params.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val screen = resources.displayMetrics
                        params.x = (dragWindowX - (event.rawX - dragStartX).toInt())
                            .coerceIn(0, (screen.widthPixels - view.width).coerceAtLeast(0))
                        params.y = (dragWindowY - (event.rawY - dragStartY).toInt())
                            .coerceIn(0, (screen.heightPixels - view.height).coerceAtLeast(0))
                        runCatching { windowManager.updateViewLayout(view, params) }
                        true
                    }
                    else -> true
                }
            }
        }
        val params = WindowManager.LayoutParams(
            if (shape == SHAPE_CIRCLE) dp(92) else dp(120),
            if (shape == SHAPE_CIRCLE) dp(92) else dp(90),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = dp(16); y = dp(176)
        }
        rootView = root
        windowParams = params
        windowManager.addView(root, params)
        attached = true
        sendFacecamState(true)
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                cameraId?.let { openCamera(it) }
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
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
        val map = characteristics.get(android.hardware.camera2.CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val size = choosePreviewSize(map)
        surfaceTexture.setDefaultBufferSize(size.first, size.second)
        preview.post {
            val viewWidth = preview.width.toFloat()
            val viewHeight = preview.height.toFloat()
            if (viewWidth > 0f && viewHeight > 0f) {
                // Center-crop the camera buffer into the preview bounds without distorting faces.
                val scale = kotlin.math.max(
                    viewWidth / size.first.toFloat(),
                    viewHeight / size.second.toFloat()
                )
                val offsetX = (viewWidth - size.first * scale) / 2f
                val offsetY = (viewHeight - size.second * scale) / 2f
                preview.setTransform(Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(offsetX, offsetY)
                })
            }
        }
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

    private fun stopFacecam() {
        runCatching { captureSession?.stopRepeating() }
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { previewSurface?.release() }
        previewSurface = null
        dismissShapeChooser()
        if (attached) runCatching { rootView?.let(windowManager::removeView) }
        rootView = null
        textureView = null
        windowParams = null
        attached = false
        cameraId = null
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
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL_ID, "Facecam overlay", NotificationManager.IMPORTANCE_LOW))
    }

    private fun sendFacecamError(message: String) {
        main.post { Toast.makeText(this, message, Toast.LENGTH_LONG).show() }
        sendBroadcast(
            Intent(ACTION_ERROR).setPackage(packageName)
                .putExtra(EXTRA_ERROR, message)
        )
    }

    private fun sendFacecamState(active: Boolean) {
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
        const val ACTION_QUERY_STATE = "com.screenrecorderstudio.app.capture.FACECAM_QUERY_STATE"
        const val ACTION_STATE_CHANGED = "com.screenrecorderstudio.app.capture.FACECAM_STATE_CHANGED"
        const val ACTION_ERROR = "com.screenrecorderstudio.app.capture.FACECAM_ERROR"
        const val EXTRA_ERROR = "facecam_error"
        const val EXTRA_ACTIVE = "facecam_active"
        const val SHAPE_CIRCLE = "circle"
        const val SHAPE_RECTANGLE = "rectangle"
        private const val CHANNEL_ID = "facecam_overlay"
        private const val NOTIFICATION_ID = 4204
    }
}
