package com.screenrecorderstudio.app.capture

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import java.io.File
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.BlockingQueue

internal object PcmAudioMixer {
    fun mix(microphone: ShortArray?, playback: ShortArray?, microphoneEnabled: Boolean, playbackEnabled: Boolean): ShortArray {
        val mic = microphone.takeIf { microphoneEnabled }
        val system = playback.takeIf { playbackEnabled }
        val size = maxOf(mic?.size ?: 0, system?.size ?: 0)
        if (size == 0) return ShortArray(0)
        val both = mic != null && system != null
        return ShortArray(size) { i ->
            val m = mic?.getOrNull(i)?.toInt() ?: 0
            val s = system?.getOrNull(i)?.toInt() ?: 0
            val combined = when {
                mic == null -> s
                system == null -> m
                m == 0 -> s
                s == 0 -> m
                else -> (m + s) / 2
            }
            combined.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }
}

/** Captures microphone and Android-permitted app playback into one AAC track. */
internal class AudioCapturePipeline(
    private val context: Context,
    private val projection: MediaProjection,
    private val captureMicrophone: Boolean,
    private val capturePlayback: Boolean,
    private val outputFile: File
) {
    private val sampleRate = 48_000
    private val chunkSamples = 1_024
    private val pcmFormat = AudioFormat.Builder()
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setSampleRate(sampleRate)
        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
        .build()
    private val minBufferBytes = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        .takeIf { it > 0 } ?: error("48 kHz PCM audio is not supported")
    private var microphoneRecord: AudioRecord? = null
    private var playbackRecord: AudioRecord? = null
    private var encoder: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var muxerStarted = false
    private var audioTrack = -1
    private val microphoneQueue: BlockingQueue<ShortArray>? = if (captureMicrophone) ArrayBlockingQueue(6) else null
    private val playbackQueue: BlockingQueue<ShortArray>? = if (capturePlayback) ArrayBlockingQueue(6) else null
    private val readerThreads = mutableListOf<Thread>()
    private var mixerThread: Thread? = null
    @Volatile private var running = false
    @Volatile private var paused = false
    @Volatile private var microphoneMuted = false
    @Volatile private var playbackMuted = false
    @Volatile private var failure: Throwable? = null
    private var samplesEncoded = 0L
    private var started = false

    fun start() {
        check(captureMicrophone || capturePlayback) { "Select at least one audio source" }
        try {
            if (captureMicrophone) {
                check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    "Microphone permission was revoked before audio capture started"
                }
                microphoneRecord = AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(pcmFormat)
                    .setBufferSizeInBytes(maxOf(minBufferBytes * 2, chunkSamples * 4))
                    .build()
                    .also { check(it.state == AudioRecord.STATE_INITIALIZED) { "Microphone audio could not be initialized" } }
            }
            if (capturePlayback) {
                val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                playbackRecord = AudioRecord.Builder()
                    .setAudioPlaybackCaptureConfig(config)
                    .setAudioFormat(pcmFormat)
                    .setBufferSizeInBytes(maxOf(minBufferBytes * 2, chunkSamples * 4))
                    .build()
                    .also { check(it.state == AudioRecord.STATE_INITIALIZED) { "App audio capture could not be initialized" } }
            }
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, chunkSamples * 2)
            }
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also {
                it.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                it.start()
            }
            outputFile.parentFile?.mkdirs()
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            microphoneRecord?.startRecording()
            playbackRecord?.startRecording()
            running = true
            started = true
            microphoneRecord?.let { readerThreads += makeReader("ScreenRecorder-MicReader", it, microphoneQueue!!) }
            playbackRecord?.let { readerThreads += makeReader("ScreenRecorder-SystemAudioReader", it, playbackQueue!!) }
            readerThreads.forEach { it.start() }
            mixerThread = Thread(::mixAndEncode, "ScreenRecorder-AudioMixer").also { it.start() }
        } catch (error: Throwable) {
            running = false
            releaseInputs()
            releaseEncoderAndMuxer()
            outputFile.delete()
            throw error
        }
    }

    fun setPaused(value: Boolean) {
        paused = value
        if (!value) {
            microphoneQueue?.clear()
            playbackQueue?.clear()
        }
    }

    fun setMicrophoneMuted(value: Boolean) {
        microphoneMuted = value
    }

    fun setPlaybackMuted(value: Boolean) {
        playbackMuted = value
    }

    fun stop() {
        if (!started) return
        running = false
        runCatching { microphoneRecord?.stop() }
        runCatching { playbackRecord?.stop() }
        readerThreads.forEach { it.interrupt() }
        mixerThread?.interrupt()
        mixerThread?.join(5_000L)
        readerThreads.forEach { it.join(1_000L) }
        releaseInputs()
        check(mixerThread?.isAlive != true) { "Audio encoder did not stop cleanly" }
        failure?.let { throw IllegalStateException("Audio capture failed", it) }
        check(outputFile.isFile && outputFile.length() > 0L) { "Captured audio track is empty" }
        started = false
    }

    private fun makeReader(name: String, record: AudioRecord, queue: BlockingQueue<ShortArray>) = Thread({
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
        try {
            while (running) {
                val data = ShortArray(chunkSamples)
                val count = record.read(data, 0, data.size, AudioRecord.READ_BLOCKING)
                when {
                    count > 0 -> {
                        val chunk = if (count == data.size) data else data.copyOf(count)
                        if (!queue.offer(chunk)) {
                            queue.poll()
                            queue.offer(chunk)
                        }
                    }
                    count == AudioRecord.ERROR_DEAD_OBJECT ||
                        count == AudioRecord.ERROR_INVALID_OPERATION ||
                        count == AudioRecord.ERROR_BAD_VALUE -> {
                        if (running) throw IllegalStateException("$name failed with audio error $count")
                        break
                    }
                }
            }
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (error: Throwable) {
            if (running) {
                failure = error
                running = false
                mixerThread?.interrupt()
            }
        }
    }, name)

    private fun mixAndEncode() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
        try {
            while (running) {
                val microphone = microphoneQueue?.take()
                val playback = playbackQueue?.take()
                if (!running) break
                if (paused) continue
                val pcm = PcmAudioMixer.mix(microphone, playback, captureMicrophone && !microphoneMuted, capturePlayback && !playbackMuted)
                if (pcm.isNotEmpty()) encode(pcm)
            }
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (error: Throwable) {
            failure = error
        } finally {
            runCatching { finishEncoder() }.onFailure { failure = failure ?: it }
            releaseEncoderAndMuxer()
        }
    }

    private fun encode(samples: ShortArray) {
        val active = encoder ?: error("AAC encoder is unavailable")
        val byteCount = samples.size * 2
        var inputIndex = active.dequeueInputBuffer(10_000)
        while (inputIndex < 0) {
            drainOutput(false)
            inputIndex = active.dequeueInputBuffer(10_000)
        }
        val input = active.getInputBuffer(inputIndex) ?: error("AAC input buffer is unavailable")
        input.clear()
        samples.forEach(input::putShort)
        val ptsUs = samplesEncoded * 1_000_000L / sampleRate
        active.queueInputBuffer(inputIndex, 0, byteCount, ptsUs, 0)
        samplesEncoded += samples.size
        drainOutput(false)
    }

    private fun finishEncoder() {
        val active = encoder ?: return
        var inputIndex = active.dequeueInputBuffer(10_000)
        var attempts = 0
        while (inputIndex < 0 && attempts++ < 50) {
            drainOutput(false)
            inputIndex = active.dequeueInputBuffer(10_000)
        }
        check(inputIndex >= 0) { "AAC encoder did not accept end-of-stream" }
        active.queueInputBuffer(inputIndex, 0, 0, samplesEncoded * 1_000_000L / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        drainOutput(true)
    }

    private fun drainOutput(waitForEndOfStream: Boolean) {
        val active = encoder ?: return
        val info = MediaCodec.BufferInfo()
        var attempts = 0
        while (true) {
            val index = active.dequeueOutputBuffer(info, if (waitForEndOfStream) 10_000 else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!waitForEndOfStream || attempts++ >= 100) {
                        if (waitForEndOfStream) error("AAC encoder did not finish")
                        return
                    }
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    check(!muxerStarted) { "AAC output format changed more than once" }
                    audioTrack = muxer!!.addTrack(active.outputFormat)
                    muxer!!.start()
                    muxerStarted = true
                }
                index >= 0 -> {
                    val output = active.getOutputBuffer(index)
                    if (output != null && info.size > 0 && muxerStarted &&
                        (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                    ) {
                        output.position(info.offset)
                        output.limit(info.offset + info.size)
                        muxer!!.writeSampleData(audioTrack, output, info)
                    }
                    val ended = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    active.releaseOutputBuffer(index, false)
                    if (ended) return
                }
            }
        }
    }

    private fun releaseInputs() {
        runCatching { microphoneRecord?.release() }
        microphoneRecord = null
        runCatching { playbackRecord?.release() }
        playbackRecord = null
    }

    private fun releaseEncoderAndMuxer() {
        runCatching { encoder?.stop() }
        runCatching { encoder?.release() }
        encoder = null
        if (muxerStarted) runCatching { muxer?.stop() }
        runCatching { muxer?.release() }
        muxer = null
        muxerStarted = false
    }
}
