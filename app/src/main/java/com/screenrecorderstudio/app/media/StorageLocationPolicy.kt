package com.screenrecorderstudio.app.media

internal object StorageLocationPolicy {
    const val MOVIES = "movies"
    const val DCIM = "dcim"

    fun normalize(value: String): String =
        if (value.equals(DCIM, ignoreCase = true)) DCIM else MOVIES

    fun relativePath(value: String): String {
        val root = if (normalize(value) == DCIM) "DCIM" else "Movies"
        return "$root/Screen Recorder Studio"
    }

    fun queryPath(value: String): String = relativePath(value) + "/"
}
