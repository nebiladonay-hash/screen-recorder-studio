package com.screenrecorderstudio.app.capture

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.screenrecorderstudio.app.EXTRA_OPEN_OVERLAY_ROUTE
import com.screenrecorderstudio.app.MainActivity
import com.screenrecorderstudio.app.OVERLAY_ROUTE_SCREENSHOT
import com.screenrecorderstudio.app.OVERLAY_ROUTE_LIBRARY
import com.screenrecorderstudio.app.OVERLAY_ROUTE_SETTINGS
import com.screenrecorderstudio.app.R

/**
 * Owns the idle floating controls independently of MainActivity.
 *
 * This user-enabled overlay is kept alive by a visible foreground-service
 * notification, so swiping the Activity away does not remove the controls.
 * Recording controls remain owned by ScreenCaptureService while capture is active.
 */
class IdleFloatingControlsService : Service() {
    private var controls: FloatingControlsController? = null
    private var drawingOverlay: ScreenDrawingOverlayController? = null
    private var facecamStateReceiverRegistered = false
    private val facecamStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != FacecamOverlayService.ACTION_STATE_CHANGED) return
            controls?.setFacecamEnabled(intent.getBooleanExtra(FacecamOverlayService.EXTRA_ACTIVE, false))
        }
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private val overlayWatchdog = object : Runnable {
        override fun run() {
            val preferences = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            val enabledForSession = preferences.getBoolean(KEY_ENABLED, false) &&
                !preferences.getBoolean(KEY_HIDDEN_FOR_SESSION, false)
            val permissionFlowPending = preferences.getBoolean(KEY_CAPTURE_PERMISSION_PENDING, false)
            val captureActive = preferences.getBoolean(KEY_CAPTURE_ACTIVE, false)
            if (enabledForSession && !permissionFlowPending && !captureActive &&
                Settings.canDrawOverlays(this@IdleFloatingControlsService)
            ) {
                if (controls?.isVisible() != true) showControls()
            }
            // Keep the watchdog armed while a transient permission flow is active. The
            // next tick rechecks the gates and restores the launcher as soon as they clear.
            if (enabledForSession) {
                mainHandler.postDelayed(this, OVERLAY_WATCHDOG_INTERVAL_MS)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        ContextCompat.registerReceiver(
            this,
            facecamStateReceiver,
            IntentFilter(FacecamOverlayService.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        facecamStateReceiverRegistered = true
        mainHandler.postDelayed(overlayWatchdog, OVERLAY_WATCHDOG_INTERVAL_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                hideControls()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_DISABLE -> {
                getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_ENABLED, false)
                    .putBoolean(KEY_HIDDEN_FOR_SESSION, true)
                    .apply()
                hideControls()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_ACTIVITY_VISIBLE -> {
                val preferences = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                preferences.edit().putBoolean(KEY_ACTIVITY_VISIBLE, true).apply()
                if (isOverlayEnabledAndPermitted() &&
                    !preferences.getBoolean(KEY_CAPTURE_PERMISSION_PENDING, false) &&
                    !preferences.getBoolean(KEY_CAPTURE_ACTIVE, false)
                ) {
                    if (!activateOverlaySafely(startId)) return START_NOT_STICKY
                } else {
                    hideControls()
                    if (!isOverlayEnabledAndPermitted()) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf(startId)
                        return START_NOT_STICKY
                    }
                    if (!promoteToForegroundSafely(startId)) return START_NOT_STICKY
                }
            }
            ACTION_ACTIVITY_HIDDEN -> {
                getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_ACTIVITY_VISIBLE, false)
                    .apply()
                val preferences = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                if (isOverlayEnabledAndPermitted() &&
                    !preferences.getBoolean(KEY_CAPTURE_PERMISSION_PENDING, false) &&
                    !preferences.getBoolean(KEY_CAPTURE_ACTIVE, false)
                ) {
                    if (!activateOverlaySafely(startId)) return START_NOT_STICKY
                } else {
                    hideControls()
                }
            }
            ACTION_CAPTURE_STARTED -> {
                getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_CAPTURE_PERMISSION_PENDING, false)
                    .putBoolean(KEY_CAPTURE_ACTIVE, true)
                    .apply()
                if (!promoteToForegroundSafely(startId)) return START_NOT_STICKY
                hideControls()
            }
            ACTION_CAPTURE_FINISHED, ACTION_CAPTURE_CANCELLED -> {
                val preferences = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                preferences.edit()
                    .putBoolean(KEY_CAPTURE_PERMISSION_PENDING, false)
                    .putBoolean(KEY_CAPTURE_ACTIVE, false)
                    .apply()
                if (isOverlayEnabledAndPermitted() &&
                    !preferences.getBoolean(KEY_ACTIVITY_VISIBLE, false)
                ) {
                    if (!activateOverlaySafely(startId)) return START_NOT_STICKY
                } else if (isOverlayEnabledAndPermitted()) {
                    if (!promoteToForegroundSafely(startId)) return START_NOT_STICKY
                    hideControls()
                } else {
                    hideControls()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
            }
            ACTION_NOTIFICATION_RECORD -> launchRecorder(startCapture = true)
            ACTION_NOTIFICATION_SCREENSHOT -> launchRecorder(route = OVERLAY_ROUTE_SCREENSHOT)
            ACTION_NOTIFICATION_HOME -> launchRecorder()
            ACTION_NOTIFICATION_SETTINGS -> launchRecorder(route = OVERLAY_ROUTE_SETTINGS)
            ACTION_SHOW, null -> {
                val preferences = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                if (!preferences.getBoolean(KEY_ENABLED, false) ||
                    preferences.getBoolean(KEY_HIDDEN_FOR_SESSION, false) ||
                    !Settings.canDrawOverlays(this)
                ) {
                    hideControls()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                if (!preferences.getBoolean(KEY_CAPTURE_PERMISSION_PENDING, false) &&
                    !preferences.getBoolean(KEY_CAPTURE_ACTIVE, false)
                ) {
                    if (!activateOverlaySafely(startId)) return START_NOT_STICKY
                } else {
                    if (!promoteToForegroundSafely(startId)) return START_NOT_STICKY
                    hideControls()
                }
            }
        }
        return START_STICKY
    }

    private fun isOverlayEnabledAndPermitted(): Boolean {
        val preferences = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        return preferences.getBoolean(KEY_ENABLED, false) &&
            !preferences.getBoolean(KEY_HIDDEN_FOR_SESSION, false) &&
            Settings.canDrawOverlays(this)
    }

    private fun promoteToForegroundSafely(startId: Int): Boolean {
        return try {
            promoteToForeground()
            true
        } catch (error: Exception) {
            Log.e(TAG, "Unable to promote idle floating controls to foreground", error)
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf(startId)
            Toast.makeText(
                this,
                "Floating controls could not start: ${error.message ?: error.javaClass.simpleName}",
                Toast.LENGTH_LONG
            ).show()
            false
        }
    }

    private fun activateOverlaySafely(startId: Int): Boolean {
        if (!promoteToForegroundSafely(startId)) return false
        return try {
            showControls()
            true
        } catch (error: Exception) {
            Log.e(TAG, "Unable to activate idle floating controls (${error.javaClass.simpleName})", error)
            hideControls()
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            stopSelf(startId)
            Toast.makeText(
                this,
                "Floating controls could not start: ${error.message ?: error.javaClass.simpleName}",
                Toast.LENGTH_LONG
            ).show()
            false
        }
    }

    private fun promoteToForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, 0)
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Floating recording controls",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps the enabled floating screen recorder controls available"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_record_notification)
            .setColor(0xFFE53935.toInt())
            .setContentTitle("Screen Recorder Studio")
            .setContentText("Floating controls are available")
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(activityPendingIntent(REQUEST_HOME, route = null, startCapture = false))
            .addAction(
                android.R.drawable.ic_media_play,
                "Record",
                activityPendingIntent(REQUEST_RECORD, route = null, startCapture = true)
            )
            .addAction(
                android.R.drawable.ic_menu_camera,
                "Screenshot",
                activityPendingIntent(REQUEST_SCREENSHOT, route = OVERLAY_ROUTE_SCREENSHOT, startCapture = false)
            )
            .addAction(
                android.R.drawable.ic_menu_view,
                "Home",
                activityPendingIntent(REQUEST_HOME_ACTION, route = null, startCapture = false)
            )
            .addAction(
                android.R.drawable.ic_menu_manage,
                "Settings",
                activityPendingIntent(REQUEST_SETTINGS, route = OVERLAY_ROUTE_SETTINGS, startCapture = false)
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Exit",
                servicePendingIntent(REQUEST_EXIT, ACTION_DISABLE)
            )
            .build()
    }

    private fun activityPendingIntent(
        requestCode: Int,
        route: String?,
        startCapture: Boolean
    ): PendingIntent {
        val launch = if (startCapture) {
            Intent(this, CapturePermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
        } else {
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                route?.let { putExtra(EXTRA_OPEN_OVERLAY_ROUTE, it) }
            }
        }
        return PendingIntent.getActivity(
            this,
            requestCode,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun servicePendingIntent(requestCode: Int, action: String): PendingIntent {
        val command = Intent(this, IdleFloatingControlsService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            command,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun showControls() {
        val preferences = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        if (!preferences.getBoolean(KEY_ENABLED, false) ||
            preferences.getBoolean(KEY_HIDDEN_FOR_SESSION, false) ||
            preferences.getBoolean(KEY_CAPTURE_PERMISSION_PENDING, false) ||
            !Settings.canDrawOverlays(this)
        ) {
            hideControls()
            return
        }
        if (controls?.isVisible() == true) return
        hideControls()

        val microphoneEnabled = preferences.getBoolean(KEY_MICROPHONE_ENABLED, false)
        val facecamEnabled = preferences.getBoolean("facecam_enabled", false)
        val facecamShape = FacecamOptionsPolicy.normalizeShape(preferences.getString("facecam_shape", null))
        val controller = FloatingControlsController(
            context = this,
            microphoneAvailable = true,
            facecamEnabled = facecamEnabled,
            facecamShape = facecamShape,
            onFacecamShapeChanged = { requestedShape ->
                val shape = FacecamOptionsPolicy.normalizeShape(requestedShape)
                val previousShape = FacecamOptionsPolicy.normalizeShape(
                    preferences.getString("facecam_shape", null)
                )
                val alreadyEnabled = preferences.getBoolean("facecam_enabled", false)
                preferences.edit().putString("facecam_shape", shape).apply()
                controls?.setFacecamShape(shape)
                if (!alreadyEnabled || previousShape != shape) {
                    val action = if (alreadyEnabled) {
                        FacecamOverlayService.ACTION_RECONFIGURE
                    } else {
                        FacecamOverlayService.ACTION_START
                    }
                    runCatching {
                        ContextCompat.startForegroundService(
                            this,
                            Intent(this, FacecamOverlayService::class.java).setAction(action)
                        )
                    }.onFailure {
                        Toast.makeText(this, it.message ?: "Facecam could not be started or resized.", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onPause = {},
            onResume = {},
            onMicrophoneToggle = {
                val enabled = !getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    .getBoolean(KEY_MICROPHONE_ENABLED, false)
                getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                    .putBoolean(KEY_MICROPHONE_ENABLED, enabled).apply()
                controls?.setMicrophoneMuted(!enabled)
            },
            onDrawScreen = { Toast.makeText(this, "Brush is available while recording.", Toast.LENGTH_SHORT).show() },
            onFacecamToggle = { toggleFacecamOverlay() },
            onMark = {},
            onStop = {},
            recording = false,
            onStartRecording = { launchRecorder(startCapture = true) },
            onStartRecordingWithDelay = { seconds ->
                launchRecorder(startCapture = true, countdown = seconds.takeIf { it > 0 })
            },
            onStartRecordingWithMicrophone = {
                setMicrophoneEnabled(true)
                launchRecorder(startCapture = true)
            },
            onStartRecordingWithMicrophoneAndDelay = { seconds ->
                setMicrophoneEnabled(true)
                launchRecorder(startCapture = true, countdown = seconds.takeIf { it > 0 })
            },
            onScreenshot = { launchRecorder(route = OVERLAY_ROUTE_SCREENSHOT) },
            onOpenSettings = { launchRecorder(route = OVERLAY_ROUTE_SETTINGS) },
            onOpenLibrary = { launchRecorder(route = OVERLAY_ROUTE_LIBRARY) },
            onOpenLiveStream = { launchRecorder(route = OVERLAY_ROUTE_SETTINGS) },
            onOpenApp = { launchRecorder() },
            onDismiss = {
                preferences.edit().putBoolean(KEY_HIDDEN_FOR_SESSION, true).apply()
                hideControls()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            },
            onError = { message, error ->
                Log.e(TAG, message, error)
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        )
        controller.setMicrophoneMuted(!microphoneEnabled)
        if (controller.show()) controls = controller
    }

    private fun toggleDrawingOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow Display over other apps to draw on the screen.", Toast.LENGTH_LONG).show()
            return
        }
        val existing = drawingOverlay
        if (existing == null) {
            val created = ScreenDrawingOverlayController(this) { message ->
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
            if (created.show()) drawingOverlay = created
        } else {
            existing.toggleDrawingMode()
        }
    }

    private fun toggleFacecamOverlay() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Open Screen Recorder Studio and grant Camera permission to use facecam.", Toast.LENGTH_LONG).show()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow Display over other apps to use facecam.", Toast.LENGTH_LONG).show()
            return
        }
        runCatching {
            ContextCompat.startForegroundService(
                this,
                Intent(this, FacecamOverlayService::class.java).setAction(FacecamOverlayService.ACTION_TOGGLE)
            )
        }.onFailure {
            Toast.makeText(this, it.message ?: "Facecam could not be opened.", Toast.LENGTH_LONG).show()
        }
    }

    private fun setMicrophoneEnabled(enabled: Boolean) {
        getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_MICROPHONE_ENABLED, enabled).apply()
        controls?.setMicrophoneMuted(!enabled)
    }

    private fun launchRecorder(
        route: String? = null,
        startCapture: Boolean = false,
        countdown: Int? = null
    ) {
        val preferences = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        if (startCapture) {
            // Keep the idle service alive but suppress its watchdog while the
            // transparent consent/countdown activity owns this one capture request.
            preferences.edit().putBoolean(KEY_CAPTURE_PERMISSION_PENDING, true).apply()
            val launch = Intent(this, CapturePermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                countdown?.let { putExtra(EXTRA_CAPTURE_COUNTDOWN_OVERRIDE, it.coerceIn(0, 5)) }
            }
            runCatching { startActivity(launch) }
                .onSuccess { hideControls() }
                .onFailure {
                    preferences.edit().putBoolean(KEY_CAPTURE_PERMISSION_PENDING, false).apply()
                    Log.e(TAG, "Unable to open the screen-capture consent flow", it)
                    showControls()
                }
            return
        }

        preferences.edit().putBoolean(KEY_ACTIVITY_VISIBLE, true).apply()
        hideControls()
        // Navigation actions still open the main app. Only the Record action uses
        // the transparent consent activity so capture does not foreground the home UI.
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            route?.let { putExtra(EXTRA_OPEN_OVERLAY_ROUTE, it) }
        }
        runCatching { startActivity(launch) }
            .onFailure { Log.e(TAG, "Unable to open Screen Recorder Studio from overlay", it) }
    }

    private fun hideControls() {
        controls?.hide()
        controls = null
        drawingOverlay?.hide()
        drawingOverlay = null
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(overlayWatchdog)
        hideControls()
        if (facecamStateReceiverRegistered) {
            runCatching { unregisterReceiver(facecamStateReceiver) }
            facecamStateReceiverRegistered = false
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_SHOW = "com.screenrecorderstudio.app.action.SHOW_IDLE_CONTROLS"
        const val ACTION_HIDE = "com.screenrecorderstudio.app.action.HIDE_IDLE_CONTROLS"
        const val ACTION_ACTIVITY_VISIBLE = "com.screenrecorderstudio.app.action.IDLE_ACTIVITY_VISIBLE"
        const val ACTION_ACTIVITY_HIDDEN = "com.screenrecorderstudio.app.action.IDLE_ACTIVITY_HIDDEN"
        const val ACTION_CAPTURE_STARTED = "com.screenrecorderstudio.app.action.IDLE_CAPTURE_STARTED"
        const val ACTION_CAPTURE_FINISHED = "com.screenrecorderstudio.app.action.IDLE_CAPTURE_FINISHED"
        const val ACTION_CAPTURE_CANCELLED = "com.screenrecorderstudio.app.action.IDLE_CAPTURE_CANCELLED"
        private const val ACTION_DISABLE = "com.screenrecorderstudio.app.action.DISABLE_IDLE_CONTROLS"
        private const val ACTION_NOTIFICATION_RECORD = "com.screenrecorderstudio.app.action.NOTIFICATION_RECORD"
        private const val ACTION_NOTIFICATION_SCREENSHOT = "com.screenrecorderstudio.app.action.NOTIFICATION_SCREENSHOT"
        private const val ACTION_NOTIFICATION_HOME = "com.screenrecorderstudio.app.action.NOTIFICATION_HOME"
        private const val ACTION_NOTIFICATION_SETTINGS = "com.screenrecorderstudio.app.action.NOTIFICATION_SETTINGS"
        private const val TAG = "IdleFloatingControls"
        private const val PREFERENCES = "recorder_settings"
        private const val KEY_ENABLED = "floating_controls_enabled"
        private const val KEY_HIDDEN_FOR_SESSION = "floating_controls_hidden_for_session"
        private const val KEY_ACTIVITY_VISIBLE = "floating_controls_activity_visible"
        const val KEY_CAPTURE_PERMISSION_PENDING = "capture_permission_pending"
        const val KEY_CAPTURE_ACTIVE = "floating_capture_active"
        private const val KEY_MICROPHONE_ENABLED = "microphone_enabled"
        private const val OVERLAY_WATCHDOG_INTERVAL_MS = 2_000L
        private const val EXTRA_START_CAPTURE_FROM_OVERLAY = "start_capture_from_overlay"
        private const val EXTRA_CAPTURE_COUNTDOWN_OVERRIDE = "capture_countdown_override"
        private const val CHANNEL_ID = "floating_recording_controls"
        private const val NOTIFICATION_ID = 4102
        private const val REQUEST_RECORD = 4201
        private const val REQUEST_SCREENSHOT = 4202
        private const val REQUEST_HOME_ACTION = 4203
        private const val REQUEST_HOME = 4204
        private const val REQUEST_SETTINGS = 4205
        private const val REQUEST_EXIT = 4206
    }
}
