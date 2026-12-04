package com.screenrecorderstudio.app.stream

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.pedro.common.ConnectChecker
import com.pedro.encoder.input.sources.audio.InternalAudioSource
import com.pedro.encoder.input.sources.audio.MicrophoneSource
import com.pedro.encoder.input.sources.audio.MixAudioSource
import com.pedro.encoder.input.sources.audio.NoAudioSource
import com.pedro.encoder.input.sources.video.NoVideoSource
import com.pedro.encoder.input.sources.video.ScreenSource
import com.pedro.library.generic.GenericStream
import com.screenrecorderstudio.app.MainActivity
import com.screenrecorderstudio.app.R

/** RTMP screen sharing uses its own user-approved MediaProjection token. */
class LiveStreamService : Service(), ConnectChecker {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var stream: GenericStream? = null
    private var projection: MediaProjection? = null
    private var streamStatus = STATUS_IDLE
    private var currentBitrate = 0L
    @Volatile private var stopping = false
    @Volatile private var sessionEnding = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startStreamSession(intent, startId)
            ACTION_STOP -> stopStreamSession(STATUS_IDLE, null, startId)
            ACTION_QUERY -> {
                publishState()
                if (stream == null) stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun startStreamSession(intent: Intent, startId: Int) {
        if (stream != null) return
        stopping = false
        sessionEnding = false
        val endpoint = intent.getStringExtra(EXTRA_ENDPOINT).orEmpty()
        val audioMode = intent.getStringExtra(EXTRA_AUDIO_MODE) ?: RtmpStreamPolicy.AUDIO_NONE
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (!RtmpStreamPolicy.isValidEndpoint(endpoint)) {
            sendFailure("Enter a valid RTMP or RTMPS server URL.")
            stopSelf(startId)
            return
        }
        if (audioMode !in setOf(
                RtmpStreamPolicy.AUDIO_NONE,
                RtmpStreamPolicy.AUDIO_MICROPHONE,
                RtmpStreamPolicy.AUDIO_INTERNAL,
                RtmpStreamPolicy.AUDIO_MIX
            )
        ) {
            sendFailure("Select a supported live-stream audio mode.")
            stopSelf(startId)
            return
        }
        if (resultCode != android.app.Activity.RESULT_OK || resultData == null) {
            sendFailure("Android screen-sharing permission was not granted.")
            stopSelf(startId)
            return
        }
        if (RtmpStreamPolicy.requiresMicrophonePermission(audioMode) &&
            checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            sendFailure("Audio permission is required for the selected stream audio mode.")
            stopSelf(startId)
            return
        }
        stopping = false
        currentBitrate = 0L
        try {
            val microphoneType = if (
                Build.VERSION.SDK_INT >= 30 && RtmpStreamPolicy.requiresMicrophoneForegroundService(audioMode)
            ) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
            val types = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or microphoneType
            // Register the declared mediaProjection foreground type before consuming the
            // consent result with getMediaProjection() below (one result per session).
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), types)

            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val activeProjection = manager.getMediaProjection(resultCode, resultData)
                ?: error("Android did not create a screen-sharing session")
            projection = activeProjection
            activeProjection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    if (!stopping && !sessionEnding) {
                        stopStreamSession(STATUS_FAILED, "Android ended the screen-sharing session.")
                    }
                }
            }, mainHandler)

            val metrics = resources.displayMetrics
            val (width, height) = StreamResolutionPolicy.dimensions(metrics.widthPixels, metrics.heightPixels)
            val engine = GenericStream(this, this, NoVideoSource(), NoAudioSource())
            stream = engine
            engine.getGlInterface().setForceRender(true, 30)
            check(engine.prepareVideo(width, height, 2_500_000, 30, 2, 0)) {
                "This device could not prepare an H.264 screen encoder."
            }
            check(engine.prepareAudio(44_100, true, 128_000, true, true)) {
                "This device could not prepare an AAC audio encoder."
            }
            engine.changeVideoSource(ScreenSource(applicationContext, activeProjection))
            val audioSource = when (audioMode) {
                RtmpStreamPolicy.AUDIO_MICROPHONE -> MicrophoneSource(MediaRecorder.AudioSource.MIC)
                RtmpStreamPolicy.AUDIO_INTERNAL -> InternalAudioSource(activeProjection)
                RtmpStreamPolicy.AUDIO_MIX -> MixAudioSource(activeProjection, microphoneAudioSource = MediaRecorder.AudioSource.MIC)
                else -> NoAudioSource()
            }
            engine.changeAudioSource(audioSource)
            streamStatus = STATUS_CONNECTING
            publishState()
            updateNotification()
            // The endpoint can contain a private key: never log or broadcast it.
            engine.startStream(endpoint)
        } catch (_: Exception) {
            stopStreamSession(
                STATUS_FAILED,
                "Live streaming could not start. Check the endpoint, permissions, codec support, and network.",
                startId
            )
        }
    }

    private fun stopStreamSession(status: String, error: String? = null, startId: Int? = null) {
        if (stopping || sessionEnding) return
        stopping = true
        sessionEnding = true
        val activeStream = stream
        stream = null
        runCatching {
            if (activeStream?.isStreaming == true) activeStream.stopStream()
            activeStream?.release()
        }
        runCatching { projection?.stop() }
        projection = null
        streamStatus = status
        currentBitrate = 0L
        publishState(error)
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (startId == null) stopSelf() else stopSelf(startId)
        stopping = false
    }

    private fun publishState(error: String? = null) {
        val active = stream != null && streamStatus in setOf(STATUS_CONNECTING, STATUS_LIVE)
        getSharedPreferences("recorder_settings", MODE_PRIVATE).edit()
            .putBoolean(KEY_ACTIVE_PREFERENCE, active)
            .apply()
        sendBroadcast(
            Intent(ACTION_STATE).setPackage(packageName)
                .putExtra(EXTRA_ACTIVE, active)
                .putExtra(EXTRA_STATUS, streamStatus)
                .putExtra(EXTRA_BITRATE, currentBitrate)
                .putExtra(EXTRA_ERROR, error)
        )
    }

    private fun sendFailure(message: String) {
        streamStatus = STATUS_FAILED
        publishState(message)
    }

    private fun updateNotification() {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_record_notification)
        .setContentTitle("Screen Recorder live stream")
        .setContentText(
            when (streamStatus) {
                STATUS_LIVE -> if (currentBitrate > 0) "Live · ${currentBitrate / 1000} kb/s" else "Live"
                STATUS_CONNECTING -> "Connecting to streaming server…"
                else -> "Streaming is stopped"
            }
        )
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 91, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        .addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Stop stream",
            PendingIntent.getService(
                this, 92,
                Intent(this, LiveStreamService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        .build()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Live streaming", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onConnectionStarted(url: String) {
        if (sessionEnding) return
        streamStatus = STATUS_CONNECTING
        mainHandler.post { if (!sessionEnding) { publishState(); updateNotification() } }
    }

    override fun onConnectionSuccess() {
        if (sessionEnding) return
        streamStatus = STATUS_LIVE
        mainHandler.post { if (!sessionEnding) { publishState(); updateNotification() } }
    }

    override fun onNewBitrate(bitrate: Long) {
        if (sessionEnding) return
        currentBitrate = bitrate
        mainHandler.post { if (!sessionEnding) { publishState(); updateNotification() } }
    }

    override fun onConnectionFailed(reason: String) {
        if (!sessionEnding) {
            mainHandler.post {
                if (!sessionEnding) {
                    stopStreamSession(
                        STATUS_FAILED,
                        "Could not connect to the streaming server. Check the endpoint, key, network, and server status."
                    )
                }
            }
        }
    }

    override fun onDisconnect() {
        if (!stopping && !sessionEnding) mainHandler.post { stopStreamSession(STATUS_IDLE) }
    }

    override fun onAuthError() {
        mainHandler.post { stopStreamSession(STATUS_FAILED, "The streaming server rejected the stream key.") }
    }

    override fun onAuthSuccess() = Unit

    override fun onDestroy() {
        if (stream != null || projection != null) {
            stopping = false
            stopStreamSession(STATUS_IDLE)
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.screenrecorderstudio.app.stream.START"
        const val ACTION_STOP = "com.screenrecorderstudio.app.stream.STOP"
        const val ACTION_QUERY = "com.screenrecorderstudio.app.stream.QUERY"
        const val ACTION_STATE = "com.screenrecorderstudio.app.stream.STATE"
        const val EXTRA_ACTIVE = "stream_active"
        const val KEY_ACTIVE_PREFERENCE = "live_stream_active"
        const val EXTRA_STATUS = "stream_status"
        const val EXTRA_BITRATE = "stream_bitrate"
        const val EXTRA_ERROR = "stream_error"
        const val EXTRA_ENDPOINT = "stream_endpoint"
        const val EXTRA_AUDIO_MODE = "stream_audio_mode"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        const val STATUS_IDLE = "idle"
        const val STATUS_CONNECTING = "connecting"
        const val STATUS_LIVE = "live"
        const val STATUS_FAILED = "failed"
        private const val CHANNEL_ID = "live_stream"
        private const val NOTIFICATION_ID = 4202
    }
}
