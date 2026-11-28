package com.screenrecorderstudio.app.media

import java.io.ByteArrayOutputStream

internal data class EncodedWebpFrame(val fourCc: String, val payload: ByteArray)

internal object AnimatedWebpContainer {
    private val supportedFrameChunks = setOf("VP8 ", "VP8L")

    /** Extract a compressed VP8/VP8L chunk from a single-frame RIFF WebP. */
    fun extractFrame(staticWebp: ByteArray): EncodedWebpFrame {
        require(staticWebp.size >= 20) { "Compressed WebP frame is too small." }
        require(staticWebp.readFourCc(0) == "RIFF" && staticWebp.readFourCc(8) == "WEBP") {
            "Android returned an invalid WebP frame."
        }
        val riffEndLong = staticWebp.readUInt32(4) + 8L
        require(riffEndLong in 12L..staticWebp.size.toLong()) {
            "The WebP RIFF length is invalid or truncated."
        }
        val riffEnd = riffEndLong.toInt()

        var offset = 12
        while (offset + 8 <= riffEnd) {
            val type = staticWebp.readFourCc(offset)
            val length = staticWebp.readUInt32(offset + 4)
            val start = offset + 8
            val end = start.toLong() + length
            require(end <= riffEnd.toLong()) { "Compressed WebP chunk is truncated." }
            if (type in supportedFrameChunks) {
                require(length > 0L) { "Compressed WebP frame data is empty." }
                return EncodedWebpFrame(type, staticWebp.copyOfRange(start, end.toInt()))
            }
            offset = end.toInt() + (length.toInt() and 1)
        }
        error("No VP8 image data was found in the compressed WebP frame.")
    }

    internal fun extendedHeader(width: Int, height: Int): ByteArray {
        require(width in 1..16_777_216 && height in 1..16_777_216) {
            "WebP dimensions are invalid."
        }
        return ByteArrayOutputStream(10).apply {
            write(byteArrayOf(0x02, 0x00, 0x00, 0x00)) // Animation feature flag.
            writeUInt24(width - 1)
            writeUInt24(height - 1)
        }.toByteArray()
    }

    internal fun animationControl(loopCount: Int): ByteArray {
        require(loopCount in 0..65_535) { "WebP loop count is invalid." }
        return ByteArrayOutputStream(6).apply {
            writeUInt32(0) // Background hint; encoded frames are opaque RGB.
            writeUInt16(loopCount)
        }.toByteArray()
    }

    internal fun frameChunkPayload(
        width: Int,
        height: Int,
        frameDurationMs: Int,
        frame: EncodedWebpFrame
    ): ByteArray {
        require(width in 1..16_777_216 && height in 1..16_777_216) {
            "WebP frame dimensions are invalid."
        }
        require(frameDurationMs in 1..16_777_215) { "WebP frame duration is invalid." }
        require(frame.fourCc in supportedFrameChunks) { "Unsupported WebP frame encoding." }
        require(frame.payload.isNotEmpty()) { "WebP frame data is empty." }

        val nestedFrame = ByteArrayOutputStream(frame.payload.size + 8).apply {
            writeFourCc(frame.fourCc)
            writeUInt32(frame.payload.size)
            write(frame.payload)
            if (frame.payload.size and 1 == 1) write(0)
        }.toByteArray()
        val frameHeader = ByteArrayOutputStream(16).apply {
            writeUInt24(0) // Frame X / 2
            writeUInt24(0) // Frame Y / 2
            writeUInt24(width - 1)
            writeUInt24(height - 1)
            writeUInt24(frameDurationMs)
            write(0x02) // Do not blend: each opaque frame replaces the full canvas.
        }.toByteArray()
        return frameHeader + nestedFrame
    }

    /** Byte-array encoder remains available for focused unit tests. */
    fun encode(
        width: Int,
        height: Int,
        frameDurationMs: Int,
        loopCount: Int,
        frames: List<EncodedWebpFrame>
    ): ByteArray {
        require(frames.isNotEmpty()) { "Animated WebP requires at least one frame." }
        val output = ByteArrayOutputStream()
        output.writeFourCc("RIFF")
        output.writeUInt32(0)
        output.writeFourCc("WEBP")
        output.writeChunk("VP8X", extendedHeader(width, height))
        output.writeChunk("ANIM", animationControl(loopCount))
        frames.forEach { frame ->
            output.writeChunk("ANMF", frameChunkPayload(width, height, frameDurationMs, frame))
        }
        val bytes = output.toByteArray()
        val riffSize = bytes.size - 8
        for (i in 0 until 4) bytes[4 + i] = ((riffSize ushr (8 * i)) and 0xFF).toByte()
        return bytes
    }

    private fun ByteArray.readFourCc(offset: Int): String =
        String(this, offset, 4, Charsets.US_ASCII)

    private fun ByteArray.readUInt32(offset: Int): Long =
        (this[offset].toLong() and 0xFFL) or
            ((this[offset + 1].toLong() and 0xFFL) shl 8) or
            ((this[offset + 2].toLong() and 0xFFL) shl 16) or
            ((this[offset + 3].toLong() and 0xFFL) shl 24)

    private fun ByteArrayOutputStream.writeFourCc(value: String) {
        require(value.length == 4)
        write(value.toByteArray(Charsets.US_ASCII))
    }

    private fun ByteArrayOutputStream.writeUInt16(value: Int) {
        write(value and 0xFF)
        write((value ushr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeUInt24(value: Int) {
        require(value in 0..0xFFFFFF)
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
