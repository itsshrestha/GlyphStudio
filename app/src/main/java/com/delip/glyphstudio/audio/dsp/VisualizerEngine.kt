package com.delip.glyphstudio.audio.dsp

import com.delip.glyphstudio.data.VisualizerPreset
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

data class VisualFrame(
    val zones: FloatArray, // length 6: A1 (top) .. A6 (bottom)
    val redLed: Float,     // [0..1]
    val beatStrength: Float,
    val rmsEnergy: Float
)

/**
 * Pure-Kotlin DSP + Preset renderer shared by Live Mode AND offline Studio Ringtone Generation.
 */
class VisualizerEngine(
    val fftSize: Int = 1024,
    val sampleRate: Int = 48_000
) {
    private val fft = FftAnalyzer(fftSize)
    private val bandMapper = BandMapper(fftSize, sampleRate)
    private val beatDetector = BeatDetector()

    private var peakHoldIdx = 5
    private var peakHoldValue = 0f
    private var peakHoldAge = 0
    private var wavePos = -1f
    private var strobeLevel = 0f
    private var redLevel = 0f
    private var smoothEnergy = 0f

    fun reset() {
        bandMapper.reset()
        beatDetector.reset()
        peakHoldIdx = 5
        peakHoldValue = 0f
        peakHoldAge = 0
        wavePos = -1f
        strobeLevel = 0f
        redLevel = 0f
        smoothEnergy = 0f
    }

    fun processFrame(
        samples: FloatArray,
        offset: Int,
        timeMs: Long,
        preset: VisualizerPreset,
        sensitivity: Float,
        smoothness: Float,
        gamma: Float = 1.85f,
        invertBars: Boolean = false,
        redLedReactive: Boolean = true
    ): VisualFrame {
        // Compute RMS energy
        var sumSq = 0f
        val avail = (samples.size - offset).coerceIn(0, fftSize)
        for (i in 0 until avail) {
            val s = samples[offset + i]
            sumSq += s * s
        }
        val rms = if (avail == 0) 0f else sqrt(sumSq / avail)
        val normEnergy = (rms * (2.2f + sensitivity * 5.0f)).coerceIn(0f, 1f)
        val alphaE = if (normEnergy > smoothEnergy) 0.55f else 0.16f
        smoothEnergy += alphaE * (normEnergy - smoothEnergy)

        val mags = fft.computeMagnitudes(samples, offset)
        val bands = bandMapper.map(mags, sensitivity, smoothness, gamma)
        val beat = beatDetector.detect(mags, timeMs, sensitivity)

        val out = FloatArray(6)
        when (preset) {
            VisualizerPreset.EQ_BARS -> {
                for (i in 0 until 6) out[i] = bands[i]
            }

            VisualizerPreset.VU_METER -> {
                val fill = smoothEnergy * 6f
                for (i in 0 until 6) {
                    val bottomIdx = 5 - i
                    out[i] = (fill - bottomIdx).coerceIn(0f, 1f)
                }
                val topActive = (5 - (fill.toInt().coerceIn(0, 5)))
                if (fill > 0.25f && (topActive <= peakHoldIdx || peakHoldAge > 18)) {
                    peakHoldIdx = topActive
                    peakHoldValue = 1f
                    peakHoldAge = 0
                } else {
                    peakHoldAge++
                    peakHoldValue *= 0.90f
                }
                if (peakHoldValue > 0.15f) {
                    out[peakHoldIdx] = max(out[peakHoldIdx], peakHoldValue)
                }
            }

            VisualizerPreset.CENTER_OUT -> {
                val bass = (bands[5] + bands[4]) * 0.55f
                val mid = (bands[3] + bands[2]) * 0.55f
                val high = (bands[1] + bands[0]) * 0.55f
                val boost = if (beat > 0f) 0.35f * beat else 0f
                val c = (bass + boost).coerceIn(0f, 1f)
                val m = (mid + boost * 0.6f).coerceIn(0f, 1f)
                val o = (high + boost * 0.25f).coerceIn(0f, 1f)
                out[2] = c; out[3] = c
                out[1] = m; out[4] = m
                out[0] = o; out[5] = o
            }

            VisualizerPreset.BEAT_WAVE -> {
                if (beat > 0f) {
                    wavePos = 5.0f
                } else if (wavePos >= -1.5f) {
                    wavePos -= 0.42f
                }
                val ambient = smoothEnergy * 0.25f
                for (i in 0 until 6) {
                    val dist = abs(i - wavePos)
                    val pulse = if (wavePos >= -1.0f) exp(-(dist * dist) / 0.85f) else 0f
                    out[i] = max(ambient * (1f - i * 0.08f), pulse).coerceIn(0f, 1f)
                }
            }

            VisualizerPreset.STROBE_DROP -> {
                strobeLevel = if (beat > 0f) max(strobeLevel, 0.7f + 0.3f * beat) else strobeLevel * 0.78f
                val bassFloor = bands[5] * 0.35f
                val v = max(strobeLevel, bassFloor).coerceIn(0f, 1f)
                for (i in 0 until 6) out[i] = v
            }

            VisualizerPreset.DUAL_SPLIT -> {
                // Top half (A1..A3) = treble/high-mid, bottom half (A4..A6) = bass/kick
                out[0] = bands[0]
                out[1] = (bands[0] * 0.4f + bands[1] * 0.6f)
                out[2] = bands[2]
                out[3] = bands[3]
                out[4] = (bands[4] * 0.7f + bands[5] * 0.3f)
                out[5] = bands[5]
            }

            VisualizerPreset.AMBIENT_BREATHE -> {
                val base = smoothEnergy * 0.9f
                for (i in 0 until 6) {
                    val pos = 1f - abs(i - 2.5f) / 3.5f
                    out[i] = (base * (0.45f + 0.55f * pos)).coerceIn(0f, 1f)
                }
            }
        }

        if (invertBars) {
            for (i in 0 until 3) {
                val tmp = out[i]
                out[i] = out[5 - i]
                out[5 - i] = tmp
            }
        }

        if (redLedReactive) {
            if (beat > 0f) {
                redLevel = max(redLevel, beat)
            } else {
                redLevel = max(bands[5] * 0.45f, redLevel * 0.80f)
            }
        } else {
            redLevel = 0f
        }

        return VisualFrame(
            zones = out,
            redLed = redLevel.coerceIn(0f, 1f),
            beatStrength = beat,
            rmsEnergy = smoothEnergy
        )
    }
}
