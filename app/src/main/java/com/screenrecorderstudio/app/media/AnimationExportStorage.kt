package com.screenrecorderstudio.app.media

import android.content.Context
import android.os.Environment
import android.os.StatFs

/** Rejects animation exports before decoding when either temporary or destination storage is low. */
internal object AnimationExportStorage {
    fun requireSpace(context: Context, width: Int, height: Int, frameCount: Int, formatName: String) {
        val estimate = GifExportPolicy.estimatedWorkingBytes(width, height, frameCount)
        val temporaryAvailable = StatFs(context.cacheDir.absolutePath).availableBytes
        val destinationAvailable = StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes
        check(ExportStoragePolicy.hasSpaceOnBothVolumes(temporaryAvailable, destinationAvailable, estimate)) {
            "Not enough free storage for $formatName export. Free space on the device and try again."
        }
    }
}
