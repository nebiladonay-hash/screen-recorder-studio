package com.screenrecorderstudio.app.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import android.util.Size
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import androidx.media3.common.util.Clock
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@androidx.annotation.OptIn(UnstableApi::class)
internal class VideoExportManager(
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
        Thread(runnable, "VideoExport-Publish").apply { isDaemon = true }
    }
    private val progressHolder = ProgressHolder()

    private val progressRunnable = object : Runnable {
        override fun run() {
            val active = transformer ?: return
            if (active.getProgress(progressHolder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                onProgress(progressHolder.progress)
            }
            mainHandler.postDelayed(this, 500L)
        }
    }

    fun export(sourceUri: Uri, preset: String, watermarkEnabled: Boolean): Boolean {
        if (transformer != null) return false
        cancelled = false
        publicationStarted.set(false)
        return try {
            val sourceBytes = readSourceSizeBytes(sourceUri)
            val tempAvailable = StatFs(appContext.cacheDir.absolutePath).availableBytes
            val destinationAvailable = StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes
            check(ExportStoragePolicy.hasSpaceOnBothVolumes(tempAvailable, destinationAvailable, sourceBytes)) {
                "Not enough free storage to export this video. Free space on the device and try again."
            }
            val dimensions = readVideoDimensions(sourceUri)
            val output = VideoExportQualityPolicy.output(dimensions.first, dimensions.second, preset)
            val input = MediaItem.fromUri(sourceUri)
            val videoEffects = mutableListOf<androidx.media3.common.Effect>()
            videoEffects += Presentation.createForWidthAndHeight(
                output.width,
                output.height,
                Presentation.LAYOUT_SCALE_TO_FIT
            )
            if (watermarkEnabled) {
                videoEffects += OverlayEffect(
                    listOf<androidx.media3.effect.TextureOverlay>(BrandWatermarkOverlay())
                )
            }
            val edited = EditedMediaItem.Builder(input)
                .setEffects(
                    androidx.media3.transformer.Effects(emptyList(), videoEffects)
                )
                .build()
            val sequence = EditedMediaItemSequence.Builder(listOf(edited)).build()
            val composition = Composition.Builder(sequence).build()
            val temp = File(appContext.cacheDir, "mp4_export_${System.currentTimeMillis()}.mp4")
            outputFile = temp
            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (!publicationStarted.compareAndSet(false, true)) return
                    mainHandler.removeCallbacks(progressRunnable)
                    transformer = null
                    if (cancelled) {
                        temp.delete()
                        outputFile = null
                        publishExecutor.shutdown()
                        return
                    }
                    publishExecutor.execute {
                        try {
                            check(temp.isFile && temp.length() > 0L) { "The exported video is empty." }
                            verifyOutputResolution(temp, output.width, output.height)
                            if (cancelled) {
                                temp.delete()
                                outputFile = null
                                return@execute
                            }
                            val saved = publishOutput(temp, output.label)
                            publishedUri = saved
                            if (cancelled) {
                                appContext.contentResolver.delete(saved, null, null)
                                publishedUri = null
                                temp.delete()
                                outputFile = null
                                return@execute
                            }
                            temp.delete()
                            outputFile = null
                            mainHandler.post {
                                if (!cancelled) {
                                    publishedUri = null
                                    onProgress(100)
                                    onCompleted(saved)
                                }
                            }
                        } catch (error: Exception) {
                            temp.delete()
                            outputFile = null
                            mainHandler.post {
                                if (!cancelled) onError(error.message ?: "Unable to save the exported video.")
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
                    transformer = null
                    temp.delete()
                    outputFile = null
                    if (!cancelled) {
                        mainHandler.post {
                            onError(exportException.message ?: "The selected export quality is not supported by this device.")
                        }
                    }
                    publishExecutor.shutdown()
                }
            }
            val decoderFactory = DefaultDecoderFactory.Builder(appContext)
                .setEnableDecoderFallback(true)
                .build()
            val assetLoaderFactory = DefaultAssetLoaderFactory(appContext, decoderFactory, Clock.DEFAULT)
            val encoderFactory = DefaultEncoderFactory.Builder(appContext)
                .setRequestedVideoEncoderSettings(
                    VideoEncoderSettings.Builder().setBitrate(output.bitrate).build()
                )
                .build()
            val active = Transformer.Builder(appContext)
                .setAssetLoaderFactory(assetLoaderFactory)
                .setEncoderFactory(encoderFactory)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(listener)
                .build()
            transformer = active
            active.start(composition, temp.absolutePath)
            mainHandler.post(progressRunnable)
            true
        } catch (error: Exception) {
            transformer = null
            outputFile?.delete()
            outputFile = null
            onError(error.message ?: "Unable to start video export.")
            false
        }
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
        return appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
            ?.takeIf { it > 0L } ?: 100L * 1024L * 1024L
    }

    private fun readVideoDimensions(uri: Uri): Pair<Int, Int> {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(appContext, uri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: error("Source video width is unavailable.")
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: error("Source video height is unavailable.")
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            return if (rotation == 90 || rotation == 270) height to width else width to height
        } finally {
            retriever.release()
        }
    }

    private fun verifyOutputResolution(file: File, expectedWidth: Int, expectedHeight: Int) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: error("The exported video width could not be verified.")
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: error("The exported video height could not be verified.")
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val actual = if (rotation == 90 || rotation == 270) height to width else width to height
            check(actual.first == expectedWidth && actual.second == expectedHeight) {
                "The encoder did not produce the selected output size. Expected ${expectedWidth}×${expectedHeight}, got ${actual.first}×${actual.second}. Choose a lower export quality."
            }
        } finally {
            retriever.release()
        }
    }

    private fun publishOutput(temp: File, qualityLabel: String): Uri {
        val name = "ScreenExport_${System.currentTimeMillis()}_${qualityLabel.replace(" ", "")}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(
                MediaStore.Video.Media.RELATIVE_PATH,
                StorageLocationPolicy.relativePath(
                    appContext.getSharedPreferences("recorder_settings", Context.MODE_PRIVATE)
                        .getString("recording_storage_location", StorageLocationPolicy.MOVIES)
                        ?: StorageLocationPolicy.MOVIES
                ) + "/Exports"
            )
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = appContext.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Unable to create an exported video in Gallery.")
        try {
            temp.inputStream().use { input ->
                appContext.contentResolver.openOutputStream(uri, "w")?.use { output ->
                    input.copyTo(output)
                } ?: error("Unable to write the exported video.")
            }
            val published = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
            check(appContext.contentResolver.update(uri, published, null, null) == 1) {
                "Unable to publish the exported video to Gallery."
            }
            return uri
        } catch (error: Exception) {
            appContext.contentResolver.delete(uri, null, null)
            throw error
        }
    }
}
