package com.screenrecorderstudio.app.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.graphics.PixelFormat
import android.graphics.Rect
import android.text.TextUtils
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.screenrecorderstudio.app.MainActivity
import com.screenrecorderstudio.app.R
import java.util.Locale

/** User-started, draggable speech-to-text caption overlay. */
class LiveCaptionOverlayService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var captionView: TextView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var attached = false
    private var listening = false
    private var restarting = false
    private var lastCaption = ""
    private var dragStartRawX = 0f
    private var dragStartRawY = 0f
    private var dragWindowX = 0
    private var dragWindowY = 0

    private val windowManager by lazy { getSystemService(WindowManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startCaptions()
            ACTION_STOP -> stopCaptions()
        }
        return START_NOT_STICKY
    }

    private fun startCaptions() {
        if (listening) return
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            attachCaptionView()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { speech ->
                speech.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: android.os.Bundle?) { }
                    override fun onBeginningOfSpeech() { }
                    override fun onRmsChanged(rmsdB: Float) { }
                    override fun onBufferReceived(buffer: ByteArray?) { }
                    override fun onEndOfSpeech() { }
                    override fun onError(error: Int) { scheduleRestart() }
                    override fun onResults(results: android.os.Bundle?) {
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!text.isNullOrBlank()) {
                            lastCaption = text
                            updateCaption(text)
                        }
                        scheduleRestart()
                    }
                    override fun onPartialResults(partialResults: android.os.Bundle?) {
                        val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!text.isNullOrBlank()) updateCaption(text)
                    }
                    override fun onEvent(eventType: Int, params: android.os.Bundle?) { }
                })
            }
            listening = true
            startListening()
        } catch (_: Exception) {
            stopCaptions()
        }
    }

    private fun attachCaptionView() {
        if (attached) return
        val view = TextView(this).apply {
            text = "Listening for speech…"
            textSize = 16f
            maxWidth = (safeOverlayBounds().width() * 0.90f).toInt().coerceAtLeast(dp(180))
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = GradientDrawable().apply {
                setColor(0xD9000000.toInt())
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), 0x66FFFFFF)
            }
            setOnTouchListener { v, event ->
                val params = windowParams ?: return@setOnTouchListener false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        dragStartRawX = event.rawX
                        dragStartRawY = event.rawY
                        dragWindowX = params.x
                        dragWindowY = params.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val bounds = safeOverlayBounds()
                        val viewWidth = v.width.coerceAtLeast(v.measuredWidth).coerceAtLeast(1)
                        val viewHeight = v.height.coerceAtLeast(v.measuredHeight).coerceAtLeast(1)
                        // With CENTER_HORIZONTAL gravity, x is an offset from the display centre.
                        val displayCenterX = resources.displayMetrics.widthPixels / 2
                        val minX = bounds.left + viewWidth / 2 - displayCenterX
                        val maxX = bounds.right - viewWidth / 2 - displayCenterX
                        val maxY = (bounds.bottom - viewHeight).coerceAtLeast(bounds.top)
                        params.x = (dragWindowX + (event.rawX - dragStartRawX).toInt())
                            .coerceIn(minX, maxX.coerceAtLeast(minX))
                        params.y = (dragWindowY + (event.rawY - dragStartRawY).toInt())
                            .coerceIn(bounds.top, maxY)
                        runCatching { windowManager.updateViewLayout(v, params) }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                    else -> true
                }
            }
        }
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(72)
        }
        captionView = view
        windowParams = params
        windowManager.addView(view, params)
        attached = true
    }

    private fun updateCaption(text: String) {
        main.post { captionView?.text = text }
    }

    private fun startListening() {
        val speech = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        runCatching { speech.startListening(intent) }.onFailure { scheduleRestart() }
    }

    private fun scheduleRestart() {
        if (!listening || restarting) return
        restarting = true
        main.postDelayed({
            restarting = false
            if (listening) startListening()
        }, 450L)
    }

    private fun stopCaptions() {
        listening = false
        restarting = false
        main.removeCallbacksAndMessages(null)
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        if (attached) runCatching { windowManager.removeView(captionView) }
        captionView = null
        windowParams = null
        attached = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_record_notification)
            .setContentTitle("Live captions")
            .setContentText("Speech recognition is active · drag the caption bar to move it")
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(PendingIntent.getActivity(
                this, 410, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            ))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop captions",
                PendingIntent.getService(this, 411, Intent(this, LiveCaptionOverlayService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL_ID, "Live captions", NotificationManager.IMPORTANCE_LOW))
    }

    private fun safeOverlayBounds(): Rect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = windowManager.maximumWindowMetrics
            val insets = metrics.windowInsets.getInsets(
                android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout()
            )
            return Rect(
                metrics.bounds.left + insets.left,
                metrics.bounds.top + insets.top,
                metrics.bounds.right - insets.right,
                metrics.bounds.bottom - insets.bottom
            )
        }
        val metrics = resources.displayMetrics
        val statusId = resources.getIdentifier("status_bar_height", "dimen", "android")
        val navId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        val top = if (statusId > 0) resources.getDimensionPixelSize(statusId) else dp(24)
        val bottom = if (navId > 0) resources.getDimensionPixelSize(navId) else dp(24)
        return Rect(0, top, metrics.widthPixels, (metrics.heightPixels - bottom).coerceAtLeast(top))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        stopCaptions()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.screenrecorderstudio.app.capture.CAPTIONS_START"
        const val ACTION_STOP = "com.screenrecorderstudio.app.capture.CAPTIONS_STOP"
        private const val CHANNEL_ID = "live_captions"
        private const val NOTIFICATION_ID = 4203
    }
}
