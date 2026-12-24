package com.delip.glyphstudio.audio.dsp

import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Maps an FFT magnitude spectrum into 6 log-spaced frequency bands matching
 * Nothing Phone (4a)'s vertical Glyph Bar (index 0 = A1 top/treble, index 5 = A6 bottom/sub-bass).
 */
class BandMapper(
    private val fftSize: Int = 1024,
    private val sampleRate: Int = 48_000
) {
    // Low -> High frequency edges in Hz
    private val bandEdgesHz = floatArrayOf(20f, 80f, 200f, 500f, 1_500f, 4_500f, 16_000f)

    private val bandPeaks = FloatArray(6) { 0.08f }
    private val smoothed = FloatArray(6)
    private val rawOut = FloatArray(6)

    // Precompute bin ranges (order: 0=A1 treble .. 5=A6 sub-bass)
    private val binStart = IntArray(6)
    private val binEnd = IntArray(6)

    init {
        val nyquistBins = fftSize / 2
        val binHz = sampleRate.toFloat() / fftSize
        for (lowToHigh in 0 until 6) {
            val idx = 5 - lowToHigh
            val lo = (bandEdgesHz[lowToHigh] / binHz).toInt().coerceIn(1, nyquistBins - 1)
            val hi = (bandEdgesHz[lowToHigh + 1] / binHz).toInt().coerceIn(lo + 1, nyquistBins)
            binStart[idx] = lo
            binEnd[idx] = hi
        }
    }

    fun reset() {
        bandPeaks.fill(0.08f)
        smoothed.fill(0f)
    }

    fun map(
        magnitudes: FloatArray,
        sensitivity: Float,
        smoothness: Float,
        gamma: Float = 1.85f
    ): FloatArray {
        val gain = 0.45f + sensitivity.coerceIn(0f, 1f) * 1.45f
        val decay = 0.992f // AGC peak decay per ~16.6ms tick
        val attackAlpha = (0.85f - smoothness.coerceIn(0f, 0.95f) * 0.45f).coerceIn(0.25f, 0.9f)
        val releaseAlpha = (0.45f - smoothness.coerceIn(0f, 0.95f) * 0.34f).coerceIn(0.06f, 0.5f)
        val noiseGate = 0.004f / gain

        for (b in 0 until 6) {
            var sumSq = 0f
            var peak = 0f
            val lo = binStart[b]
            val hi = binEnd[b].coerceAtMost(magnitudes.size)
            val count = (hi - lo).coerceAtLeast(1)
            for (k in lo until hi) {
                val m = magnitudes[k]
                sumSq += m * m
                if (m > peak) peak = m
            }
            val energy = (sqrt(sumSq / count) * 0.7f + peak * 0.3f)
            val gated = if (energy < noiseGate) 0f else energy

            // Per-band AGC floor keeps quiet tracks lively without crushing loud drops
            bandPeaks[b] = max(gated, max(0.03f, bandPeaks[b] * decay))
            val normalized = ((gated / bandPeaks[b]) * gain).coerceIn(0f, 1f)
            val curved = normalized.pow(gamma)

            val alpha = if (curved > smoothed[b]) attackAlpha else releaseAlpha
            smoothed[b] = smoothed[b] + alpha * (curved - smoothed[b])
            rawOut[b] = if (smoothed[b] < 0.02f) 0f else smoothed[b].coerceIn(0f, 1f)
        }
        return rawOut
    }
}
