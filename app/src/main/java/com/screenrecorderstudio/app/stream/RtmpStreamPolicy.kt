package com.screenrecorderstudio.app.stream

import java.net.URI

internal object RtmpStreamPolicy {
    const val AUDIO_NONE = "none"
    const val AUDIO_MICROPHONE = "microphone"
    const val AUDIO_INTERNAL = "internal"
    const val AUDIO_MIX = "mix"

    fun isValidServerUrl(value: String): Boolean {
        val text = value.trim().trimEnd('/')
        if (text.isEmpty() || text.any(Char::isWhitespace)) return false
        val uri = runCatching { URI(text) }.getOrNull() ?: return false
        return uri.scheme?.lowercase() in setOf("rtmp", "rtmps") &&
            !uri.host.isNullOrBlank() && uri.rawUserInfo == null &&
            uri.rawQuery == null && uri.rawFragment == null
    }

    fun composeEndpoint(serverUrl: String, streamKey: String): String? {
        val server = serverUrl.trim().trimEnd('/')
        val key = streamKey.trim()
        if (!isValidServerUrl(server) || key.isEmpty() || key.any(Char::isWhitespace) ||
            key.startsWith('/') || key.endsWith('/')
        ) return null
        val endpoint = "$server/$key"
        return endpoint.takeIf(::isValidEndpoint)
    }

    fun isValidEndpoint(value: String): Boolean {
        val text = value.trim()
        if (text.isEmpty() || text.any(Char::isWhitespace)) return false
        val uri = runCatching { URI(text) }.getOrNull() ?: return false
        return uri.scheme?.lowercase() in setOf("rtmp", "rtmps") &&
            !uri.host.isNullOrBlank() && !uri.rawPath.isNullOrBlank() && uri.rawPath != "/" &&
            uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null
    }

    fun requiresMicrophonePermission(audioMode: String) =
        audioMode in setOf(AUDIO_MICROPHONE, AUDIO_INTERNAL, AUDIO_MIX)

    fun requiresMicrophoneForegroundService(audioMode: String) =
        audioMode == AUDIO_MICROPHONE || audioMode == AUDIO_MIX
}

internal object StreamResolutionPolicy {
    const val MAX_LONG_EDGE = 1_280
    fun dimensions(screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
        require(screenWidth > 0 && screenHeight > 0)
        val scale = minOf(1.0, MAX_LONG_EDGE.toDouble() / maxOf(screenWidth, screenHeight))
        val width = (screenWidth * scale).toInt().coerceAtLeast(2)
        val height = (screenHeight * scale).toInt().coerceAtLeast(2)
        return (width / 2 * 2) to (height / 2 * 2)
    }
}
