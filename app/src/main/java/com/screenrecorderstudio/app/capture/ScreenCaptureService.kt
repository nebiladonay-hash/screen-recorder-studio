package com.screenrecorderstudio.app.capture

import androidx.media3.common.util.UnstableApi
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.content.Context
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.IBinder
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.screenrecorderstudio.app.MainActivity
import com.screenrecorderstudio.app.EXTRA_OPEN_OVERLAY_ROUTE
import com.screenrecorderstudio.app.OVERLAY_ROUTE_SETTINGS
import com.screenrecorderstudio.app.OVERLAY_ROUTE_LIBRARY
import com.screenrecorderstudio.app.OVERLAY_ROUTE_LIVE_STREAM
import com.screenrecorderstudio.app.R

@androidx.annotation.OptIn(UnstableApi::class)
class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var engine: ScreenCaptureEngine? = null
    @Volatile private var shuttingDown = false
    private var recordingStartedAtMs = 0L
    private var paused = false
    private var pausedAtMs = 0L
    private var microphoneMuted = false
    private var internalAudioMuted = false
    private var microphoneAvailable = false
    private var internalAudioAvailable = false
    private var captureInitializing = false
    private var totalPausedMs = 0L
    private val markerOffsetsMs = mutableListOf<Long>()
    private var screenOffReceiverRegistered = false
    private var facecamStateReceiverRegistered = false
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF && engine != null && !shuttingDown) {
                stopCapture()
            }
        }
    }
    private val facecamStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != FacecamOverlayService.ACTION_STATE_CHANGED) return
            floatingControls?.setFacecamEnabled(
                intent.getBooleanExtra(FacecamOverlayService.EXTRA_ACTIVE, false)
            )
        }
    }
    private var floatingControls: FloatingControlsController? = null
    private var drawingOverlay: ScreenDrawingOverlayController? = null
    private var overlayDismissed = false
    private lateinit var mainHandler: android.os.Handler
    private val elapsedTicker = object : Runnable {
        override fun run() {
            val activeEngine = engine
            if (activeEngine != null && !shuttingDown) {
                if (!hasPersistentCaptureNotification()) {
                    sendCaptureError("The recording notification was disabled. The recording is being finalized and stopped.")
                    stopCapture()
                    return
                }
                if (activeEngine.isStoragePressureCritical()) {
                    sendCaptureError("Storage is critically low. The recording is being finalized now.")
                    stopCapture()
                    return
                }
                if (floatingControls?.isVisible() != true) showFloatingControlsIfAllowed()
                floatingControls?.setElapsedMs(activeElapsedMs())
                sendCaptureState(true, paused)
                mainHandler.postDelayed(this, 1_000L)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        mainHandler = android.os.Handler(mainLooper)
        restoreTouchIndicatorsForSession()
        restoreOrientationLockForSession()
        createNotificationChannel()
        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        screenOffReceiverRegistered = true
        ContextCompat.registerReceiver(
            this,
            facecamStateReceiver,
            IntentFilter(FacecamOverlayService.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        facecamStateReceiverRegistered = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopCapture()
            ACTION_PAUSE -> if (engine == null) stopSelf(startId) else pauseCapture()
            ACTION_RESUME -> if (engine == null) stopSelf(startId) else resumeCapture()
            ACTION_MARK -> if (engine == null) stopSelf(startId) else addMarker()
            ACTION_SCREENSHOT -> {
                val activeEngine = engine
                if (activeEngine == null) sendCaptureError("Start a recording before taking a floating-menu screenshot.")
                else activeEngine.captureScreenshot { uri, error ->
                    if (error != null) sendCaptureError(error)
                    else sendBroadcast(
                        Intent(ACTION_SCREENSHOT_SAVED).setPackage(packageName)
                            .putExtra(EXTRA_SCREENSHOT_URI, uri?.toString())
                    )
                }
            }
            ACTION_TOGGLE_MICROPHONE -> if (engine == null) stopSelf(startId) else toggleMicrophone()
            ACTION_TOGGLE_INTERNAL_AUDIO -> if (engine == null) stopSelf(startId) else toggleInternalAudio()
            ACTION_TOGGLE_DRAWING -> if (engine == null) stopSelf(startId) else toggleDrawingOverlay()
            ACTION_DISCARD -> stopCapture(discard = true)
            ACTION_HIDE_OVERLAY -> hideFloatingControls()
            ACTION_ENABLE_OVERLAY -> {
                getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit().putBoolean(KEY_FLOATING_CONTROLS, true).apply()
                overlayDismissed = false
                if (engine == null) {
                    stopSelf(startId)
                } else {
                    showFloatingControlsIfAllowed()
                }
            }
            ACTION_DISABLE_OVERLAY -> {
                getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit().putBoolean(KEY_FLOATING_CONTROLS, false).apply()
                floatingControls?.hide()
                floatingControls = null
                overlayDismissed = false
                if (engine == null) stopSelf(startId)
            }
            ACTION_START -> startCapture(intent)
            ACTION_QUERY_STATE -> {
                sendCaptureState(engine != null, paused, shuttingDown)
                if (engine == null) stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun startCapture(intent: Intent) {
        if (engine != null || shuttingDown) return
        val availableBytes = runCatching {
            StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes
        }.getOrDefault(-1L)
        if (!StoragePolicy.hasEnoughSpace(availableBytes)) {
            sendCaptureError("Free at least 1 GB of storage before recording.")
            sendCaptureState(false, false)
            restoreIdleControlsAfterCapture()
            stopSelf()
            return
        }
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
            .putBoolean(IdleFloatingControlsService.KEY_CAPTURE_PERMISSION_PENDING, false)
            .putBoolean(IdleFloatingControlsService.KEY_CAPTURE_ACTIVE, true)
            .apply()
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (!canShowPersistentNotification()) {
            sendCaptureError("Screen recording is blocked until Screen Recorder Studio notifications are allowed. Enable the Screen recording notification channel and try again.")
            sendCaptureState(false, false)
            restoreIdleControlsAfterCapture()
            stopSelf()
            return
        }

        if (resultCode != android.app.Activity.RESULT_OK || resultData == null) {
            sendCaptureError("Android screen-capture permission was not returned. Tap Record Screen and approve the system prompt.")
            sendCaptureState(false, false)
            restoreIdleControlsAfterCapture()
            stopSelf()
            return
        }

        val captureMicrophone = intent.getBooleanExtra(EXTRA_MICROPHONE_ENABLED, false)
        val captureInternalAudio = intent.getBooleanExtra(EXTRA_INTERNAL_AUDIO_ENABLED, false)
        val captureTouchIndicators = intent.getBooleanExtra(EXTRA_TOUCH_INDICATORS_ENABLED, false)
        val captureOrientationLock = intent.getBooleanExtra(EXTRA_ORIENTATION_LOCK_ENABLED, false)
        microphoneAvailable = captureMicrophone
        internalAudioAvailable = captureInternalAudio
        if ((captureMicrophone || captureInternalAudio) &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            sendCaptureError("Android audio permission is required for microphone or permitted app-audio capture.")
            sendCaptureState(false, false)
            restoreIdleControlsAfterCapture()
            stopSelf()
            return
        }
        captureInitializing = true
        val notification = buildNotification()
        val microphoneForegroundType = if (captureMicrophone && Build.VERSION.SDK_INT >= 30) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        val foregroundType = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or microphoneForegroundType
        // Android 14+: enter mediaProjection foreground state before consuming
        // this one-session consent result with getMediaProjection() below.
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                foregroundType
            )
        } catch (error: Exception) {
            Log.e(TAG, "Unable to enter foreground capture state (${error.javaClass.simpleName})")
            sendCaptureError(error.message ?: "Screen recording could not start")
            sendCaptureState(false, false)
            restoreIdleControlsAfterCapture()
            stopSelf()
            return
        }
        try {
            // Consent data is single-use; the Activity obtains a fresh result for each session.
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, resultData)
            val activeProjection = projection ?: error("MediaProjection was not created")
            activeProjection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    if (!shuttingDown) {
                        mainHandler.post {
                            Toast.makeText(
                                this@ScreenCaptureService,
                                "Recording stopped because permission was revoked",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    stopCapture(fromProjectionCallback = true)
                }

                // Keep the virtual display at the encoder's fixed full-display size.
                // Resizing only the VirtualDisplay here (without recreating the codec
                // input surface and muxer track) creates a smaller picture with black
                // padding in the encoded frame. Default-display consent avoids app-window
                // capture; orientation changes are intentionally not applied mid-track.
                override fun onCapturedContentResize(width: Int, height: Int) {
                    if (width > 0 && height > 0) {
                        Log.d(TAG, "Captured display size changed to ${width}x${height}; retaining encoder dimensions")
                    }
                }
            }, android.os.Handler(mainLooper))
            val qualityMode = intent.getStringExtra(EXTRA_QUALITY_MODE) ?: "auto"
            val frameRate = intent.getIntExtra(EXTRA_FRAME_RATE, 30)
            val bitrateMode = intent.getStringExtra(EXTRA_BITRATE_MODE) ?: "auto"
            engine = ScreenCaptureEngine(
                this, activeProjection, captureMicrophone, qualityMode, frameRate, bitrateMode, captureInternalAudio
            ).also { it.start() }
            if (CaptureQualityPolicy.requiresHighQualityReward(qualityMode, frameRate)) {
                getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                    .putBoolean(CaptureQualityPolicy.KEY_HIGH_QUALITY_REWARD_PENDING, false)
                    .putBoolean(CaptureQualityPolicy.KEY_HIGH_QUALITY_SESSION_ACTIVE, true)
                    .apply()
            }
            microphoneMuted = false
            internalAudioMuted = false
            recordingStartedAtMs = monotonicMs()
            paused = false
            pausedAtMs = 0L
            totalPausedMs = 0L
            markerOffsetsMs.clear()
            captureInitializing = false
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
            if (captureTouchIndicators) enableTouchIndicatorsForSession()
            if (captureOrientationLock) enableOrientationLockForSession()
            // Keep the configured floating toolbar available during recording. Users
            // who hid it for this session can still restore it from the ongoing notification.
            if (intent.getBooleanExtra(EXTRA_SHOW_FLOATING_CONTROLS, false)) {
                showFloatingControlsIfAllowed()
            } else {
                hideFloatingControls()
            }
            sendCaptureState(true, false)
            mainHandler.removeCallbacks(elapsedTicker)
            mainHandler.postDelayed(elapsedTicker, 1_000L)
        } catch (error: Exception) {
            captureInitializing = false
            Log.e(TAG, "Unable to start screen capture (${error.javaClass.simpleName})")
            sendCaptureError("Screen recording could not start: ${error.message ?: error.javaClass.simpleName}")
            stopCapture()
        }
    }

    private fun enableTouchIndicatorsForSession() {
        if (!Settings.System.canWrite(this)) {
            sendCaptureError("Touch indicators were skipped because Modify system settings access is unavailable.")
            return
        }
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        if (!preferences.getBoolean(KEY_TOUCH_INDICATORS_ACTIVE, false)) {
            val original = runCatching {
                Settings.System.getInt(contentResolver, TouchIndicatorPolicy.SETTING_NAME, TouchIndicatorPolicy.DISABLED)
            }.getOrDefault(TouchIndicatorPolicy.DISABLED)
            preferences.edit()
                .putInt(KEY_PREVIOUS_SHOW_TOUCHES, TouchIndicatorPolicy.normalizeOriginalValue(original))
                .putBoolean(KEY_TOUCH_INDICATORS_ACTIVE, true)
                .apply()
        }
        val applied = runCatching {
            Settings.System.putInt(contentResolver, TouchIndicatorPolicy.SETTING_NAME, TouchIndicatorPolicy.ENABLED)
        }.getOrDefault(false)
        if (!applied) {
            sendCaptureError("Android did not allow the Show taps setting to be changed.")
            restoreTouchIndicatorsForSession()
        }
    }

    private fun restoreTouchIndicatorsForSession() {
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        if (!preferences.getBoolean(KEY_TOUCH_INDICATORS_ACTIVE, false)) return
        if (!Settings.System.canWrite(this)) return
        val original = preferences.getInt(KEY_PREVIOUS_SHOW_TOUCHES, TouchIndicatorPolicy.DISABLED)
        val restored = runCatching {
            Settings.System.putInt(contentResolver, TouchIndicatorPolicy.SETTING_NAME, original)
        }.getOrDefault(false)
        if (restored) {
            preferences.edit()
                .remove(KEY_PREVIOUS_SHOW_TOUCHES)
                .putBoolean(KEY_TOUCH_INDICATORS_ACTIVE, false)
                .apply()
        }
    }

    private fun enableOrientationLockForSession() {
        if (!Settings.System.canWrite(this)) {
            sendCaptureError("Orientation lock was skipped because Modify system settings access is unavailable.")
            return
        }
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        if (preferences.getBoolean(KEY_ORIENTATION_LOCK_ACTIVE, false)) return
        val displayRotation = runCatching {
            getSystemService(android.hardware.display.DisplayManager::class.java)
                .getDisplay(android.view.Display.DEFAULT_DISPLAY)?.rotation
        }.getOrNull() ?: android.view.Surface.ROTATION_0
        val targetRotation = OrientationLockPolicy.normalizeRotation(displayRotation)
        val savedAutoRotate = runCatching {
            Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, OrientationLockPolicy.AUTO_ROTATE_ENABLED)
        }.getOrDefault(OrientationLockPolicy.AUTO_ROTATE_ENABLED)
        val savedUserRotation = runCatching {
            Settings.System.getInt(contentResolver, Settings.System.USER_ROTATION, targetRotation)
        }.getOrDefault(targetRotation)
        preferences.edit()
            .putInt(KEY_PREVIOUS_AUTO_ROTATE, OrientationLockPolicy.normalizeAutoRotate(savedAutoRotate))
            .putInt(KEY_PREVIOUS_USER_ROTATION, OrientationLockPolicy.normalizeRotation(savedUserRotation))
            .putBoolean(KEY_ORIENTATION_LOCK_ACTIVE, true)
            .apply()
        val rotationWritten = runCatching {
            Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, targetRotation)
        }.getOrDefault(false)
        val autoRotateDisabled = rotationWritten && runCatching {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, OrientationLockPolicy.AUTO_ROTATE_DISABLED)
        }.getOrDefault(false)
        if (!autoRotateDisabled) {
            sendCaptureError("Android could not lock the current device orientation.")
            restoreOrientationLockForSession()
        }
    }

    private fun restoreOrientationLockForSession() {
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        if (!preferences.getBoolean(KEY_ORIENTATION_LOCK_ACTIVE, false) || !Settings.System.canWrite(this)) return
        val savedRotation = preferences.getInt(KEY_PREVIOUS_USER_ROTATION, android.view.Surface.ROTATION_0)
        val savedAutoRotate = preferences.getInt(KEY_PREVIOUS_AUTO_ROTATE, OrientationLockPolicy.AUTO_ROTATE_ENABLED)
        val rotationRestored = runCatching {
            Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, savedRotation)
        }.getOrDefault(false)
        val autoRotateRestored = rotationRestored && runCatching {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, savedAutoRotate)
        }.getOrDefault(false)
        if (autoRotateRestored) {
            preferences.edit()
                .remove(KEY_PREVIOUS_USER_ROTATION)
                .remove(KEY_PREVIOUS_AUTO_ROTATE)
                .putBoolean(KEY_ORIENTATION_LOCK_ACTIVE, false)
                .apply()
        }
    }

    private fun restoreIdleControlsAfterCapture() {
        getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
            .putBoolean(IdleFloatingControlsService.KEY_CAPTURE_PERMISSION_PENDING, false)
            .putBoolean(IdleFloatingControlsService.KEY_CAPTURE_ACTIVE, false)
            .putBoolean(CaptureQualityPolicy.KEY_HIGH_QUALITY_SESSION_ACTIVE, false)
            .apply()
        runCatching {
            ContextCompat.startForegroundService(
                this,
                Intent(this, IdleFloatingControlsService::class.java)
                    .setAction(IdleFloatingControlsService.ACTION_CAPTURE_FINISHED)
            )
        }.onFailure {
            Log.w(TAG, "Idle floating controls could not be restored after capture", it)
        }
    }

    private fun hideFloatingControls() {
        floatingControls?.hide()
        floatingControls = null
        overlayDismissed = true
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
    }

    @Synchronized
    private fun stopCapture(fromProjectionCallback: Boolean = false, discard: Boolean = false) {
        if (shuttingDown) return
        shuttingDown = true
        mainHandler.removeCallbacks(elapsedTicker)
        sendCaptureState(engine != null, paused, true)
        if (paused) {
            totalPausedMs += (monotonicMs() - pausedAtMs).coerceAtLeast(0L)
            paused = false
        }

        val controlsToHide = floatingControls
        floatingControls = null
        drawingOverlay?.hide()
        drawingOverlay = null
        startService(Intent(this, FacecamOverlayService::class.java).setAction(FacecamOverlayService.ACTION_STOP))
        restoreTouchIndicatorsForSession()
        restoreOrientationLockForSession()
        val activeEngine = engine
        val activeProjection = projection
        engine = null
        projection = null

        val completionLock = Any()
        var encoderFinished = false
        var controlsRemoved = controlsToHide == null
        var completionPosted = false

        fun finishWhenReady() {
            val ready = synchronized(completionLock) {
                if (encoderFinished && controlsRemoved && !completionPosted) {
                    completionPosted = true
                    true
                } else {
                    false
                }
            }
            if (ready) {
                mainHandler.post {
                    sendCaptureState(false, false)
                    captureInitializing = false
                    restoreIdleControlsAfterCapture()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }

        controlsToHide?.let { controls ->
            runCatching {
                controls.collapseThenHide {
                    synchronized(completionLock) { controlsRemoved = true }
                    finishWhenReady()
                }
            }.onFailure { error ->
                Log.w(TAG, "Floating toolbar could not collapse cleanly", error)
                synchronized(completionLock) { controlsRemoved = true }
                finishWhenReady()
            }
        }

        Thread({
            try {
                val output = activeEngine?.outputUri()
                try {
                    activeEngine?.stop()
                    if (discard && output != null) {
                        contentResolver.delete(output, null, null)
                        File(filesDir, "markers/recording_${output.lastPathSegment}.json").delete()
                    } else {
                        saveMarkers(output)
                    }
                } catch (error: Exception) {
                    if (discard && output != null) contentResolver.delete(output, null, null)
                    throw error
                }
            } catch (error: Exception) {
                Log.e(TAG, "Capture shutdown failed (${error.javaClass.simpleName})", error)
                sendCaptureError(error.message ?: "The recording could not be finalized")
            }
            if (!fromProjectionCallback) {
                try {
                    activeProjection?.stop()
                } catch (error: Exception) {
                    Log.w(TAG, "Projection stop failed (${error.javaClass.simpleName})", error)
                }
            }
            synchronized(completionLock) { encoderFinished = true }
            finishWhenReady()
        }, "ScreenRecorder-Shutdown").start()
    }

    @Synchronized
    private fun pauseCapture() {
        val activeEngine = engine ?: return
        if (paused || shuttingDown) return
        try {
            activeEngine.pause()
            paused = true
            pausedAtMs = monotonicMs()
            floatingControls?.setPaused(true)
            sendCaptureState(true, true)
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
        } catch (error: Exception) {
            Log.e(TAG, "Unable to pause capture (${error.javaClass.simpleName})")
            stopCapture()
        }
    }

    @Synchronized
    private fun resumeCapture() {
        val activeEngine = engine ?: return
        if (!paused || shuttingDown) return
        try {
            activeEngine.resume()
            totalPausedMs += (monotonicMs() - pausedAtMs).coerceAtLeast(0L)
            pausedAtMs = 0L
            paused = false
            floatingControls?.setPaused(false)
            sendCaptureState(true, false)
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
        } catch (error: Exception) {
            Log.e(TAG, "Unable to resume capture (${error.javaClass.simpleName})")
            stopCapture()
        }
    }

    @Synchronized
    private fun addMarker() {
        if (engine != null && !shuttingDown) {
            val now = if (paused) pausedAtMs else monotonicMs()
            markerOffsetsMs += (now - recordingStartedAtMs - totalPausedMs).coerceAtLeast(0L)
        }
    }

    private fun openRecorderApp(route: String?) {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            route?.let { putExtra(EXTRA_OPEN_OVERLAY_ROUTE, it) }
        }
        runCatching { startActivity(launchIntent) }
            .onFailure { sendCaptureError(it.message ?: "Screen Recorder Studio could not be opened.") }
    }

    private fun showFloatingControlsIfAllowed() {
        // Once the user has granted overlay permission, always show the recording
        // toolbar for an active capture. The idle-bubble preference must not hide
        // recording controls; the user can still remove this toolbar during a session.
        if (engine == null || overlayDismissed) return
        if (!Settings.canDrawOverlays(this)) {
            sendCaptureError("Floating controls are enabled, but Android's Display over other apps permission is off.")
            return
        }
        floatingControls?.hide()
        val recorderPreferences = getSharedPreferences("recorder_settings", MODE_PRIVATE)
        val currentFacecamEnabled = recorderPreferences.getBoolean("facecam_enabled", false)
        val currentFacecamShape = FacecamOptionsPolicy.normalizeShape(
            recorderPreferences.getString("facecam_shape", FacecamOptionsPolicy.RECTANGLE)
        )
        val controller = FloatingControlsController(
            this,
            microphoneAvailable = microphoneAvailable,
            recording = true,
            initialElapsedMs = activeElapsedMs(),
            facecamEnabled = currentFacecamEnabled,
            facecamShape = currentFacecamShape,
            onPause = { startService(Intent(this, ScreenCaptureService::class.java).setAction(ACTION_PAUSE)) },
            onResume = { startService(Intent(this, ScreenCaptureService::class.java).setAction(ACTION_RESUME)) },
            onMicrophoneToggle = { startService(Intent(this, ScreenCaptureService::class.java).setAction(ACTION_TOGGLE_MICROPHONE)) },
            onInternalAudioToggle = { startService(Intent(this, ScreenCaptureService::class.java).setAction(ACTION_TOGGLE_INTERNAL_AUDIO)) },
            internalAudioAvailable = internalAudioAvailable,
            onDrawScreen = { startService(Intent(this, ScreenCaptureService::class.java).setAction(ACTION_TOGGLE_DRAWING)) },
            onScreenshot = { startService(Intent(this, ScreenCaptureService::class.java).setAction(ACTION_SCREENSHOT)) },
            onOpenSettings = { openRecorderApp(OVERLAY_ROUTE_SETTINGS) },
            onOpenLibrary = { openRecorderApp(OVERLAY_ROUTE_LIBRARY) },
            onOpenLiveStream = { openRecorderApp(OVERLAY_ROUTE_LIVE_STREAM) },
            onOpenApp = { openRecorderApp(null) },
            onFacecamToggle = {
                val nextEnabled = FacecamOptionsPolicy.nextEnabled(
                    getSharedPreferences("recorder_settings", MODE_PRIVATE)
                        .getBoolean("facecam_enabled", false)
                )
                if (nextEnabled && (
                    checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED ||
                    !Settings.canDrawOverlays(this)
                )) {
                    sendCaptureError("Open Screen Recorder Studio and grant Camera and Display over other apps permissions before enabling facecam.")
                } else {
                    runCatching {
                        val action = if (nextEnabled) FacecamOverlayService.ACTION_START else FacecamOverlayService.ACTION_STOP
                        val serviceIntent = Intent(this, FacecamOverlayService::class.java).setAction(action)
                        if (nextEnabled) ContextCompat.startForegroundService(this, serviceIntent)
                        else startService(serviceIntent)
                    }.onFailure {
                        sendCaptureError(it.message ?: "Facecam could not be toggled from the floating menu.")
                    }
                }
            },
            onFacecamShapeChanged = { requestedShape ->
                val shape = FacecamOptionsPolicy.normalizeShape(requestedShape)
                val preferences = getSharedPreferences("recorder_settings", MODE_PRIVATE)
                preferences.edit().putString("facecam_shape", shape).apply()
                floatingControls?.setFacecamShape(shape)
                val isFacecamEnabled = preferences.getBoolean("facecam_enabled", false)
                val action = when (FacecamOptionsPolicy.actionForShapeSelection(isFacecamEnabled)) {
                    FacecamOptionsPolicy.ShapeSelectionAction.START -> FacecamOverlayService.ACTION_START
                    FacecamOptionsPolicy.ShapeSelectionAction.RECONFIGURE -> FacecamOverlayService.ACTION_RECONFIGURE
                }
                if (!isFacecamEnabled && (
                    checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED ||
                    !Settings.canDrawOverlays(this)
                )) {
                    sendCaptureError("Open Screen Recorder Studio and grant Camera and Display over other apps permissions before enabling facecam.")
                } else {
                    runCatching {
                        ContextCompat.startForegroundService(
                            this,
                            Intent(this, FacecamOverlayService::class.java).setAction(action)
                        )
                    }.onFailure {
                        sendCaptureError(it.message ?: "Facecam could not be started or reconfigured.")
                    }
                }
            },
            onMark = { startService(Intent(this, ScreenCaptureService::class.java).setAction(ACTION_MARK)) },
            onStop = { startService(Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP)) },
            onDiscard = { stopCapture(discard = true) },
            onError = { message, error ->
                if (error != null) Log.e(TAG, "Overlay operation failed (${error.javaClass.simpleName})")
                sendCaptureError(message)
            },
            onDismiss = {
                overlayDismissed = true
                floatingControls = null
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
            }
        )
        controller.setPaused(paused)
        controller.setMicrophoneMuted(microphoneMuted)
        controller.setInternalAudioMuted(internalAudioMuted)
        floatingControls = if (controller.show()) controller else null
    }

    @Synchronized
    private fun toggleMicrophone() {
        val activeEngine = engine ?: return
        val nextMuted = !microphoneMuted
        try {
            activeEngine.setMicrophoneMuted(nextMuted)
            microphoneMuted = nextMuted
            floatingControls?.setMicrophoneMuted(nextMuted)
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
        } catch (error: Exception) {
            sendCaptureError(error.message ?: "Microphone audio could not be changed")
        }
    }

    @Synchronized
    private fun toggleDrawingOverlay() {
        if (engine == null || shuttingDown) return
        if (!Settings.canDrawOverlays(this)) {
            sendCaptureError("Enable Display over other apps to use screen drawing.")
            return
        }
        val existing = drawingOverlay
        if (existing == null) {
            val created = ScreenDrawingOverlayController(this) { message ->
                sendCaptureError(message)
            }
            if (created.show()) {
                drawingOverlay = created
            }
            return
        }
        existing.toggleDrawingMode()
    }

    @Synchronized
    private fun toggleInternalAudio() {
        val activeEngine = engine ?: return
        if (!internalAudioAvailable || shuttingDown) return
        val nextMuted = !internalAudioMuted
        try {
            activeEngine.setInternalAudioMuted(nextMuted)
            internalAudioMuted = nextMuted
            floatingControls?.setInternalAudioMuted(nextMuted)
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
        } catch (error: Exception) {
            sendCaptureError(error.message ?: "App audio capture could not be changed")
        }
    }

    private fun monotonicMs(): Long = System.nanoTime() / 1_000_000L

    private fun activeElapsedMs(): Long {
        if (recordingStartedAtMs == 0L) return 0L
        val now = monotonicMs()
        val pausedDuration = totalPausedMs + if (paused) (now - pausedAtMs).coerceAtLeast(0L) else 0L
        return (now - recordingStartedAtMs - pausedDuration).coerceAtLeast(0L)
    }

    private fun saveMarkers(videoUri: android.net.Uri?) {
        if (videoUri == null || markerOffsetsMs.isEmpty()) return
        val directory = File(filesDir, "markers").apply { mkdirs() }
        val markerFile = File(directory, "recording_${videoUri.lastPathSegment}.json")
        val payload = JSONObject()
            .put("video_uri", videoUri.toString())
            .put("markers_ms", JSONArray(markerOffsetsMs))
        markerFile.writeText(payload.toString())
    }

    private fun sendCaptureError(message: String) {
        sendBroadcast(Intent(ACTION_STATE_CHANGED).setPackage(packageName).putExtra(EXTRA_ERROR, message))
    }

    private fun sendCaptureState(active: Boolean, isPaused: Boolean, isStopping: Boolean = false) {
        CaptureSessionState.publish(active, isPaused, isStopping, activeElapsedMs())
        sendBroadcast(
            Intent(ACTION_STATE_CHANGED).setPackage(packageName)
                .putExtra(EXTRA_ACTIVE, active)
                .putExtra(EXTRA_PAUSED, isPaused)
                .putExtra(EXTRA_STOPPING, isStopping)
                .putExtra(EXTRA_ELAPSED_MS, activeElapsedMs())
                .putExtra(EXTRA_OUTPUT_WIDTH, engine?.outputWidth() ?: 0)
                .putExtra(EXTRA_OUTPUT_HEIGHT, engine?.outputHeight() ?: 0)
                .putExtra(EXTRA_OUTPUT_FRAME_RATE, engine?.outputFrameRate() ?: 0)
        )
    }

    private fun canShowPersistentNotification(): Boolean = canShowPersistentNotification(this)

    private fun hasPersistentCaptureNotification(): Boolean {
        if (!canShowPersistentNotification()) return false
        return runCatching {
            getSystemService(NotificationManager::class.java)
                .activeNotifications
                .any { it.id == NOTIFICATION_ID }
        }.getOrDefault(false)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Screen recording",
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = "Persistent status while the screen is being recorded" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val togglePause = PendingIntent.getService(
            this, 2,
            Intent(this, ScreenCaptureService::class.java).setAction(if (paused) ACTION_RESUME else ACTION_PAUSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleMicrophone = PendingIntent.getService(
            this, 3,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_TOGGLE_MICROPHONE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleInternalAudio = PendingIntent.getService(
            this, 5,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_TOGGLE_INTERNAL_AUDIO),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val restoreOverlay = PendingIntent.getService(
            this, 4,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_ENABLE_OVERLAY),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val toggleDrawing = PendingIntent.getService(
            this, 6,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_TOGGLE_DRAWING),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val screenshot = PendingIntent.getService(
            this, 7,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_SCREENSHOT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_record_notification)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOnlyAlertOnce(true)
            .setContentTitle(
                when {
                    captureInitializing -> "Starting Screen Recorder Studio"
                    paused -> "Screen Recorder Studio recording is paused"
                    else -> "Screen Recorder Studio is recording your screen"
                }
            )
            .setContentText(
                when {
                    captureInitializing -> "Preparing screen capture"
                    paused -> "Recording paused"
                    microphoneAvailable && internalAudioAvailable && microphoneMuted && internalAudioMuted -> "Microphone + app audio muted"
                    microphoneAvailable && internalAudioAvailable && microphoneMuted -> "Microphone muted · App audio on"
                    microphoneAvailable && internalAudioAvailable && internalAudioMuted -> "Microphone on · App audio muted"
                    microphoneAvailable && internalAudioAvailable -> "Microphone + app audio"
                    microphoneAvailable && microphoneMuted -> "Microphone muted"
                    microphoneAvailable -> "Microphone audio on"
                    internalAudioAvailable && internalAudioMuted -> "App audio muted"
                    internalAudioAvailable -> "Permitted app audio on"
                    else -> "Screen recording without audio"
                }
            )
            .setContentIntent(openApp)
            .setWhen(System.currentTimeMillis() - activeElapsedMs())
            .setUsesChronometer(!paused && !captureInitializing)
            .setShowWhen(!captureInitializing)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(
                if (paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
                if (paused) "Resume" else "Pause",
                togglePause
            )
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stop)
            .apply {
                // Keep the primary pause/stop actions first, then audio mute controls so
                // microphone state remains visible in the collapsed system notification.
                if (microphoneAvailable) {
                    addAction(
                        if (microphoneMuted) android.R.drawable.ic_lock_silent_mode else android.R.drawable.ic_lock_silent_mode_off,
                        if (microphoneMuted) "Unmute mic" else "Mute mic",
                        toggleMicrophone
                    )
                }
                if (internalAudioAvailable) {
                    addAction(
                        if (internalAudioMuted) android.R.drawable.ic_lock_silent_mode else android.R.drawable.ic_lock_silent_mode_off,
                        if (internalAudioMuted) "Unmute app audio" else "Mute app audio",
                        toggleInternalAudio
                    )
                }
                if (overlayDismissed && getSharedPreferences(PREFERENCES, MODE_PRIVATE).getBoolean(KEY_FLOATING_CONTROLS, false)) {
                    addAction(android.R.drawable.ic_menu_view, "Show controls", restoreOverlay)
                }
                if (engine != null) {
                    addAction(android.R.drawable.ic_menu_camera, "Screenshot", screenshot)
                    addAction(android.R.drawable.ic_menu_edit, "Draw", toggleDrawing)
                }
            }
            .build()
    }

    override fun onDestroy() {
        if (screenOffReceiverRegistered) {
            runCatching { unregisterReceiver(screenOffReceiver) }
            screenOffReceiverRegistered = false
        }
        if (facecamStateReceiverRegistered) {
            runCatching { unregisterReceiver(facecamStateReceiver) }
            facecamStateReceiverRegistered = false
        }
        floatingControls?.hide()
        floatingControls = null
        drawingOverlay?.hide()
        drawingOverlay = null
        if (engine != null || projection != null) stopCapture()
        super.onDestroy()
    }

    companion object {
        fun canShowPersistentNotification(context: Context): Boolean {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(NotificationManager::class.java)
                val channel = manager.getNotificationChannel(CHANNEL_ID)
                if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) return false
            }
            return true
        }
        const val ACTION_START = "com.screenrecorderstudio.app.capture.START"
        const val ACTION_QUERY_STATE = "com.screenrecorderstudio.app.capture.QUERY_STATE"
        const val ACTION_STOP = "com.screenrecorderstudio.app.capture.STOP"
        const val ACTION_PAUSE = "com.screenrecorderstudio.app.capture.PAUSE"
        const val ACTION_RESUME = "com.screenrecorderstudio.app.capture.RESUME"
        const val ACTION_MARK = "com.screenrecorderstudio.app.capture.MARK"
        const val ACTION_SCREENSHOT = "com.screenrecorderstudio.app.capture.SCREENSHOT"
        const val ACTION_SCREENSHOT_SAVED = "com.screenrecorderstudio.app.capture.SCREENSHOT_SAVED"
        const val EXTRA_SCREENSHOT_URI = "screenshot_uri"
        const val ACTION_TOGGLE_MICROPHONE = "com.screenrecorderstudio.app.capture.TOGGLE_MICROPHONE"
        const val ACTION_TOGGLE_INTERNAL_AUDIO = "com.screenrecorderstudio.app.capture.TOGGLE_INTERNAL_AUDIO"
        const val ACTION_TOGGLE_DRAWING = "com.screenrecorderstudio.app.capture.TOGGLE_DRAWING"
        const val ACTION_DISCARD = "com.screenrecorderstudio.app.capture.DISCARD"
        const val ACTION_HIDE_OVERLAY = "com.screenrecorderstudio.app.capture.HIDE_OVERLAY"
        const val ACTION_ENABLE_OVERLAY = "com.screenrecorderstudio.app.capture.ENABLE_OVERLAY"
        const val ACTION_DISABLE_OVERLAY = "com.screenrecorderstudio.app.capture.DISABLE_OVERLAY"
        const val ACTION_STATE_CHANGED = "com.screenrecorderstudio.app.capture.STATE_CHANGED"
        const val EXTRA_ACTIVE = "capture_active"
        const val EXTRA_PAUSED = "capture_paused"
        const val EXTRA_STOPPING = "capture_stopping"
        const val EXTRA_ELAPSED_MS = "capture_elapsed_ms"
        const val EXTRA_OUTPUT_WIDTH = "capture_output_width"
        const val EXTRA_OUTPUT_HEIGHT = "capture_output_height"
        const val EXTRA_OUTPUT_FRAME_RATE = "capture_output_frame_rate"
        const val EXTRA_ERROR = "capture_error"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        const val EXTRA_MICROPHONE_ENABLED = "microphone_enabled"
        const val EXTRA_INTERNAL_AUDIO_ENABLED = "internal_audio_enabled"
        const val EXTRA_TOUCH_INDICATORS_ENABLED = "touch_indicators_enabled"
        const val EXTRA_ORIENTATION_LOCK_ENABLED = "orientation_lock_enabled"
        const val EXTRA_QUALITY_MODE = "capture_quality_mode"
        const val EXTRA_FRAME_RATE = "capture_frame_rate"
        const val EXTRA_BITRATE_MODE = "capture_bitrate_mode"
        const val EXTRA_SHOW_FLOATING_CONTROLS = "show_floating_controls"
        private const val CHANNEL_ID = "screen_recording"
        private const val PREFERENCES = "recorder_settings"
        private const val KEY_FLOATING_CONTROLS = "floating_controls_enabled"
        private const val KEY_MICROPHONE_ENABLED = "microphone_enabled"
        private const val KEY_TOUCH_INDICATORS_ACTIVE = "touch_indicators_active"
        private const val KEY_PREVIOUS_SHOW_TOUCHES = "previous_show_touches"
        private const val KEY_ORIENTATION_LOCK_ACTIVE = "orientation_lock_active"
        private const val KEY_PREVIOUS_AUTO_ROTATE = "previous_auto_rotate"
        private const val KEY_PREVIOUS_USER_ROTATION = "previous_user_rotation"
        private const val NOTIFICATION_ID = 4101
        private const val TAG = "ScreenCaptureService"
    }
}
