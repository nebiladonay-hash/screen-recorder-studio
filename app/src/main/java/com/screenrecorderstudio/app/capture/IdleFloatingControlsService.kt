package com.screenrecorderstudio.app.capture

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.screenrecorderstudio.app.EXTRA_OPEN_OVERLAY_ROUTE
import com.screenrecorderstudio.app.OVERLAY_ROUTE_LIBRARY
import com.screenrecorderstudio.app.OVERLAY_ROUTE_LIVE_STREAM
import com.screenrecorderstudio.app.OVERLAY_ROUTE_SCREENSHOT
import com.screenrecorderstudio.app.OVERLAY_ROUTE_SETTINGS

/**
 * Owns the idle floating controls independently of MainActivity.
 *
 * The Activity is intentionally not the WindowManager owner: configuration changes,
 * navigation, or Activity recreation must not detach the user's idle overlay.
 * Recording controls remain owned by ScreenCaptureService while capture is active.
 */
class IdleFloatingControlsService : Service() {
    private var controls: FloatingControlsController? = null
    private var drawingOverlay: ScreenDrawingOverlayController? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val overlayWatchdog = object : Runnable {
        override fun run() {
            val preferences = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            if (preferences.getBoolean(KEY_ENABLED, false) &&
                !preferences.getBoolean(KEY_HIDDEN_FOR_SESSION, false) &&
                Settings.canDrawOverlays(this@IdleFloatingControlsService)
            ) {
                if (controls?.isVisible() != true) showControls()
                mainHandler.postDelayed(this, OVERLAY_WATCHDOG_INTERVAL_MS)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        mainHandler.postDelayed(overlayWatchdog, OVERLAY_WATCHDOG_INTERVAL_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                hideControls()
                stopSelf(startId)
                return START_NOT_STICKY
            }
            ACTION_SHOW, null -> showControls()
        }
        return START_STICKY
    }

    private fun showControls() {
        val preferences = getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        if (!preferences.getBoolean(KEY_ENABLED, false) ||
            preferences.getBoolean(KEY_HIDDEN_FOR_SESSION, false) ||
            !Settings.canDrawOverlays(this)
        ) {
            hideControls()
            return
        }
        if (controls?.isVisible() == true) return
        hideControls()

        val microphoneEnabled = preferences.getBoolean(KEY_MICROPHONE_ENABLED, false)
        val controller = FloatingControlsController(
            context = this,
            microphoneAvailable = true,
            onPause = {},
            onResume = {},
            onMicrophoneToggle = {
                val enabled = !getSharedPreferences(PREFERENCES, MODE_PRIVATE)
                    .getBoolean(KEY_MICROPHONE_ENABLED, false)
                getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                    .putBoolean(KEY_MICROPHONE_ENABLED, enabled).apply()
                controls?.setMicrophoneMuted(!enabled)
            },
            onDrawScreen = { toggleDrawingOverlay() },
            onFacecamToggle = { toggleFacecamOverlay() },
            onMark = {},
            onStop = {},
            recording = false,
            onStartRecording = { launchRecorder(startCapture = true) },
            onStartRecordingWithDelay = { seconds -> launchRecorder(startCapture = true, countdown = seconds) },
            onStartRecordingWithMicrophone = {
                setMicrophoneEnabled(true)
                launchRecorder(startCapture = true)
            },
            onStartRecordingWithMicrophoneAndDelay = { seconds ->
                setMicrophoneEnabled(true)
                launchRecorder(startCapture = true, countdown = seconds)
            },
            onScreenshot = { launchRecorder(route = OVERLAY_ROUTE_SCREENSHOT) },
            onOpenSettings = { launchRecorder(route = OVERLAY_ROUTE_SETTINGS) },
            onOpenLibrary = { launchRecorder(route = OVERLAY_ROUTE_LIBRARY) },
            onOpenLiveStream = { launchRecorder(route = OVERLAY_ROUTE_LIVE_STREAM) },
            onOpenApp = { launchRecorder() },
            onDismiss = {
                preferences.edit().putBoolean(KEY_HIDDEN_FOR_SESSION, true).apply()
                hideControls()
                stopSelf()
            },
            onError = { message, error ->
                Log.e(TAG, message, error)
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
        hideControls()
        // Do not let the idle watchdog recreate the overlay while the Activity
        // is opening a route or starting a capture session.
        stopSelf()
        val launch = Intent(this, com.screenrecorderstudio.app.MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (startCapture) putExtra(EXTRA_START_CAPTURE_FROM_OVERLAY, true)
            countdown?.let { putExtra(EXTRA_CAPTURE_COUNTDOWN_OVERRIDE, it.coerceIn(0, 5)) }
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
        super.onDestroy()
    }

    companion object {
        const val ACTION_SHOW = "com.screenrecorderstudio.app.action.SHOW_IDLE_CONTROLS"
        const val ACTION_HIDE = "com.screenrecorderstudio.app.action.HIDE_IDLE_CONTROLS"
        private const val TAG = "IdleFloatingControls"
        private const val PREFERENCES = "recorder_settings"
        private const val KEY_ENABLED = "floating_controls_enabled"
        private const val KEY_HIDDEN_FOR_SESSION = "floating_controls_hidden_for_session"
        private const val KEY_MICROPHONE_ENABLED = "microphone_enabled"
        private const val OVERLAY_WATCHDOG_INTERVAL_MS = 2_000L
        private const val EXTRA_START_CAPTURE_FROM_OVERLAY = "start_capture_from_overlay"
        private const val EXTRA_CAPTURE_COUNTDOWN_OVERRIDE = "capture_countdown_override"
    }
}
