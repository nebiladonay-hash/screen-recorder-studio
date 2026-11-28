package com.screenrecorderstudio.app.capture

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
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
import android.widget.TextView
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
            ACTION_TOGGLE -> if (attached) stopFacecam() else startFacecam()
        }
        return START_NOT_STICKY
    }

    private fun startFacecam() {
        if (attached) return
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED ||
            !android.provider.Settings.canDrawOverlays(this)
        ) {
            stopSelf()
            return
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
            attachBubble()
            val frontId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.LENS_FACING) ==
                    android.hardware.camera2.CameraCharacteristics.LENS_FACING_FRONT
            } ?: error("No front-facing camera is available")
            cameraId = frontId
            if (textureView?.isAvailable == true) openCamera(frontId)
        } catch (error: Exception) {
            stopFacecam()
        }
    }

    private fun attachBubble() {
        if (attached) return
        val texture = TextureView(this)
        textureView = texture
        val root = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(0xFF16161A.toInt())
                cornerRadius = dp(22).toFloat()
                setStroke(dp(2), 0xCCFFFFFF.toInt())
            }
            clipToOutline = true
            addView(texture, FrameLayout.LayoutParams(-1, -1))
            val close = TextView(this@FacecamOverlayService).apply {
                text = "×"
                textSize = 24f
                gravity = Gravity.CENTER
                setTextColor(0xFFFFFFFF.toInt())
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xCC222222.toInt())
                }
                setOnClickListener { stopFacecam() }
            }
            addView(close, FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP or Gravity.END).apply {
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
                        params.x = dragWindowX - (event.rawX - dragStartX).toInt()
                        params.y = dragWindowY + (event.rawY - dragStartY).toInt()
                        runCatching { windowManager.updateViewLayout(view, params) }
                        true
                    }
                    else -> true
                }
            }
        }
        val params = WindowManager.LayoutParams(
            dp(220), dp(290), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(18); y = dp(150)
        }
        rootView = root
        windowParams = params
        windowManager.addView(root, params)
        attached = true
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
                    stopFacecam()
                }
                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    if (cameraDevice === camera) cameraDevice = null
                    stopFacecam()
                }
            }, main)
        } catch (_: Exception) {
            stopFacecam()
        }
    }

    private fun createPreview(camera: CameraDevice) {
        val texture = textureView?.surfaceTexture ?: return
        val characteristics = cameraManager.getCameraCharacteristics(camera.id)
        val map = characteristics.get(android.hardware.camera2.CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val size = choosePreviewSize(map)
        texture.setDefaultBufferSize(size.first, size.second)
        val surface = Surface(texture)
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
                        .onFailure { stopFacecam() }
                }
                override fun onConfigureFailed(session: CameraCaptureSession) {
                    session.close()
                    stopFacecam()
                }
            }, main)
        } catch (_: Exception) {
            stopFacecam()
        }
    }

    private fun choosePreviewSize(map: StreamConfigurationMap?): Pair<Int, Int> {
        val sizes = map?.getOutputSizes(SurfaceTexture::class.java).orEmpty()
        val best = sizes.minByOrNull { size ->
            kotlin.math.abs(size.width - 640) + kotlin.math.abs(size.height - 480)
        }
        return (best?.width ?: 640) to (best?.height ?: 480)
    }

    private fun stopFacecam() {
        runCatching { captureSession?.stopRepeating() }
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { previewSurface?.release() }
        previewSurface = null
        if (attached) runCatching { windowManager.removeView(rootView) }
        rootView = null
        textureView = null
        windowParams = null
        attached = false
        cameraId = null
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

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        stopFacecam()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.screenrecorderstudio.app.capture.FACECAM_START"
        const val ACTION_STOP = "com.screenrecorderstudio.app.capture.FACECAM_STOP"
        const val ACTION_TOGGLE = "com.screenrecorderstudio.app.capture.FACECAM_TOGGLE"
        private const val CHANNEL_ID = "facecam_overlay"
        private const val NOTIFICATION_ID = 4204
    }
}
