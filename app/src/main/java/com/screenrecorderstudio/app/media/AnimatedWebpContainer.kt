package com.screenrecorderstudio.app.media

import java.io.ByteArrayOutputStream

internal data class EncodedWebpFrame(val fourCc: String, val payload: ByteArray)

internal object AnimatedWebpContainer {
    private val SUPPORTED_FRAME_CHUNKS = setOf("VP8 ", "VP8L")

    /**
     * Extracts the compressed image chunk from a single-frame RIFF WebP produced by
     * Android Bitmap.compress(). Alpha chunks are rejected: the export pipeline
     * flattens source frames to RGB_565 before compression.
     */
    fun extractFrame(staticWebp: ByteArray): EncodedWebpFrame {
        require(staticWebp.size >= 20) { "Compressed WebP frame is too small" }
        require(staticWebp.readFourCc(0) == "RIFF" && staticWebp.readFourCc(8) == "WEBP") {
            "Android returned an invalid WebP frame"
        }
        val riffEnd = minOf(staticWebp.size, staticWebp.readUInt32(4).toLong().plus(8).toInt())
        var offset = 12
        while (offset + 8 <= riffEnd) {
            val type = staticWebp.readFourCc(offset)
            val length = staticWebp.readUInt32(offset + 4).toLong()
            val start = offset + 8
            val end = start.toLong() + length
            require(end <= riffEnd && end <= staticWebp.size) { "Compressed WebP chunk is truncated" }
            if (type in SUPPORTED_FRAME_CHUNKS) {
                return EncodedWebpFrame(type, staticWebp.copyOfRange(start, end.toInt()))
            }
            offset = end.toInt() + (length.toInt() and 1)
        }
        error("No VP8 image data was found in the compressed WebP frame")
    }

    fun encode(
        width: Int,
        height: Int,
        frameDurationMs: Int,
        loopCount: Int,
        frames: List<EncodedWebpFrame>
    ): ByteArray {
        require(width in 1..16_777_216 && height in 1..16_777_216) { "WebP dimensions are invalid" }
        require(frameDurationMs in 1..16_777_215) { "WebP frame duration is invalid" }
        require(loopCount in 0..65_535) { "WebP loop count is invalid" }
        require(frames.isNotEmpty()) { "Animated WebP requires at least one frame" }

        val output = ByteArrayOutputStream()
        output.writeFourCc("RIFF")
        output.writeUInt32(0) // Patched with the final RIFF size below.
        output.writeFourCc("WEBP")

        val extendedHeader = ByteArrayOutputStream(10).apply {
            write(byteArrayOf(0x02, 0x00, 0x00, 0x00)) // Animation flag, reserved bits clear.
            writeUInt24(width - 1)
            writeUInt24(height - 1)
        }.toByteArray()
        output.writeChunk("VP8X", extendedHeader)

        val animationHeader = ByteArrayOutputStream(6).apply {
            writeUInt32(0x00000000) // Transparent animation background; video frames are opaque RGB.
            writeUInt16(loopCount)
        }.toByteArray()
        output.writeChunk("ANIM", animationHeader)

        frames.forEach { frame ->
            require(frame.fourCc in SUPPORTED_FRAME_CHUNKS) { "Unsupported WebP frame encoding" }
            val nestedFrame = ByteArrayOutputStream(frame.payload.size + 8).apply {
                writeFourCc(frame.fourCc)
                writeUInt32(frame.payload.size)
                write(frame.payload)
                if (frame.payload.size and 1 == 1) write(0)
            }.toByteArray()
            val frameHeader = ByteArrayOutputStream(16).apply {
                writeUInt24(0) // X / 2
                writeUInt24(0) // Y / 2
                writeUInt24(width - 1)
                writeUInt24(height - 1)
                writeUInt24(frameDurationMs)
                write(0) // No blending; do not dispose to background.
            }.toByteArray()
            val frameData = frameHeader + nestedFrame
            output.writeChunk("ANMF", frameData)
        }

        val bytes = output.toByteArray()
        val riffSize = bytes.size - 8
        for (i in 0 until 4) bytes[4 + i] = ((riffSize ushr (8 * i)) and 0xFF).toByte()
        return bytes
    }

    private fun ByteArray.readFourCc(offset: Int): String =
        String(this, offset, 4, Charsets.US_ASCII)

    private fun ByteArray.readUInt32(offset: Int): Int =
        (this[offset].toInt() and 0xFF) or
            ((this[offset + 1].toInt() and 0xFF) shl 8) or
            ((this[offset + 2].toInt() and 0xFF) shl 16) or
            ((this[offset + 3].toInt() and 0xFF) shl 24)

    private fun ByteArrayOutputStream.writeFourCc(value: String) {
        require(value.length == 4)
        write(value.toByteArray(Charsets.US_ASCII))
    }

    private fun ByteArrayOutputStream.writeUInt16(value: Int) {
        write(value and 0xFF)
        write((value ushr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeUInt24(value: Int) {
        write(value and 0xFF)
        write((value ushr 8) and 0xFF)
        write((value ushr 16) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeUInt32(value: Int) {
        write(value and 0xFF)
        write((value ushr 8) and 0xFF)
        write((value ushr 16) and 0xFF)
        write((value ushr 24) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeChunk(type: String, payload: ByteArray) {
        writeFourCc(type)
        writeUInt32(payload.size)
        write(payload)
        if (payload.size and 1 == 1) write(0)
    }
}
