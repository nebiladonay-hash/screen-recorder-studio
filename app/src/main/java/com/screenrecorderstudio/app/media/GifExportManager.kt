package com.screenrecorderstudio.app.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.squareup.gifencoder.GifEncoder
import com.squareup.gifencoder.ImageOptions
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Creates a 5 fps GIF from at most 10 seconds, with a 640 px maximum long edge. */
class GifExportManager(
    context: Context,
    private val onProgress: (Int) -> Unit,
    private val onCompleted: (Uri) -> Unit,
    private val onError: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "ScreenRecorder-GifExport").apply { isDaemon = true } }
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
                    val output = createGif(uri, startMs, endMs)
                    if (cancelled.get()) appContext.contentResolver.delete(output, null, null)
                    else {
                        publishedUri = output
                        mainHandler.post { if (!cancelled.get()) onCompleted(output) }
                    }
                } catch (error: Throwable) {
                    if (!cancelled.get()) mainHandler.post {
                        if (!cancelled.get()) onError(error.message ?: "Unable to create GIF")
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
            onError(error.message ?: "GIF export could not start")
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

    private fun createGif(uri: Uri, startMs: Long, endMs: Long): Uri {
        check(!cancelled.get()) { "GIF export cancelled" }
        val retriever = MediaMetadataRetriever()
        val temp = File(appContext.cacheDir, "screen_recording_${System.currentTimeMillis()}.gif")
        temporaryFile = temp
        try {
            retriever.setDataSource(appContext, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(1L) ?: error("Video duration is unavailable")
            val range = GifExportPolicy.resolveRange(startMs, endMs, duration)
                ?: error("Select at least 0.2 seconds of video for a GIF.")
            val rawWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: error("Video width is unavailable")
            val rawHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: error("Video height is unavailable")
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val (sourceWidth, sourceHeight) = if (rotation == 90 || rotation == 270) rawHeight to rawWidth else rawWidth to rawHeight
            val (width, height) = GifExportPolicy.outputSize(sourceWidth, sourceHeight)
            val frames = GifExportPolicy.frameTimes(range)
            check(frames.isNotEmpty()) { "The selected video range is too short." }
            AnimationExportStorage.requireSpace(appContext, width, height, frames.size, "GIF")

            FileOutputStream(temp).use { output ->
                val encoder = GifEncoder(output, width, height, 0)
                val options = ImageOptions().setDelay(GifExportPolicy.FRAME_INTERVAL_MS, TimeUnit.MILLISECONDS)
                frames.forEachIndexed { index, timeMs ->
                    check(!cancelled.get()) { "GIF export cancelled" }
                    val bitmap = retriever.getScaledFrameAtTime(
                        timeMs * 1_000L,
                        MediaMetadataRetriever.OPTION_CLOSEST,
                        width,
                        height
                    ) ?: error("Unable to decode frame at ${timeMs} ms")
                    try {
                        val rgb = IntArray(width * height)
                        bitmap.getPixels(rgb, 0, width, 0, 0, width, height)
                        for (i in rgb.indices) rgb[i] = rgb[i] and 0x00FFFFFF
                        encoder.addImage(rgb, width, options)
                    } finally {
                        bitmap.recycle()
                    }
                    val progress = ((index + 1) * 95 / frames.size).coerceIn(1, 95)
                    mainHandler.post { if (!cancelled.get()) onProgress(progress) }
                }
                encoder.finishEncoding()
            }
        } finally {
            retriever.release()
        }
        check(!cancelled.get()) { "GIF export cancelled" }
        check(temp.isFile && temp.length() > 0L) { "The GIF file is empty" }
        val output = publishGif(temp)
        if (cancelled.get()) {
            appContext.contentResolver.delete(output, null, null)
            error("GIF export cancelled")
        }
        return output
    }

    private fun publishGif(file: File): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "ScreenRecording_GIF_${System.currentTimeMillis()}.gif")
            put(MediaStore.Images.Media.MIME_TYPE, "image/gif")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Screen Recorder Studio/GIFs")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = appContext.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Unable to create GIF in Pictures")
        try {
            file.inputStream().use { input ->
                appContext.contentResolver.openOutputStream(uri, "w")?.use { output -> input.copyTo(output) }
                    ?: error("Unable to write the GIF file")
            }
            val complete = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            check(appContext.contentResolver.update(uri, complete, null, null) == 1) { "Unable to publish the GIF" }
            return uri
        } catch (error: Exception) {
            appContext.contentResolver.delete(uri, null, null)
            throw error
        }
    }
}
