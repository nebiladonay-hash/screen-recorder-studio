package com.screenrecorderstudio.app.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimatedWebpContainerTest {
    private fun littleEndian(value: Int, size: Int): ByteArray =
        ByteArray(size) { index -> ((value ushr (8 * index)) and 0xFF).toByte() }

    private fun fourCc(value: String) = value.toByteArray(Charsets.US_ASCII)

    private fun staticWebp(frameType: String, frameData: ByteArray): ByteArray {
        val chunk = fourCc(frameType) + littleEndian(frameData.size, 4) + frameData +
            if (frameData.size % 2 == 1) byteArrayOf(0) else byteArrayOf()
        val body = fourCc("WEBP") + chunk
        return fourCc("RIFF") + littleEndian(body.size, 4) + body
    }

    @Test
    fun extractsVp8PayloadFromStaticWebp() {
        val payload = byteArrayOf(1, 2, 3, 4, 5)
        val result = AnimatedWebpContainer.extractFrame(staticWebp("VP8 ", payload))
        assertEquals("VP8 ", result.fourCc)
        assertArrayEquals(payload, result.payload)
    }

    @Test
    fun extractsLosslessVp8lPayload() {
        val payload = byteArrayOf(9, 8, 7, 6)
        val result = AnimatedWebpContainer.extractFrame(staticWebp("VP8L", payload))
        assertEquals("VP8L", result.fourCc)
        assertArrayEquals(payload, result.payload)
    }

    @Test
    fun createsAnimatedRiffContainerWithAnimationFlagAndLoopCount() {
        val bytes = AnimatedWebpContainer.encode(
            width = 320,
            height = 180,
            frameDurationMs = 200,
            loopCount = 0,
            frames = listOf(
                EncodedWebpFrame("VP8 ", byteArrayOf(1, 2, 3)),
                EncodedWebpFrame("VP8 ", byteArrayOf(4, 5, 6, 7))
            )
        )
        assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals(bytes.size - 8, bytes.readInt32LE(4))
        assertEquals("WEBP", String(bytes, 8, 4, Charsets.US_ASCII))
        assertEquals("VP8X", String(bytes, 12, 4, Charsets.US_ASCII))
        assertEquals(10, bytes.readInt32LE(16))
        assertTrue((bytes[20].toInt() and 0x02) != 0)
        assertEquals("ANIM", String(bytes, 30, 4, Charsets.US_ASCII))
        assertEquals(0, bytes.readUInt16LE(42))
        assertEquals("ANMF", String(bytes, 44, 4, Charsets.US_ASCII))
        assertEquals(200, bytes.readUInt24LE(64))
        assertEquals(80, bytes.indexOfFourCc("ANMF", 52))
        assertEquals("ANMF", String(bytes, 80, 4, Charsets.US_ASCII))
    }

    @Test
    fun rejectsMissingFramesAndInvalidTiming() {
        val empty = runCatching {
            AnimatedWebpContainer.encode(320, 180, 200, 0, emptyList())
        }
        assertTrue(empty.isFailure)
        assertTrue(runCatching {
            AnimatedWebpContainer.encode(320, 180, 0, 0, listOf(EncodedWebpFrame("VP8 ", byteArrayOf(1))))
        }.isFailure)
    }

    @Test
    fun rejectsRiffLengthLargerThanAvailableBytes() {
        val bytes = staticWebp("VP8 " to byteArrayOf(1, 2, 3))
        bytes[4] = (bytes[4].toInt() + 10).toByte()
        assertTrue(runCatching { AnimatedWebpContainer.extractFrame(bytes) }.isFailure)
    }

    @Test
    fun rejectsUnrecognizedStaticWebpChunk() {
        assertTrue(runCatching {
            AnimatedWebpContainer.extractFrame(staticWebp("ALPH", byteArrayOf(1, 2, 3)))
        }.isFailure)
    }

    private fun ByteArray.readInt32LE(offset: Int): Int =
        (this[offset].toInt() and 0xFF) or
            ((this[offset + 1].toInt() and 0xFF) shl 8) or
            ((this[offset + 2].toInt() and 0xFF) shl 16) or
            ((this[offset + 3].toInt() and 0xFF) shl 24)

    private fun ByteArray.readUInt16LE(offset: Int): Int =
        (this[offset].toInt() and 0xFF) or ((this[offset + 1].toInt() and 0xFF) shl 8)

    private fun ByteArray.readUInt24LE(offset: Int): Int =
        (this[offset].toInt() and 0xFF) or
            ((this[offset + 1].toInt() and 0xFF) shl 8) or
            ((this[offset + 2].toInt() and 0xFF) shl 16)

    private fun ByteArray.indexOfFourCc(value: String, start: Int): Int {
        val pattern = fourCc(value)
        for (offset in start..(size - 4)) {
            if (this[offset] == pattern[0] && this[offset + 1] == pattern[1] &&
                this[offset + 2] == pattern[2] && this[offset + 3] == pattern[3]
            ) return offset
        }
        return -1
    }
    @Test
    fun writesFramesIncrementallyToAValidRiffFile() {
        val file = java.io.File.createTempFile("animated-webp-test", ".webp")
        try {
            AnimatedWebpFileWriter(file, 320, 180, 200, loopCount = 0).use { writer ->
                writer.writeFrame(EncodedWebpFrame("VP8 ", byteArrayOf(1, 2, 3)))
                writer.writeFrame(EncodedWebpFrame("VP8 ", byteArrayOf(4, 5, 6, 7)))
            }
            val bytes = file.readBytes()
            assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
            assertEquals(bytes.size - 8, bytes.readInt32LE(4))
            assertEquals("WEBP", String(bytes, 8, 4, Charsets.US_ASCII))
            assertEquals("ANIM", String(bytes, 30, 4, Charsets.US_ASCII))
            assertEquals("ANMF", String(bytes, 44, 4, Charsets.US_ASCII))
            assertEquals("ANMF", String(bytes, 80, 4, Charsets.US_ASCII))
        } finally {
            file.delete()
        }
    }


}
