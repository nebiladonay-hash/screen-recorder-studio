package com.screenrecorderstudio.app.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.screenrecorderstudio.app.MainActivity
import com.screenrecorderstudio.app.R

class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var engine: ScreenCaptureEngine? = null
    @Volatile private var shuttingDown = false
    private var recordingStartedAtMs = 0L
    private val markerOffsetsMs = mutableListOf<Long>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopCapture()
            ACTION_MARK -> addMarker()
            ACTION_START -> startCapture(intent)
            ACTION_QUERY_STATE -> {
                sendCaptureState(engine != null)
                if (engine == null) stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun startCapture(intent: Intent) {
        if (engine != null || shuttingDown) return
        val notification = buildNotification()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        )
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode == 0 || resultData == null) {
            stopCapture()
            return
        }
        try {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, resultData)
            val activeProjection = projection ?: error("MediaProjection was not created")
            activeProjection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopCapture(fromProjectionCallback = true)
                }
            }, android.os.Handler(mainLooper))
            engine = ScreenCaptureEngine(this, activeProjection).also { it.start() }
            recordingStartedAtMs = SystemClock.elapsedRealtime()
            markerOffsetsMs.clear()
            sendCaptureState(true)
        } catch (error: Exception) {
            Log.e(TAG, "Unable to start screen capture", error)
            stopCapture()
        }
    }

    @Synchronized
    private fun stopCapture(fromProjectionCallback: Boolean = false) {
        if (shuttingDown) return
        shuttingDown = true
        val activeEngine = engine
        val activeProjection = projection
        engine = null
        projection = null
        Thread({
            try {
                activeEngine?.stop()
                saveMarkers(activeEngine?.outputUri())
            } catch (error: Exception) {
                Log.e(TAG, "Capture shutdown failed", error)
            }
            if (!fromProjectionCallback) {
                try {
                    activeProjection?.stop()
                } catch (error: Exception) {
                    Log.w(TAG, "Projection stop failed", error)
                }
            }
            sendCaptureState(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }, "ScreenRecorder-Shutdown").start()
    }

    @Synchronized
    private fun addMarker() {
        if (engine != null && !shuttingDown) {
            markerOffsetsMs += (SystemClock.elapsedRealtime() - recordingStartedAtMs).coerceAtLeast(0L)
        }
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

    private fun sendCaptureState(active: Boolean) {
        sendBroadcast(Intent(ACTION_STATE_CHANGED).setPackage(packageName).putExtra(EXTRA_ACTIVE, active))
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
        val mark = PendingIntent.getService(
            this, 2, Intent(this, ScreenCaptureService::class.java).setAction(ACTION_MARK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle("Screen Recorder Studio is recording your screen")
            .setContentText("Your screen is being recorded. Tap to return to recording controls.")
            .setContentIntent(openApp)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_menu_myplaces, "Mark", mark)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stop)
            .build()
    }

    override fun onDestroy() {
        if (engine != null || projection != null) stopCapture()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.screenrecorderstudio.app.capture.START"
        const val ACTION_QUERY_STATE = "com.screenrecorderstudio.app.capture.QUERY_STATE"
        const val ACTION_STOP = "com.screenrecorderstudio.app.capture.STOP"
        const val ACTION_MARK = "com.screenrecorderstudio.app.capture.MARK"
        const val ACTION_STATE_CHANGED = "com.screenrecorderstudio.app.capture.STATE_CHANGED"
        const val EXTRA_ACTIVE = "capture_active"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        private const val CHANNEL_ID = "screen_recording"
        private const val NOTIFICATION_ID = 4101
        private const val TAG = "ScreenCaptureService"
    }
}
