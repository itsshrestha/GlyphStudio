package com.delip.glyphstudio.audio.dsp

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Zero-allocation Radix-2 Cooley-Tukey FFT with Hann windowing.
 * Optimized for real-time 60 FPS mobile audio analysis.
 */
class FftAnalyzer(val size: Int = 1024) {
    init {
        require(size > 0 && (size and (size - 1)) == 0) { "FFT size must be a power of 2" }
    }

    private val hann = FloatArray(size) { i ->
        (0.5 * (1.0 - cos(2.0 * PI * i / (size - 1)))).toFloat()
    }
    private val real = FloatArray(size)
    private val imag = FloatArray(size)
    private val magnitudes = FloatArray(size / 2)

    private val bitRev = IntArray(size).apply {
        val bits = Integer.numberOfTrailingZeros(size)
        for (i in 0 until size) {
            this[i] = Integer.reverse(i) ushr (32 - bits)
        }
    }

    fun computeMagnitudes(samples: FloatArray, offset: Int = 0): FloatArray {
        val available = (samples.size - offset).coerceAtLeast(0)
        for (i in 0 until size) {
            val s = if (i < available) samples[offset + i] else 0f
            val j = bitRev[i]
            real[j] = s * hann[i]
            imag[j] = 0f
        }

        var len = 2
        while (len <= size) {
            val half = len / 2
            val angle = -2.0 * PI / len
            val wStepR = cos(angle).toFloat()
            val wStepI = sin(angle).toFloat()

            var start = 0
            while (start < size) {
                var wR = 1f
                var wI = 0f
                for (k in 0 until half) {
                    val u = start + k
                    val v = u + half
                    val tR = wR * real[v] - wI * imag[v]
                    val tI = wR * imag[v] + wI * real[v]
                    real[v] = real[u] - tR
                    imag[v] = imag[u] - tI
                    real[u] += tR
                    imag[u] += tI
                    val nextWR = wR * wStepR - wI * wStepI
                    wI = wR * wStepI + wI * wStepR
                    wR = nextWR
                }
                start += len
            }
            len = len shl 1
        }

        val scale = 2f / size
        for (k in 0 until size / 2) {
            magnitudes[k] = sqrt(real[k] * real[k] + imag[k] * imag[k]) * scale
        }
        return magnitudes
    }
}
