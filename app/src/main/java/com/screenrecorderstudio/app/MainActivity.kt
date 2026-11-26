package com.screenrecorderstudio.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import android.widget.VideoView
import android.widget.MediaController
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Slider
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.screenrecorderstudio.app.capture.ScreenCaptureService
import com.screenrecorderstudio.app.diagnostics.DiagnosticsReporter
import com.screenrecorderstudio.app.legal.LegalScreen
import com.screenrecorderstudio.app.media.RecordingItem
import com.screenrecorderstudio.app.media.RecordingRepository
import com.screenrecorderstudio.app.media.VerticalExportService
import androidx.media3.common.util.UnstableApi
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Accent = Color(0xFFE34B43) // decorative brand accent
private val AccentText = Color(0xFFB52D27) // 6.23:1 against white
private val Ink = Color(0xFF202124)
private val Muted = Color(0xFF6B6E72) // >=4.74:1 against app canvas
private val Canvas = Color(0xFFF6F6F4)

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

@UnstableApi
class MainActivity : ComponentActivity() {
    private val captureActive = mutableStateOf(false)
    private val capturePaused = mutableStateOf(false)
    private val captureStopping = mutableStateOf(false)
    private val recordingElapsedMs = mutableStateOf(0L)
    private val floatingControlsEnabled = mutableStateOf(false)
    private val microphoneEnabled = mutableStateOf(false)
    private val captureQualityMode = mutableStateOf("auto")
    private val recordings = mutableStateOf<List<RecordingItem>>(emptyList())
    private val recordingNoticeAccepted = mutableStateOf(false)
    private val diagnosticsEnabled = mutableStateOf(false)
    private val exportInProgress = mutableStateOf(false)
    private val exportProgress = mutableStateOf(0)
    private val exportError = mutableStateOf<String?>(null)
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
                    refreshRecordings()
                }
                VerticalExportService.ACTION_FAILED -> {
                    exportInProgress.value = false
                    exportError.value = intent.getStringExtra(VerticalExportService.EXTRA_ERROR) ?: "Vertical export failed"
                }
                VerticalExportService.ACTION_CANCELLED -> {
                    exportInProgress.value = false
                    exportProgress.value = 0
                }
            }
        }
    }

    private val captureStateReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            captureActive.value = intent?.getBooleanExtra(ScreenCaptureService.EXTRA_ACTIVE, false) ?: false
            capturePaused.value = intent?.getBooleanExtra(ScreenCaptureService.EXTRA_PAUSED, false) ?: false
            captureStopping.value = intent?.getBooleanExtra(ScreenCaptureService.EXTRA_STOPPING, false) ?: false
            recordingElapsedMs.value = intent?.getLongExtra(ScreenCaptureService.EXTRA_ELAPSED_MS, 0L) ?: 0L
            intent?.getStringExtra(ScreenCaptureService.EXTRA_ERROR)?.let {
                Toast.makeText(this@MainActivity, it, Toast.LENGTH_LONG).show()
            }
            if (!captureActive.value) refreshRecordings()
        }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            captureStateReceiver,
            IntentFilter(ScreenCaptureService.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        val exportFilter = IntentFilter().apply {
            addAction(VerticalExportService.ACTION_STATE)
            addAction(VerticalExportService.ACTION_PROGRESS)
            addAction(VerticalExportService.ACTION_COMPLETED)
            addAction(VerticalExportService.ACTION_FAILED)
            addAction(VerticalExportService.ACTION_CANCELLED)
        }
        ContextCompat.registerReceiver(this, exportStateReceiver, exportFilter, ContextCompat.RECEIVER_NOT_EXPORTED)
        startService(Intent(this, VerticalExportService::class.java).setAction(VerticalExportService.ACTION_QUERY))
        startService(Intent(this, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_QUERY_STATE
        })
        refreshRecordings()
    }

    override fun onStop() {
        runCatching { unregisterReceiver(captureStateReceiver) }
        runCatching { unregisterReceiver(exportStateReceiver) }
        super.onStop()
    }

    private fun startVerticalExport(uri: Uri, startMs: Long, endMs: Long) {
        if (exportInProgress.value) return
        exportInProgress.value = true
        exportProgress.value = 0
        exportError.value = null
        val intent = Intent(this, VerticalExportService::class.java).apply {
            action = VerticalExportService.ACTION_EXPORT
            putExtra(VerticalExportService.EXTRA_SOURCE_URI, uri.toString())
            putExtra(VerticalExportService.EXTRA_TRIM_START_MS, startMs)
            putExtra(VerticalExportService.EXTRA_TRIM_END_MS, endMs)
        }
        try {
            ContextCompat.startForegroundService(this, intent)
        } catch (error: Exception) {
            exportInProgress.value = false
            exportError.value = error.message ?: "Vertical export could not start"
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

    override fun onDestroy() {
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        recordingNoticeAccepted.value = getSharedPreferences("privacy", MODE_PRIVATE)
            .getBoolean("recording_notice_accepted", false)
        diagnosticsEnabled.value = DiagnosticsReporter.isEnabled(this)
        DiagnosticsReporter.initializeIfConsented(this)
        floatingControlsEnabled.value = getSharedPreferences("recorder_settings", MODE_PRIVATE)
            .getBoolean("floating_controls_enabled", false)
        microphoneEnabled.value = getSharedPreferences("recorder_settings", MODE_PRIVATE)
            .getBoolean("microphone_enabled", false)
        captureQualityMode.value = getSharedPreferences("recorder_settings", MODE_PRIVATE)
            .getString("capture_quality_mode", "auto") ?: "auto"
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = AccentText,
                onPrimary = Color.White,
                background = Canvas,
                surface = Color.White,
                onSurface = Ink
            )) {
                RecorderHome(
                    recording = captureActive.value,
                    recordingPaused = capturePaused.value,
                    recordingStopping = captureStopping.value,
                    recordingElapsedMs = recordingElapsedMs.value,
                    floatingControlsEnabled = floatingControlsEnabled.value,
                    microphoneEnabled = microphoneEnabled.value,
                    captureQualityMode = captureQualityMode.value,
                    onCaptureQualityChanged = { mode ->
                        getSharedPreferences("recorder_settings", MODE_PRIVATE).edit()
                            .putString("capture_quality_mode", mode).apply()
                        captureQualityMode.value = mode
                    },
                    onMicrophoneEnabledChanged = { enabled ->
                        getSharedPreferences("recorder_settings", MODE_PRIVATE).edit()
                            .putBoolean("microphone_enabled", enabled).apply()
                        microphoneEnabled.value = enabled
                    },
                    onEnableFloatingControls = {
                        getSharedPreferences("recorder_settings", MODE_PRIVATE).edit()
                            .putBoolean("floating_controls_enabled", true).apply()
                        floatingControlsEnabled.value = true
                        startService(Intent(this, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_ENABLE_OVERLAY))
                    },
                    onDisableFloatingControls = {
                        getSharedPreferences("recorder_settings", MODE_PRIVATE).edit()
                            .putBoolean("floating_controls_enabled", false).apply()
                        floatingControlsEnabled.value = false
                        startService(Intent(this, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_DISABLE_OVERLAY))
                    },
                    recordingNoticeAccepted = recordingNoticeAccepted.value,
                    onAcceptRecordingNotice = {
                        getSharedPreferences("privacy", MODE_PRIVATE).edit()
                            .putBoolean("recording_notice_accepted", true).apply()
                        recordingNoticeAccepted.value = true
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
                    onExportVertical = { uri, startMs, endMs -> startVerticalExport(uri, startMs, endMs) },
                    onOpenRecording = { uri ->
                        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    },
                    onShareRecording = { uri ->
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "video/mp4"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        startActivity(Intent.createChooser(shareIntent, "Share recording"))
                    },
                    onDeleteRecording = { uri ->
                        RecordingRepository(this).deleteRecording(uri)
                        refreshRecordings()
                    },
                    onRecordingChanged = {
                        captureActive.value = it
                        if (!it) {
                            capturePaused.value = false
                            captureStopping.value = false
                        }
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
                    onStartCapture = { resultCode, data ->
                        try {
                            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                                action = ScreenCaptureService.ACTION_START
                                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
                                putExtra(ScreenCaptureService.EXTRA_MICROPHONE_ENABLED, microphoneEnabled.value)
                                putExtra(ScreenCaptureService.EXTRA_QUALITY_MODE, captureQualityMode.value)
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
                    createProjectionIntent = { projectionManager.createScreenCaptureIntent() },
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

@Composable
private fun RecorderHome(
    recording: Boolean,
    recordingPaused: Boolean,
    recordingStopping: Boolean,
    recordingElapsedMs: Long,
    floatingControlsEnabled: Boolean,
    microphoneEnabled: Boolean,
    captureQualityMode: String,
    onCaptureQualityChanged: (String) -> Unit,
    onMicrophoneEnabledChanged: (Boolean) -> Unit,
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
    onExportVertical: (Uri, Long, Long) -> Unit,
    onOpenRecording: (Uri) -> Unit,
    onShareRecording: (Uri) -> Unit,
    onDeleteRecording: (Uri) -> Unit,
    onRecordingChanged: (Boolean) -> Unit,
    onPauseCapture: () -> Unit,
    onResumeCapture: () -> Unit,
    diagnosticsAvailable: Boolean,
    diagnosticsEnabled: Boolean,
    onDiagnosticsChanged: (Boolean) -> Unit,
    privacyPolicyUrl: String,
    termsOfUseUrl: String,
    hasNotificationPermission: () -> Boolean,
    onStartCapture: (Int, Intent) -> Boolean,
    createProjectionIntent: () -> Intent,
    onStopCapture: () -> Unit
) {
    var showNotificationNotice by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var showLegal by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<Uri?>(null) }
    var trimRecording by remember { mutableStateOf<RecordingItem?>(null) }
    var trimStartMs by remember { mutableStateOf(0f) }
    var trimEndMs by remember { mutableStateOf(0f) }
    val context = LocalContext.current
    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(context)) onEnableFloatingControls()
    }
    val captureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val started = onStartCapture(result.resultCode, result.data!!)
            onRecordingChanged(started)
        }
    }
    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            captureLauncher.launch(createProjectionIntent())
        } else {
            onMicrophoneEnabledChanged(false)
            Toast.makeText(context, "Microphone permission was denied. Continuing without microphone audio.", Toast.LENGTH_LONG).show()
            captureLauncher.launch(createProjectionIntent())
        }
    }
    fun requestCapturePermission() {
        if (microphoneEnabled && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            captureLauncher.launch(createProjectionIntent())
        }
    }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        requestCapturePermission()
    }
    fun beginCapture() {
        showQualityMenu = false
        if (hasNotificationPermission()) {
            requestCapturePermission()
        } else {
            showNotificationNotice = true
        }
    }
    if (trimRecording != null) {
        val selected = trimRecording!!
        val duration = selected.durationMs.coerceAtLeast(1_000L).toFloat()
        val minGap = minOf(1_000f, duration / 2f).coerceAtLeast(1f)
        val maxStart = (trimEndMs - minGap).coerceAtLeast(0f)
        val minEnd = (trimStartMs + minGap).coerceAtMost(duration)
        AlertDialog(
            onDismissRequest = { trimRecording = null },
            title = { Text("Trim video") },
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
                    Text("Start · ${formatDuration(trimStartMs.toLong())}", fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = trimStartMs.coerceIn(0f, maxStart),
                        onValueChange = { trimStartMs = it.coerceIn(0f, maxStart) },
                        valueRange = 0f..maxStart,
                        modifier = Modifier.semantics {
                            contentDescription = "Trim start time control"
                        }
                    )
                    Text("End · ${formatDuration(trimEndMs.toLong())}", fontWeight = FontWeight.SemiBold)
                    Slider(
                        value = trimEndMs.coerceIn(minEnd, duration),
                        onValueChange = { trimEndMs = it.coerceIn(minEnd, duration) },
                        valueRange = minEnd..duration,
                        modifier = Modifier.semantics {
                            contentDescription = "Trim end time control"
                        }
                    )
                    Text("The selected section will be composed into a vertical 9:16 video.", fontSize = 12.sp, color = Muted)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = trimEndMs - trimStartMs >= minGap,
                    onClick = {
                        onExportVertical(selected.uri, trimStartMs.toLong(), trimEndMs.toLong())
                        trimRecording = null
                    }
                ) { Text("Export vertical") }
            },
            dismissButton = { TextButton(onClick = { trimRecording = null }) { Text("Cancel") } }
        )
    }
    if (exportError != null) {
        AlertDialog(
            onDismissRequest = onDismissExportError,
            title = { Text("Vertical export failed") },
            text = { Text(exportError) },
            confirmButton = { TextButton(onClick = onDismissExportError) { Text("OK") } }
        )
    }
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete recording?") },
            text = { Text("This removes the exported video from this device. This cannot be undone.") },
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
    if (!recordingNoticeAccepted) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("Before you record") },
            text = {
                Text("Screen recording may capture private information, conversations, and copyrighted material.\n\nOnly record people when you have the consent required by applicable law. Some jurisdictions require every participant's consent before recording conversations.\n\nYou are responsible for having permission to record, use, and distribute the content you capture. Protected content may not be recordable.\n\nRecord transparently. Respect other people's privacy and intellectual property.")
            },
            confirmButton = {
                TextButton(onClick = onAcceptRecordingNotice) { Text("I understand") }
            }
        )
    }
    if (showNotificationNotice) {
        AlertDialog(
            onDismissRequest = { showNotificationNotice = false },
            title = { Text("Keep recording visible") },
            text = { Text("Allow notifications so Android can show the persistent recording indicator and Stop control. Android may still show recording status in system controls if notifications are denied.") },
            confirmButton = {
                TextButton(onClick = {
                    showNotificationNotice = false
                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showNotificationNotice = false
                    requestCapturePermission()
                }) { Text("Continue without notifications") }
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
    } else Surface(modifier = Modifier.fillMaxSize(), color = Canvas) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Screen Recorder Studio", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                    Text("Capture. Compose. Share.", fontSize = 13.sp, color = Muted)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { showLegal = true }) { Text("Settings", color = Muted, fontSize = 13.sp) }
            }
            Spacer(Modifier.weight(1f))
            Box(modifier = Modifier.size(184.dp).background(Accent, CircleShape), contentAlignment = Alignment.Center) {
                Box(modifier = Modifier.size(72.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier.size(if (recording) 24.dp else 22.dp)
                            .background(Accent, if (recording) RoundedCornerShape(5.dp) else CircleShape)
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
            Text(if (recordingPaused) "Recording paused" else if (recording) "Recording in progress" else "Ready when you are", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            if (recording) {
                Spacer(Modifier.height(6.dp))
                Text(formatDuration(recordingElapsedMs), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = AccentText)
            }
            Spacer(Modifier.height(8.dp))
            Text("Your recordings are processed on this device.", fontSize = 14.sp, color = Muted)
            Spacer(Modifier.height(24.dp))
            if (recording && recordingStopping) {
                Text("Finishing recording…", color = AccentText, fontWeight = FontWeight.SemiBold)
            } else if (recording) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        enabled = !recordingStopping,
                        onClick = if (recordingPaused) onResumeCapture else onPauseCapture,
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) {
                        Text(if (recordingPaused) "Resume" else "Pause")
                    }
                    Button(
                        enabled = !recordingStopping,
                        onClick = {
                            onStopCapture()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentText),
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) {
                        Text("Stop recording")
                    }
                }
            } else {
                Button(
                    enabled = recordingNoticeAccepted,
                    onClick = { beginCapture() },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Text("Start recording")
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Microphone audio", fontWeight = FontWeight.SemiBold, color = Ink)
                    Text("Include your voice in the recording", fontSize = 12.sp, color = Muted)
                }
                Switch(
                    checked = microphoneEnabled,
                    onCheckedChange = onMicrophoneEnabledChanged,
                    enabled = !recording,
                    modifier = Modifier.semantics {
                        contentDescription = "Include microphone audio in the screen recording"
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Capture resolution", fontWeight = FontWeight.SemiBold, color = Ink)
                    Text("Auto adapts to device capability", fontSize = 12.sp, color = Muted)
                }
                Box {
                    TextButton(onClick = { showQualityMenu = true }, enabled = !recording) {
                        Text(
                            when (captureQualityMode) {
                                "720" -> "720p"
                                "1080" -> "1080p"
                                else -> "Auto"
                            },
                            color = Accent
                        )
                    }
                    DropdownMenu(expanded = showQualityMenu, onDismissRequest = { showQualityMenu = false }) {
                        DropdownMenuItem(text = { Text("Auto") }, onClick = {
                            onCaptureQualityChanged("auto")
                            showQualityMenu = false
                        })
                        DropdownMenuItem(text = { Text("720p") }, onClick = {
                            onCaptureQualityChanged("720")
                            showQualityMenu = false
                        })
                        DropdownMenuItem(text = { Text("1080p") }, onClick = {
                            onCaptureQualityChanged("1080")
                            showQualityMenu = false
                        })
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Floating controls", fontWeight = FontWeight.SemiBold, color = Ink)
                    Text("Optional controls over other apps while recording", fontSize = 12.sp, color = Muted)
                }
                OutlinedButton(onClick = {
                    if (floatingControlsEnabled) {
                        onDisableFloatingControls()
                    } else if (Settings.canDrawOverlays(context)) {
                        onEnableFloatingControls()
                    } else {
                        val overlayIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        overlayPermissionLauncher.launch(overlayIntent)
                    }
                }) {
                    Text(if (floatingControlsEnabled) "Disable" else "Enable")
                }
            }
            Spacer(Modifier.height(14.dp))
            if (exportInProgress) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Preparing vertical video · $exportProgress%", color = Accent, fontSize = 13.sp)
                    TextButton(onClick = onCancelExport) { Text("Cancel") }
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Recent recordings", fontWeight = FontWeight.SemiBold, color = Ink)
                Text(recordings.size.toString(), color = Accent, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(10.dp))
            if (recordings.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("No recordings yet", fontWeight = FontWeight.SemiBold, color = Ink)
                        Text("Your saved videos will appear here", fontSize = 12.sp, color = Muted)
                    }
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(recordings, key = { it.uri.toString() }) { item ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenRecording(item.uri) },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                                Text(item.displayName, color = Ink, fontWeight = FontWeight.Medium, maxLines = 1)
                                Text("${formatDuration(item.durationMs)} · ${item.markerCount} markers", color = Muted, fontSize = 12.sp)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    TextButton(onClick = { onOpenRecording(item.uri) }) { Text("Open") }
                                    TextButton(
                                        onClick = {
                                            trimRecording = item
                                            trimStartMs = 0f
                                            trimEndMs = item.durationMs.coerceAtLeast(1_000L).toFloat()
                                        },
                                        enabled = !exportInProgress
                                    ) { Text(if (item.isVertical) "Trim" else "Trim & vertical") }
                                    TextButton(onClick = { onShareRecording(item.uri) }) { Text("Share") }
                                    TextButton(onClick = { pendingDelete = item.uri }, enabled = !exportInProgress) { Text("Delete") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
