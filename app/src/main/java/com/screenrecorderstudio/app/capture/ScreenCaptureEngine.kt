package com.screenrecorderstudio.app.capture

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.Image
import android.media.ImageReader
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
import android.os.Handler
import android.os.Looper
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.Display
import android.view.Surface
import com.screenrecorderstudio.app.media.StorageLocationPolicy
import java.io.File

import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class ScreenCaptureEngine(
    private val context: Context,
    private val projection: MediaProjection,
    private val captureMicrophone: Boolean = false,
    private val qualityMode: String = "auto",
    requestedFrameRate: Int = 30,
    private val bitrateMode: String = "auto",
    private val captureInternalAudio: Boolean = false
) {
    private var frameRate = CaptureQualityPolicy.normalizeFrameRate(requestedFrameRate)
    private var codec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var muxer: MediaMuxer? = null
    private var outputUri: Uri? = null
    private var outputDescriptor: android.os.ParcelFileDescriptor? = null
    private var audioCaptureFile: File? = null
    private var audioPipeline: AudioCapturePipeline? = null
    private var microphoneMuted = false
    private var screenCapturePaused = false
    private var firstVideoPresentationTimeUs: Long? = null
    private var drainThread: Thread? = null
    private val stopping = AtomicBoolean(false)
    private val screenshotInProgress = AtomicBoolean(false)
    private var captureWidth = 0
    private var captureHeight = 0
    private var captureDensityDpi = context.resources.displayMetrics.densityDpi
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
        try {
            val requestedSize = captureSize()
            val candidates = hardwareAvcEncoderCandidates(requestedSize.first, requestedSize.second, frameRate)
            var selectedConfig: EncoderConfig? = null
            var selectedCodec: MediaCodec? = null
            var selectedSurface: Surface? = null
            var lastConfigurationError: Throwable? = null

            // Codec capability queries are advisory. Configure the actual codec before
            // creating a MediaStore row, then retry the next aligned candidate if the
            // vendor codec rejects the format at runtime.
            for (candidate in candidates) {
                var candidateCodec: MediaCodec? = null
                var candidateSurface: Surface? = null
                try {
                    candidateCodec = MediaCodec.createByCodecName(candidate.codecName)
                    val format = MediaFormat.createVideoFormat(
                        MediaFormat.MIMETYPE_VIDEO_AVC,
                        candidate.width,
                        candidate.height
                    ).apply {
                        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                        setInteger(
                            MediaFormat.KEY_BIT_RATE,
                            CaptureQualityPolicy.bitrate(candidate.width, candidate.height, candidate.frameRate, bitrateMode)
                        )
                        setInteger(MediaFormat.KEY_FRAME_RATE, candidate.frameRate)
                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                    }
                    candidateCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    candidateSurface = candidateCodec.createInputSurface()
                    candidateCodec.start()
                    selectedConfig = candidate
                    selectedCodec = candidateCodec
                    selectedSurface = candidateSurface
                    break
                } catch (error: Throwable) {
                    lastConfigurationError = error
                    candidateSurface?.let { runCatching { it.release() } }
                    runCatching { candidateCodec?.stop() }
                    runCatching { candidateCodec?.release() }
                }
            }

            val encoder = selectedConfig ?: throw IllegalStateException(
                buildString {
                    append("The device's H.264 encoder rejected every supported capture mode")
                    lastConfigurationError?.message?.takeIf { it.isNotBlank() }?.let {
                        append(": ")
                        append(it)
                    }
                },
                lastConfigurationError
            )
            codec = selectedCodec
            inputSurface = selectedSurface
            frameRate = encoder.frameRate
            captureWidth = encoder.width
            captureHeight = encoder.height
            val size = encoder.width to encoder.height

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
            outputDescriptor = context.contentResolver.openFileDescriptor(uri, "rw")
                ?: error("Unable to open output video")
            muxer = MediaMuxer(outputDescriptor!!.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            virtualDisplay = projection.createVirtualDisplay(
                "Screen Recorder Studio",
                size.first,
                size.second,
                captureDensityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                inputSurface,
                null,
                null
            ) ?: error("Unable to create virtual display")
            if (captureMicrophone || captureInternalAudio) {
                val file = File(context.cacheDir, "screen_recording_audio_${System.currentTimeMillis()}.m4a")
                audioCaptureFile = file
                audioPipeline = AudioCapturePipeline(context, projection, captureMicrophone, captureInternalAudio, file).also { it.start() }
            }
            drainThread = Thread(::drainEncoder, "ScreenRecorder-EncoderDrain").also { it.start() }
        } catch (error: Throwable) {
            releaseAfterFailure()
            throw error
        }
    }

    fun pause() {
        synchronized(pauseLock) {
            if (stopping.get() || pauseTimeline.isPaused) return
            audioPipeline?.setPaused(true)
            screenCapturePaused = true
            virtualDisplay?.setSurface(null)
            pauseTimeline.pause(System.nanoTime() / 1_000L)
        }
    }

    fun resume() {
        synchronized(pauseLock) {
            if (stopping.get()) return
            val pauseEnd = System.nanoTime() / 1_000L
            audioPipeline?.setPaused(false)
            screenCapturePaused = false
            pauseTimeline.resume(pauseEnd)
            virtualDisplay?.setSurface(inputSurface)
        }
    }

    /**
     * Capture a still through the already-approved MediaProjection. During recording
     * the virtual display is briefly routed to an ImageReader, then restored to the
     * video encoder surface so a second projection permission is not required.
     */
    fun captureScreenshot(onComplete: (Uri?, String?) -> Unit) {
        val activeDisplay = virtualDisplay
        if (activeDisplay == null || stopping.get() || !screenshotInProgress.compareAndSet(false, true)) {
            onComplete(null, "A screenshot cannot be captured right now.")
            return
        }
        val width = captureWidth
        val height = captureHeight
        if (width <= 0 || height <= 0) {
            screenshotInProgress.set(false)
            onComplete(null, "The current screen dimensions are unavailable.")
            return
        }
        val wasPaused = screenCapturePaused
        val reader = runCatching { ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2) }.getOrElse {
            screenshotInProgress.set(false)
            onComplete(null, "The screenshot buffer could not be created.")
            return
        }
        val handler = Handler(Looper.getMainLooper())
        val completed = AtomicBoolean(false)
        var timeout: Runnable? = null
        fun finish(bitmap: Bitmap?, error: String? = null) {
            if (!completed.compareAndSet(false, true)) {
                bitmap?.recycle()
                return
            }
            timeout?.let { handler.removeCallbacks(it) }
            timeout = null
            reader.setOnImageAvailableListener(null, null)
            runCatching { activeDisplay.setSurface(if (wasPaused) null else inputSurface) }
            runCatching { reader.close() }
            if (bitmap == null) {
                screenshotInProgress.set(false)
                onComplete(null, error ?: "The screen image was unavailable.")
                return
            }
            Thread({
                val saved = runCatching { saveScreenshot(bitmap) }
                bitmap.recycle()
                screenshotInProgress.set(false)
                handler.post {
                    saved.fold(
                        onSuccess = { onComplete(it, null) },
                        onFailure = { onComplete(null, it.message ?: "The screenshot could not be saved.") }
                    )
                }
            }, "ScreenRecorder-ScreenshotSave").start()
        }
        timeout = Runnable { finish(null, "The screenshot timed out. Try again.") }
        reader.setOnImageAvailableListener({ source ->
            val bitmap = runCatching {
                val image = source.acquireLatestImage()
                if (image == null) null else try {
                    imageToBitmap(image)
                } finally {
                    image.close()
                }
            }.getOrNull()
            if (bitmap != null) finish(bitmap) else finish(null, "Android did not return a screen image.")
        }, handler)
        try {
            activeDisplay.setSurface(reader.surface)
            timeout?.let { handler.postDelayed(it, 3_000L) }
        } catch (_: Exception) {
            finish(null, "The screenshot surface could not be attached.")
        }
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane = image.planes.firstOrNull() ?: error("Screenshot image has no pixel plane")
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val paddedWidth = image.width + rowPadding / pixelStride
        val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        padded.copyPixelsFromBuffer(plane.buffer)
        val cropped = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
        if (cropped !== padded) padded.recycle()
        return cropped
    }

    private fun saveScreenshot(bitmap: Bitmap): Uri {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Screenshot_$timestamp.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Screen Recorder Studio")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Unable to create a screenshot in Pictures")
        try {
            context.contentResolver.openOutputStream(uri, "w")?.use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 94, output)) { "The screenshot image could not be encoded" }
            } ?: error("Unable to open the screenshot output")
            val published = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            check(context.contentResolver.update(uri, published, null, null) == 1) { "The screenshot could not be published" }
            return uri
        } catch (error: Throwable) {
            runCatching { context.contentResolver.delete(uri, null, null) }
            throw error
        }
    }
    fun setMicrophoneMuted(muted: Boolean) {
        synchronized(pauseLock) {
            if (!captureMicrophone || stopping.get() || microphoneMuted == muted) return
            microphoneMuted = muted
            audioPipeline?.setMicrophoneMuted(muted)
        }
    }

    fun setInternalAudioMuted(muted: Boolean) {
        synchronized(pauseLock) {
            if (!captureInternalAudio || stopping.get()) return
            audioPipeline?.setPlaybackMuted(muted)
        }
    }

    fun stop() {
        if (!stopping.compareAndSet(false, true)) return
        var audioStopFailure: Throwable? = null
        if (audioPipeline != null) {
            try {
                audioPipeline?.stop()
            } catch (error: Throwable) {
                audioStopFailure = error
            } finally {
                audioPipeline = null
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
        if (captureMicrophone || captureInternalAudio) {
            if (audioStopFailure != null) {
                deletePendingOutput()
                throw IllegalStateException("Audio could not be finalized", audioStopFailure)
            }
            try {
                muxCapturedAudioIntoVideo()
            } catch (error: Throwable) {
                deletePendingOutput()
                throw IllegalStateException("Captured audio could not be added to the recording", error)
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
                if (audioPipeline == null) {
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

    private fun publishPendingOutput(uri: Uri) {
        val update = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
        val updated = context.contentResolver.update(uri, update, null, null)
        check(updated == 1) { "Unable to publish the completed recording" }
    }

    private fun deletePendingOutput() {
        outputUri?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
        audioCaptureFile?.delete()
    }

    private fun muxCapturedAudioIntoVideo() {
        val uri = outputUri ?: error("Recording output is unavailable")
        val audioFile = audioCaptureFile ?: error("Captured audio file is unavailable")
        check(audioFile.isFile && audioFile.length() > 0L) { "Captured audio file is empty" }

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
            } ?: error("Captured audio track is missing")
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
            audioCaptureFile = null
        }
    }

    /**
     * Read the physical default-display dimensions, not the Activity's current
     * app-window bounds. This keeps the virtual display and encoder aligned to
     * the full screen, including system bars.
     */
    private fun captureSize(): Pair<Int, Int> {
        val display = context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)
            ?: error("The default display is unavailable for screen capture")
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        display.getRealMetrics(metrics)
        captureDensityDpi = metrics.densityDpi.takeIf { it > 0 }
            ?: context.resources.displayMetrics.densityDpi

        val memoryInfo = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(memoryInfo)
        val lowMemoryDevice = memoryInfo.totalMem <= 3_500L * 1024L * 1024L
        val powerManager = context.getSystemService(PowerManager::class.java)
        val thermalLimited = Build.VERSION.SDK_INT >= 29 &&
            powerManager.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        CaptureQualityPolicy.unavailableReason(
            qualityMode, lowMemoryDevice, thermalLimited, memoryInfo.totalMem
        )?.let { error(it) }
        val maxShortSide = CaptureQualityPolicy.maxShortSide(qualityMode, lowMemoryDevice, thermalLimited)
        val maxLongSide = CaptureQualityPolicy.maxLongSide(qualityMode, lowMemoryDevice, thermalLimited)
        val dimensions = CaptureSizePolicy.fit(
            metrics.widthPixels, metrics.heightPixels, maxShortSide, maxLongSide,
            allowUpscale = qualityMode == "4k"
        )
        CaptureQualityPolicy.nativeResolutionUnavailableReason(
            qualityMode,
            minOf(dimensions.width, dimensions.height)
        )?.let { error(it) }
        return dimensions.width to dimensions.height
    }

    private data class EncoderConfig(val codecName: String, val width: Int, val height: Int, val frameRate: Int)

    private data class HardwareAvcEncoder(
        val info: MediaCodecInfo,
        val capabilities: MediaCodecInfo.VideoCapabilities,
        val supportsSurfaceInput: Boolean
    )

    private fun hardwareAvcEncoderCandidates(
        width: Int,
        height: Int,
        requestedFrameRate: Int
    ): List<EncoderConfig> {
        val hardwareEncoders = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.mapNotNull { info ->
            if (!info.isEncoder ||
                !info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) } ||
                (Build.VERSION.SDK_INT >= 29 && !info.isHardwareAccelerated)
            ) {
                null
            } else {
                runCatching {
                    val codecCapabilities = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                    HardwareAvcEncoder(
                        info = info,
                        capabilities = codecCapabilities.videoCapabilities,
                        supportsSurfaceInput = codecCapabilities.colorFormats.contains(
                            MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                        )
                    )
                }.getOrNull()?.takeIf { it.supportsSurfaceInput }
            }
        }

        fun candidatesFor(frameRate: Int, includeSafeFallback: Boolean): List<EncoderConfig> {
            val candidates = mutableListOf<EncoderConfig>()
            for (step in 100 downTo 20) {
                val scale = step / 100.0
                for (encoder in hardwareEncoders) {
                    val caps = encoder.capabilities
                    val candidateWidth = EncoderSizePolicy.alignDown(
                        (width * scale).toInt(), caps.widthAlignment
                    )
                    val candidateHeight = EncoderSizePolicy.alignDown(
                        (height * scale).toInt(), caps.heightAlignment
                    )
                    if (candidateWidth < 2 || candidateHeight < 2) continue
                    if (!EncoderSizePolicy.preservesAspectRatio(width, height, candidateWidth, candidateHeight)) continue
                    val supported = runCatching {
                        caps.areSizeAndRateSupported(candidateWidth, candidateHeight, frameRate.toDouble())
                    }.getOrDefault(false)
                    if (supported) {
                        candidates += EncoderConfig(encoder.info.name, candidateWidth, candidateHeight, frameRate)
                    }
                }
            }

            if (includeSafeFallback) {
                // Keep the actual display aspect ratio (including tall 20:9 phones).
                // A fixed 720x1280 fallback would crop or distort tall displays.
                val fallback = CaptureSizePolicy.fit(width, height, 720, 1600)
                for (encoder in hardwareEncoders) {
                    val caps = encoder.capabilities
                    val fallbackWidth = EncoderSizePolicy.alignDown(fallback.width, caps.widthAlignment)
                    val fallbackHeight = EncoderSizePolicy.alignDown(fallback.height, caps.heightAlignment)
                    if (fallbackWidth < 2 || fallbackHeight < 2) continue
                    if (!EncoderSizePolicy.preservesAspectRatio(width, height, fallbackWidth, fallbackHeight)) continue
                    val supported = runCatching {
                        caps.areSizeAndRateSupported(fallbackWidth, fallbackHeight, frameRate.toDouble())
                    }.getOrDefault(false)
                    if (supported) {
                        candidates += EncoderConfig(encoder.info.name, fallbackWidth, fallbackHeight, frameRate)
                    }
                }
            }
            return candidates
        }

        val requested = candidatesFor(requestedFrameRate, includeSafeFallback = false)
        val safe30 = candidatesFor(30, includeSafeFallback = true)
        return (requested + safe30).distinctBy {
            "${it.codecName}:${it.width}x${it.height}@${it.frameRate}"
        }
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
        runCatching { audioPipeline?.stop() }
        audioPipeline = null
        audioCaptureFile?.delete()
        audioCaptureFile = null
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
