package com.screenrecorderstudio.app.capture

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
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
import com.screenrecorderstudio.app.BuildConfig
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

        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        val countdownOverride = intent.getIntExtra(EXTRA_CAPTURE_COUNTDOWN_OVERRIDE, -1)
        countdownRemaining = if (countdownOverride >= 0) {
            countdownOverride.coerceIn(0, 5)
        } else {
            preferences.getInt(KEY_COUNTDOWN_SECONDS, 3).coerceIn(0, 5)
        }

        if (ensureRecordingNoticeAccepted()) prepareCaptureFlow()
    }

    /**
     * Keep the floating Record action in this transparent activity while
     * prerequisites are handled. Only Android's system permission surfaces
     * should interrupt the current app; never auto-open the recorder home UI.
     */
    private fun ensureRecordingNoticeAccepted(): Boolean {
        val privacy = getSharedPreferences("privacy", MODE_PRIVATE)
        val acceptedVersion = privacy.getInt(
            "recording_notice_version",
            if (privacy.getBoolean("recording_notice_accepted", false)) 1 else 0
        )
        if (acceptedVersion >= RECORDING_NOTICE_VERSION) return true

        setWindowInteractive()
        val dialog = AlertDialog.Builder(this)
            .setTitle("Before you record")
            .setMessage(
                "Screen recording may capture private information, conversations, and copyrighted material.\n\n" +
                    "Only record people when you have the consent required by applicable law. Some jurisdictions require every participant's consent before recording conversations.\n\n" +
                    "You are responsible for having permission to record, use, and distribute the content you capture. Protected content may not be recordable.\n\n" +
                    "By choosing I Agree, you also accept the Terms of Use. Read them before continuing if you need the full conditions."
            )
            .setPositiveButton("I Agree") { _, _ ->
                privacy.edit()
                    .putBoolean("recording_notice_accepted", true)
                    .putInt("recording_notice_version", RECORDING_NOTICE_VERSION)
                    .putInt("terms_of_use_accepted_version", 1)
                    .apply()
                setWindowNonInteractive()
                window?.decorView?.post {
                    if (!isFinishing && !flowCompleted) prepareCaptureFlow()
                }
            }
            .setNegativeButton("Not now") { _, _ -> cancelAndFinish() }
            .setNeutralButton("Read Terms", null)
            .create()
        dialog.setCancelable(false)
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
                val termsUrl = BuildConfig.TERMS_OF_USE_URL
                if (termsUrl.isNotBlank()) {
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(termsUrl)))
                    }.onFailure {
                        Toast.makeText(this, "Terms of Use could not be opened.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        dialog.show()
        return false
    }

    private fun prepareCaptureFlow() {
        val preferences = getSharedPreferences(PREFERENCES, MODE_PRIVATE)
        val availableBytes = runCatching {
            StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes
        }.getOrNull()
        if (availableBytes == null) {
            showCaptureUnavailable("Device storage could not be checked. Check available storage and try again.")
            return
        }
        if (!StoragePolicy.hasEnoughSpace(availableBytes)) {
            showCaptureUnavailable("Free at least 1 GB of storage before recording.")
            return
        }
        if (preferences.getBoolean(LiveStreamService.KEY_ACTIVE_PREFERENCE, false)) {
            showCaptureUnavailable("Stop the live stream before starting a local recording.")
            return
        }

        val qualityMode = preferences.getString(KEY_QUALITY_MODE, "720") ?: "720"
        val frameRate = preferences.getInt(KEY_FRAME_RATE, 30)
        val hasPendingHighQualityReward = preferences.getBoolean(
            CaptureQualityPolicy.KEY_HIGH_QUALITY_REWARD_PENDING,
            false
        )
        if (!CaptureQualityPolicy.canStartFromOverlay(qualityMode, frameRate, hasPendingHighQualityReward)) {
            val feature = if (qualityMode == "4k") "4K" else "60 FPS"
            showCaptureUnavailable("$feature capture needs a reward unlock. Unlock it in recording settings or choose a standard profile.")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            setWindowInteractive()
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_NOTIFICATION_PERMISSION
            )
            return
        }

        if (!ScreenCaptureService.canShowPersistentNotification(this)) {
            showNotificationSettingsRequired()
            return
        }
        requestAudioPermissionIfNeeded()
    }

    private fun showCaptureUnavailable(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        cancelAndFinish()
    }

    private fun showNotificationSettingsRequired() {
        setWindowInteractive()
        AlertDialog.Builder(this)
            .setTitle("Notifications required")
            .setMessage(
                "Screen Recorder Studio needs its Screen recording notification enabled. " +
                    "Recording will not start without the persistent notification."
            )
            .setPositiveButton("Open settings") { _, _ ->
                runCatching {
                    val settingsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            putExtra(Settings.EXTRA_CHANNEL_ID, SCREEN_RECORDING_CHANNEL_ID)
                        }
                    }
                    startActivity(settingsIntent)
                }
                cancelAndFinish()
            }
            .setNegativeButton("Not now") { _, _ -> cancelAndFinish() }
            .setCancelable(false)
            .show()
    }

    private fun cancelAndFinish() {
        cancelCaptureFlow()
        finish()
    }

    private fun setWindowInteractive() {
        window?.clearFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        )
    }

    private fun setWindowNonInteractive() {
        window?.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        )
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
            setWindowInteractive()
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
        if (requestCode == REQUEST_NOTIFICATION_PERMISSION) {
            setWindowNonInteractive()
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED &&
                ScreenCaptureService.canShowPersistentNotification(this)
            ) {
                requestAudioPermissionIfNeeded()
            } else {
                showNotificationSettingsRequired()
            }
            return
        }
        if (requestCode != REQUEST_AUDIO_PERMISSION) return
        setWindowNonInteractive()
        if (grantResults.firstOrNull() != PackageManager.PERMISSION_GRANTED) {
            getSharedPreferences(PREFERENCES, MODE_PRIVATE).edit()
                .putBoolean(KEY_MICROPHONE_ENABLED, false)
                .putBoolean(KEY_INTERNAL_AUDIO_ENABLED, false)
                .apply()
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
        private const val EXTRA_CAPTURE_COUNTDOWN_OVERRIDE = "capture_countdown_override"
        private const val REQUEST_PROJECTION = 7101
        private const val REQUEST_AUDIO_PERMISSION = 7102
        private const val REQUEST_NOTIFICATION_PERMISSION = 7103
        private const val SCREEN_RECORDING_CHANNEL_ID = "screen_recording"
    }
}
