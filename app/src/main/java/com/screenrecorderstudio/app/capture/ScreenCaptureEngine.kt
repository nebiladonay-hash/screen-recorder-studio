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
import android.media.MediaExtractor
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowManager
import com.screenrecorderstudio.app.media.StorageLocationPolicy
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class ScreenCaptureEngine(
    private val context: Context,
    private val projection: MediaProjection,
    private val captureMicrophone: Boolean = false,
    private val qualityMode: String = "auto",
    requestedFrameRate: Int = 30,
    private val bitrateMode: String = "auto"
) {
    private val frameRate = CaptureQualityPolicy.normalizeFrameRate(requestedFrameRate)
    private var codec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var muxer: MediaMuxer? = null
    private var outputUri: Uri? = null
    private var outputDescriptor: android.os.ParcelFileDescriptor? = null
    private var mediaRecorder: MediaRecorder? = null
    private var microphoneFile: File? = null
    private var microphonePaused = false
    private var microphoneMuted = false
    private var screenCapturePaused = false
    private var firstVideoPresentationTimeUs: Long? = null
    private var drainThread: Thread? = null
    private val stopping = AtomicBoolean(false)
    private val pauseLock = Any()
    private val pauseTimeline = PauseTimeline()
    private var presentationTimeUsesSystemClock: Boolean? = null
    @Volatile private var muxerStarted = false
    @Volatile private var drainFailure: Throwable? = null
    @Volatile private var abortDrain = false

    fun outputUri(): Uri? = outputUri

    /**
     * Stop well before writable storage is exhausted. The service invokes this
     * from its periodic ticker; stop() drains the encoder before MediaStore publish.
     */
    fun isStoragePressureCritical(): Boolean {
        val freeBytes = StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes
        return freeBytes < 256L * 1024L * 1024L
    }

    fun start() {
        val availableBytes = StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes
        check(StoragePolicy.hasEnoughSpace(availableBytes)) {
            "Free at least 1 GB of storage before recording"
        }
        abortDrain = false
        drainFailure = null
        val requestedSize = captureSize()
        val encoder = hardwareAvcEncoder(requestedSize.first, requestedSize.second, frameRate)
        val size = encoder.width to encoder.height
        val encoderName = encoder.codecName
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "ScreenRecording_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(
                MediaStore.Video.Media.RELATIVE_PATH,
                StorageLocationPolicy.relativePath(
                    context.getSharedPreferences("recorder_settings", Context.MODE_PRIVATE)
                        .getString("recording_storage_location", StorageLocationPolicy.MOVIES)
                        ?: StorageLocationPolicy.MOVIES
                )
            )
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
                setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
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
            if (captureMicrophone) startMicrophoneRecording()
            drainThread = Thread(::drainEncoder, "ScreenRecorder-EncoderDrain").also { it.start() }
        } catch (error: Throwable) {
            releaseAfterFailure()
            throw error
        }
    }

    fun pause() {
        synchronized(pauseLock) {
            if (stopping.get() || pauseTimeline.isPaused) return
            if (captureMicrophone && !microphoneMuted && !microphonePaused) {
                mediaRecorder?.pause()
                microphonePaused = true
            }
            screenCapturePaused = true
            virtualDisplay?.setSurface(null)
            pauseTimeline.pause(System.nanoTime() / 1_000L)
        }
    }

    fun resume() {
        synchronized(pauseLock) {
            if (stopping.get()) return
            val pauseEnd = System.nanoTime() / 1_000L
            if (captureMicrophone && microphonePaused && !microphoneMuted) {
                mediaRecorder?.resume()
                microphonePaused = false
            }
            screenCapturePaused = false
            pauseTimeline.resume(pauseEnd)
            virtualDisplay?.setSurface(inputSurface)
        }
    }

    fun setMicrophoneMuted(muted: Boolean) {
        synchronized(pauseLock) {
            if (!captureMicrophone || stopping.get() || microphoneMuted == muted) return
            if (muted) {
                if (!microphonePaused) {
                    mediaRecorder?.pause()
                    microphonePaused = true
                }
                microphoneMuted = true
            } else {
                microphoneMuted = false
                if (!screenCapturePaused && microphonePaused) {
                    mediaRecorder?.resume()
                    microphonePaused = false
                }
            }
        }
    }

    fun stop() {
        if (!stopping.compareAndSet(false, true)) return
        var microphoneStopFailure: Throwable? = null
        if (captureMicrophone) {
            try {
                if (microphonePaused) {
                    mediaRecorder?.resume()
                    microphonePaused = false
                }
                mediaRecorder?.stop()
            } catch (error: Throwable) {
                microphoneStopFailure = error
            } finally {
                runCatching { mediaRecorder?.release() }
                mediaRecorder = null
            }
        }
        synchronized(pauseLock) {
            pauseTimeline.finish(System.nanoTime() / 1_000L)
            virtualDisplay?.release()
            virtualDisplay = null
        }
        try {
            codec?.signalEndOfInputStream()
        } catch (error: IllegalStateException) {
            drainFailure = IllegalStateException("Encoder could not receive end-of-stream", error)
            abortDrain = true
        }
        // Shutdown runs on the service's dedicated worker thread. Wait for the encoder
        // to drain completely rather than racing MediaMuxer release against a live thread.
        drainThread?.join()
        drainFailure?.let {
            deletePendingOutput()
            throw IllegalStateException("Video encoding failed", it)
        }
        if (captureMicrophone) {
            if (microphoneStopFailure != null) {
                deletePendingOutput()
                throw IllegalStateException("Microphone audio could not be finalized", microphoneStopFailure)
            }
            try {
                muxMicrophoneAudioIntoVideo()
            } catch (error: Throwable) {
                deletePendingOutput()
                throw IllegalStateException("Microphone audio could not be added to the recording", error)
            }
        }
    }

    private fun drainEncoder() {
        val info = MediaCodec.BufferInfo()
        try {
            val activeCodec = codec ?: error("Encoder is unavailable")
            var outputEnded = false
            while (!outputEnded && !abortDrain) {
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
                if (!captureMicrophone) {
                    try {
                        publishPendingOutput(uri)
                    } catch (error: Throwable) {
                        drainFailure = error
                        runCatching { context.contentResolver.delete(uri, null, null) }
                    }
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
            val firstTime = firstVideoPresentationTimeUs ?: presentationTimeUs.also {
                firstVideoPresentationTimeUs = it
            }
            return pauseTimeline.adjustPresentationTime(
                presentationTimeUs,
                firstTime,
                presentationTimeUsesSystemClock == true
            )
        }
    }

    private fun startMicrophoneRecording() {
        val file = File(context.cacheDir, "screen_recording_audio_${System.currentTimeMillis()}.m4a")
        microphoneFile = file
        val recorder = if (Build.VERSION.SDK_INT >= 31) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mediaRecorder = recorder
        if (Build.VERSION.SDK_INT >= 30) recorder.setPrivacySensitive(true)
        recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        recorder.setAudioSamplingRate(48_000)
        recorder.setAudioChannels(1)
        recorder.setAudioEncodingBitRate(128_000)
        recorder.setOutputFile(file.absolutePath)
        recorder.prepare()
        recorder.start()
    }

    private fun publishPendingOutput(uri: Uri) {
        val update = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
        val updated = context.contentResolver.update(uri, update, null, null)
        check(updated == 1) { "Unable to publish the completed recording" }
    }

    private fun deletePendingOutput() {
        outputUri?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
        microphoneFile?.delete()
    }

    private fun muxMicrophoneAudioIntoVideo() {
        val uri = outputUri ?: error("Recording output is unavailable")
        val audioFile = microphoneFile ?: error("Microphone audio file is unavailable")
        check(audioFile.isFile && audioFile.length() > 0L) { "Microphone audio file is empty" }

        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        val mergedFile = File(context.cacheDir, "screen_recording_muxed_${System.currentTimeMillis()}.mp4")
        var mergedMuxer: MediaMuxer? = null
        try {
            videoExtractor.setDataSource(context, uri, null)
            audioExtractor.setDataSource(audioFile.absolutePath)
            val videoSourceTrack = (0 until videoExtractor.trackCount).firstOrNull {
                videoExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: error("Captured video track is missing")
            val audioSourceTrack = (0 until audioExtractor.trackCount).firstOrNull {
                audioExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("Microphone audio track is missing")
            val videoFormat = videoExtractor.getTrackFormat(videoSourceTrack)
            val audioFormat = audioExtractor.getTrackFormat(audioSourceTrack)
            videoExtractor.selectTrack(videoSourceTrack)
            audioExtractor.selectTrack(audioSourceTrack)
            mergedMuxer = MediaMuxer(mergedFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val videoOutputTrack = mergedMuxer.addTrack(videoFormat)
            val audioOutputTrack = mergedMuxer.addTrack(audioFormat)
            mergedMuxer.start()

            var buffer = ByteBuffer.allocate(2 * 1024 * 1024)
            val videoInfo = MediaCodec.BufferInfo()
            val audioInfo = MediaCodec.BufferInfo()
            var videoHasSamples = videoExtractor.sampleTime >= 0L
            var audioHasSamples = audioExtractor.sampleTime >= 0L
            while (videoHasSamples || audioHasSamples) {
                val takeVideo = !audioHasSamples ||
                    (videoHasSamples && videoExtractor.sampleTime <= audioExtractor.sampleTime)
                val extractor = if (takeVideo) videoExtractor else audioExtractor
                val destinationTrack = if (takeVideo) videoOutputTrack else audioOutputTrack
                buffer.clear()
                var sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize > buffer.capacity()) {
                    buffer = ByteBuffer.allocate(sampleSize)
                    sampleSize = extractor.readSampleData(buffer, 0)
                }
                if (sampleSize >= 0) {
                    val sampleTime = extractor.sampleTime
                    val sampleFlags = extractor.sampleFlags
                    val info = if (takeVideo) videoInfo else audioInfo
                    info.set(
                        0,
                        sampleSize,
                        sampleTime.coerceAtLeast(0L),
                        if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    )
                    buffer.position(0)
                    buffer.limit(sampleSize)
                    mergedMuxer.writeSampleData(destinationTrack, buffer, info)
                }
                extractor.advance()
                videoHasSamples = videoExtractor.sampleTime >= 0L
                audioHasSamples = audioExtractor.sampleTime >= 0L
            }
            mergedMuxer.stop()
            mergedMuxer.release()
            mergedMuxer = null

            context.contentResolver.openFileDescriptor(uri, "rwt")?.use { descriptor ->
                FileInputStream(mergedFile).use { input ->
                    FileOutputStream(descriptor.fileDescriptor).use { output ->
                        input.copyTo(output)
                    }
                }
            } ?: error("Unable to replace the pending video with the combined recording")
            publishPendingOutput(uri)
        } finally {
            runCatching { mergedMuxer?.stop() }
            runCatching { mergedMuxer?.release() }
            videoExtractor.release()
            audioExtractor.release()
            mergedFile.delete()
            audioFile.delete()
            microphoneFile = null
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
        val maxShortSide = CaptureQualityPolicy.maxShortSide(
            qualityMode, lowMemoryDevice, thermalLimited
        ).toFloat()
        val maxLongSide = CaptureQualityPolicy.maxLongSide(
            qualityMode, lowMemoryDevice, thermalLimited
        ).toFloat()
        val scale = minOf(
            1f,
            maxShortSide / minOf(bounds.width(), bounds.height()),
            maxLongSide / maxOf(bounds.width(), bounds.height())
        )
        val width = ((bounds.width() * scale).toInt() / 2) * 2
        val height = ((bounds.height() * scale).toInt() / 2) * 2
        return width.coerceAtLeast(2) to height.coerceAtLeast(2)
    }

    private data class EncoderConfig(val codecName: String, val width: Int, val height: Int)

    private fun hardwareAvcEncoder(width: Int, height: Int, requestedFrameRate: Int): EncoderConfig {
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
                        videoCapabilities.areSizeAndRateSupported(candidateWidth, candidateHeight, requestedFrameRate.toDouble())
                }.getOrDefault(false)
                if (supported) return EncoderConfig(info.name, candidateWidth, candidateHeight)
            }
        }
        error("This device has no compatible hardware H.264 surface encoder at 30 fps")
    }

    private fun bitrate(width: Int, height: Int): Int =
        CaptureQualityPolicy.bitrate(width, height, frameRate, bitrateMode)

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
        runCatching { mediaRecorder?.stop() }
        runCatching { mediaRecorder?.release() }
        mediaRecorder = null
        microphoneFile?.delete()
        microphoneFile = null
        outputUri?.let { context.contentResolver.delete(it, null, null) }
    }

    private fun releaseCodecAndMuxer() {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
        inputSurface?.release()
        inputSurface = null
        if (muxerStarted) {
            runCatching { muxer?.stop() }.onFailure { drainFailure = drainFailure ?: it }
        }
        runCatching { muxer?.release() }
        muxer = null
        muxerStarted = false
    }

    @Volatile private var outputTrack: Int = -1
}
