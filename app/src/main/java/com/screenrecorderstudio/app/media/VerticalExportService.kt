package com.screenrecorderstudio.app.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.media3.common.util.UnstableApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.screenrecorderstudio.app.MainActivity
import com.screenrecorderstudio.app.R

@androidx.annotation.OptIn(UnstableApi::class)
class VerticalExportService : Service() {
    private var exportManager: VerticalExportManager? = null
    private var gifExportManager: GifExportManager? = null
    private var webpExportManager: AnimatedWebpExportManager? = null
    private var videoExportManager: VideoExportManager? = null
    private var activeExportLabel = "vertical video"
    private var finished = false
    private var lastProgress = 0

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_EXPORT -> startExport(
                intent.getStringExtra(EXTRA_SOURCE_URI),
                intent.getLongExtra(EXTRA_TRIM_START_MS, 0L),
                intent.getLongExtra(EXTRA_TRIM_END_MS, 0L),
                intent.getBooleanExtra(EXTRA_HIGH_RESOLUTION, false),
                false, 0.5f, 0.5f, startId
            )
            ACTION_EXPORT_SHORTS_CROP -> startExport(
                intent.getStringExtra(EXTRA_SOURCE_URI),
                intent.getLongExtra(EXTRA_TRIM_START_MS, 0L),
                intent.getLongExtra(EXTRA_TRIM_END_MS, 0L),
                false, true,
                intent.getFloatExtra(EXTRA_CROP_CENTER_X, 0.5f),
                intent.getFloatExtra(EXTRA_CROP_CENTER_Y, 0.5f),
                startId
            )
            ACTION_EXPORT_MP4 -> startMp4Export(
                intent.getStringExtra(EXTRA_SOURCE_URI),
                intent.getStringExtra(EXTRA_QUALITY_PRESET) ?: VideoExportQualityPolicy.P720,
                intent.getBooleanExtra(EXTRA_WATERMARK_ENABLED, true),
                startId
            )
            ACTION_EXPORT_GIF -> startGifExport(
                intent.getStringExtra(EXTRA_SOURCE_URI),
                intent.getLongExtra(EXTRA_TRIM_START_MS, 0L),
                intent.getLongExtra(EXTRA_TRIM_END_MS, 0L),
                startId
            )
            ACTION_EXPORT_WEBP -> startAnimatedWebpExport(
                intent.getStringExtra(EXTRA_SOURCE_URI),
                intent.getLongExtra(EXTRA_TRIM_START_MS, 0L),
                intent.getLongExtra(EXTRA_TRIM_END_MS, 0L),
                startId
            )
            ACTION_CANCEL -> cancelExport(startId)
            ACTION_QUERY -> {
                val active = exportManager != null || gifExportManager != null || webpExportManager != null || videoExportManager != null
                publishState(active, lastProgress)
                if (!active) stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun startExport(
        source: String?, startMs: Long, endMs: Long, highResolution: Boolean,
        cropToShorts: Boolean, cropCenterX: Float, cropCenterY: Float, startId: Int
    ) {
        if (exportManager != null || gifExportManager != null || webpExportManager != null || videoExportManager != null) return
        activeExportLabel = if (cropToShorts) "Shorts crop" else "vertical video"
        val sourceUri = runCatching { Uri.parse(source ?: error("No source video was supplied")) }
            .getOrElse {
                publishFailure(it.message ?: "The source video is invalid")
                stopSelf(startId)
                return
            }
        finished = false
        lastProgress = 0
        publishState(true, 0)
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(0),
                if (Build.VERSION.SDK_INT >= 35) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                } else {
                    0
                }
            )
        } catch (error: Exception) {
            finished = true
            publishState(false, lastProgress)
            publishFailure(
                error.message ?: "Android could not start the export service. Reopen the app and try again."
            )
            stopSelf(startId)
            return
        }
        val manager = VerticalExportManager(
            this,
            onProgress = { progress ->
                lastProgress = progress
                publishProgress(progress)
                publishState(true, progress)
                updateNotification(progress)
            },
            onCompleted = { outputUri ->
                finished = true
                exportManager = null
                publishState(false, 100)
                sendBroadcast(
                    Intent(ACTION_COMPLETED).setPackage(packageName)
                        .putExtra(EXTRA_OUTPUT_URI, outputUri.toString())
                )
                stopExportService()
            },
            onError = { message ->
                finished = true
                exportManager = null
                publishState(false, lastProgress)
                publishFailure(message)
                stopExportService()
            }
        )
        exportManager = manager
        if (!manager.export(
                sourceUri, startMs, endMs, highResolution, cropToShorts, cropCenterX, cropCenterY
            ) && exportManager === manager
        ) {
            exportManager = null
            finished = true
            publishState(false, lastProgress)
            publishFailure("Unable to start vertical export")
            stopExportService()
        }
    }

    private fun startMp4Export(source: String?, preset: String, watermarkEnabled: Boolean, startId: Int) {
        if (exportManager != null || gifExportManager != null || webpExportManager != null || videoExportManager != null) return
        activeExportLabel = "MP4"
        val sourceUri = runCatching { Uri.parse(source ?: error("No source video was supplied.")) }
            .getOrElse {
                publishFailure(it.message ?: "The source video is invalid.")
                stopSelf(startId)
                return
            }
        finished = false
        lastProgress = 0
        publishState(true, 0)
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, buildNotification(0),
                if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else 0
            )
        } catch (error: Exception) {
            finished = true
            publishState(false, lastProgress)
            publishFailure(error.message ?: "Android could not start MP4 export.")
            stopSelf(startId)
            return
        }
        val manager = VideoExportManager(
            this,
            onProgress = { progress ->
                lastProgress = progress
                publishProgress(progress)
                publishState(true, progress)
                updateNotification(progress)
            },
            onCompleted = { outputUri ->
                finished = true
                videoExportManager = null
                publishState(false, 100)
                sendBroadcast(
                    Intent(ACTION_COMPLETED).setPackage(packageName)
                        .putExtra(EXTRA_OUTPUT_URI, outputUri.toString())
                )
                stopExportService()
            },
            onError = { message ->
                finished = true
                videoExportManager = null
                publishState(false, lastProgress)
                publishFailure(message)
                stopExportService()
            }
        )
        videoExportManager = manager
        if (!manager.export(sourceUri, preset, watermarkEnabled) && videoExportManager === manager) {
            videoExportManager = null
            finished = true
            publishState(false, lastProgress)
            publishFailure("Unable to start MP4 export.")
            stopExportService()
        }
    }

    private fun startGifExport(source: String?, startMs: Long, endMs: Long, startId: Int) {
        if (exportManager != null || gifExportManager != null || webpExportManager != null || videoExportManager != null) return
        activeExportLabel = "GIF"
        val sourceUri = runCatching { Uri.parse(source ?: error("No source video was supplied")) }
            .getOrElse {
                publishFailure(it.message ?: "The source video is invalid")
                stopSelf(startId)
                return
            }
        finished = false
        lastProgress = 0
        publishState(true, 0)
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, buildNotification(0),
                if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else 0
            )
        } catch (error: Exception) {
            finished = true
            publishState(false, lastProgress)
            publishFailure(error.message ?: "Android could not start GIF export")
            stopSelf(startId)
            return
        }
        val manager = GifExportManager(
            this,
            onProgress = { progress ->
                lastProgress = progress
                publishProgress(progress)
                publishState(true, progress)
                updateNotification(progress)
            },
            onCompleted = { outputUri ->
                finished = true
                gifExportManager = null
                publishState(false, 100)
                sendBroadcast(
                    Intent(ACTION_GIF_COMPLETED).setPackage(packageName)
                        .putExtra(EXTRA_OUTPUT_URI, outputUri.toString())
                )
                stopExportService()
            },
            onError = { message ->
                finished = true
                gifExportManager = null
                publishState(false, lastProgress)
                publishFailure(message)
                stopExportService()
            }
        )
        gifExportManager = manager
        if (!manager.export(sourceUri, startMs, endMs) && gifExportManager === manager) {
            gifExportManager = null
            finished = true
            publishState(false, lastProgress)
            publishFailure("Unable to start GIF export")
            stopExportService()
        }
    }

    private fun startAnimatedWebpExport(source: String?, startMs: Long, endMs: Long, startId: Int) {
        if (exportManager != null || gifExportManager != null || webpExportManager != null || videoExportManager != null) return
        activeExportLabel = "animated WebP"
        val sourceUri = runCatching { Uri.parse(source ?: error("No source video was supplied")) }
            .getOrElse {
                publishFailure(it.message ?: "The source video is invalid")
                stopSelf(startId)
                return
            }
        finished = false
        lastProgress = 0
        publishState(true, 0)
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, buildNotification(0),
                if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else 0
            )
        } catch (error: Exception) {
            finished = true
            publishState(false, lastProgress)
            publishFailure(error.message ?: "Android could not start animated WebP export")
            stopSelf(startId)
            return
        }
        val manager = AnimatedWebpExportManager(
            this,
            onProgress = { progress ->
                lastProgress = progress
                publishProgress(progress)
                publishState(true, progress)
                updateNotification(progress)
            },
            onCompleted = { outputUri ->
                finished = true
                webpExportManager = null
                publishState(false, 100)
                sendBroadcast(
                    Intent(ACTION_WEBP_COMPLETED).setPackage(packageName)
                        .putExtra(EXTRA_OUTPUT_URI, outputUri.toString())
                )
                stopExportService()
            },
            onError = { message ->
                finished = true
                webpExportManager = null
                publishState(false, lastProgress)
                publishFailure(message)
                stopExportService()
            }
        )
        webpExportManager = manager
        if (!manager.export(sourceUri, startMs, endMs) && webpExportManager === manager) {
            webpExportManager = null
            finished = true
            publishState(false, lastProgress)
            publishFailure("Unable to start animated WebP export")
            stopExportService()
        }
    }

    private fun cancelExport(startId: Int) {
        exportManager?.cancel()
        exportManager = null
        gifExportManager?.cancel()
        gifExportManager = null
        webpExportManager?.cancel()
        webpExportManager = null
        videoExportManager?.cancel()
        videoExportManager = null
        finished = true
        publishState(false, lastProgress)
        sendBroadcast(Intent(ACTION_CANCELLED).setPackage(packageName))
        stopExportService(startId)
    }

    private fun stopExportService(startId: Int? = null) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        if (startId == null) stopSelf() else stopSelf(startId)
    }

    private fun publishState(active: Boolean, progress: Int) {
        sendBroadcast(
            Intent(ACTION_STATE).setPackage(packageName)
                .putExtra(EXTRA_ACTIVE, active)
                .putExtra(EXTRA_PROGRESS, progress)
        )
    }

    private fun publishProgress(progress: Int) {
        sendBroadcast(
            Intent(ACTION_PROGRESS).setPackage(packageName)
                .putExtra(EXTRA_PROGRESS, progress)
        )
    }

    private fun publishFailure(message: String) {
        sendBroadcast(
            Intent(ACTION_FAILED).setPackage(packageName)
                .putExtra(EXTRA_ERROR, message)
        )
    }

    private fun updateNotification(progress: Int) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(progress))
    }

    private fun buildNotification(progress: Int): Notification {
        val openApp = PendingIntent.getActivity(
            this, 10, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancel = PendingIntent.getService(
            this, 11,
            Intent(this, VerticalExportService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_record_notification)
            .setContentTitle("Preparing $activeExportLabel")
            .setContentText(
                when (activeExportLabel) {
                    "GIF" -> "Encoding a 5 fps GIF (maximum 10 seconds) · $progress%"
                    "MP4" -> "Exporting original aspect ratio · $progress%"
                    "animated WebP" -> "Encoding 5 fps animated WebP (maximum 10 seconds) · $progress%"
                    "Shorts crop" -> "Cropping and composing a 9:16 video · $progress%"
                    else -> "Composing a 9:16 video · $progress%"
                }
            )
            .setProgress(100, progress, false)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancel)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Video export",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Progress and cancellation for user-requested vertical video exports"
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        exportManager?.cancel()
        exportManager = null
        gifExportManager?.cancel()
        gifExportManager = null
        webpExportManager?.cancel()
        webpExportManager = null
        videoExportManager?.cancel()
        videoExportManager = null
        finished = true
        publishState(false, lastProgress)
        publishFailure("Android stopped this export after its background processing time limit. Start the export again while the app is open.")
        stopExportService(startId)
    }

    override fun onDestroy() {
        if (!finished) {
            exportManager?.cancel()
            gifExportManager?.cancel()
            webpExportManager?.cancel()
            videoExportManager?.cancel()
        }
        exportManager = null
        gifExportManager = null
        webpExportManager = null
        videoExportManager = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_EXPORT = "com.screenrecorderstudio.app.export.START"
        const val ACTION_EXPORT_GIF = "com.screenrecorderstudio.app.export.START_GIF"
        const val ACTION_EXPORT_MP4 = "com.screenrecorderstudio.app.export.START_MP4"
        const val EXTRA_QUALITY_PRESET = "quality_preset"
        const val EXTRA_WATERMARK_ENABLED = "watermark_enabled"
        const val ACTION_EXPORT_WEBP = "com.screenrecorderstudio.app.export.START_WEBP"
        const val ACTION_WEBP_COMPLETED = "com.screenrecorderstudio.app.export.WEBP_COMPLETED"
        const val ACTION_EXPORT_SHORTS_CROP = "com.screenrecorderstudio.app.export.START_SHORTS_CROP"
        const val EXTRA_CROP_CENTER_X = "crop_center_x"
        const val EXTRA_CROP_CENTER_Y = "crop_center_y"
        const val ACTION_GIF_COMPLETED = "com.screenrecorderstudio.app.export.GIF_COMPLETED"
        const val ACTION_CANCEL = "com.screenrecorderstudio.app.export.CANCEL"
        const val ACTION_PROGRESS = "com.screenrecorderstudio.app.export.PROGRESS"
        const val ACTION_COMPLETED = "com.screenrecorderstudio.app.export.COMPLETED"
        const val ACTION_FAILED = "com.screenrecorderstudio.app.export.FAILED"
        const val ACTION_CANCELLED = "com.screenrecorderstudio.app.export.CANCELLED"
        const val ACTION_QUERY = "com.screenrecorderstudio.app.export.QUERY"
        const val ACTION_STATE = "com.screenrecorderstudio.app.export.STATE"
        const val EXTRA_SOURCE_URI = "source_uri"
        const val EXTRA_TRIM_START_MS = "trim_start_ms"
        const val EXTRA_TRIM_END_MS = "trim_end_ms"
        const val EXTRA_HIGH_RESOLUTION = "high_resolution_export"
        const val EXTRA_OUTPUT_URI = "output_uri"
        const val EXTRA_PROGRESS = "progress"
        const val EXTRA_ACTIVE = "active"
        const val EXTRA_ERROR = "error"
        private const val CHANNEL_ID = "vertical_export"
        private const val NOTIFICATION_ID = 4102
    }
}
