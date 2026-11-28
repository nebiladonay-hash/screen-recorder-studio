package com.screenrecorderstudio.app.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Exports an animated WebP from the selected recording range.
 * Uses the Android WebP bitmap encoder, samples at 5 fps, and caps the long edge at 640 px.
 */
class AnimatedWebpExportManager(
    context: Context,
    private val onProgress: (Int) -> Unit,
    private val onCompleted: (Uri) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ScreenRecorder-WebpExport").apply { isDaemon = true }
    }
    private val cancelled = AtomicBoolean(false)
    private val running = AtomicBoolean(false)
    @Volatile private var publishedUri: Uri? = null
    @Volatile private var temporaryFile: File? = null

    fun export(uri: Uri, startMs: Long, endMs: Long): Boolean {
        if (!running.compareAndSet(false, true)) return false
        cancelled.set(false)
        return try {
            worker.execute {
                try {
                    val output = createAnimatedWebp(uri, startMs, endMs)
                    if (cancelled.get()) appContext.contentResolver.delete(output, null, null)
                    else {
                        publishedUri = output
                        mainHandler.post { if (!cancelled.get()) onCompleted(output) }
                    }
                } catch (error: Throwable) {
                    if (!cancelled.get()) mainHandler.post {
                        if (!cancelled.get()) onError(error.message ?: "Unable to create animated WebP")
                    }
                } finally {
                    temporaryFile?.delete()
                    temporaryFile = null
                    running.set(false)
                    worker.shutdown()
                }
            }
            true
        } catch (error: Exception) {
            running.set(false)
            onError(error.message ?: "Animated WebP export could not start")
            false
        }
    }

    fun cancel() {
        cancelled.set(true)
        worker.shutdownNow()
        temporaryFile?.delete()
        publishedUri?.let { appContext.contentResolver.delete(it, null, null) }
        publishedUri = null
    }

    private fun createAnimatedWebp(sourceUri: Uri, requestedStartMs: Long, requestedEndMs: Long): Uri {
        check(!cancelled.get()) { "Animated WebP export cancelled" }
        val retriever = MediaMetadataRetriever()
        val temp = File(appContext.cacheDir, "screen_recording_${System.currentTimeMillis()}.webp")
        temporaryFile = temp
        try {
            retriever.setDataSource(appContext, sourceUri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(1L) ?: error("Video duration is unavailable")
            val range = GifExportPolicy.resolveRange(requestedStartMs, requestedEndMs, duration)
                ?: error("Select at least 0.2 seconds of video for an animated WebP.")
            val rawWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: error("Video width is unavailable")
            val rawHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: error("Video height is unavailable")
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val (sourceWidth, sourceHeight) =
                if (rotation == 90 || rotation == 270) rawHeight to rawWidth else rawWidth to rawHeight
            val (width, height) = GifExportPolicy.outputSize(sourceWidth, sourceHeight)
            val frameTimes = GifExportPolicy.frameTimes(range)
            check(frameTimes.isNotEmpty()) { "The selected video range is too short." }

            val encodedFrames = ArrayList<EncodedWebpFrame>(frameTimes.size)
            frameTimes.forEachIndexed { index, timeMs ->
                check(!cancelled.get()) { "Animated WebP export cancelled" }
                val sourceFrame = retriever.getScaledFrameAtTime(
                    timeMs * 1_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST,
                    width,
                    height
                ) ?: error("Unable to decode frame at ${timeMs} ms")
                val rgbFrame = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
                try {
                    Canvas(rgbFrame).drawBitmap(
                        sourceFrame,
                        null,
                        Rect(0, 0, width, height),
                        Paint(Paint.FILTER_BITMAP_FLAG)
                    )
                    val compressed = java.io.ByteArrayOutputStream()
                    check(rgbFrame.compress(Bitmap.CompressFormat.WEBP, 82, compressed)) {
                        "Android could not compress a WebP frame"
                    }
                    encodedFrames += AnimatedWebpContainer.extractFrame(compressed.toByteArray())
                    compressed.close()
                } finally {
                    sourceFrame.recycle()
                    rgbFrame.recycle()
                }
                val progress = ((index + 1) * 90 / frameTimes.size).coerceIn(1, 90)
                mainHandler.post { if (!cancelled.get()) onProgress(progress) }
            }

            val animation = AnimatedWebpContainer.encode(
                width = width,
                height = height,
                frameDurationMs = GifExportPolicy.FRAME_INTERVAL_MS.toInt(),
                loopCount = 0,
                frames = encodedFrames
            )
            FileOutputStream(temp).use { it.write(animation) }
            encodedFrames.clear()
        } finally {
            retriever.release()
        }
        check(!cancelled.get()) { "Animated WebP export cancelled" }
        check(temp.isFile && temp.length() > 0L) { "Animated WebP file is empty" }
        val output = publishAnimatedWebp(temp)
        if (cancelled.get()) {
            appContext.contentResolver.delete(output, null, null)
            error("Animated WebP export cancelled")
        }
        return output
    }

    private fun publishAnimatedWebp(file: File): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "ScreenRecording_Animation_${System.currentTimeMillis()}.webp")
            put(MediaStore.Images.Media.MIME_TYPE, "image/webp")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/Screen Recorder Studio/WebP"
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = appContext.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Unable to create animated WebP in Pictures")
        try {
            file.inputStream().use { input ->
                appContext.contentResolver.openOutputStream(uri, "w")?.use { output -> input.copyTo(output) }
                    ?: error("Unable to write animated WebP")
            }
            val complete = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            check(appContext.contentResolver.update(uri, complete, null, null) == 1) {
                "Unable to publish animated WebP"
            }
            return uri
        } catch (error: Exception) {
            appContext.contentResolver.delete(uri, null, null)
            throw error
        }
    }
}
