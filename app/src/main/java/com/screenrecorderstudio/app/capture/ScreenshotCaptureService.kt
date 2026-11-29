package com.screenrecorderstudio.app.capture

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Environment
import android.provider.MediaStore
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.screenrecorderstudio.app.MainActivity
import com.screenrecorderstudio.app.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class ScreenshotCaptureService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val finished = AtomicBoolean(false)
    private val imageClaimed = AtomicBoolean(false)
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var timeout: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Screenshot capture", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_CAPTURE) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        capture(intent, startId)
        return START_NOT_STICKY
    }

    private fun capture(intent: Intent, startId: Int) {
        if (!ScreenCaptureService.canShowPersistentNotification(this)) {
            complete(null, "Enable notifications before taking a screenshot.", startId)
            return
        }
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val resultData = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode != android.app.Activity.RESULT_OK || resultData == null) {
            complete(null, "Android screen-capture permission was not granted.", startId)
            return
        }
        try {
            // Enter the mediaProjection foreground state before consuming the one-shot
            // system consent result with getMediaProjection() below.
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val activeProjection = manager.getMediaProjection(resultCode, resultData)
                ?: error("Android did not create a screen-capture session")
            projection = activeProjection
            activeProjection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    if (!finished.get()) complete(null, "Android ended the screenshot capture.", startId)
                }
            }, mainHandler)

            val windowManager = getSystemService(WindowManager::class.java)
            val bounds = if (Build.VERSION.SDK_INT >= 30) {
                windowManager.maximumWindowMetrics.bounds
            } else {
                val metrics = android.util.DisplayMetrics()
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay.getRealMetrics(metrics)
                android.graphics.Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
            }
            val width = bounds.width().coerceAtLeast(2)
            val height = bounds.height().coerceAtLeast(2)
            val densityDpi = resources.displayMetrics.densityDpi
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            reader.setOnImageAvailableListener({ source ->
                if (finished.get() || !imageClaimed.compareAndSet(false, true)) return@setOnImageAvailableListener
                val bitmap = runCatching {
                    val image = source.acquireLatestImage()
                    if (image == null) null else try {
                        imageToBitmap(image)
                    } finally {
                        image.close()
                    }
                }.getOrNull()
                if (bitmap == null) {
                    complete(null, "Android did not return a screenshot image.", startId)
                } else {
                    timeout?.let { mainHandler.removeCallbacks(it) }
                    timeout = null
                    Thread({
                        val result = runCatching { saveScreenshot(bitmap) }
                        bitmap.recycle()
                        mainHandler.post {
                            result.fold(
                                onSuccess = { complete(it, null, startId) },
                                onFailure = { complete(null, it.message ?: "The screenshot could not be saved.", startId) }
                            )
                        }
                    }, "ScreenRecorder-ImageSave").start()
                }
            }, mainHandler)
            virtualDisplay = activeProjection.createVirtualDisplay(
                "Screen Recorder Studio Screenshot",
                width,
                height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler
            ) ?: error("Unable to create the screenshot display")
            timeout = Runnable { complete(null, "Screenshot capture timed out. Try again.", startId) }
                .also { mainHandler.postDelayed(it, 4_000L) }
        } catch (error: Exception) {
            complete(null, error.message ?: "Screenshot capture could not start.", startId)
        }
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane = image.planes.firstOrNull() ?: error("Screenshot image has no pixel plane")
        val pixelStride = plane.pixelStride
        val rowPadding = plane.rowStride - pixelStride * image.width
        val paddedWidth = image.width + rowPadding / pixelStride
        val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        padded.copyPixelsFromBuffer(plane.buffer)
        val cropped = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
        if (cropped !== padded) padded.recycle()
        return cropped
    }

    private fun saveScreenshot(bitmap: Bitmap): String {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Screenshot_$timestamp.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_PICTURES}/Screen Recorder Studio"
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Unable to create a screenshot in Pictures")
        try {
            contentResolver.openOutputStream(uri, "w")?.use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 94, output)) {
                    "The screenshot image could not be encoded"
                }
            } ?: error("Unable to open the screenshot output")
            val published = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            check(contentResolver.update(uri, published, null, null) == 1) {
                "The screenshot could not be published"
            }
            return uri.toString()
        } catch (error: Throwable) {
            runCatching { contentResolver.delete(uri, null, null) }
            throw error
        }
    }

    private fun complete(uri: String?, error: String?, startId: Int) {
        if (!finished.compareAndSet(false, true)) return
        timeout?.let(mainHandler::removeCallbacks)
        timeout = null
        imageReader?.setOnImageAvailableListener(null, null)
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { projection?.stop() }
        projection = null
        sendBroadcast(
            Intent(ACTION_COMPLETED).setPackage(packageName)
                .putExtra(EXTRA_URI, uri)
                .putExtra(EXTRA_ERROR, error)
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    private fun buildNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_record_notification)
        .setContentTitle("Screen Recorder Studio")
        .setContentText("Capturing screenshot…")
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 93, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        .build()

    override fun onDestroy() {
        if (!finished.get()) complete(null, "Screenshot capture was interrupted.", 0)
        super.onDestroy()
    }

    companion object {
        const val ACTION_CAPTURE = "com.screenrecorderstudio.app.capture.SCREENSHOT_CAPTURE"
        const val ACTION_COMPLETED = "com.screenrecorderstudio.app.capture.SCREENSHOT_COMPLETED"
        const val EXTRA_RESULT_CODE = "projection_result_code"
        const val EXTRA_RESULT_DATA = "projection_result_data"
        const val EXTRA_URI = "screenshot_uri"
        const val EXTRA_ERROR = "screenshot_error"
        private const val CHANNEL_ID = "screenshot_capture"
        private const val NOTIFICATION_ID = 4102
    }
}
