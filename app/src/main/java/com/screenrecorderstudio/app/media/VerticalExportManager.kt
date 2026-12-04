package com.screenrecorderstudio.app.media

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.PowerManager
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.os.StatFs
import androidx.media3.common.util.Size
import androidx.media3.common.util.Clock
import androidx.media3.transformer.Effects
import androidx.media3.common.MimeTypes
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.common.MediaItem
import androidx.media3.effect.VideoCompositorSettings
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Brightness
import androidx.media3.effect.Crop
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.VideoEncoderSettings
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@androidx.annotation.OptIn(UnstableApi::class)
class VerticalExportManager(
    context: Context,
    private val onProgress: (Int) -> Unit,
    private val onCompleted: (Uri) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var transformer: Transformer? = null
    @Volatile private var cancelled = false
    @Volatile private var outputFile: File? = null
    @Volatile private var publishedUri: Uri? = null
    private val publicationStarted = AtomicBoolean(false)
    private val publishExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "VerticalExport-Publish").apply { isDaemon = true }
    }
    private val progressHolder = ProgressHolder()

    init {
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        appContext.cacheDir.listFiles()
            ?.filter { it.name.startsWith("vertical_export_") && it.lastModified() < cutoff }
            ?.forEach { it.delete() }
    }

    private val progressRunnable = object : Runnable {
        override fun run() {
            val active = transformer ?: return
            if (active.getProgress(progressHolder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                onProgress(progressHolder.progress)
            }
            mainHandler.postDelayed(this, 500)
        }
    }

    fun export(
        sourceUri: Uri,
        startMs: Long = 0L,
        endMs: Long = 0L,
        highResolution: Boolean = false,
        cropToShorts: Boolean = false,
        cropCenterX: Float = 0.5f,
        cropCenterY: Float = 0.5f
    ): Boolean {
        if (transformer != null) return false
        cancelled = false
        publicationStarted.set(false)
        return try {
            val sourceBytes = readSourceSizeBytes(sourceUri)
            val temporaryAvailableBytes = StatFs(appContext.cacheDir.absolutePath).availableBytes
            val destinationAvailableBytes =
                StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes
            check(ExportStoragePolicy.hasSpaceOnBothVolumes(
                temporaryAvailableBytes,
                destinationAvailableBytes,
                sourceBytes
            )) {
                "Not enough free storage for vertical export. Free space on the device and try again."
            }
            val dimensions = readVideoDimensions(sourceUri)
            val sourceDurationMs = readVideoDurationMs(sourceUri)
            val trimRange = VideoTrimRange.resolve(startMs, endMs, sourceDurationMs)
            val clipping = MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(trimRange.startMs)
                .setEndPositionMs(trimRange.endMs)
                .build()
            val memoryInfo = ActivityManager.MemoryInfo()
            appContext.getSystemService(ActivityManager::class.java).getMemoryInfo(memoryInfo)
            val thermalLimited = appContext.getSystemService(PowerManager::class.java).currentThermalStatus >=
                PowerManager.THERMAL_STATUS_SEVERE
            val supports4k = memoryInfo.totalMem >= 8L * 1024L * 1024L * 1024L && !thermalLimited
            check(!highResolution || supports4k) {
                "This device cannot safely render 4K right now. The standard vertical export is still available."
            }
            val use720p = memoryInfo.totalMem <= 3_500L * 1024L * 1024L || thermalLimited
            val outputWidth = when {
                highResolution -> 2160
                use720p -> 720
                else -> 1080
            }
            val outputHeight = when {
                highResolution -> 3840
                use720p -> 1280
                else -> 1920
            }
            // Fit the complete source uniformly inside the 9:16 canvas. Never stretch or crop
            // tutorial content; the blurred background fills any remaining space. Apply this
            // as a Presentation effect so the compositor receives a canvas-sized foreground.
            // Preserve fine text and UI edges in screen/tutor­ial recordings.
            val outputVideoBitrate = when {
                outputWidth >= 2160 -> 32_000_000
                outputWidth >= 1080 -> 14_000_000
                else -> 8_000_000
            }
            val markerTimesMs = readMarkerTimesMs(sourceUri)
                .filter { it >= trimRange.startMs && it < trimRange.endMs }
                .map { it - trimRange.startMs }

            val input = MediaItem.Builder()
                .setUri(sourceUri)
                .setClippingConfiguration(clipping)
                .build()
            // The blurred background is visual only. Keep source audio on the foreground
            // sequence once so composition does not duplicate it.
            val backgroundItem = EditedMediaItem.Builder(input)
                .setRemoveAudio(true)
                .setEffects(
                    Effects(
                        emptyList(),
                        listOf(
                            Presentation.createForWidthAndHeight(
                                outputWidth,
                                outputHeight,
                                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
                            ),
                            GaussianBlur(if (outputWidth == 720) 20f else BACKGROUND_BLUR_SIGMA),
                            Brightness(BACKGROUND_BRIGHTNESS)
                        )
                    )
                )
                .build()
            val foregroundItem = EditedMediaItem.Builder(input)
                .setEffects(
                    Effects(
                        emptyList(),
                        listOf(
                            Presentation.createForWidthAndHeight(
                                outputWidth,
                                outputHeight,
                                Presentation.LAYOUT_SCALE_TO_FIT
                            )
                        )
                    )
                )
                .build()
            val backgroundSequence = EditedMediaItemSequence.Builder(listOf(backgroundItem)).build()
            val foregroundSequence = EditedMediaItemSequence.Builder(listOf(foregroundItem)).build()
            val compositorSettings = object : VideoCompositorSettings {
                override fun getOutputSize(inputSizes: List<Size>): Size =
                    Size(outputWidth, outputHeight)

                override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): OverlaySettings {
                    return if (inputId == FOREGROUND_SEQUENCE_INDEX) {
                        val zoom = MarkerZoom.factor(presentationTimeUs / 1_000L, markerTimesMs)
                        OverlaySettings.Builder()
                            .setScale(zoom, zoom)
                            .build()
                    } else {
                        OverlaySettings.Builder().build()
                    }
                }
            }
            val composition = if (cropToShorts) {
                val crop = CropWindowPolicy.calculate(
                    dimensions.first, dimensions.second, cropCenterX, cropCenterY
                )
                val croppedItem = EditedMediaItem.Builder(input)
                    .setEffects(
                        Effects(
                            emptyList(),
                            listOf(
                                Crop(crop.left, crop.right, crop.bottom, crop.top),
                                Presentation.createForWidthAndHeight(
                                    outputWidth, outputHeight, Presentation.LAYOUT_SCALE_TO_FIT
                                )
                            )
                        )
                    )
                    .build()
                val croppedSequence = EditedMediaItemSequence.Builder(listOf(croppedItem)).build()
                Composition.Builder(croppedSequence)
                    .setEffects(brandWatermarkEffects())
                    .build()
            } else {
                // The first sequence is the top overlay layer. Keep the sharp foreground
                // above the blurred background to avoid a dark/blank export.
                Composition.Builder(foregroundSequence, backgroundSequence)
                    .setVideoCompositorSettings(compositorSettings)
                    .setEffects(brandWatermarkEffects())
                    .build()
            }
            // If the two-layer compositor cannot initialize both decoders on a device, retry
            // once with a single decoded video layer. This keeps vertical export functional
            // while preserving the full source frame (letterboxed) instead of failing outright.
            val singleLayerFallbackComposition = if (cropToShorts) null else {
                val fallbackItem = EditedMediaItem.Builder(input)
                    .setEffects(
                        Effects(
                            emptyList(),
                            listOf(
                                Presentation.createForWidthAndHeight(
                                    outputWidth, outputHeight, Presentation.LAYOUT_SCALE_TO_FIT
                                )
                            )
                        )
                    )
                    .build()
                val fallbackSequence = EditedMediaItemSequence.Builder(listOf(fallbackItem)).build()
                Composition.Builder(fallbackSequence)
                    .setEffects(brandWatermarkEffects())
                    .build()
            }
            var fallbackAttempted = false
            val temp = File(appContext.cacheDir, "vertical_export_${System.currentTimeMillis()}.mp4")
            outputFile = temp
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (!publicationStarted.compareAndSet(false, true)) return
                    mainHandler.removeCallbacks(progressRunnable)
                    if (cancelled) {
                        temp.delete()
                        outputFile = null
                        publishExecutor.shutdown()
                        return
                    }
                    transformer = null
                    publishExecutor.execute {
                        try {
                            if (cancelled) {
                                temp.delete()
                                outputFile = null
                                return@execute
                            }
                            verifyOutputResolution(temp, outputWidth, outputHeight)
                            val savedUri = publishOutput(temp)
                            publishedUri = savedUri
                            if (cancelled) {
                                appContext.contentResolver.delete(savedUri, null, null)
                                publishedUri = null
                                temp.delete()
                                outputFile = null
                                return@execute
                            }
                            copyMarkerMetadata(sourceUri, savedUri, trimRange.startMs, trimRange.endMs)
                            temp.delete()
                            outputFile = null
                            mainHandler.post {
                                if (!cancelled) {
                                    publishedUri = null
                                    onProgress(100)
                                    onCompleted(savedUri)
                                }
                            }
                        } catch (error: Exception) {
                            temp.delete()
                            outputFile = null
                            mainHandler.post {
                                if (!cancelled) onError(error.message ?: "Unable to save the vertical video")
                            }
                        } finally {
                            publishExecutor.shutdown()
                        }
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    mainHandler.removeCallbacks(progressRunnable)
                    if (cancelled) {
                        temp.delete()
                        outputFile = null
                        publishExecutor.shutdown()
                        return
                    }

                    val fallbackComposition = singleLayerFallbackComposition
                    if (!fallbackAttempted && fallbackComposition != null) {
                        fallbackAttempted = true
                        temp.delete()
                        try {
                            val retryTransformer = createTransformer(this, outputVideoBitrate)
                            transformer = retryTransformer
                            retryTransformer.start(fallbackComposition, temp.absolutePath)
                            mainHandler.post(progressRunnable)
                            return
                        } catch (retryError: Exception) {
                            transformer = null
                            temp.delete()
                            outputFile = null
                            publishExecutor.shutdown()
                            val originalMessage = exportException.message ?: "Two-layer vertical export failed"
                            val retryMessage = retryError.message ?: "Single-layer fallback could not start"
                            onError("$originalMessage. Automatic compatibility retry also failed: $retryMessage")
                            return
                        }
                    }

                    transformer = null
                    temp.delete()
                    outputFile = null
                    publishExecutor.shutdown()
                    val message = exportException.message ?: "Vertical export failed"
                    val causeMessage = exportException.cause?.message
                    onError(if (causeMessage.isNullOrBlank() || message.contains(causeMessage)) {
                        message
                    } else {
                        "$message (Cause: $causeMessage)"
                    })
                }
            }
            val activeTransformer = createTransformer(listener, outputVideoBitrate)
            transformer = activeTransformer
            activeTransformer.start(composition, temp.absolutePath)
            mainHandler.post(progressRunnable)
            true
        } catch (error: Exception) {
            transformer = null
            outputFile?.delete()
            outputFile = null
            publishExecutor.shutdown()
            onError(error.message ?: "Unable to start vertical export")
            false
        }
    }

    /**
     * Composition-level effects run after all video layers are combined. This keeps the
     * watermark anchored to the finished portrait canvas rather than the source frame.
     */
    private fun brandWatermarkEffects(): Effects =
        Effects(
            emptyList(),
            listOf<androidx.media3.common.Effect>(
                OverlayEffect(listOf<TextureOverlay>(BrandWatermarkOverlay()))
            )
        )

    private fun createTransformer(listener: Transformer.Listener, outputVideoBitrate: Int): Transformer {
        // Some vendor decoders fail while configuring an otherwise valid source stream.
        // Allow Media3 to try the next compatible decoder before reporting export failure.
        val decoderFactory = DefaultDecoderFactory.Builder(appContext)
            .setEnableDecoderFallback(true)
            .build()
        val assetLoaderFactory = DefaultAssetLoaderFactory(
            appContext,
            decoderFactory,
            Clock.DEFAULT
        )
        val encoderFactory = DefaultEncoderFactory.Builder(appContext)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(outputVideoBitrate)
                    .build()
            )
            .build()
        return Transformer.Builder(appContext)
            .setAssetLoaderFactory(assetLoaderFactory)
            .setEncoderFactory(encoderFactory)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(listener)
            .build()
    }

    fun cancel() {
        cancelled = true
        mainHandler.removeCallbacks(progressRunnable)
        runCatching { transformer?.cancel() }
        transformer = null
        publishExecutor.shutdownNow()
        publishedUri?.let { appContext.contentResolver.delete(it, null, null) }
        publishedUri = null
        outputFile?.delete()
        outputFile = null
    }

    private fun readSourceSizeBytes(uri: Uri): Long {
        appContext.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) return cursor.getLong(sizeIndex).coerceAtLeast(0L)
            }
        }
        return 100L * 1024L * 1024L
    }

    private fun readVideoDurationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(appContext, uri)
            return retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(1L) ?: error("Video duration is unavailable")
        } finally {
            retriever.release()
        }
    }

    private fun verifyOutputResolution(file: File, expectedWidth: Int, expectedHeight: Int) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: error("The exported video width is unavailable")
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: error("The exported video height is unavailable")
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val actual = if (rotation == 90 || rotation == 270) height to width else width to height
            check(actual.first == expectedWidth && actual.second == expectedHeight) {
                "The encoder returned ${actual.first}×${actual.second} instead of ${expectedWidth}×${expectedHeight}. The export was not saved to avoid a low-resolution result."
            }
        } finally {
            retriever.release()
        }
    }

    private fun readVideoDimensions(uri: Uri): Pair<Int, Int> {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(appContext, uri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: error("Video width is unavailable")
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: error("Video height is unavailable")
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            return if (rotation == 90 || rotation == 270) height to width else width to height
        } finally {
            retriever.release()
        }
    }

    private fun readMarkerTimesMs(uri: Uri): List<Long> = runCatching {
        val markerFile = File(appContext.filesDir, "markers/recording_${uri.lastPathSegment}.json")
        if (!markerFile.isFile) return emptyList()
        val markers = JSONObject(markerFile.readText()).getJSONArray("markers_ms")
        (0 until markers.length()).mapNotNull { markers.optLong(it, -1L).takeIf { value -> value >= 0L } }
    }.getOrDefault(emptyList())

    private fun copyMarkerMetadata(
        sourceUri: Uri,
        destinationUri: Uri,
        trimStartMs: Long,
        trimEndMs: Long
    ) {
        runCatching {
            val source = File(appContext.filesDir, "markers/recording_${sourceUri.lastPathSegment}.json")
            if (!source.isFile) return
            val markerDirectory = File(appContext.filesDir, "markers").apply { mkdirs() }
            val destination = File(markerDirectory, "recording_${destinationUri.lastPathSegment}.json")
            val metadata = JSONObject(source.readText())
            val originalMarkers = metadata.optJSONArray("markers_ms") ?: JSONArray()
            val adjustedMarkers = JSONArray()
            for (index in 0 until originalMarkers.length()) {
                val markerMs = originalMarkers.optLong(index, -1L)
                if (markerMs >= trimStartMs && markerMs < trimEndMs) {
                    adjustedMarkers.put(markerMs - trimStartMs)
                }
            }
            metadata.put("video_uri", destinationUri.toString())
                .put("markers_ms", adjustedMarkers)
            destination.writeText(metadata.toString())
        }
    }

    private fun publishOutput(tempFile: File): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "ScreenRecording_Vertical_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(
                MediaStore.Video.Media.RELATIVE_PATH,
                StorageLocationPolicy.relativePath(
                    appContext.getSharedPreferences("recorder_settings", Context.MODE_PRIVATE)
                        .getString("recording_storage_location", StorageLocationPolicy.MOVIES)
                        ?: StorageLocationPolicy.MOVIES
                )
            )
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = appContext.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Unable to create the exported video")
        try {
            tempFile.inputStream().use { input ->
                appContext.contentResolver.openOutputStream(uri, "w")?.use { output ->
                    input.copyTo(output)
                } ?: error("Unable to open the exported video")
            }
            val update = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            check(appContext.contentResolver.update(uri, update, null, null) == 1) {
                "Unable to publish the exported video"
            }
            return uri
        } catch (error: Exception) {
            appContext.contentResolver.delete(uri, null, null)
            throw error
        }
    }

    companion object {
        private const val BACKGROUND_BLUR_SIGMA = 30f
        private const val BACKGROUND_BRIGHTNESS = -0.18f
        private const val FOREGROUND_SEQUENCE_INDEX = 0
    }
}
