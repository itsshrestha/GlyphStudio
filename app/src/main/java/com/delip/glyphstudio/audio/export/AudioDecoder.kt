package com.delip.glyphstudio.audio.export

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class DecodedAudio(
    val displayName: String,
    val sampleRate: Int,
    val durationMs: Long,
    val monoPcm: FloatArray,
    val waveformPeaks: FloatArray
)

object AudioDecoder {
    private const val MAX_DECODE_SECONDS = 180 // Cap at 3 min to keep RAM reasonable

    fun queryDisplayName(context: Context, uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "audio_track"
    }

    fun decodeToMonoPcm(context: Context, uri: Uri, targetPeakCount: Int = 240): DecodedAudio {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)

        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = f
                break
            }
        }
        require(trackIndex >= 0 && format != null) { "No audio track found in selected file." }

        extractor.selectTrack(trackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val maxSamples = srcRate * MAX_DECODE_SECONDS
        val pcmChunks = mutableListOf<FloatArray>()
        var totalSamples = 0
        var inputDone = false
        var outputDone = false
        val info = MediaCodec.BufferInfo()
        var actualRate = srcRate
        var actualChannels = channels

        try {
            while (!outputDone && totalSamples < maxSamples) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = codec.outputFormat
                        if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            actualRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            actualChannels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val totalShorts = shortBuf.remaining()
                            val frames = totalShorts / actualChannels
                            if (frames > 0) {
                                val mono = FloatArray(frames)
                                for (f in 0 until frames) {
                                    var sum = 0f
                                    for (ch in 0 until actualChannels) {
                                        sum += shortBuf.get() / 32768f
                                    }
                                    mono[f] = sum / actualChannels
                                }
                                pcmChunks += mono
                                totalSamples += frames
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { extractor.release() }
        }

        val finalLen = min(totalSamples, maxSamples)
        val merged = FloatArray(finalLen)
        var cursor = 0
        for (chunk in pcmChunks) {
            val copy = min(chunk.size, finalLen - cursor)
            if (copy <= 0) break
            System.arraycopy(chunk, 0, merged, cursor, copy)
            cursor += copy
        }

        val durationMs = ((finalLen.toDouble() / actualRate) * 1000.0).toLong()
        val peaks = computePeaks(merged, targetPeakCount)
        return DecodedAudio(
            displayName = queryDisplayName(context, uri),
            sampleRate = actualRate,
            durationMs = durationMs,
            monoPcm = merged,
            waveformPeaks = peaks
        )
    }

    fun computePeaks(pcm: FloatArray, bucketCount: Int): FloatArray {
        if (pcm.isEmpty() || bucketCount <= 0) return FloatArray(max(bucketCount, 1))
        val out = FloatArray(bucketCount)
        val bucketSize = pcm.size.toDouble() / bucketCount
        var globalMax = 0.001f
        for (b in 0 until bucketCount) {
            val lo = (b * bucketSize).toInt().coerceIn(0, pcm.size - 1)
            val hi = (((b + 1) * bucketSize).toInt()).coerceIn(lo + 1, pcm.size)
            var peak = 0f
            val step = max(1, (hi - lo) / 256)
            var i = lo
            while (i < hi) {
                val a = abs(pcm[i])
                if (a > peak) peak = a
                i += step
            }
            out[b] = peak
            if (peak > globalMax) globalMax = peak
        }
        for (b in out.indices) out[b] = (out[b] / globalMax).coerceIn(0f, 1f)
        return out
    }

    fun trimAndFade(
        pcm: FloatArray,
        sampleRate: Int,
        startMs: Long,
        endMs: Long,
        applyFade: Boolean
    ): FloatArray {
        val lo = ((startMs / 1000.0) * sampleRate).toInt().coerceIn(0, pcm.size)
        val hi = ((endMs / 1000.0) * sampleRate).toInt().coerceIn(lo, pcm.size)
        val slice = pcm.copyOfRange(lo, hi)
        if (applyFade && slice.size > 10) {
            val fadeSamples = min((sampleRate * 0.20).toInt(), slice.size / 4)
            for (i in 0 until fadeSamples) {
                val g = i.toFloat() / fadeSamples
                slice[i] *= g
                slice[slice.size - 1 - i] *= g
            }
        }
        return slice
    }

    fun writeWavMono16(file: File, pcm: FloatArray, sampleRate: Int) {
        val dataSize = pcm.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // AudioFormat PCM
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2) // Byte rate
            putShort(2) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        FileOutputStream(file).buffered().use { out ->
            out.write(header)
            val chunk = ByteBuffer.allocate(4096 * 2).order(ByteOrder.LITTLE_ENDIAN)
            var i = 0
            while (i < pcm.size) {
                chunk.clear()
                val n = min(4096, pcm.size - i)
                for (j in 0 until n) {
                    val s = (pcm[i + j].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                    chunk.putShort(s)
                }
                out.write(chunk.array(), 0, n * 2)
                i += n
            }
        }
    }
}
