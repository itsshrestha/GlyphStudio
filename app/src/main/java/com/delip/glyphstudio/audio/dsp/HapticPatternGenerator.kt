package com.delip.glyphstudio.audio.dsp

import android.content.Context
import android.os.Vibrator
import android.os.VibratorManager
import android.os.VibrationEffect
import com.delip.glyphstudio.data.HapticEvent
import com.delip.glyphstudio.data.VisualizerPreset
import kotlin.math.roundToInt

/**
 * Tailored for Nothing Phone (4a), where supportedPrimitives == []
 * and supportedEffects == [CLICK, DOUBLE_CLICK, TICK, THUD, POP, HEAVY_CLICK]
 * with full amplitude control (0..255).
 */
class HapticPatternGenerator(private val context: Context? = null) {
    private val vibrator: Vibrator? by lazy {
        context?.getSystemService(VibratorManager::class.java)?.defaultVibrator
    }

    fun triggerBeat(strength: Float, userScale: Float) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val scaled = (strength * userScale).coerceIn(0f, 1f)
        if (scaled < 0.15f) return

        val effect = when {
            scaled > 0.72f -> VibrationEffect.createOneShot(
                28L,
                (scaled * 255f).roundToInt().coerceIn(40, 255)
            )
            scaled > 0.42f -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            else -> VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        }
        runCatching { v.vibrate(effect) }
    }

    fun triggerTick() {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching { v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)) }
    }

    fun triggerTimerDone() {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val timings = longArrayOf(0, 120, 90, 120, 90, 240)
        val amps = intArrayOf(0, 220, 0, 220, 0, 255)
        runCatching { v.vibrate(VibrationEffect.createWaveform(timings, amps, -1)) }
    }

    companion object {
        /**
         * Converts beat events into compact timeline HapticEvents (JVM unit-testable).
         */
        fun buildTimeline(
            beatTimesMs: List<Pair<Long, Float>>,
            minSpacingMs: Long = 160L
        ): List<HapticEvent> {
            val out = mutableListOf<HapticEvent>()
            var last = -10_000L
            for ((t, s) in beatTimesMs) {
                if (s > 0f && t - last >= minSpacingMs) {
                    out += HapticEvent(t, s.coerceIn(0f, 1f))
                    last = t
                }
            }
            return out
        }

        fun generateFromPcm(
            pcm: FloatArray,
            sampleRate: Int,
            preset: VisualizerPreset,
            sensitivity: Float,
            smoothness: Float
        ): Pair<List<IntArray>, List<HapticEvent>> {
            val stepSamples = (sampleRate * (1000.0 / 60.0) / 1000.0).toInt().coerceAtLeast(1)
            val engine = VisualizerEngine(fftSize = 1024, sampleRate = sampleRate)
            val frames = mutableListOf<IntArray>()
            val rawBeats = mutableListOf<Pair<Long, Float>>()

            var pos = 0
            var frameIdx = 0
            while (pos < pcm.size) {
                val timeMs = (frameIdx * 1000.0 / 60.0).toLong()
                val frame = engine.processFrame(
                    samples = pcm,
                    offset = pos,
                    timeMs = timeMs,
                    preset = preset,
                    sensitivity = sensitivity,
                    smoothness = smoothness
                )
                frames += IntArray(7) { c ->
                    if (c < 6) (frame.zones[c] * 4095f).roundToInt().coerceIn(0, 4095)
                    else (frame.redLed * 4095f).roundToInt().coerceIn(0, 4095)
                }
                if (frame.beatStrength > 0f) {
                    rawBeats += timeMs to frame.beatStrength
                }
                pos += stepSamples
                frameIdx++
            }
            return frames to buildTimeline(rawBeats)
        }
    }
}
