package com.screenrecorderstudio.app.media

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONObject
import java.io.File

data class RecordingItem(
    val uri: Uri,
    val displayName: String,
    val durationMs: Long,
    val dateAddedSeconds: Long,
    val markerCount: Int,
    val sizeBytes: Long
) {
    val isVertical: Boolean get() = displayName.contains("_Vertical_")
}

object RecordingNamePolicy {
    fun toDisplayName(requestedName: String): String? {
        val baseName = requestedName
            .trim()
            .replace(Regex("""[\\/:*?"<>|]"""), " ")
            .replace(Regex("[\\p{Cntrl}]"), " ")
            .replace(Regex("\\s+"), " ")
            .replace(Regex("(?i)\\.mp4$"), "")
            .trim(' ', '.')
            .take(80)
            .trim(' ', '.')
        return baseName.takeIf { it.isNotBlank() }?.let { "$it.mp4" }
    }
}

class RecordingRepository(private val context: Context) {
    fun renameRecording(uri: Uri, requestedName: String): Boolean {
        val displayName = RecordingNamePolicy.toDisplayName(requestedName) ?: return false
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            }
            context.contentResolver.update(uri, values, null, null) > 0
        }.getOrDefault(false)
    }

    fun deleteRecording(uri: Uri): Boolean {
        val deleted = context.contentResolver.delete(uri, null, null) > 0
        val markerFile = File(context.filesDir, "markers/recording_${uri.lastPathSegment}.json")
        markerFile.delete()
        return deleted
    }

    private fun cleanupStalePendingRecordings() {
        val cutoff = System.currentTimeMillis() / 1000 - 24 * 60 * 60
        val selection = "${MediaStore.Video.Media.RELATIVE_PATH} IN (?, ?) AND ${MediaStore.Video.Media.IS_PENDING} = 1 AND ${MediaStore.Video.Media.DATE_ADDED} < ?"
        val args = arrayOf(
            StorageLocationPolicy.queryPath(StorageLocationPolicy.MOVIES),
            StorageLocationPolicy.queryPath(StorageLocationPolicy.DCIM),
            cutoff.toString()
        )
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Video.Media._ID),
            selection,
            args,
            null
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            while (cursor.moveToNext()) {
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cursor.getLong(idColumn))
                context.contentResolver.delete(uri, null, null)
            }
        }
    }

    private fun cleanupStaleTemporaryFiles() {
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        val prefixes = listOf("screen_recording_audio_", "screen_recording_muxed_", "vertical_export_")
        context.cacheDir.listFiles()
            ?.filter { file -> prefixes.any { prefix -> file.name.startsWith(prefix) } && file.lastModified() < cutoff }
            ?.forEach { it.delete() }
    }

    fun loadRecordings(): List<RecordingItem> {
        cleanupStalePendingRecordings()
        cleanupStaleTemporaryFiles()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.SIZE
        )
        val selection = "${MediaStore.Video.Media.RELATIVE_PATH} IN (?, ?) AND ${MediaStore.Video.Media.DISPLAY_NAME} LIKE ? AND ${MediaStore.Video.Media.DISPLAY_NAME} NOT LIKE ? AND ${MediaStore.Video.Media.IS_PENDING} = 0"
        val selectionArgs = arrayOf(
            StorageLocationPolicy.queryPath(StorageLocationPolicy.MOVIES),
            StorageLocationPolicy.queryPath(StorageLocationPolicy.DCIM),
            "ScreenRecording_%",
            "ScreenRecording_Vertical_%"
        )
        val result = mutableListOf<RecordingItem>()
        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idColumn)
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                val markerFile = File(context.filesDir, "markers/recording_${uri.lastPathSegment}.json")
                val markerCount = runCatching {
                    JSONObject(markerFile.readText()).getJSONArray("markers_ms").length()
                }.getOrDefault(0)
                result += RecordingItem(
                    uri = uri,
                    displayName = cursor.getString(nameColumn) ?: "Screen recording",
                    durationMs = cursor.getLong(durationColumn),
                    dateAddedSeconds = cursor.getLong(dateColumn),
                    markerCount = markerCount,
                    sizeBytes = cursor.getLong(sizeColumn)
                )
            }
        }
        return result.distinctBy { it.uri }
    }
}
