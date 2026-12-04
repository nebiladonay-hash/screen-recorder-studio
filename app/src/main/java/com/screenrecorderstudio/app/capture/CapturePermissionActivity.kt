package com.screenrecorderstudio.app.capture

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.screenrecorderstudio.app.MainActivity
import com.screenrecorderstudio.app.RECORDING_NOTICE_VERSION
import com.screenrecorderstudio.app.stream.LiveStreamService

/**
 * Transparent trampoline used only for the projection consent required by Android.
 * It keeps the main recorder UI out of the way when Record is tapped on the overlay.
 */
class CapturePermissionActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var countdownText: TextView
    private var countdownRemaining = 0
    private var flowCompleted = false

    private val countdownTick = object : Runnable {
        override fun run() {
            if (countdownRemaining > 0) {
                countdownText.visibility = TextView.VISIBLE
                countdownText.text = countdownRemaining.toString()
                countdownRemaining -= 1
                handler.postDelayed(this, 1_000L)
            } else {
                countdownText.text = "REC"
                handler.postDelayed({ requestProjectionPermission() }, 300L)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window?.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        )

        countdownText = TextView(this).apply {
            text = ""
            textSize = 38f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            visibility = TextView.GONE
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xE61A1A1A.toInt())
                setStroke(dp(2), 0xFFE53935.toInt())
            }
            setPadding(dp(26), dp(18), dp(26), dp(18))
            minWidth = dp(92)
            minHeight = dp(92)
        }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            addView(
                countdownText,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            )
        })

        if (!canStartWithoutMainUi()) {
            launchMainActivityForCapture()
            return
        }

        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        val countdownOverride = intent.getIntExtra(EXTRA_CAPTURE_COUNTDOWN_OVERRIDE, -1)
        countdownRemaining = if (countdownOverride >= 0) {
            countdownOverride.coerceIn(0, 5)
        } else {
            preferences.getInt(KEY_COUNTDOWN_SECONDS, 3).coerceIn(0, 5)
        }

        requestAudioPermissionIfNeeded()
    }

    private fun requestAudioPermissionIfNeeded() {
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        val audioRequested = preferences.getBoolean(KEY_MICROPHONE_ENABLED, false) ||
            preferences.getBoolean(KEY_INTERNAL_AUDIO_ENABLED, false)
        if (audioRequested &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            // Request audio permission from this transparent trampoline rather than
            // foregrounding MainActivity. Keep the system permission UI touchable.
            window?.clearFlags(
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            )
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO_PERMISSION)
        } else {
            continueCaptureFlow()
        }
    }

    @Deprecated("Uses the platform runtime permission callback for the microphone permission.")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_AUDIO_PERMISSION) return
        window?.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        )
        if (grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(
                this,
                "Audio permission was denied. Recording will continue without microphone or app audio.",
                Toast.LENGTH_LONG
            ).show()
        }
        continueCaptureFlow()
    }

    private fun continueCaptureFlow() {
        if (countdownRemaining > 0) handler.post(countdownTick)
        else requestProjectionPermission()
    }

    private fun canStartWithoutMainUi(): Boolean {
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        val privacy = getSharedPreferences("privacy", MODE_PRIVATE)
        val acceptedVersion = privacy.getInt(
            "recording_notice_version",
            if (privacy.getBoolean("recording_notice_accepted", false)) 1 else 0
        )
        if (acceptedVersion < RECORDING_NOTICE_VERSION) return false
        if (preferences.getBoolean(LiveStreamService.KEY_ACTIVE_PREFERENCE, false)) return false
        if (!Settings.canDrawOverlays(this)) return false
        if (!ScreenCaptureService.canShowPersistentNotification(this)) return false

        val qualityMode = preferences.getString(KEY_QUALITY_MODE, "720") ?: "720"
        val frameRate = preferences.getInt(KEY_FRAME_RATE, 30)
        val hasPendingHighQualityReward = preferences.getBoolean(
            CaptureQualityPolicy.KEY_HIGH_QUALITY_REWARD_PENDING,
            false
        )
        return CaptureQualityPolicy.canStartFromOverlay(
            qualityMode,
            frameRate,
            hasPendingHighQualityReward
        )
    }

    private fun requestProjectionPermission() {
        if (isFinishing || flowCompleted) return
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projectionIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            manager.createScreenCaptureIntent(
                MediaProjectionConfig.createConfigForDefaultDisplay()
            )
        } else {
            manager.createScreenCaptureIntent()
        }
        @Suppress("DEPRECATION")
        startActivityForResult(projectionIntent, REQUEST_PROJECTION)
    }

    @Deprecated("Uses the platform Activity result callback for the one-shot projection consent intent.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PROJECTION) return
        if (resultCode != RESULT_OK || data == null) {
            cancelCaptureFlow()
            Toast.makeText(this, "Screen-capture permission was cancelled.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        val audioPermissionGranted =
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val microphoneEnabled = preferences.getBoolean(KEY_MICROPHONE_ENABLED, false) && audioPermissionGranted
        val internalAudioEnabled = preferences.getBoolean(KEY_INTERNAL_AUDIO_ENABLED, false) && audioPermissionGranted
        val showFloatingControls =
            !preferences.getBoolean(KEY_HIDDEN_FOR_SESSION, false) &&
                Settings.canDrawOverlays(this)

        val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_START
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            putExtra(ScreenCaptureService.EXTRA_MICROPHONE_ENABLED, microphoneEnabled)
            putExtra(ScreenCaptureService.EXTRA_INTERNAL_AUDIO_ENABLED, internalAudioEnabled)
            putExtra(
                ScreenCaptureService.EXTRA_TOUCH_INDICATORS_ENABLED,
                preferences.getBoolean(KEY_TOUCH_INDICATORS, false)
            )
            putExtra(
                ScreenCaptureService.EXTRA_ORIENTATION_LOCK_ENABLED,
                preferences.getBoolean(KEY_ORIENTATION_LOCK, false)
            )
            putExtra(
                ScreenCaptureService.EXTRA_QUALITY_MODE,
                preferences.getString(KEY_QUALITY_MODE, "720") ?: "720"
            )
            putExtra(ScreenCaptureService.EXTRA_FRAME_RATE, preferences.getInt(KEY_FRAME_RATE, 30))
            putExtra(
                ScreenCaptureService.EXTRA_BITRATE_MODE,
                preferences.getString(KEY_BITRATE_MODE, "auto") ?: "auto"
            )
            putExtra(ScreenCaptureService.EXTRA_SHOW_FLOATING_CONTROLS, showFloatingControls)
        }

        try {
            runCatching {
                startService(
                    Intent(this, IdleFloatingControlsService::class.java)
                        .setAction(IdleFloatingControlsService.ACTION_CAPTURE_STARTED)
                )
            }
            ContextCompat.startForegroundService(this, serviceIntent)
            flowCompleted = true
            finish()
        } catch (error: Exception) {
            cancelCaptureFlow()
            Toast.makeText(
                this,
                error.message ?: "Screen recording could not start.",
                Toast.LENGTH_LONG
            ).show()
            finish()
        }
    }

    private fun launchMainActivityForCapture() {
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        preferences.edit()
            .putBoolean(IdleFloatingControlsService.KEY_CAPTURE_PERMISSION_PENDING, false)
            .apply()
        flowCompleted = true
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(EXTRA_START_CAPTURE_FROM_OVERLAY, true)
            val countdownOverride = intent.getIntExtra(EXTRA_CAPTURE_COUNTDOWN_OVERRIDE, -1)
            if (countdownOverride >= 0) {
                putExtra(EXTRA_CAPTURE_COUNTDOWN_OVERRIDE, countdownOverride.coerceIn(0, 5))
            }
        }
        startActivity(launch)
        finish()
    }

    private fun cancelCaptureFlow() {
        if (flowCompleted) return
        flowCompleted = true
        runCatching {
            startService(
                Intent(this, IdleFloatingControlsService::class.java)
                    .setAction(IdleFloatingControlsService.ACTION_CAPTURE_CANCELLED)
            )
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(countdownTick)
        if (!flowCompleted) cancelCaptureFlow()
        super.onDestroy()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val PREFERENCES = "recorder_settings"
        private const val KEY_MICROPHONE_ENABLED = "microphone_enabled"
        private const val KEY_INTERNAL_AUDIO_ENABLED = "internal_audio_enabled"
        private const val KEY_TOUCH_INDICATORS = "touch_indicators_enabled"
        private const val KEY_ORIENTATION_LOCK = "orientation_lock_enabled"
        private const val KEY_QUALITY_MODE = "capture_quality_mode"
        private const val KEY_FRAME_RATE = "capture_frame_rate"
        private const val KEY_BITRATE_MODE = "capture_bitrate_mode"
        private const val KEY_COUNTDOWN_SECONDS = "capture_countdown_seconds"
        private const val KEY_HIDDEN_FOR_SESSION = "floating_controls_hidden_for_session"
        private const val EXTRA_START_CAPTURE_FROM_OVERLAY = "start_capture_from_overlay"
        private const val EXTRA_CAPTURE_COUNTDOWN_OVERRIDE = "capture_countdown_override"
        private const val REQUEST_PROJECTION = 7101
        private const val REQUEST_AUDIO_PERMISSION = 7102
    }
}
