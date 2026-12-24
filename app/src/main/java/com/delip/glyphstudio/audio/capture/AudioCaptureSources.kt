package com.delip.glyphstudio.audio.capture

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import kotlin.math.abs

interface PcmAudioSource {
    val sampleRate: Int
    fun start()
    fun readInto(dest: FloatArray): Int
    fun stop()
}

class MicAudioSource(
    override val sampleRate: Int = 48_000,
    private val chunkSize: Int = 1024
) : PcmAudioSource {
    private var recorder: AudioRecord? = null
    private val shortBuf = ShortArray(chunkSize)

    @SuppressLint("MissingPermission")
    override fun start() {
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(chunkSize * 4)

        recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuf * 2
        ).also { it.startRecording() }
    }

    override fun readInto(dest: FloatArray): Int {
        val rec = recorder ?: return -1
        val count = rec.read(shortBuf, 0, minOf(shortBuf.size, dest.size))
        if (count > 0) {
            for (i in 0 until count) dest[i] = shortBuf[i] / 32768f
        }
        return count
    }

    override fun stop() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
    }
}

class PlaybackAudioSource(
    private val mediaProjection: MediaProjection,
    override val sampleRate: Int = 48_000,
    private val chunkSize: Int = 1024
) : PcmAudioSource {
    private var recorder: AudioRecord? = null
    private val shortBuf = ShortArray(chunkSize)
    var silentFrameStreak: Int = 0
        private set

    @SuppressLint("MissingPermission")
    override fun start() {
        val captureConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()

        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()

        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(chunkSize * 4)

        recorder = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(minBuf * 2)
            .setAudioPlaybackCaptureConfig(captureConfig)
            .build()
            .also { it.startRecording() }
    }

    override fun readInto(dest: FloatArray): Int {
        val rec = recorder ?: return -1
        val count = rec.read(shortBuf, 0, minOf(shortBuf.size, dest.size))
        if (count > 0) {
            var peak = 0f
            for (i in 0 until count) {
                val v = shortBuf[i] / 32768f
                dest[i] = v
                val a = abs(v)
                if (a > peak) peak = a
            }
            if (peak < 0.0005f) silentFrameStreak++ else silentFrameStreak = 0
        }
        return count
    }

    override fun stop() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
    }
}
