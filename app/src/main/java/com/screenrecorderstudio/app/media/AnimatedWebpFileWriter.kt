package com.screenrecorderstudio.app.media

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

/** Writes RIFF chunks incrementally so the full animation is never retained in memory. */
internal class AnimatedWebpFileWriter(
    file: File,
    private val width: Int,
    private val height: Int,
    private val frameDurationMs: Int,
    loopCount: Int = 0
) : Closeable {
    private val output = RandomAccessFile(file, "rw")
    private var closed = false

    init {
        try {
            output.setLength(0)
            output.write("RIFF".toByteArray(StandardCharsets.US_ASCII))
            writeUInt32(0)
            output.write("WEBP".toByteArray(StandardCharsets.US_ASCII))
            writeChunk("VP8X", AnimatedWebpContainer.extendedHeader(width, height))
            writeChunk("ANIM", AnimatedWebpContainer.animationControl(loopCount))
        } catch (error: Throwable) {
            runCatching { output.close() }
            throw error
        }
    }

    fun writeFrame(frame: EncodedWebpFrame) {
        check(!closed) { "The animated WebP writer is closed." }
        writeChunk(
            "ANMF",
            AnimatedWebpContainer.frameChunkPayload(width, height, frameDurationMs, frame)
        )
    }

    override fun close() {
        if (closed) return
        try {
            val riffSize = output.length() - 8L
            check(riffSize in 0..0xFFFFFFFFL) { "Animated WebP output exceeded the RIFF size limit." }
            output.seek(4L)
            writeUInt32(riffSize.toInt())
            output.fd.sync()
        } finally {
            closed = true
            output.close()
        }
    }

    private fun writeChunk(fourCc: String, payload: ByteArray) {
        output.write(fourCc.toByteArray(StandardCharsets.US_ASCII))
        writeUInt32(payload.size)
        output.write(payload)
        if (payload.size and 1 == 1) output.write(0)
    }

    private fun writeUInt32(value: Int) {
        output.write(value and 0xFF)
        output.write((value ushr 8) and 0xFF)
        output.write((value ushr 16) and 0xFF)
        output.write((value ushr 24) and 0xFF)
    }
}
