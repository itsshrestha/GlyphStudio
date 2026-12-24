package com.delip.glyphstudio.audio.dsp

import kotlin.math.max

/**
 * Spectral-flux beat/onset detector targeting bass + low-mid energy.
 */
class BeatDetector(
    private val historySize: Int = 24,
    private val minCooldownMs: Long = 140L
) {
    private var prevMags: FloatArray? = null
    private val fluxHistory = FloatArray(historySize)
    private var historyIdx = 0
    private var historyCount = 0
    private var lastBeatMs = -10_000L

    fun reset() {
        prevMags = null
        fluxHistory.fill(0f)
        historyIdx = 0
        historyCount = 0
        lastBeatMs = -10_000L
    }

    /**
     * Returns beat strength in [0f..1f] (> 0f means a beat onset fired on this frame).
     */
    fun detect(magnitudes: FloatArray, timeMs: Long, sensitivity: Float): Float {
        val bins = magnitudes.size.coerceAtMost(64) // Focus on kick, bass, snare body
        val prev = prevMags ?: FloatArray(bins).also { prevMags = it }

        var flux = 0f
        for (k in 1 until bins) {
            val diff = magnitudes[k] - prev[k]
            if (diff > 0f) flux += diff
            prev[k] = magnitudes[k]
        }

        val avg = if (historyCount == 0) 0f else {
            var s = 0f
            for (i in 0 until historyCount) s += fluxHistory[i]
            s / historyCount
        }

        fluxHistory[historyIdx] = flux
        historyIdx = (historyIdx + 1) % historySize
        if (historyCount < historySize) historyCount++

        val multiplier = 2.15f - sensitivity.coerceIn(0f, 1f) * 0.85f // 2.15 (strict) .. 1.30 (sensitive)
        val threshold = max(0.06f, avg * multiplier)

        if (flux > threshold && (timeMs - lastBeatMs) >= minCooldownMs) {
            lastBeatMs = timeMs
            return ((flux / threshold) - 1f).coerceIn(0.35f, 1f)
        }
        return 0f
    }
}
