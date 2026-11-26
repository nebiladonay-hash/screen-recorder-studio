package com.screenrecorderstudio.app.capture

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class ScreenCaptureEngine(
    private val context: Context,
    private val projection: MediaProjection
) {
    private var codec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var muxer: MediaMuxer? = null
    private var outputUri: Uri? = null
    private var outputDescriptor: android.os.ParcelFileDescriptor? = null
    private var drainThread: Thread? = null
    private val stopping = AtomicBoolean(false)
    private val pauseLock = Any()
    private val pauseIntervalsUs = mutableListOf<Pair<Long, Long>>()
    private var pauseStartedAtUs: Long? = null
    private var presentationTimeUsesSystemClock: Boolean? = null
    @Volatile private var muxerStarted = false
    @Volatile private var drainFailure: Throwable? = null

    fun outputUri(): Uri? = outputUri

    fun start() {
        val requestedSize = captureSize()
        val encoder = hardwareAvcEncoder(requestedSize.first, requestedSize.second)
        val size = encoder.width to encoder.height
        val encoderName = encoder.codecName
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "ScreenRecording_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Screen Recorder Studio")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Unable to create video in MediaStore")
        outputUri = uri
        try {
            outputDescriptor = context.contentResolver.openFileDescriptor(uri, "rw")
                ?: error("Unable to open output video")
            muxer = MediaMuxer(outputDescriptor!!.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, size.first, size.second).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate(size.first, size.second))
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }
            codec = MediaCodec.createByCodecName(encoderName).also {
                it.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                inputSurface = it.createInputSurface()
                it.start()
            }
            virtualDisplay = projection.createVirtualDisplay(
                "Screen Recorder Studio",
                size.first,
                size.second,
                context.resources.displayMetrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                inputSurface,
                null,
                null
            ) ?: error("Unable to create virtual display")
            drainThread = Thread(::drainEncoder, "ScreenRecorder-EncoderDrain").also { it.start() }
        } catch (error: Throwable) {
            releaseAfterFailure()
            throw error
        }
    }

    fun pause() {
        synchronized(pauseLock) {
            if (stopping.get() || pauseStartedAtUs != null) return
            virtualDisplay?.setSurface(null)
            pauseStartedAtUs = System.nanoTime() / 1_000L
        }
    }

    fun resume() {
        synchronized(pauseLock) {
            val pauseStart = pauseStartedAtUs ?: return
            val pauseEnd = System.nanoTime() / 1_000L
            pauseIntervalsUs += pauseStart to pauseEnd
            pauseStartedAtUs = null
            virtualDisplay?.setSurface(inputSurface)
        }
    }

    fun stop() {
        if (!stopping.compareAndSet(false, true)) return
        synchronized(pauseLock) {
            pauseStartedAtUs?.let { pauseStart ->
                pauseIntervalsUs += pauseStart to (System.nanoTime() / 1_000L)
                pauseStartedAtUs = null
            }
            virtualDisplay?.release()
            virtualDisplay = null
        }
        try {
            codec?.signalEndOfInputStream()
        } catch (_: IllegalStateException) {
            drainFailure = IllegalStateException("Encoder could not receive end-of-stream")
        }
        drainThread?.join(15_000)
        if (drainThread?.isAlive == true) {
            drainThread?.interrupt()
            throw IllegalStateException("Encoder did not finish within 15 seconds")
        }
        drainFailure?.let { throw IllegalStateException("Video encoding failed", it) }
    }

    private fun drainEncoder() {
        val info = MediaCodec.BufferInfo()
        try {
            val activeCodec = codec ?: error("Encoder is unavailable")
            var outputEnded = false
            while (!outputEnded) {
                val index = activeCodec.dequeueOutputBuffer(info, 10_000)
                when {
                    index == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        check(!muxerStarted) { "Encoder changed output format more than once" }
                        val track = muxer!!.addTrack(activeCodec.outputFormat)
                        muxer!!.start()
                        muxerStarted = true
                        outputTrack = track
                    }
                    index >= 0 -> {
                        val buffer = activeCodec.getOutputBuffer(index)
                        if (buffer != null && info.size > 0 && muxerStarted &&
                            (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            info.presentationTimeUs = adjustPresentationTime(info.presentationTimeUs)
                            muxer!!.writeSampleData(outputTrack, buffer, info)
                        }
                        outputEnded = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        activeCodec.releaseOutputBuffer(index, false)
                    }
                }
            }
        } catch (error: Throwable) {
            drainFailure = error
        } finally {
            val outputWasMuxed = muxerStarted
            releaseCodecAndMuxer()
            val uri = outputUri
            if (drainFailure == null && outputWasMuxed && uri != null) {
                try {
                    val update = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                    val updated = context.contentResolver.update(uri, update, null, null)
                    check(updated == 1) { "Unable to publish the completed recording" }
                } catch (error: Throwable) {
                    drainFailure = error
                    runCatching { context.contentResolver.delete(uri, null, null) }
                }
            } else {
                uri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            }
            runCatching { outputDescriptor?.close() }
            outputDescriptor = null
        }
    }

    private fun adjustPresentationTime(presentationTimeUs: Long): Long {
        synchronized(pauseLock) {
            if (presentationTimeUsesSystemClock == null) {
                presentationTimeUsesSystemClock = abs(presentationTimeUs - System.nanoTime() / 1_000L) < 60_000_000L
            }
            if (presentationTimeUsesSystemClock != true) return presentationTimeUs
            val removedDurationUs = pauseIntervalsUs
                .filter { presentationTimeUs >= it.second }
                .sumOf { it.second - it.first }
            return (presentationTimeUs - removedDurationUs).coerceAtLeast(0L)
        }
    }

    private fun captureSize(): Pair<Int, Int> {
        val bounds = if (Build.VERSION.SDK_INT >= 30) {
            val wm = context.getSystemService(WindowManager::class.java)
            wm.maximumWindowMetrics.bounds
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
            android.graphics.Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
        }
        val memoryInfo = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memoryInfo)
        val lowMemoryDevice = memoryInfo.totalMem <= 3_500L * 1024L * 1024L
        val powerManager = context.getSystemService(PowerManager::class.java)
        val thermalLimited = Build.VERSION.SDK_INT >= 29 &&
            powerManager.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        val maxShortSide = if (lowMemoryDevice || thermalLimited) 720f else 1080f
        val scale = minOf(
            1f,
            maxShortSide / minOf(bounds.width(), bounds.height()),
            1920f / maxOf(bounds.width(), bounds.height())
        )
        val width = ((bounds.width() * scale).toInt() / 2) * 2
        val height = ((bounds.height() * scale).toInt() / 2) * 2
        return width.coerceAtLeast(2) to height.coerceAtLeast(2)
    }

    private data class EncoderConfig(val codecName: String, val width: Int, val height: Int)

    private fun hardwareAvcEncoder(width: Int, height: Int): EncoderConfig {
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        val scales = floatArrayOf(1f, 0.85f, 0.75f, 0.66f, 0.5f)
        for (info in codecs) {
            if (!info.isEncoder ||
                !info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) } ||
                (Build.VERSION.SDK_INT >= 29 && !info.isHardwareAccelerated)
            ) continue
            val videoCapabilities = runCatching {
                info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
            }.getOrNull() ?: continue
            for (scale in scales) {
                val candidateWidth = ((width * scale).toInt() / videoCapabilities.widthAlignment) *
                    videoCapabilities.widthAlignment
                val candidateHeight = ((height * scale).toInt() / videoCapabilities.heightAlignment) *
                    videoCapabilities.heightAlignment
                if (candidateWidth < 2 || candidateHeight < 2) continue
                val supported = runCatching {
                    info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                        .colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface) &&
                        videoCapabilities.areSizeAndRateSupported(candidateWidth, candidateHeight, 30.0)
                }.getOrDefault(false)
                if (supported) return EncoderConfig(info.name, candidateWidth, candidateHeight)
            }
        }
        error("This device has no compatible hardware H.264 surface encoder at 30 fps")
    }

    private fun bitrate(width: Int, height: Int): Int =
        (width.toLong() * height.toLong() * 30L / 8L).coerceIn(2_000_000L, 12_000_000L).toInt()

    private fun releaseAfterFailure() {
        virtualDisplay?.release()
        virtualDisplay = null
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
        inputSurface?.release()
        inputSurface = null
        runCatching { muxer?.stop() }
        runCatching { muxer?.release() }
        muxer = null
        outputDescriptor?.close()
        outputDescriptor = null
        outputUri?.let { context.contentResolver.delete(it, null, null) }
    }

    private fun releaseCodecAndMuxer() {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
        inputSurface?.release()
        inputSurface = null
        if (muxerStarted) runCatching { muxer?.stop() }
        runCatching { muxer?.release() }
        muxer = null
        muxerStarted = false
    }

    @Volatile private var outputTrack: Int = -1
}
