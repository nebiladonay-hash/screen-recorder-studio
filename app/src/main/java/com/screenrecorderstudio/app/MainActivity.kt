package com.screenrecorderstudio.app

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.media.projection.MediaProjectionConfig
import android.provider.Settings
import android.os.Build
import android.os.PowerManager
import android.text.format.Formatter
import android.util.Size
import android.os.Bundle
import android.widget.Toast
import android.widget.VideoView
import android.widget.MediaController
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.Image
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.screenrecorderstudio.app.capture.CaptureQualityPolicy
import com.screenrecorderstudio.app.capture.IdleFloatingControlsService
import com.screenrecorderstudio.app.capture.ScreenCaptureService
import com.screenrecorderstudio.app.capture.ScreenshotCaptureService
import com.screenrecorderstudio.app.diagnostics.DiagnosticsReporter
import com.screenrecorderstudio.app.legal.LegalScreen
import com.screenrecorderstudio.app.media.RecordingItem
import com.screenrecorderstudio.app.media.RecordingRepository
import com.screenrecorderstudio.app.media.StorageLocationPolicy
import com.screenrecorderstudio.app.media.VerticalExportService
import com.screenrecorderstudio.app.media.VideoExportQualityPolicy
import com.screenrecorderstudio.app.stream.LiveStreamService
import com.screenrecorderstudio.app.capture.LiveCaptionOverlayService
import com.screenrecorderstudio.app.capture.FacecamOverlayService
import com.screenrecorderstudio.app.capture.FacecamOptionsPolicy
import com.screenrecorderstudio.app.stream.RtmpStreamPolicy
import com.screenrecorderstudio.app.ui.theme.ScreenRecorderTheme
import androidx.media3.common.util.UnstableApi
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.screenrecorderstudio.app.capture.CaptureSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Accent = Color(0xFFE53935)
private const val RECORDING_NOTICE_VERSION = 3
internal const val EXTRA_OPEN_OVERLAY_ROUTE = "open_floating_route"
internal const val OVERLAY_ROUTE_SETTINGS = "settings"
internal const val OVERLAY_ROUTE_LIBRARY = "library"
internal const val OVERLAY_ROUTE_LIVE_STREAM = "live_stream"
internal const val OVERLAY_ROUTE_SCREENSHOT = "screenshot"

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        val next = current.baseContext
        if (next === current) break
        current = next
    }
    return current as? Activity
}

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

@androidx.annotation.OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {
    private val EXTRA_START_CAPTURE_FROM_OVERLAY = "start_capture_from_overlay"
    private val EXTRA_CAPTURE_COUNTDOWN_OVERRIDE = "capture_countdown_override"
    private val overlayRouteRequest = mutableStateOf<String?>(null)
    private val captureActive = mutableStateOf(false)
    private var lastBroadcastCaptureActive = false
    private val startCaptureRequested = mutableStateOf(false)
    private lateinit var rewardManager: RewardManager
    private val darkTheme = mutableStateOf(false)
    private val capturePaused = mutableStateOf(false)
    private val captureStopping = mutableStateOf(false)
    private val captureError = mutableStateOf<String?>(null)
    private val recordingElapsedMs = mutableStateOf(0L)
    private val actualCaptureProfile = mutableStateOf("")
    private val floatingControlsEnabled = mutableStateOf(false)
    private val overlayPermissionDisclosure = mutableStateOf(false)
    private val microphoneEnabled = mutableStateOf(false)
    private val internalAudioEnabled = mutableStateOf(false)
    private val captureQualityMode = mutableStateOf("auto")
    private val captureFrameRate = mutableStateOf(30)
    private val captureBitrateMode = mutableStateOf("auto")
    private val captureCountdownSeconds = mutableStateOf(3)
    private val captureCountdownOverride = mutableStateOf<Int?>(null)
    private val captureStorageLocation = mutableStateOf(StorageLocationPolicy.MOVIES)
    private val captureTouchIndicators = mutableStateOf(false)
    private val captureOrientationLock = mutableStateOf(false)
    private var pendingTouchIndicatorsPermission = false
    private var pendingOrientationLockPermission = false
    private val recordings = mutableStateOf<List<RecordingItem>>(emptyList())
    private val recordingNoticeAccepted = mutableStateOf(false)
    private val diagnosticsEnabled = mutableStateOf(false)
    private val exportInProgress = mutableStateOf(false)
    private val exportProgress = mutableStateOf(0)
    private val exportError = mutableStateOf<String?>(null)
    private val liveStreamActive = mutableStateOf(false)
    private val liveStreamStatus = mutableStateOf(LiveStreamService.STATUS_IDLE)
    private val liveStreamBitrate = mutableStateOf(0L)
    private val liveStreamError = mutableStateOf<String?>(null)
    private val liveCaptionsEnabled = mutableStateOf(false)
    private val facecamEnabled = mutableStateOf(false)
    private val facecamShape = mutableStateOf(FacecamOptionsPolicy.CIRCLE)
    private val exportStateReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                VerticalExportService.ACTION_STATE -> {
                    exportInProgress.value = intent.getBooleanExtra(VerticalExportService.EXTRA_ACTIVE, false)
                    exportProgress.value = intent.getIntExtra(VerticalExportService.EXTRA_PROGRESS, 0)
                }
                VerticalExportService.ACTION_PROGRESS -> {
                    exportProgress.value = intent.getIntExtra(VerticalExportService.EXTRA_PROGRESS, exportProgress.value)
                }
                VerticalExportService.ACTION_COMPLETED -> {
                    exportInProgress.value = false
                    exportProgress.value = 100
                    val output = intent.getStringExtra(VerticalExportService.EXTRA_OUTPUT_URI)
                    if (output?.contains("ScreenExport_") == true) {
                        Toast.makeText(
                            this@MainActivity,
                            "MP4 export saved to Gallery · Screen Recorder Studio/Exports in your selected video folder",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    refreshRecordings()
                }
                VerticalExportService.ACTION_GIF_COMPLETED -> {
                    exportInProgress.value = false
                    exportProgress.value = 100
                    Toast.makeText(this@MainActivity, "GIF saved in Pictures/Screen Recorder Studio/GIFs", Toast.LENGTH_LONG).show()
                }
                VerticalExportService.ACTION_WEBP_COMPLETED -> {
                    exportInProgress.value = false
                    exportProgress.value = 100
                    Toast.makeText(this@MainActivity, "Animated WebP saved in Pictures/Screen Recorder Studio/WebP", Toast.LENGTH_LONG).show()
                }
                VerticalExportService.ACTION_FAILED -> {
                    exportInProgress.value = false
                    exportError.value = intent.getStringExtra(VerticalExportService.EXTRA_ERROR) ?: "Export failed"
                }
                VerticalExportService.ACTION_CANCELLED -> {
                    exportInProgress.value = false
                    exportProgress.value = 0
                }
            }
        }
    }

    private val liveStreamStateReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            liveStreamActive.value = intent?.getBooleanExtra(LiveStreamService.EXTRA_ACTIVE, false) ?: false
            liveStreamStatus.value = intent?.getStringExtra(LiveStreamService.EXTRA_STATUS) ?: LiveStreamService.STATUS_IDLE
            liveStreamBitrate.value = intent?.getLongExtra(LiveStreamService.EXTRA_BITRATE, 0L) ?: 0L
            intent?.getStringExtra(LiveStreamService.EXTRA_ERROR)?.let { message ->
                liveStreamError.value = message
                Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private val captureStateReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == FacecamOverlayService.ACTION_STATE_CHANGED) {
                facecamEnabled.value = intent.getBooleanExtra(FacecamOverlayService.EXTRA_ACTIVE, false)
                return
            }
            if (intent?.action == FacecamOverlayService.ACTION_ERROR) {
                val message = intent.getStringExtra(FacecamOverlayService.EXTRA_ERROR) ?: "Facecam could not start."
                Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
                facecamEnabled.value = false
                return
            }
            if (intent?.action == ScreenCaptureService.ACTION_SCREENSHOT_SAVED) {
                Toast.makeText(this@MainActivity, "Screenshot saved to Pictures/Screen Recorder Studio.", Toast.LENGTH_SHORT).show()
                return
            }
            if (intent?.action == ScreenshotCaptureService.ACTION_COMPLETED) {
                val error = intent.getStringExtra(ScreenshotCaptureService.EXTRA_ERROR)
                Toast.makeText(
                    this@MainActivity,
                    error ?: "Screenshot saved to Pictures/Screen Recorder Studio.",
                    Toast.LENGTH_LONG
                ).show()
                return
            }
            val wasRecording = lastBroadcastCaptureActive
            val nextRecording = intent?.getBooleanExtra(ScreenCaptureService.EXTRA_ACTIVE, false) ?: false
            lastBroadcastCaptureActive = nextRecording
            val nextStopping = intent?.getBooleanExtra(ScreenCaptureService.EXTRA_STOPPING, false) ?: false
            captureActive.value = nextRecording
            capturePaused.value = intent?.getBooleanExtra(ScreenCaptureService.EXTRA_PAUSED, false) ?: false
            captureStopping.value = nextStopping
            recordingElapsedMs.value = intent?.getLongExtra(ScreenCaptureService.EXTRA_ELAPSED_MS, 0L) ?: 0L
            val outputWidth = intent?.getIntExtra(ScreenCaptureService.EXTRA_OUTPUT_WIDTH, 0) ?: 0
            val outputHeight = intent?.getIntExtra(ScreenCaptureService.EXTRA_OUTPUT_HEIGHT, 0) ?: 0
            val outputFps = intent?.getIntExtra(ScreenCaptureService.EXTRA_OUTPUT_FRAME_RATE, 0) ?: 0
            actualCaptureProfile.value = if (nextRecording && outputWidth > 0 && outputHeight > 0 && outputFps > 0) {
                "${outputWidth}×${outputHeight} · ${outputFps} fps"
            } else {
                ""
            }

            if (!wasRecording && nextRecording) {
                rewardManager.beginRecordingSession()
            } else if (wasRecording && !nextRecording && !nextStopping) {
                rewardManager.endRecordingSession()
                val preferences = getSharedPreferences("recorder_settings", MODE_PRIVATE)
                if (captureQualityMode.value == "4k") {
                    captureQualityMode.value = "720"
                    preferences.edit().putString("capture_quality_mode", "720").apply()
                }
                if (captureFrameRate.value == 60) {
                    captureFrameRate.value = 30
                    preferences.edit().putInt("capture_frame_rate", 30).apply()
                }
                if (liveCaptionsEnabled.value) {
                    startService(Intent(this@MainActivity, LiveCaptionOverlayService::class.java)
                        .setAction(LiveCaptionOverlayService.ACTION_STOP))
                    liveCaptionsEnabled.value = false
                }
            }
            intent?.getStringExtra(ScreenCaptureService.EXTRA_ERROR)?.let {
                captureError.value = it
                Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show()
            }
            if (captureActive.value) {
                captureError.value = null
                hideIdleFloatingControls()            } else {                if (!captureStopping.value && floatingControlsEnabled.value) showIdleFloatingControls()
                refreshRecordings()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val overlayPreferences = getSharedPreferences("recorder_settings", MODE_PRIVATE)
        if (overlayPreferences.getBoolean("floating_controls_enabled", false) &&
            !overlayPreferences.getBoolean("floating_controls_hidden_for_session", false) &&
            !overlayPreferences.getBoolean("floating_controls_pending_enable", false) &&
            Settings.canDrawOverlays(this)
        ) {
            runCatching {
                ContextCompat.startForegroundService(
                    this,
                    Intent(this, IdleFloatingControlsService::class.java)
                        .setAction(IdleFloatingControlsService.ACTION_ACTIVITY_VISIBLE)
                )
            }.onFailure { error ->
                Toast.makeText(
                    this,
                    "Floating controls could not start: ${error.message ?: error.javaClass.simpleName}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        ContextCompat.registerReceiver(
            this,
            captureStateReceiver,
            IntentFilter().apply {
                addAction(ScreenCaptureService.ACTION_STATE_CHANGED)
                addAction(ScreenCaptureService.ACTION_SCREENSHOT_SAVED)
                addAction(ScreenshotCaptureService.ACTION_COMPLETED)
                addAction(FacecamOverlayService.ACTION_STATE_CHANGED)
                addAction(FacecamOverlayService.ACTION_ERROR)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        startService(Intent(this, FacecamOverlayService::class.java).setAction(FacecamOverlayService.ACTION_QUERY_STATE))
        val exportFilter = IntentFilter().apply {
            addAction(VerticalExportService.ACTION_STATE)
            addAction(VerticalExportService.ACTION_PROGRESS)
            addAction(VerticalExportService.ACTION_COMPLETED)
            addAction(VerticalExportService.ACTION_GIF_COMPLETED)
            addAction(VerticalExportService.ACTION_WEBP_COMPLETED)
            addAction(VerticalExportService.ACTION_FAILED)
            addAction(VerticalExportService.ACTION_CANCELLED)
        }
        ContextCompat.registerReceiver(this, exportStateReceiver, exportFilter, ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(
            this,
            liveStreamStateReceiver,
            IntentFilter(LiveStreamService.ACTION_STATE),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        startService(Intent(this, LiveStreamService::class.java).setAction(LiveStreamService.ACTION_QUERY))
        startService(Intent(this, VerticalExportService::class.java).setAction(VerticalExportService.ACTION_QUERY))
        startService(Intent(this, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_QUERY_STATE
        })
        refreshRecordings()
    }

    override fun onStop() {
        val overlayPreferences = getSharedPreferences("recorder_settings", MODE_PRIVATE)
        // The idle overlay service is already promoted while the Activity is visible.
        // Starting another service from onStop can violate Android 12+ background-start
        // restrictions, including return from system permission Settings.
        // The existing service owns the overlay; onStart/onResume reactivate it.
        overlayPreferences.edit().putBoolean("floating_controls_activity_visible", false).apply()
        runCatching { unregisterReceiver(captureStateReceiver) }
        runCatching { unregisterReceiver(exportStateReceiver) }
        runCatching { unregisterReceiver(liveStreamStateReceiver) }
        super.onStop()
    }

    private fun canExport4k(): Boolean {
        val memoryInfo = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(memoryInfo)
        val thermalStatus = getSystemService(PowerManager::class.java).currentThermalStatus
        return memoryInfo.totalMem >= 8L * 1024L * 1024L * 1024L &&
            thermalStatus < PowerManager.THERMAL_STATUS_SEVERE
    }

    private fun startMp4Export(uri: Uri, preset: String, watermarkEnabled: Boolean) {
        if (exportInProgress.value) return
        exportInProgress.value = true
        exportProgress.value = 0
        exportError.value = null
        val intent = Intent(this, VerticalExportService::class.java).apply {
            action = VerticalExportService.ACTION_EXPORT_MP4
            putExtra(VerticalExportService.EXTRA_SOURCE_URI, uri.toString())
            putExtra(VerticalExportService.EXTRA_QUALITY_PRESET, preset)
            putExtra(VerticalExportService.EXTRA_WATERMARK_ENABLED, watermarkEnabled)
        }
        try {
            ContextCompat.startForegroundService(this, intent)
        } catch (error: Exception) {
            exportInProgress.value = false
            exportError.value = error.message ?: "MP4 export could not start."
        }
    }

    private fun startGifExport(uri: Uri, startMs: Long, endMs: Long) {
        if (exportInProgress.value) return
        exportInProgress.value = true
        exportProgress.value = 0
        exportError.value = null
        val intent = Intent(this, VerticalExportService::class.java).apply {
            action = VerticalExportService.ACTION_EXPORT_GIF
            putExtra(VerticalExportService.EXTRA_SOURCE_URI, uri.toString())
            putExtra(VerticalExportService.EXTRA_TRIM_START_MS, startMs)
            putExtra(VerticalExportService.EXTRA_TRIM_END_MS, endMs)
        }
        try {
            ContextCompat.startForegroundService(this, intent)
        } catch (error: Exception) {
            exportInProgress.value = false
            exportError.value = error.message ?: "GIF export could not start"
        }
    }

    private fun cancelVerticalExport() {
        startService(Intent(this, VerticalExportService::class.java).setAction(VerticalExportService.ACTION_CANCEL))
    }

    private fun refreshRecordings() {
        lifecycleScope.launch {
            recordings.value = withContext(Dispatchers.IO) {
                RecordingRepository(this@MainActivity).loadRecordings()
            }
        }
    }

    override fun onRetainCustomNonConfigurationInstance(): Any? =
        if (::rewardManager.isInitialized) rewardManager else null

    override fun onDestroy() {
        if (::rewardManager.isInitialized) {
            if (isChangingConfigurations) rewardManager.cancelPendingReward()
            else rewardManager.dispose()
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_START_CAPTURE_FROM_OVERLAY, false)) {
            startCaptureRequested.value = true
        }
        intent.getIntExtra(EXTRA_CAPTURE_COUNTDOWN_OVERRIDE, -1).takeIf { it >= 0 }?.let {
            captureCountdownOverride.value = it.coerceIn(0, 5)
        }
        overlayRouteRequest.value = intent.getStringExtra(EXTRA_OPEN_OVERLAY_ROUTE)
    }

    private fun launchFromFloatingControls(route: String? = null, startCapture: Boolean = false, countdownOverrideSeconds: Int? = null) {
        hideIdleFloatingControls()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (startCapture) putExtra(EXTRA_START_CAPTURE_FROM_OVERLAY, true)
            countdownOverrideSeconds?.let { putExtra(EXTRA_CAPTURE_COUNTDOWN_OVERRIDE, it.coerceIn(0, 5)) }
            route?.let { putExtra(EXTRA_OPEN_OVERLAY_ROUTE, it) }
        }
        startActivity(launchIntent)
    }

    private fun launchCaptureFromOverlay(countdownOverrideSeconds: Int? = null) =
        launchFromFloatingControls(startCapture = true, countdownOverrideSeconds = countdownOverrideSeconds)

    private fun showIdleFloatingControls() {
        if (!floatingControlsEnabled.value || captureActive.value || captureStopping.value ||
            getSharedPreferences("recorder_settings", MODE_PRIVATE)
                .getBoolean("floating_controls_hidden_for_session", false) ||
            !Settings.canDrawOverlays(this@MainActivity)
        ) return
        runCatching {
            ContextCompat.startForegroundService(
                this,
                Intent(this, IdleFloatingControlsService::class.java)
                    .setAction(IdleFloatingControlsService.ACTION_SHOW)
            )
        }.onFailure { error ->
            Toast.makeText(
                this,
                "Floating controls could not start: ${error.message ?: error.javaClass.simpleName}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun hideIdleFloatingControls() {
        startService(
            Intent(this, IdleFloatingControlsService::class.java)
                .setAction(IdleFloatingControlsService.ACTION_HIDE)
        )
    }

    private fun requestModifySystemSettingsAccess() {
        runCatching {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
        }.onFailure {
            pendingTouchIndicatorsPermission = false
            pendingOrientationLockPermission = false
            Toast.makeText(this, "Open Android Settings and allow Modify system settings to use recording display options.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        val preferences = getSharedPreferences("recorder_settings", MODE_PRIVATE)
        val permissionPrompted = preferences.getBoolean("floating_controls_permission_prompted", false)
        val canDrawOverlays = Settings.canDrawOverlays(this)
        val pendingFloatingEnable = preferences.getBoolean("floating_controls_pending_enable", false)
        if (pendingFloatingEnable) {
            // Activity-result delivery can be interrupted when Android recreates the
            // Activity while Settings is open. Resolve the permission here as a safe fallback.
            preferences.edit()
                .putBoolean("floating_controls_pending_enable", false)
                .putBoolean("floating_controls_enabled", canDrawOverlays)
                .putBoolean("floating_controls_hidden_for_session", false)
                .apply()
            floatingControlsEnabled.value = canDrawOverlays
            if (canDrawOverlays) {
                if (captureActive.value) {
                    hideIdleFloatingControls()
                    startService(
                        Intent(this, ScreenCaptureService::class.java)
                            .setAction(ScreenCaptureService.ACTION_ENABLE_OVERLAY)
                    )
                } else if (
                    !captureStopping.value &&
                    !startCaptureRequested.value &&
                    overlayRouteRequest.value == null
                ) {
                    showIdleFloatingControls()
                }
            } else {
                Toast.makeText(
                    this,
                    "Display over other apps permission was not granted. Floating controls remain off.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
        if (!canDrawOverlays) {
            hideIdleFloatingControls()
            if (floatingControlsEnabled.value && permissionPrompted) {
                preferences.edit().putBoolean("floating_controls_enabled", false).apply()
                floatingControlsEnabled.value = false
            }
        }
        if (pendingTouchIndicatorsPermission || pendingOrientationLockPermission) {
            val enableTouches = pendingTouchIndicatorsPermission
            val enableOrientation = pendingOrientationLockPermission
            pendingTouchIndicatorsPermission = false
            pendingOrientationLockPermission = false
            if (Settings.System.canWrite(this)) {
                val editor = getSharedPreferences("recorder_settings", MODE_PRIVATE).edit()
                if (enableTouches) {
                    editor.putBoolean("touch_indicators_enabled", true)
                    captureTouchIndicators.value = true
                }
                if (enableOrientation) {
                    editor.putBoolean("orientation_lock_enabled", true)
                    captureOrientationLock.value = true
                }
                editor.apply()
                Toast.makeText(this, "The requested display option is enabled for recording sessions only.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Modify system settings access was not granted. The requested option remains off.", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                CaptureSessionState.state.collect { snapshot ->
                    captureActive.value = snapshot.active
                    capturePaused.value = snapshot.paused
                    captureStopping.value = snapshot.stopping
                    recordingElapsedMs.value = snapshot.elapsedMs
                }
            }
        }
        rewardManager = lastCustomNonConfigurationInstance as? RewardManager ?: RewardManager(this)
        rewardManager.initialize()
        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startCaptureRequested.value = intent?.getBooleanExtra(EXTRA_START_CAPTURE_FROM_OVERLAY, false) == true
        intent?.getIntExtra(EXTRA_CAPTURE_COUNTDOWN_OVERRIDE, -1)?.takeIf { it >= 0 }?.let {
            captureCountdownOverride.value = it.coerceIn(0, 5)
        }
        overlayRouteRequest.value = intent?.getStringExtra(EXTRA_OPEN_OVERLAY_ROUTE)
        darkTheme.value = getSharedPreferences("recorder_settings", MODE_PRIVATE).getBoolean("dark_theme", false)
        val privacyPreferences = getSharedPreferences("privacy", MODE_PRIVATE)
        recordingNoticeAccepted.value = privacyPreferences.getInt(
            "recording_notice_version",
            if (privacyPreferences.getBoolean("recording_notice_accepted", false)) 1 else 0
        ) >= RECORDING_NOTICE_VERSION
        diagnosticsEnabled.value = DiagnosticsReporter.isEnabled(this)
        DiagnosticsReporter.initializeIfConsented(this)
        val recorderPreferences = getSharedPreferences("recorder_settings", MODE_PRIVATE)
        recorderPreferences.edit().putBoolean("capture_permission_pending", false).apply()
        // Enable the idle bubble by default on a clean install. A saved false value remains an explicit user opt-out.
        if (!recorderPreferences.contains("floating_controls_enabled")) {
            recorderPreferences.edit().putBoolean("floating_controls_enabled", true).apply()
        }
        floatingControlsEnabled.value = recorderPreferences.getBoolean("floating_controls_enabled", true)
        // A user dismissal is temporary; restore the bubble on the next app launch.
        recorderPreferences.edit().putBoolean("floating_controls_hidden_for_session", false).apply()
        overlayPermissionDisclosure.value =
            recordingNoticeAccepted.value &&
            floatingControlsEnabled.value &&
            !recorderPreferences.getBoolean("floating_controls_permission_prompted", false) &&
            !Settings.canDrawOverlays(this) &&
            !startCaptureRequested.value
        microphoneEnabled.value = recorderPreferences.getBoolean("microphone_enabled", false)
        facecamShape.value = FacecamOptionsPolicy.normalizeShape(
            recorderPreferences.getString("facecam_shape", FacecamOptionsPolicy.CIRCLE)
        )
        // Restore a paid/rewarded setting across configuration changes only while its session grant survives.
        val hasHighQualityReward = rewardManager.hasUnlock(RewardFeature.HIGH_QUALITY_CAPTURE)
        // Standard 1080p30 and app-audio capture are free. Only 4K and 60 FPS
        // depend on a session-scoped high-quality reward.
        val savedInternalAudio = recorderPreferences.getBoolean("internal_audio_enabled", false)
        internalAudioEnabled.value = savedInternalAudio
        val savedQuality = recorderPreferences.getString("capture_quality_mode", "720") ?: "720"
        val allowedQualityModes = CaptureQualityPolicy.availableQualityModes(canExport4k())
        captureQualityMode.value = savedQuality.takeIf {
            it in allowedQualityModes && (it != "4k" || hasHighQualityReward)
        } ?: "720"
        if (captureQualityMode.value != savedQuality) {
            recorderPreferences.edit().putString("capture_quality_mode", captureQualityMode.value).apply()
        }
        val savedFrameRate = CaptureQualityPolicy.normalizeFrameRate(recorderPreferences.getInt("capture_frame_rate", 30))
        captureFrameRate.value = if (savedFrameRate == 60 && !hasHighQualityReward) 30 else savedFrameRate
        if (captureFrameRate.value != savedFrameRate) {
            recorderPreferences.edit().putInt("capture_frame_rate", captureFrameRate.value).apply()
        }
        captureBitrateMode.value = recorderPreferences.getString("capture_bitrate_mode", "auto") ?: "auto"
        captureCountdownSeconds.value = recorderPreferences.getInt("capture_countdown_seconds", 3).coerceIn(0, 5)
        captureStorageLocation.value = StorageLocationPolicy.normalize(
            recorderPreferences.getString("recording_storage_location", StorageLocationPolicy.MOVIES)
                ?: StorageLocationPolicy.MOVIES
        )
        captureTouchIndicators.value = recorderPreferences.getBoolean("touch_indicators_enabled", false)
        captureOrientationLock.value = recorderPreferences.getBoolean("orientation_lock_enabled", false)
        setContent {
            ScreenRecorderTheme(darkTheme = darkTheme.value) {
                RecorderHome(
                    rewardManager = rewardManager,
                    darkTheme = darkTheme.value,
                    onThemeChanged = { enabled ->
                        getSharedPreferences("recorder_settings", MODE_PRIVATE).edit().putBoolean("dark_theme", enabled).apply()
                        darkTheme.value = enabled
                    },
                    recording = captureActive.value,
                    overlayRouteRequest = overlayRouteRequest.value,
                    onConsumeOverlayRouteRequest = { overlayRouteRequest.value = null },
                    recordingPaused = capturePaused.value,
                    recordingStopping = captureStopping.value,
                    recordingElapsedMs = recordingElapsedMs.value,
                    actualCaptureProfile = actualCaptureProfile.value,
                    captureError = captureError.value,
                    onDismissCaptureError = { captureError.value = null },
                    floatingControlsEnabled = floatingControlsEnabled.value,
                    showOverlayPermissionDisclosure = overlayPermissionDisclosure.value,
                    onEnableOverlayPermission = {
                        getSharedPreferences("recorder_settings", MODE_PRIVATE).edit()
                            .putBoolean("floating_controls_permission_prompted", true)
                            .putBoolean("floating_controls_pending_enable", true)
                            .apply()
                        overlayPermissionDisclosure.value = false
                    },
                    onDismissOverlayPermissionDisclosure = {
                        val preferences = getSharedPreferences("recorder_settings", MODE_PRIVATE)
                        preferences.edit()
                            .putBoolean("floating_controls_permission_prompted", true)
                            .putBoolean("floating_controls_pending_enable", false)
                            .putBoolean("floating_controls_enabled", false)
                            .apply()
                        overlayPermissionDisclosure.value = false
                        floatingControlsEnabled.value = false
                        hideIdleFloatingControls()
                    },
                    microphoneEnabled = microphoneEnabled.value,
                    internalAudioEnabled = internalAudioEnabled.value,
                    captureQualityMode = captureQualityMode.value,
                    captureFrameRate = captureFrameRate.value,
                    onCaptureFrameRateChanged = { value ->
                        val normalized = CaptureQualityPolicy.normalizeFrameRate(value)
                        recorderPreferences.edit().putInt("capture_frame_rate", normalized).apply()
                        captureFrameRate.value = normalized
                    },
                    captureBitrateMode = captureBitrateMode.value,
                    onCaptureBitrateModeChanged = { value ->
                        val normalized = value.takeIf { it in setOf("auto", "4", "8", "12", "16") } ?: "auto"
                        recorderPreferences.edit().putString("capture_bitrate_mode", normalized).apply()
                        captureBitrateMode.value = normalized
                    },
                    captureCountdownSeconds = captureCountdownSeconds.value,
                    captureCountdownOverride = captureCountdownOverride.value,
                    onConsumeCaptureCountdownOverride = { captureCountdownOverride.value = null },
                    onCaptureCountdownChanged = { value ->
                        val normalized = value.coerceIn(0, 5).let { if (it == 1 || it == 2 || it == 4) 3 else it }
                        recorderPreferences.edit().putInt("capture_countdown_seconds", normalized).apply()
                        captureCountdownSeconds.value = normalized
                    },
                    recordingStorageLocation = captureStorageLocation.value,
                    onRecordingStorageLocationChanged = { value ->
                        val normalized = StorageLocationPolicy.normalize(value)
                        recorderPreferences.edit().putString("recording_storage_location", normalized).apply()
                        captureStorageLocation.value = normalized
                    },
                    touchIndicatorsEnabled = captureTouchIndicators.value,
                    onTouchIndicatorsChanged = { enabled ->
                        if (!enabled) {
                            recorderPreferences.edit().putBoolean("touch_indicators_enabled", false).apply()
                            captureTouchIndicators.value = false
                        } else if (Settings.System.canWrite(this)) {
                            recorderPreferences.edit().putBoolean("touch_indicators_enabled", true).apply()
                            captureTouchIndicators.value = true
                        } else {
                            pendingTouchIndicatorsPermission = true
                            requestModifySystemSettingsAccess()
                        }
                    },
                    orientationLockEnabled = captureOrientationLock.value,
                    onOrientationLockChanged = { enabled ->
                        if (!enabled) {
                            recorderPreferences.edit().putBoolean("orientation_lock_enabled", false).apply()
                            captureOrientationLock.value = false
                        } else if (Settings.System.canWrite(this)) {
                            recorderPreferences.edit().putBoolean("orientation_lock_enabled", true).apply()
                            captureOrientationLock.value = true
                        } else {
                            pendingOrientationLockPermission = true
                            requestModifySystemSettingsAccess()
                        }
                    },
                    onCaptureQualityChanged = { mode ->
                        getSharedPreferences("recorder_settings", MODE_PRIVATE).edit()
                            .putString("capture_quality_mode", mode).apply()
                        captureQualityMode.value = mode
                    },
                    onMicrophoneEnabledChanged = { enabled ->
                        recorderPreferences.edit().putBoolean("microphone_enabled", enabled).apply()
                        microphoneEnabled.value = enabled
                    },
                    onInternalAudioEnabledChanged = { enabled ->
                        recorderPreferences.edit().putBoolean("internal_audio_enabled", enabled).apply()
                        internalAudioEnabled.value = enabled
                    },
                    onEnableFloatingControls = {
                        val preferences = getSharedPreferences("recorder_settings", MODE_PRIVATE)
                        if (!Settings.canDrawOverlays(this)) {
                            preferences.edit()
                                .putBoolean("floating_controls_enabled", false)
                                .putBoolean("floating_controls_pending_enable", false)
                                .apply()
                            Toast.makeText(
                                this,
                                "Allow Display over other apps, then switch Floating controls on again.",
                                Toast.LENGTH_LONG
                            ).show()
                        } else {
                            preferences.edit()
                                .putBoolean("floating_controls_enabled", true)
                                .putBoolean("floating_controls_pending_enable", false)
                                .putBoolean("floating_controls_hidden_for_session", false)
                                .apply()
                            floatingControlsEnabled.value = true
                            if (captureActive.value) {
                                hideIdleFloatingControls()
                                startService(Intent(this, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_ENABLE_OVERLAY))
                            } else {
                                showIdleFloatingControls()
                            }
                        }
                    },
                    onDisableFloatingControls = {
                        getSharedPreferences("recorder_settings", MODE_PRIVATE).edit()
                            .putBoolean("floating_controls_enabled", false).apply()
                        floatingControlsEnabled.value = false
                        hideIdleFloatingControls()
                        if (captureActive.value) {
                            startService(Intent(this, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_DISABLE_OVERLAY))
                        }
                    },
                    recordingNoticeAccepted = recordingNoticeAccepted.value,
                    onAcceptRecordingNotice = {
                        getSharedPreferences("privacy", MODE_PRIVATE).edit()
                            .putBoolean("recording_notice_accepted", true)
                            .putInt("recording_notice_version", RECORDING_NOTICE_VERSION)
                            .putInt("terms_of_use_accepted_version", 1)
                            .apply()
                        recordingNoticeAccepted.value = true
                        val preferences = getSharedPreferences("recorder_settings", MODE_PRIVATE)
                        overlayPermissionDisclosure.value =
                            floatingControlsEnabled.value &&
                            !preferences.getBoolean("floating_controls_permission_prompted", false) &&
                            !Settings.canDrawOverlays(this) &&
                            !captureActive.value
                    },
                    recordings = recordings.value,
                    exportInProgress = exportInProgress.value,
                    exportProgress = exportProgress.value,
                    exportError = exportError.value,
                    onDismissExportError = { exportError.value = null },
                    diagnosticsAvailable = DiagnosticsReporter.isAvailable(),
                    diagnosticsEnabled = diagnosticsEnabled.value,
                    onDiagnosticsChanged = { enabled ->
                        diagnosticsEnabled.value = enabled
                        DiagnosticsReporter.setConsent(this, enabled)
                    },
                    privacyPolicyUrl = BuildConfig.PRIVACY_POLICY_URL,
                    termsOfUseUrl = BuildConfig.TERMS_OF_USE_URL,
                    onCancelExport = { cancelVerticalExport() },
                    canRecord4k = canExport4k(),
                    facecamEnabled = facecamEnabled.value,
                    facecamShape = facecamShape.value,
                    onFacecamShapeChanged = { requestedShape ->
                        val shape = FacecamOptionsPolicy.normalizeShape(requestedShape)
                        if (shape != facecamShape.value) {
                            getSharedPreferences("recorder_settings", MODE_PRIVATE).edit()
                                .putString("facecam_shape", shape).apply()
                            facecamShape.value = shape
                            if (facecamEnabled.value) {
                                runCatching {
                                    ContextCompat.startForegroundService(
                                        this,
                                        Intent(this, FacecamOverlayService::class.java)
                                            .setAction(FacecamOverlayService.ACTION_RECONFIGURE)
                                    )
                                }.onFailure {
                                    Toast.makeText(this, it.message ?: "Facecam shape could not be changed", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                    onFacecamEnabledChanged = { enabled ->
                        try {
                            val serviceIntent = Intent(this, FacecamOverlayService::class.java).setAction(
                                if (enabled) FacecamOverlayService.ACTION_START else FacecamOverlayService.ACTION_STOP
                            )
                            if (enabled) ContextCompat.startForegroundService(this, serviceIntent) else startService(serviceIntent)
                            facecamEnabled.value = enabled
                        } catch (error: Exception) {
                            facecamEnabled.value = false
                            Toast.makeText(this, error.message ?: "Facecam could not start", Toast.LENGTH_LONG).show()
                        }
                    },
                    liveCaptionsEnabled = liveCaptionsEnabled.value,
                    onLiveCaptionsEnabledChanged = { enabled ->
                        try {
                            val serviceIntent = Intent(this, LiveCaptionOverlayService::class.java).setAction(
                                if (enabled) LiveCaptionOverlayService.ACTION_START else LiveCaptionOverlayService.ACTION_STOP
                            )
                            if (enabled) ContextCompat.startForegroundService(this, serviceIntent) else startService(serviceIntent)
                            liveCaptionsEnabled.value = enabled
                        } catch (error: Exception) {
                            liveCaptionsEnabled.value = false
                            Toast.makeText(this, error.message ?: "Live captions could not be started", Toast.LENGTH_LONG).show()
                        }
                    },
                    liveStreamActive = liveStreamActive.value,
                    liveStreamStatus = liveStreamStatus.value,
                    liveStreamBitrate = liveStreamBitrate.value,
                    liveStreamError = liveStreamError.value,
                    onStartLiveStream = { resultCode, data, endpoint, audioMode ->
                        if (captureActive.value) {
                            liveStreamError.value = "Stop the local recording before starting a live stream."
                            false
                        } else {
                            val streamIntent = Intent(this, LiveStreamService::class.java).apply {
                                action = LiveStreamService.ACTION_START
                                putExtra(LiveStreamService.EXTRA_RESULT_CODE, resultCode)
                                putExtra(LiveStreamService.EXTRA_RESULT_DATA, data)
                                putExtra(LiveStreamService.EXTRA_ENDPOINT, endpoint)
                                putExtra(LiveStreamService.EXTRA_AUDIO_MODE, audioMode)
                            }
                            try {
                                liveStreamError.value = null
                                ContextCompat.startForegroundService(this, streamIntent)
                                true
                            } catch (error: Exception) {
                                liveStreamError.value = error.message ?: "Live streaming could not start."
                                Toast.makeText(this, liveStreamError.value, Toast.LENGTH_LONG).show()
                                false
                            }
                        }
                    },
                    onStopLiveStream = {
                        startService(Intent(this, LiveStreamService::class.java).setAction(LiveStreamService.ACTION_STOP))
                    },
                    onExportGif = { uri, startMs, endMs -> startGifExport(uri, startMs, endMs) },
                    onOpenRecording = { uri ->
                        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    },
                    onShareRecording = { uri, preset, watermark -> startMp4Export(uri, preset, watermark) },
                    onDeleteRecording = { uri ->
                        RecordingRepository(this).deleteRecording(uri)
                        refreshRecordings()
                    },
                    onRenameRecording = { uri, requestedName ->
                        val renamed = RecordingRepository(this).renameRecording(uri, requestedName)
                        if (renamed) refreshRecordings()
                        renamed
                    },
                    onRecordingChanged = {
                        captureActive.value = it
                        if (!it) {
                            capturePaused.value = false
                            captureStopping.value = false
                        }
                    },
                    onCapturePermissionCancelled = {
                        if (floatingControlsEnabled.value && !captureActive.value) showIdleFloatingControls()
                    },
                    onPauseCapture = {
                        startService(Intent(this, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_PAUSE))
                    },
                    onResumeCapture = {
                        startService(Intent(this, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_RESUME))
                    },
                    hasNotificationPermission = {
                        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                            PackageManager.PERMISSION_GRANTED
                    },
                    onTakeScreenshot = { resultCode, data ->
                        try {
                            val screenshotIntent = Intent(this, ScreenshotCaptureService::class.java).apply {
                                action = ScreenshotCaptureService.ACTION_CAPTURE
                                putExtra(ScreenshotCaptureService.EXTRA_RESULT_CODE, resultCode)
                                putExtra(ScreenshotCaptureService.EXTRA_RESULT_DATA, data)
                            }
                            ContextCompat.startForegroundService(this, screenshotIntent)
                            true
                        } catch (error: Exception) {
                            Toast.makeText(this, error.message ?: "Screenshot capture could not start", Toast.LENGTH_LONG).show()
                            false
                        }
                    },
                    onStartCapture = { resultCode, data ->
                        val qualityRewardRequired = CaptureQualityPolicy.requiresHighQualityReward(
                            captureQualityMode.value,
                            captureFrameRate.value
                        )
                        if (qualityRewardRequired && !rewardManager.hasUnlock(RewardFeature.HIGH_QUALITY_CAPTURE)) {
                            Toast.makeText(this, "Unlock 1080p60 or 4K capture with a reward ad before recording.", Toast.LENGTH_LONG).show()
                            false
                        } else if (liveStreamActive.value) {
                            Toast.makeText(this, "Stop the live stream before starting a local recording.", Toast.LENGTH_LONG).show()
                            false
                        } else try {
                            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                                action = ScreenCaptureService.ACTION_START
                                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
                                putExtra(ScreenCaptureService.EXTRA_MICROPHONE_ENABLED, microphoneEnabled.value)
                                putExtra(ScreenCaptureService.EXTRA_INTERNAL_AUDIO_ENABLED, internalAudioEnabled.value)
                                putExtra(ScreenCaptureService.EXTRA_TOUCH_INDICATORS_ENABLED, captureTouchIndicators.value)
                                putExtra(ScreenCaptureService.EXTRA_ORIENTATION_LOCK_ENABLED, captureOrientationLock.value)
                                putExtra(ScreenCaptureService.EXTRA_QUALITY_MODE, captureQualityMode.value)
                                putExtra(ScreenCaptureService.EXTRA_FRAME_RATE, captureFrameRate.value)
                                putExtra(ScreenCaptureService.EXTRA_BITRATE_MODE, captureBitrateMode.value)
                                putExtra(
                                    ScreenCaptureService.EXTRA_SHOW_FLOATING_CONTROLS,
                                    Settings.canDrawOverlays(this@MainActivity) &&
                                        !getSharedPreferences("recorder_settings", MODE_PRIVATE)
                                            .getBoolean("floating_controls_hidden_for_session", false)
                                )
                            }
                            ContextCompat.startForegroundService(this, serviceIntent)
                            true
                        } catch (error: Exception) {
                            Toast.makeText(
                                this,
                                error.message ?: "Screen recording could not start",
                                Toast.LENGTH_LONG
                            ).show()
                            false
                        }
                    },
                    // Request new system consent for every capture; never persist/reuse its result Intent.
                    createProjectionIntent = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            projectionManager.createScreenCaptureIntent(
                                MediaProjectionConfig.createConfigForDefaultDisplay()
                            )
                        } else {
                            projectionManager.createScreenCaptureIntent()
                        }
                    },
                    startCaptureRequest = startCaptureRequested.value,
                    onConsumeStartCaptureRequest = { startCaptureRequested.value = false },
                    onStopCapture = {
                        startService(Intent(this, ScreenCaptureService::class.java).apply {
                            action = ScreenCaptureService.ACTION_STOP
                        })
                    }
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun RecorderHome(
    rewardManager: RewardManager,
    darkTheme: Boolean,
    onThemeChanged: (Boolean) -> Unit,
    recording: Boolean,
    overlayRouteRequest: String?,
    onConsumeOverlayRouteRequest: () -> Unit,
    recordingPaused: Boolean,
    recordingStopping: Boolean,
    recordingElapsedMs: Long,
    actualCaptureProfile: String,
    captureError: String?,
    onDismissCaptureError: () -> Unit,
    floatingControlsEnabled: Boolean,
    showOverlayPermissionDisclosure: Boolean,
    onEnableOverlayPermission: () -> Unit,
    onDismissOverlayPermissionDisclosure: () -> Unit,
    microphoneEnabled: Boolean,
    internalAudioEnabled: Boolean,
    captureQualityMode: String,
    captureFrameRate: Int,
    onCaptureFrameRateChanged: (Int) -> Unit,
    captureBitrateMode: String,
    onCaptureBitrateModeChanged: (String) -> Unit,
    captureCountdownSeconds: Int,
    captureCountdownOverride: Int?,
    onConsumeCaptureCountdownOverride: () -> Unit,
    onCaptureCountdownChanged: (Int) -> Unit,
    recordingStorageLocation: String,
    onRecordingStorageLocationChanged: (String) -> Unit,
    touchIndicatorsEnabled: Boolean,
    onTouchIndicatorsChanged: (Boolean) -> Unit,
    orientationLockEnabled: Boolean,
    onOrientationLockChanged: (Boolean) -> Unit,
    onCaptureQualityChanged: (String) -> Unit,
    onMicrophoneEnabledChanged: (Boolean) -> Unit,
    onInternalAudioEnabledChanged: (Boolean) -> Unit,
    onEnableFloatingControls: () -> Unit,
    onDisableFloatingControls: () -> Unit,
    recordingNoticeAccepted: Boolean,
    onAcceptRecordingNotice: () -> Unit,
    recordings: List<RecordingItem>,
    exportInProgress: Boolean,
    exportProgress: Int,
    exportError: String?,
    onDismissExportError: () -> Unit,
    onCancelExport: () -> Unit,
    canRecord4k: Boolean,
    facecamEnabled: Boolean,
    facecamShape: String,
    onFacecamShapeChanged: (String) -> Unit,
    onFacecamEnabledChanged: (Boolean) -> Unit,
    liveCaptionsEnabled: Boolean,
    onLiveCaptionsEnabledChanged: (Boolean) -> Unit,
    liveStreamActive: Boolean,
    liveStreamStatus: String,
    liveStreamBitrate: Long,
    liveStreamError: String?,
    onStartLiveStream: (Int, Intent, String, String) -> Boolean,
    onStopLiveStream: () -> Unit,
    onExportGif: (Uri, Long, Long) -> Unit,
    onOpenRecording: (Uri) -> Unit,
    onShareRecording: (Uri, String, Boolean) -> Unit,
    onDeleteRecording: (Uri) -> Unit,
    onRenameRecording: (Uri, String) -> Boolean,
    onRecordingChanged: (Boolean) -> Unit,
    onCapturePermissionCancelled: () -> Unit,
    onPauseCapture: () -> Unit,
    onResumeCapture: () -> Unit,
    diagnosticsAvailable: Boolean,
    diagnosticsEnabled: Boolean,
    onDiagnosticsChanged: (Boolean) -> Unit,
    privacyPolicyUrl: String,
    termsOfUseUrl: String,
    hasNotificationPermission: () -> Boolean,
    onStartCapture: (Int, Intent) -> Boolean,
    onTakeScreenshot: (Int, Intent) -> Boolean,
    createProjectionIntent: () -> Intent,
    startCaptureRequest: Boolean,
    onConsumeStartCaptureRequest: () -> Unit,
    onStopCapture: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var showQualityMenu by remember { mutableStateOf(false) }
    var showPowerTools by remember { mutableStateOf(false) }
    var showFacecamOptions by remember { mutableStateOf(false) }
    LaunchedEffect(liveStreamActive) { if (liveStreamActive) showPowerTools = true }
    var showLegal by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showAllRecordings by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Uri?>(null) }
    var renamingRecording by remember { mutableStateOf<RecordingItem?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var trimRecording by remember { mutableStateOf<RecordingItem?>(null) }
    var exportVideoRecording by remember { mutableStateOf<RecordingItem?>(null) }
    var exportVideoPreset by remember { mutableStateOf(VideoExportQualityPolicy.P720) }
    var trimStartMs by remember { mutableStateOf(0f) }
    var trimEndMs by remember { mutableStateOf(0f) }
    var countdownRemaining by remember { mutableStateOf(0) }
    var screenshotRequestPending by remember { mutableStateOf(false) }
    var showLiveStreamDialog by remember { mutableStateOf(false) }
    var streamServerUrl by remember { mutableStateOf("") }
    var streamKey by remember { mutableStateOf("") }
    var streamAudioMode by remember { mutableStateOf(RtmpStreamPolicy.AUDIO_NONE) }
    var pendingStreamEndpoint by remember { mutableStateOf("") }
    var pendingStreamAudioMode by remember { mutableStateOf(RtmpStreamPolicy.AUDIO_NONE) }
    var revealStreamKey by remember { mutableStateOf(false) }
    val captureScope = rememberCoroutineScope()
    LaunchedEffect(exportInProgress) {
        if (exportInProgress) {
            trimRecording = null
        }
    }
    val context = LocalContext.current
    var rewardFeature by remember { mutableStateOf<RewardFeature?>(null) }
    var rewardWallStatus by remember { mutableStateOf(RewardWallStatus.IDLE) }
    var pendingRewardAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingWatermarkedExportFallback by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun requestFeatureUnlock(feature: RewardFeature, onUnlocked: () -> Unit) {
        // GIF export can bypass ads in builds without configured publisher IDs.
        // CLEAN_EXPORT never bypasses its earned-reward requirement.
        if (RewardFallbackPolicy.canBypassWhenAdsDisabled(feature, BuildConfig.ADMOB_ENABLED)) {
            onUnlocked()
            return
        }
        if (rewardManager.hasUnlock(feature)) {
            if (!feature.sessionScoped) rewardManager.consume(feature)
            onUnlocked()
        } else {
            pendingRewardAction = onUnlocked
            rewardFeature = feature
            rewardWallStatus = RewardWallStatus.IDLE
        }
    }

    fun chooseCaptureQuality(mode: String) {
        if (mode == "4k") {
            requestFeatureUnlock(RewardFeature.HIGH_QUALITY_CAPTURE) { onCaptureQualityChanged(mode) }
        } else {
            onCaptureQualityChanged(mode)
        }
    }

    fun chooseCaptureFrameRate(value: Int) {
        if (value == 60) {
            requestFeatureUnlock(RewardFeature.HIGH_QUALITY_CAPTURE) { onCaptureFrameRateChanged(value) }
        } else {
            onCaptureFrameRateChanged(value)
        }
    }

    LaunchedEffect(overlayRouteRequest) {
        when (overlayRouteRequest) {
            OVERLAY_ROUTE_SETTINGS -> showSettings = true
            OVERLAY_ROUTE_LIBRARY -> showAllRecordings = true
            OVERLAY_ROUTE_LIVE_STREAM -> showLiveStreamDialog = true
            OVERLAY_ROUTE_SCREENSHOT -> screenshotRequestPending = true
        }
        if (overlayRouteRequest != null) onConsumeOverlayRouteRequest()
    }
    val secureScreen = showLegal || showSettings || trimRecording != null || exportVideoRecording != null || pendingDelete != null || showLiveStreamDialog || !recordingNoticeAccepted
    DisposableEffect(secureScreen) {
        val activityWindow = context.findActivity()?.window
        val wasSecure = activityWindow?.attributes?.flags
            ?.and(WindowManager.LayoutParams.FLAG_SECURE) == WindowManager.LayoutParams.FLAG_SECURE
        if (secureScreen) activityWindow?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (!wasSecure) activityWindow?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val overlayPreferences = context.getSharedPreferences("recorder_settings", Context.MODE_PRIVATE)
        // onResume is also a recovery path after process recreation. Only the first path
        // that consumes the pending flag may handle the permission result.
        val wasPending = overlayPreferences.getBoolean("floating_controls_pending_enable", false)
        if (wasPending) {
            overlayPreferences.edit().putBoolean("floating_controls_pending_enable", false).apply()
            if (Settings.canDrawOverlays(context)) {
                onEnableFloatingControls()
            } else {
                onDismissOverlayPermissionDisclosure()
                Toast.makeText(
                    context,
                    "Floating controls stay off. You can still record from this app.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }
    val captureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        context.getSharedPreferences("recorder_settings", Context.MODE_PRIVATE).edit()
            .putBoolean("capture_permission_pending", false)
            .apply()
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            onRecordingChanged(false)
            if (!onStartCapture(result.resultCode, result.data!!)) onCapturePermissionCancelled()
        } else {
            onRecordingChanged(false)
            onCapturePermissionCancelled()
            Toast.makeText(context, "Screen-capture permission was cancelled. Tap Record Screen to try again.", Toast.LENGTH_LONG).show()
        }
    }
    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            captureLauncher.launch(createProjectionIntent())
        } else {
            onMicrophoneEnabledChanged(false)
            onInternalAudioEnabledChanged(false)
            Toast.makeText(context, "Audio permission was denied. Continuing without audio capture.", Toast.LENGTH_LONG).show()
            captureLauncher.launch(createProjectionIntent())
        }
    }
    val facecamCameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onFacecamEnabledChanged(true)
        else Toast.makeText(context, "Camera permission is required for facecam.", Toast.LENGTH_LONG).show()
    }
    val facecamOverlayPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(context)) facecamCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        else Toast.makeText(context, "Allow display over other apps to show the facecam bubble.", Toast.LENGTH_LONG).show()
    }
    fun enableFacecamAfterShapeSelection() {
        when {
            !Settings.canDrawOverlays(context) -> facecamOverlayPermissionLauncher.launch(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            )
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED ->
                facecamCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            else -> onFacecamEnabledChanged(true)
        }
    }
    fun selectFacecamShape(shape: String) {
        onFacecamShapeChanged(shape)
        if (!facecamEnabled) enableFacecamAfterShapeSelection()
    }
    val liveCaptionMicrophoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onLiveCaptionsEnabledChanged(true)
        else Toast.makeText(context, "Microphone permission is required for live captions.", Toast.LENGTH_LONG).show()
    }
    val liveCaptionOverlayLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Settings.canDrawOverlays(context)) liveCaptionMicrophoneLauncher.launch(Manifest.permission.RECORD_AUDIO)
        else Toast.makeText(context, "Allow display over other apps to show the caption overlay.", Toast.LENGTH_LONG).show()
    }
    val liveStreamProjectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            if (onStartLiveStream(result.resultCode, data, pendingStreamEndpoint, pendingStreamAudioMode)) {
                showLiveStreamDialog = false
                streamServerUrl = ""
                streamKey = ""
                revealStreamKey = false
            }
        } else {
            Toast.makeText(context, "Live-stream screen-sharing permission was cancelled.", Toast.LENGTH_LONG).show()
        }
    }
    val screenshotProjectionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            if (!onTakeScreenshot(result.resultCode, data)) {
                Toast.makeText(context, "Screenshot capture could not start.", Toast.LENGTH_LONG).show()
            }
        } else {
            Toast.makeText(context, "Screenshot permission was cancelled.", Toast.LENGTH_SHORT).show()
        }
    }
    val liveStreamAudioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            liveStreamProjectionLauncher.launch(createProjectionIntent())
        } else {
            Toast.makeText(context, "Audio permission was denied. Choose No audio or grant microphone permission to stream.", Toast.LENGTH_LONG).show()
        }
    }
    fun openNotificationSettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra("android.provider.extra.APP_PACKAGE", context.packageName)
            )
        }.onFailure {
            Toast.makeText(context, "Enable Screen Recorder Studio notifications in Android Settings.", Toast.LENGTH_LONG).show()
        }
    }
    val liveStreamNotificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && ScreenCaptureService.canShowPersistentNotification(context)) {
            if (RtmpStreamPolicy.requiresMicrophonePermission(pendingStreamAudioMode) &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
            ) {
                liveStreamAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                liveStreamProjectionLauncher.launch(createProjectionIntent())
            }
        } else {
            Toast.makeText(context, "Enable notifications for Screen Recorder Studio before live streaming.", Toast.LENGTH_LONG).show()
            if (granted) openNotificationSettings()
        }
    }
    fun requestCapturePermission() {
        context.getSharedPreferences("recorder_settings", Context.MODE_PRIVATE).edit()
            .putBoolean("capture_permission_pending", true)
            .apply()
        if ((microphoneEnabled || internalAudioEnabled) &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            captureLauncher.launch(createProjectionIntent())
        }
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && ScreenCaptureService.canShowPersistentNotification(context)) {
            requestCapturePermission()
        } else {
            context.getSharedPreferences("recorder_settings", Context.MODE_PRIVATE).edit()
                .putBoolean("capture_permission_pending", false)
                .apply()
            Toast.makeText(
                context,
                "Allow Screen Recorder Studio notifications and enable its Screen recording channel before recording.",
                Toast.LENGTH_LONG
            ).show()
            if (granted) openNotificationSettings()
        }
    }
    fun beginLiveStream() {
        if (!recordingNoticeAccepted) {
            Toast.makeText(context, "Read and accept the recording notice before streaming.", Toast.LENGTH_LONG).show()
            return
        }
        if (recording || recordingStopping || exportInProgress) {
            Toast.makeText(context, "Stop recording or exporting before starting a live stream.", Toast.LENGTH_LONG).show()
            return
        }
        val endpoint = RtmpStreamPolicy.composeEndpoint(streamServerUrl, streamKey)
        if (endpoint == null) {
            Toast.makeText(context, "Enter a valid RTMP/RTMPS server URL and a separate stream key.", Toast.LENGTH_LONG).show()
            return
        }
        pendingStreamEndpoint = endpoint
        pendingStreamAudioMode = streamAudioMode
        if (Build.VERSION.SDK_INT >= 33 && !hasNotificationPermission()) {
            liveStreamNotificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        if (!ScreenCaptureService.canShowPersistentNotification(context)) {
            Toast.makeText(context, "Enable the Screen Recorder Studio notification channel before streaming.", Toast.LENGTH_LONG).show()
            openNotificationSettings()
            return
        }
        if (RtmpStreamPolicy.requiresMicrophonePermission(streamAudioMode) &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            liveStreamAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            liveStreamProjectionLauncher.launch(createProjectionIntent())
        }
    }

    fun beginScreenshot() {
        if (!recordingNoticeAccepted) {
            Toast.makeText(context, "Read and accept the recording notice before capturing the screen.", Toast.LENGTH_LONG).show()
            return
        }
        if (!ScreenCaptureService.canShowPersistentNotification(context)) {
            Toast.makeText(context, "Enable notifications before taking a screenshot.", Toast.LENGTH_LONG).show()
            openNotificationSettings()
            return
        }
        screenshotProjectionLauncher.launch(createProjectionIntent())
    }
    LaunchedEffect(screenshotRequestPending) {
        if (screenshotRequestPending) {
            screenshotRequestPending = false
            beginScreenshot()
        }
    }
    fun beginCapture() {
        val countdownForThisStart = captureCountdownOverride ?: captureCountdownSeconds
        onConsumeCaptureCountdownOverride()
        showQualityMenu = false
        if (liveStreamActive) {
            Toast.makeText(context, "Stop the live stream before starting a local recording.", Toast.LENGTH_LONG).show()
            return
        }
        if (!recordingNoticeAccepted) {
            Toast.makeText(
                context,
                "Read and acknowledge the recording notice before starting a recording.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && !hasNotificationPermission()) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        if (!ScreenCaptureService.canShowPersistentNotification(context)) {
            Toast.makeText(
                context,
                "Enable notifications and the Screen recording notification channel before starting. Recording will not run without its persistent notification.",
                Toast.LENGTH_LONG
            ).show()
            openNotificationSettings()
            return
        }
        if (countdownForThisStart > 0) {
            countdownRemaining = countdownForThisStart
            captureScope.launch {
                for (second in countdownForThisStart downTo 1) {
                    if (countdownRemaining != second) return@launch
                    delay(1_000L)
                    if (countdownRemaining != second) return@launch
                    countdownRemaining = second - 1
                }
                if (countdownRemaining == 0) requestCapturePermission()
            }
        } else {
            requestCapturePermission()
        }
    }
    LaunchedEffect(startCaptureRequest) {
        if (startCaptureRequest) {
            onConsumeStartCaptureRequest()
            beginCapture()
        }
    }
    if (showLiveStreamDialog) {
        AlertDialog(
            onDismissRequest = { showLiveStreamDialog = false },
            title = { Text("Set up live stream") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = streamServerUrl,
                        onValueChange = { streamServerUrl = it.take(384) },
                        label = { Text("RTMP / RTMPS server URL") },
                        placeholder = { Text("rtmps://server/app") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = streamKey,
                        onValueChange = { streamKey = it.take(256) },
                        label = { Text("Stream key") },
                        placeholder = { Text("Paste your stream key") },
                        singleLine = true,
                        visualTransformation = if (revealStreamKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { revealStreamKey = !revealStreamKey }) {
                                Text(if (revealStreamKey) "Hide" else "Show")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Stream audio", fontWeight = FontWeight.SemiBold)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(
                            selected = streamAudioMode == RtmpStreamPolicy.AUDIO_NONE,
                            onClick = { streamAudioMode = RtmpStreamPolicy.AUDIO_NONE },
                            label = { Text("No audio") }
                        )
                        FilterChip(
                            selected = streamAudioMode == RtmpStreamPolicy.AUDIO_MICROPHONE,
                            onClick = { streamAudioMode = RtmpStreamPolicy.AUDIO_MICROPHONE },
                            label = { Text("Microphone") }
                        )
                        FilterChip(
                            selected = streamAudioMode == RtmpStreamPolicy.AUDIO_INTERNAL,
                            onClick = { streamAudioMode = RtmpStreamPolicy.AUDIO_INTERNAL },
                            label = { Text("App audio") }
                        )
                        FilterChip(
                            selected = streamAudioMode == RtmpStreamPolicy.AUDIO_MIX,
                            onClick = { streamAudioMode = RtmpStreamPolicy.AUDIO_MIX },
                            label = { Text("Microphone + app audio") }
                        )
                    }
                    Text(
                        "Enter the server URL and stream key separately. The key is hidden and used only for this session; it is not saved. Android may block protected or opted-out app audio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = streamServerUrl.isNotBlank() && streamKey.isNotBlank() && !liveStreamActive && !recording && !exportInProgress,
                    onClick = { beginLiveStream() }
                ) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { showLiveStreamDialog = false }) { Text("Cancel") }
            }
        )
    }
    if (exportVideoRecording != null) {
        val selected = exportVideoRecording!!
        AlertDialog(
            onDismissRequest = { exportVideoRecording = null },
            title = { Text("Export video") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Choose output quality. The original recording stays unchanged.", color = colors.onSurfaceVariant)
                    listOf(
                        VideoExportQualityPolicy.P720 to "720p",
                        VideoExportQualityPolicy.P1080 to "1080p",
                        VideoExportQualityPolicy.P2K to "2K",
                        VideoExportQualityPolicy.P4K to "4K"
                    ).forEach { (preset, label) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { exportVideoPreset = preset }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = exportVideoPreset == preset, onClick = { exportVideoPreset = preset })
                            Spacer(Modifier.width(8.dp))
                            Text(label, color = colors.onSurface)
                            Spacer(Modifier.weight(1f))
                            Text(
                                when (preset) {
                                    VideoExportQualityPolicy.P720 -> "6 Mbps"
                                    VideoExportQualityPolicy.P1080 -> "12 Mbps"
                                    VideoExportQualityPolicy.P2K -> "24 Mbps"
                                    else -> "40 Mbps"
                                },
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Text(
                        "Higher output sizes cannot restore detail missing from the original recording. Export is saved under Screen Recorder Studio/Exports in your selected video folder.",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "A standard export with a Screen Recorder Studio watermark is always free. Removing the watermark requires a completed rewarded video. If an ad is unavailable, dismissed or fails, export with the watermark instead.",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        enabled = !exportInProgress,
                        onClick = {
                            onShareRecording(selected.uri, exportVideoPreset, true)
                            exportVideoRecording = null
                        }
                    ) { Text("Export free") }
                    TextButton(
                        enabled = !exportInProgress && BuildConfig.ADMOB_ENABLED,
                        onClick = {
                            val sourceUri = selected.uri
                            val preset = exportVideoPreset
                            pendingWatermarkedExportFallback = {
                                onShareRecording(sourceUri, preset, true)
                            }
                            requestFeatureUnlock(RewardFeature.CLEAN_EXPORT) {
                                pendingWatermarkedExportFallback = null
                                onShareRecording(sourceUri, preset, false)
                            }
                            exportVideoRecording = null
                        }
                    ) { Text("Remove watermark · Ad") }
                }
            },
            dismissButton = {
                TextButton(onClick = { exportVideoRecording = null }) { Text("Cancel") }
            }
        )
    }
    if (trimRecording != null) {
        val selected = trimRecording!!
        val duration = selected.durationMs.coerceAtLeast(1_000L).toFloat()
        val minGap = minOf(1_000f, duration / 2f).coerceAtLeast(1f)
        val maxStart = (trimEndMs - minGap).coerceAtLeast(0f)
        val minEnd = (trimStartMs + minGap).coerceAtMost(duration)
        AlertDialog(
            onDismissRequest = { trimRecording = null },
            title = { Text("Create GIF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val previewView = remember(selected.uri) { VideoView(context) }
                    DisposableEffect(selected.uri) {
                        previewView.setOnPreparedListener { player ->
                            player.setVolume(0f, 0f)
                            previewView.seekTo(trimStartMs.toInt())
                            previewView.start()
                        }
                        previewView.setMediaController(MediaController(context).apply { setAnchorView(previewView) })
                        previewView.setVideoURI(selected.uri)
                        onDispose { previewView.stopPlayback() }
                    }
                    LaunchedEffect(trimStartMs) {
                        if (previewView.isPlaying) previewView.seekTo(trimStartMs.toInt())
                    }
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxWidth().height(180.dp)
                    )
                    Text("Select a short section to turn into an animated GIF.", color = colors.onSurfaceVariant)
                    Text("Start · ${formatDuration(trimStartMs.toLong())}", fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = trimStartMs.coerceIn(0f, maxStart),
                        onValueChange = { trimStartMs = it.coerceIn(0f, maxStart) },
                        valueRange = 0f..maxStart,
                        modifier = Modifier.semantics { contentDescription = "GIF start time control" }
                    )
                    Text("End · ${formatDuration(trimEndMs.toLong())}", fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = trimEndMs.coerceIn(minEnd, duration),
                        onValueChange = { trimEndMs = it.coerceIn(minEnd, duration) },
                        valueRange = minEnd..duration,
                        modifier = Modifier.semantics { contentDescription = "GIF end time control" }
                    )
                    Text(
                        if (BuildConfig.ADMOB_ENABLED) {
                            "A short rewarded video unlocks GIF creation. If no video is available, you can continue without an ad. Your original MP4 remains unchanged."
                        } else {
                            "Rewarded ads are not configured in this build. GIF creation is available without an ad. Your original MP4 remains unchanged."
                        },
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !exportInProgress && trimEndMs - trimStartMs >= minGap,
                    onClick = {
                        val gifUri = selected.uri
                        val gifStartMs = trimStartMs.toLong()
                        val gifEndMs = trimEndMs.toLong()
                        requestFeatureUnlock(RewardFeature.GIF_EXPORT) {
                            trimRecording = null
                            onExportGif(gifUri, gifStartMs, gifEndMs)
                        }
                    }
                ) { Text(if (BuildConfig.ADMOB_ENABLED) "Watch ad · Create GIF" else "Create GIF") }
            },
            dismissButton = {
                TextButton(onClick = { trimRecording = null }) { Text("Cancel") }
            }
        )
    }
    if (countdownRemaining > 0) {
        AlertDialog(
            onDismissRequest = { countdownRemaining = 0 },
            title = { Text("Get ready") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Recording starts in")
                    Text(
                        countdownRemaining.toString(),
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { countdownRemaining = 0 }) { Text("Cancel") }
            }
        )
    }
    if (exportError != null) {
        AlertDialog(
            onDismissRequest = onDismissExportError,
            title = { Text("Export failed") },
            text = { Text(exportError) },
            confirmButton = { TextButton(onClick = onDismissExportError) { Text("OK") } }
        )
    }
    if (renamingRecording != null) {
        val selected = renamingRecording!!
        AlertDialog(
            onDismissRequest = { renamingRecording = null },
            title = { Text("Rename recording") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = renameValue,
                        onValueChange = { renameValue = it.take(80) },
                        label = { Text("Recording name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "The .mp4 extension is added automatically.",
                        color = colors.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = renameValue.isNotBlank() && !exportInProgress,
                    onClick = {
                        if (onRenameRecording(selected.uri, renameValue)) {
                            renamingRecording = null
                            Toast.makeText(context, "Recording renamed", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "That recording name could not be saved. Choose another name.", Toast.LENGTH_LONG).show()
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingRecording = null }) { Text("Cancel") }
            }
        )
    }
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete recording?") },
            text = { Text("This removes the original recording from this device. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete?.let(onDeleteRecording)
                    pendingDelete = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }
    if (!recordingNoticeAccepted && !showLegal) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Before you record") },
            text = {
                Text("Screen recording may capture private information, conversations, and copyrighted material.\n\nOnly record people when you have the consent required by applicable law. Some jurisdictions require every participant's consent before recording conversations.\n\nYou are responsible for having permission to record, use, and distribute the content you capture. Protected content may not be recordable.\n\nBy choosing I Agree, you also accept the Terms of Use. Read them before continuing if you need the full conditions.")
            },
            confirmButton = {
                TextButton(onClick = onAcceptRecordingNotice) { Text("I Agree") }
            },
            dismissButton = {
                TextButton(onClick = { showLegal = true }) { Text("Read Terms") }
            }
        )
    }
    if (showLegal) {
        LegalScreen(
            onBack = { showLegal = false },
            diagnosticsAvailable = diagnosticsAvailable,
            diagnosticsEnabled = diagnosticsEnabled,
            onDiagnosticsChanged = onDiagnosticsChanged,
            privacyPolicyUrl = privacyPolicyUrl,
            termsOfUseUrl = termsOfUseUrl
        )
    } else if (showSettings) {
        RecorderSettingsScreen(
            microphoneEnabled = microphoneEnabled,
            onMicrophoneEnabledChanged = onMicrophoneEnabledChanged,
            internalAudioEnabled = internalAudioEnabled,
            onInternalAudioEnabledChanged = onInternalAudioEnabledChanged,
            captureQualityMode = captureQualityMode,
            canRecord4k = canRecord4k,
            captureFrameRate = captureFrameRate,
            onCaptureFrameRateChanged = onCaptureFrameRateChanged,
            captureBitrateMode = captureBitrateMode,
            onCaptureBitrateModeChanged = onCaptureBitrateModeChanged,
            captureCountdownSeconds = captureCountdownSeconds,
            onCaptureCountdownChanged = onCaptureCountdownChanged,
            recordingStorageLocation = recordingStorageLocation,
            onRecordingStorageLocationChanged = onRecordingStorageLocationChanged,
            touchIndicatorsEnabled = touchIndicatorsEnabled,
            onTouchIndicatorsChanged = onTouchIndicatorsChanged,
            orientationLockEnabled = orientationLockEnabled,
            onOrientationLockChanged = onOrientationLockChanged,
            onCaptureQualityChanged = onCaptureQualityChanged,
            onRequestFeatureUnlock = { feature, action -> requestFeatureUnlock(feature, action) },
            floatingControlsEnabled = floatingControlsEnabled,
            onFloatingControlsChanged = { enabled ->
                if (enabled) {
                    if (Settings.canDrawOverlays(context)) {
                        onEnableFloatingControls()
                    } else {
                        val overlayIntent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.getSharedPreferences("recorder_settings", Context.MODE_PRIVATE).edit()
                            .putBoolean("floating_controls_pending_enable", true)
                            .apply()
                        runCatching {
                            overlayPermissionLauncher.launch(overlayIntent)
                        }.onFailure {
                            context.getSharedPreferences("recorder_settings", Context.MODE_PRIVATE).edit()
                                .putBoolean("floating_controls_pending_enable", false)
                                .apply()
                            Toast.makeText(
                                context,
                                "Android overlay settings could not be opened.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                } else {
                    onDisableFloatingControls()
                }
            },
            onOpenPrivacy = { showLegal = true },
            onBack = { showSettings = false },
            recording = recording
        )
    } else {
        Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                Modifier.size(10.dp).background(Accent, CircleShape)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text("Screen Recorder Studio", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
                                Text("SCREEN CAPTURE", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, letterSpacing = 1.1.sp)
                            }
                        }
                        IconButton(onClick = { onThemeChanged(!darkTheme) }) {
                            Icon(
                                if (darkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                contentDescription = if (darkTheme) "Switch to light theme" else "Switch to dark theme"
                            )
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Filled.Settings, contentDescription = "Settings")
                        }
                    }
                }
                if (captureError != null) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = colors.errorContainer)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    captureError,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onErrorContainer
                                )
                                IconButton(onClick = onDismissCaptureError) {
                                    Icon(Icons.Filled.Close, contentDescription = "Dismiss error", tint = colors.onErrorContainer)
                                }
                            }
                        }
                    }
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = colors.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier.size(8.dp).background(if (recording) Accent else colors.primary, CircleShape)
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    when {
                                        recordingStopping -> "SAVING RECORDING"
                                        recordingPaused -> "RECORDING PAUSED"
                                        recording -> "RECORDING IN PROGRESS"
                                        else -> "READY TO CAPTURE"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (recording) Accent else colors.primary,
                                    letterSpacing = 0.8.sp
                                )
                                Spacer(Modifier.weight(1f))
                                Text("FULL DISPLAY", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, letterSpacing = 0.5.sp)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text("Capture your screen", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
                                    Text(
                                        when {
                                            recordingStopping -> "Finalizing your MP4"
                                            recordingPaused -> "Paused · ${formatDuration(recordingElapsedMs)}"
                                            recording && actualCaptureProfile.isNotBlank() -> "Recording · $actualCaptureProfile"
                                            recording -> "Recording · ${formatDuration(recordingElapsedMs)}"
                                            else -> "MP4 · Saved locally · No account"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Button(
                                        onClick = { if (recording) onStopCapture() else beginCapture() },
                                        enabled = !recordingStopping && !liveStreamActive && (recording || recordingNoticeAccepted),
                                        modifier = Modifier.size(58.dp),
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(0.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
                                    ) {
                                        Icon(
                                            if (recording) Icons.Filled.Stop else Icons.Filled.Circle,
                                            contentDescription = if (recording) "Stop recording" else "Start screen recording",
                                            modifier = Modifier.size(25.dp)
                                        )
                                    }
                                    Text(
                                        when {
                                            recordingStopping -> "Saving"
                                            recording -> "Stop"
                                            else -> "Record"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.8f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CaptureControlTile(
                                    modifier = Modifier.weight(1f),
                                    title = "Mic",
                                    value = if (microphoneEnabled) "On" else "Off",
                                    icon = if (microphoneEnabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                                    highlighted = microphoneEnabled,
                                    enabled = !recording && !recordingStopping,
                                    onClick = { onMicrophoneEnabledChanged(!microphoneEnabled) }
                                )
                                Box(Modifier.weight(1f)) {
                                    CaptureControlTile(
                                        modifier = Modifier.fillMaxWidth(),
                                        title = "Facecam",
                                        value = if (facecamEnabled) {
                                            if (facecamShape == FacecamOptionsPolicy.CIRCLE) "Circle" else "Rectangle"
                                        } else "Off",
                                        icon = Icons.Filled.Videocam,
                                        highlighted = facecamEnabled,
                                        enabled = !recordingStopping && !exportInProgress,
                                        onClick = { showFacecamOptions = !showFacecamOptions }
                                    )
                                    DropdownMenu(
                                        expanded = showFacecamOptions,
                                        onDismissRequest = { showFacecamOptions = false },
                                        containerColor = colors.surface,
                                        shadowElevation = 8.dp
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Circle") },
                                            leadingIcon = { RadioButton(selected = facecamShape == FacecamOptionsPolicy.CIRCLE, onClick = null) },
                                            onClick = {
                                                showFacecamOptions = false
                                                selectFacecamShape(FacecamOptionsPolicy.CIRCLE)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Rectangle · 4:3") },
                                            leadingIcon = { RadioButton(selected = facecamShape == FacecamOptionsPolicy.RECTANGLE, onClick = null) },
                                            onClick = {
                                                showFacecamOptions = false
                                                selectFacecamShape(FacecamOptionsPolicy.RECTANGLE)
                                            }
                                        )
                                        if (facecamEnabled) {
                                            DropdownMenuItem(
                                                text = { Text("Turn facecam off") },
                                                onClick = {
                                                    showFacecamOptions = false
                                                    onFacecamEnabledChanged(false)
                                                }
                                            )
                                        }
                                    }
                                }
                                Box(Modifier.weight(1f)) {
                                    CaptureControlTile(
                                        modifier = Modifier.fillMaxWidth(),
                                        title = "Quality",
                                        value = when (captureQualityMode) {
                                            "480" -> "480p"
                                            "720" -> "720p"
                                            "1080" -> "1080p"
                                            "2k" -> "2K"
                                            "4k" -> "4K"
                                            else -> "Auto"
                                        } + " · ${captureFrameRate}",
                                        icon = Icons.Filled.Tune,
                                        highlighted = false,
                                        enabled = !recording && !recordingStopping,
                                        onClick = { showQualityMenu = true }
                                    )
                                    if (showQualityMenu) {
                                        ResolutionSelectorBottomSheet(
                                            selectedMode = captureQualityMode,
                                            canSelect4k = canRecord4k,
                                            onSelect = { mode ->
                                                showQualityMenu = false
                                                chooseCaptureQuality(mode)
                                            },
                                            onDismiss = { showQualityMenu = false }
                                        )
                                    }
                                }
                            }
                            Text(
                                "Captures your full device display, not just this app.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
                if (exportInProgress) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = colors.surface)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Exporting media", modifier = Modifier.weight(1f), color = colors.onSurface)
                                    Text("$exportProgress%", color = colors.primary, fontWeight = FontWeight.SemiBold)
                                    TextButton(onClick = onCancelExport) { Text("Cancel") }
                                }
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { exportProgress / 100f },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Recent recordings", style = MaterialTheme.typography.titleLarge)
                            Text("Original recordings are saved to your Gallery automatically. Export MP4 creates a separate copy at your selected quality; Create GIF is a separate option.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        if (recordings.size > 3) {
                            TextButton(onClick = { showAllRecordings = !showAllRecordings }) {
                                Text(if (showAllRecordings) "Show less" else "See all")
                            }
                        }
                    }
                }
                if (recordings.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Icon(Icons.Filled.VideoLibrary, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(32.dp))
                            Text("No recordings yet", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                            Text("Your recordings will appear here.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                } else {
                    items(
                        if (showAllRecordings) recordings else recordings.take(3),
                        key = { it.uri.toString() }
                    ) { item ->
                        var menuExpanded by remember(item.uri) { mutableStateOf(false) }
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenRecording(item.uri) },
                            color = colors.surface,
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            ListItem(
                                headlineContent = {
                                    Text(item.displayName, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                                },
                                supportingContent = {
                                    Text(
                                        "${formatDuration(item.durationMs)} · ${Formatter.formatFileSize(context, item.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                },
                                leadingContent = { RecordingThumbnail(item.uri) },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                        TextButton(
                                            onClick = { exportVideoRecording = item },
                                            enabled = !exportInProgress
                                        ) {
                                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Export MP4")
                                        }
                                        Box {
                                            IconButton(onClick = { menuExpanded = true }) {
                                                Icon(Icons.Filled.MoreVert, contentDescription = "Recording options")
                                            }
                                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                            DropdownMenuItem(
                                                text = { Text("Rename") },
                                                onClick = {
                                                    menuExpanded = false
                                                    renamingRecording = item
                                                    renameValue = item.displayName.removeSuffix(".mp4").removeSuffix(".MP4")
                                                },
                                                enabled = !exportInProgress
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Create GIF") },
                                                leadingIcon = { Icon(Icons.Filled.Movie, contentDescription = null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    trimRecording = item
                                                    trimStartMs = 0f
                                                    trimEndMs = item.durationMs.coerceAtLeast(1_000L).toFloat()
                                                },
                                                enabled = !exportInProgress
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Delete") },
                                                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                                onClick = { menuExpanded = false; pendingDelete = item.uri },
                                                enabled = !exportInProgress
                                            )
                                        }
                                        }
                                    }
                                },
                                colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = colors.surface)
                            )
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Creator tools", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                            Surface(shape = RoundedCornerShape(20.dp), color = Accent.copy(alpha = 0.09f)) {
                                Text("PREMIUM", modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = Accent)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CreatorToolCard(
                                modifier = Modifier.weight(1f),
                                title = "GIF maker",
                                subtitle = "Short clips",
                                access = if (BuildConfig.ADMOB_ENABLED) "REWARDED" else "FREE",
                                icon = Icons.Filled.Movie,
                                enabled = recordings.isNotEmpty() && !exportInProgress
                            ) {
                                recordings.firstOrNull()?.let { recordingItem ->
                                    trimRecording = recordingItem
                                    trimStartMs = 0f
                                    trimEndMs = recordingItem.durationMs.coerceAtLeast(1_000L).toFloat()
                                }
                            }
                            CreatorToolCard(
                                modifier = Modifier.weight(1f),
                                title = "Clean export",
                                subtitle = "Remove watermark",
                                access = if (BuildConfig.ADMOB_ENABLED) "REWARDED" else "AD OFF",
                                icon = Icons.Filled.Share,
                                enabled = recordings.isNotEmpty() && !exportInProgress && BuildConfig.ADMOB_ENABLED
                            ) {
                                recordings.firstOrNull()?.let { recordingItem ->
                                    exportVideoPreset = VideoExportQualityPolicy.P720
                                    exportVideoRecording = recordingItem
                                }
                            }
                            CreatorToolCard(
                                modifier = Modifier.weight(1f),
                                title = "High quality",
                                subtitle = "1080p60 · 4K",
                                access = if (BuildConfig.ADMOB_ENABLED) "REWARDED" else "AD OFF",
                                icon = Icons.Filled.Tune,
                                enabled = !recording && !recordingStopping && BuildConfig.ADMOB_ENABLED
                            ) {
                                showQualityMenu = true
                            }
                        }
                    }
                }
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = colors.surfaceVariant.copy(alpha = 0.48f))
                    ) {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { showPowerTools = !showPowerTools },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Live & Assist", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                                    Text("Streaming and live captions", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                }
                                Icon(
                                    if (showPowerTools) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = if (showPowerTools) "Collapse tools" else "Expand tools",
                                    tint = colors.onSurfaceVariant
                                )
                            }
                            if (showPowerTools) {
                                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = colors.outlineVariant)
                                if (liveStreamActive) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            when (liveStreamStatus) {
                                                LiveStreamService.STATUS_LIVE -> "Live stream is active"
                                                LiveStreamService.STATUS_CONNECTING -> "Connecting to live stream"
                                                LiveStreamService.STATUS_FAILED -> "Live stream failed"
                                                else -> "Live stream"
                                            },
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (liveStreamStatus == LiveStreamService.STATUS_LIVE) colors.primary else colors.onSurface
                                        )
                                        if (liveStreamStatus == LiveStreamService.STATUS_LIVE && liveStreamBitrate > 0L) {
                                            Text("Outgoing bitrate · ${liveStreamBitrate / 1000} kb/s", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                        }
                                        TextButton(onClick = onStopLiveStream) { Text("Stop live stream") }
                                    }
                                } else {
                                    TextButton(
                                        onClick = { showLiveStreamDialog = true },
                                        enabled = !recording && !recordingStopping && !exportInProgress && recordingNoticeAccepted
                                    ) {
                                        Icon(Icons.Filled.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Set up live stream")
                                    }
                                }
                                TextButton(
                                    onClick = {
                                        if (liveCaptionsEnabled) {
                                            onLiveCaptionsEnabledChanged(false)
                                        } else {
                                            if (!Settings.canDrawOverlays(context)) liveCaptionOverlayLauncher.launch(
                                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                            ) else liveCaptionMicrophoneLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    enabled = !recordingStopping && !exportInProgress
                                ) {
                                    Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (liveCaptionsEnabled) "Disable live captions" else "Enable live captions")
                                }
                                if (liveStreamError != null) {
                                    Text(liveStreamError, color = colors.error, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                item {
                    TextButton(onClick = { showLegal = true }) {
                        Text("Privacy & terms", color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (showOverlayPermissionDisclosure) {
        AlertDialog(
            onDismissRequest = onDismissOverlayPermissionDisclosure,
            title = { Text("Floating record button") },
            text = {
                Text(
                    "Show a small draggable record button over other apps. It appears when Screen Recorder Studio opens and can be removed at any time. Tapping it only opens the recording flow; Android will still ask you to approve each screen-recording session. You can skip this and record from the app instead."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onEnableOverlayPermission()
                        runCatching {
                            overlayPermissionLauncher.launch(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }.onFailure {
                            context.getSharedPreferences("recorder_settings", Context.MODE_PRIVATE).edit()
                                .putBoolean("floating_controls_pending_enable", false)
                                .apply()
                            onDismissOverlayPermissionDisclosure()
                            Toast.makeText(
                                context,
                                "Open Android Settings and allow Display over other apps for Screen Recorder Studio.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                ) {
                    Text("Enable floating button")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissOverlayPermissionDisclosure) {
                    Text("Not now")
                }
            }
        )
    }
    rewardFeature?.let { feature ->
        RewardWallBottomSheet(
            feature = feature,
            status = rewardWallStatus,
            canContinueWithoutAd = RewardFallbackPolicy.canContinueWithoutAd(feature),
            onContinueWithoutAd = {
                val action = if (RewardFallbackPolicy.continuesWithWatermark(feature)) {
                    pendingWatermarkedExportFallback
                } else {
                    pendingRewardAction
                }
                pendingWatermarkedExportFallback = null
                pendingRewardAction = null
                rewardFeature = null
                rewardWallStatus = RewardWallStatus.IDLE
                action?.invoke()
            },
            onWatchAd = {
                val activity = context.findActivity()
                if (activity == null) {
                    rewardWallStatus = RewardWallStatus.UNAVAILABLE
                } else {
                    rewardWallStatus = RewardWallStatus.LOADING
                    rewardManager.showRewardedAd(
                        activity = activity,
                        onStatus = { nextStatus -> rewardWallStatus = nextStatus },
                        onResult = { outcome ->
                            when (outcome) {
                                RewardAdOutcome.EARNED -> {
                                    val grantedFeature = rewardFeature
                                    if (grantedFeature != null) {
                                        rewardManager.grant(grantedFeature)
                                        if (!grantedFeature.sessionScoped) rewardManager.consume(grantedFeature)
                                    }
                                    val action = pendingRewardAction
                                    pendingRewardAction = null
                                    rewardFeature = null
                                    rewardWallStatus = RewardWallStatus.IDLE
                                    action?.invoke()
                                }
                                RewardAdOutcome.SKIPPED -> rewardWallStatus = RewardWallStatus.SKIPPED
                                RewardAdOutcome.UNAVAILABLE,
                                RewardAdOutcome.FAILED -> rewardWallStatus = RewardWallStatus.UNAVAILABLE
                            }
                        }
                    )
                }
            },
            onDismiss = {
                rewardManager.cancelPendingReward()
                rewardFeature = null
                pendingRewardAction = null
                pendingWatermarkedExportFallback = null
                rewardWallStatus = RewardWallStatus.IDLE
            }
        )
    }
}

@Composable
private fun RecorderSettingsScreen(
    microphoneEnabled: Boolean,
    onMicrophoneEnabledChanged: (Boolean) -> Unit,
    internalAudioEnabled: Boolean,
    onInternalAudioEnabledChanged: (Boolean) -> Unit,
    captureQualityMode: String,
    canRecord4k: Boolean,
    captureFrameRate: Int,
    onCaptureFrameRateChanged: (Int) -> Unit,
    captureBitrateMode: String,
    onCaptureBitrateModeChanged: (String) -> Unit,
    captureCountdownSeconds: Int,
    onCaptureCountdownChanged: (Int) -> Unit,
    recordingStorageLocation: String,
    onRecordingStorageLocationChanged: (String) -> Unit,
    touchIndicatorsEnabled: Boolean,
    onTouchIndicatorsChanged: (Boolean) -> Unit,
    orientationLockEnabled: Boolean,
    onOrientationLockChanged: (Boolean) -> Unit,
    onCaptureQualityChanged: (String) -> Unit,
    onRequestFeatureUnlock: (RewardFeature, () -> Unit) -> Unit,
    floatingControlsEnabled: Boolean,
    onFloatingControlsChanged: (Boolean) -> Unit,
    onOpenPrivacy: () -> Unit,
    onBack: () -> Unit,
    recording: Boolean
) {
    val colors = MaterialTheme.colorScheme
    var videoExpanded by remember { mutableStateOf(true) }
    var audioExpanded by remember { mutableStateOf(true) }
    var controlsExpanded by remember { mutableStateOf(true) }
    var storageExpanded by remember { mutableStateOf(true) }
    var touchIndicatorsExpanded by remember { mutableStateOf(true) }
    var orientationExpanded by remember { mutableStateOf(true) }
    var qualityMenu by remember { mutableStateOf(false) }
    var frameRateMenu by remember { mutableStateOf(false) }
    var bitrateMenu by remember { mutableStateOf(false) }
    var countdownMenu by remember { mutableStateOf(false) }
    var storageMenu by remember { mutableStateOf(false) }

    fun chooseQuality(mode: String) {
        if (mode == "4k") {
            onRequestFeatureUnlock(RewardFeature.HIGH_QUALITY_CAPTURE) { onCaptureQualityChanged(mode) }
        } else {
            onCaptureQualityChanged(mode)
        }
    }

    fun chooseFrameRate(value: Int) {
        if (value == 60) {
            onRequestFeatureUnlock(RewardFeature.HIGH_QUALITY_CAPTURE) { onCaptureFrameRateChanged(value) }
        } else {
            onCaptureFrameRateChanged(value)
        }
    }

    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
                Text("Settings", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {                SettingsGroup("Video quality", videoExpanded, { videoExpanded = !videoExpanded }) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Resolution", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Box {
                            TextButton(onClick = { qualityMenu = true }, enabled = !recording) {
                                Text(when (captureQualityMode) { "480" -> "480p"; "720" -> "720p"; "1080" -> "1080p"; "2k" -> "2K"; "4k" -> "4K"; else -> "Auto" })
                            }
                            if (qualityMenu) {
                                ResolutionSelectorBottomSheet(
                                    selectedMode = captureQualityMode,
                                    include480p = true,
                                    canSelect4k = canRecord4k,
                                    onSelect = { mode ->
                                        qualityMenu = false
                                        chooseQuality(mode)
                                    },
                                    onDismiss = { qualityMenu = false }
                                )
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Frame rate", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Box {
                            TextButton(onClick = { frameRateMenu = true }, enabled = !recording) { Text("$captureFrameRate FPS") }
                            DropdownMenu(expanded = frameRateMenu, onDismissRequest = { frameRateMenu = false }) {
                                listOf(24, 30, 60).forEach { fps ->
                                    DropdownMenuItem(
                                        text = { Text(if (fps == 60) "60 FPS · Reward" else "$fps FPS") },
                                        onClick = { chooseFrameRate(fps); frameRateMenu = false }
                                    )
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Bitrate", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Box {
                            TextButton(onClick = { bitrateMenu = true }, enabled = !recording) {
                                Text(if (captureBitrateMode == "auto") "Auto" else "$captureBitrateMode Mbps")
                            }
                            DropdownMenu(expanded = bitrateMenu, onDismissRequest = { bitrateMenu = false }) {
                                listOf("auto", "4", "8", "12", "16").forEach { value ->
                                    DropdownMenuItem(
                                        text = { Text(if (value == "auto") "Auto" else "$value Mbps") },
                                        onClick = { onCaptureBitrateModeChanged(value); bitrateMenu = false }
                                    )
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Countdown", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Box {
                            TextButton(onClick = { countdownMenu = true }, enabled = !recording) {
                                Text(if (captureCountdownSeconds == 0) "Off" else "$captureCountdownSeconds seconds")
                            }
                            DropdownMenu(expanded = countdownMenu, onDismissRequest = { countdownMenu = false }) {
                                listOf(0, 3, 5).forEach { seconds ->
                                    DropdownMenuItem(
                                        text = { Text(if (seconds == 0) "Off" else "$seconds seconds") },
                                        onClick = { onCaptureCountdownChanged(seconds); countdownMenu = false }
                                    )
                                }
                            }
                        }
                    }
                }
                SettingsGroup("Audio sources", audioExpanded, { audioExpanded = !audioExpanded }) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Microphone", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = microphoneEnabled, onCheckedChange = onMicrophoneEnabledChanged, enabled = !recording)
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("App audio", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Switch(
                            checked = internalAudioEnabled,
                            onCheckedChange = onInternalAudioEnabledChanged,
                            enabled = !recording
                        )
                    }
                    Text(
                        "App audio is limited to playback that Android and the source app allow to be captured. Protected audio may be silent.",
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                SettingsGroup("Storage location", storageExpanded, { storageExpanded = !storageExpanded }) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Save recordings to", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (recordingStorageLocation == StorageLocationPolicy.DCIM) {
                                    "DCIM/Screen Recorder Studio"
                                } else {
                                    "Movies/Screen Recorder Studio"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Box {
                            TextButton(onClick = { storageMenu = true }, enabled = !recording) {
                                Text(if (recordingStorageLocation == StorageLocationPolicy.DCIM) "DCIM" else "Movies")
                            }
                            DropdownMenu(expanded = storageMenu, onDismissRequest = { storageMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Movies") },
                                    onClick = {
                                        onRecordingStorageLocationChanged(StorageLocationPolicy.MOVIES)
                                        storageMenu = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("DCIM") },
                                    onClick = {
                                        onRecordingStorageLocationChanged(StorageLocationPolicy.DCIM)
                                        storageMenu = false
                                    }
                                )
                            }
                        }
                    }
                    Text(
                        "The library shows recordings from both folders. Existing videos are not moved.",
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                SettingsGroup("Touch indicators", touchIndicatorsExpanded, { touchIndicatorsExpanded = !touchIndicatorsExpanded }) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Show taps while recording", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Uses Android's system Show taps indicator. Requires Modify system settings access and restores your previous setting when recording stops.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = touchIndicatorsEnabled,
                            onCheckedChange = onTouchIndicatorsChanged,
                            enabled = !recording
                        )
                    }
                }
                SettingsGroup("Recording orientation", orientationExpanded, { orientationExpanded = !orientationExpanded }) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Lock current device orientation", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Temporarily pauses auto-rotate at the current orientation during recording, then restores your previous rotation settings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = orientationLockEnabled,
                            onCheckedChange = onOrientationLockChanged,
                            enabled = !recording
                        )
                    }
                }
                SettingsGroup("Floating controls", controlsExpanded, { controlsExpanded = !controlsExpanded }) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Show floating controls", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Appears over other apps while recording",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Switch(checked = floatingControlsEnabled, onCheckedChange = onFloatingControlsChanged, enabled = !recording)
                    }
                }
                HorizontalDivider(color = colors.outlineVariant)
                TextButton(onClick = onOpenPrivacy) { Text("Privacy & terms") }
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface)
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = if (expanded) "Collapse $title" else "Expand $title")
            }
            if (expanded) content()
        }
    }

}

@Composable
private fun CaptureControlTile(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlighted: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.height(62.dp).clickable(enabled = enabled, onClick = onClick),
        color = colors.surface,
        shape = RoundedCornerShape(15.dp),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f))
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier.size(30.dp).background(
                    if (highlighted) Accent.copy(alpha = 0.10f) else colors.surfaceVariant.copy(alpha = 0.7f),
                    RoundedCornerShape(9.dp)
                ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (highlighted) Accent else colors.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(title, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
                Text(value, style = MaterialTheme.typography.bodySmall, color = colors.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

@Composable
private fun CreatorToolCard(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    access: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.height(112.dp).clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Box(
                    Modifier.size(28.dp).background(Accent.copy(alpha = 0.09f), RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = Accent, modifier = Modifier.size(16.dp))
                }
                Text(
                    access,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp, letterSpacing = 0.2.sp),
                    color = if (access == "AD OFF") colors.onSurfaceVariant else Accent,
                    maxLines = 1
                )
            }
            Text(title, style = MaterialTheme.typography.labelLarge, color = colors.onSurface, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun RecordingThumbnail(uri: Uri) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, key1 = uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.loadThumbnail(uri, Size(144, 96), null)
            }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = "Video thumbnail",
            modifier = Modifier.size(width = 88.dp, height = 56.dp)
        )
    } else {
        Box(
            modifier = Modifier.size(width = 88.dp, height = 56.dp).background(colors.surfaceVariant, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.VideoLibrary, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}