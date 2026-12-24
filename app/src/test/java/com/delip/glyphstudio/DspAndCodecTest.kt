package com.delip.glyphstudio

import com.delip.glyphstudio.audio.dsp.BandMapper
import com.delip.glyphstudio.audio.dsp.BeatDetector
import com.delip.glyphstudio.audio.dsp.FftAnalyzer
import com.delip.glyphstudio.audio.dsp.HapticPatternGenerator
import com.delip.glyphstudio.audio.dsp.VisualizerEngine
import com.delip.glyphstudio.audio.dsp.WaveTelemetryBus
import com.delip.glyphstudio.audio.dsp.VisualFrame
import com.delip.glyphstudio.audio.export.GlyphCompositionCodec
import com.delip.glyphstudio.data.VisualizerPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class DspAndCodecTest {

    private fun sineWave(freqHz: Float, sampleRate: Int = 48_000, size: Int = 1024): FloatArray =
        FloatArray(size) { i -> (0.8 * sin(2.0 * PI * freqHz * i / sampleRate)).toFloat() }

    @Test
    fun fftMapsLowMidHighFrequenciesToExpectedZones() {
        val fft = FftAnalyzer(1024)

        val lowMapper = BandMapper(1024, 48_000)
        val lowMags = fft.computeMagnitudes(sineWave(60f))
        val lowBands = repeatMap(lowMapper, lowMags)
        assertTrue("60 Hz should dominate bottom zone A6 (index 5)", lowBands[5] > lowBands[0])

        val midMapper = BandMapper(1024, 48_000)
        val midMags = fft.computeMagnitudes(sineWave(1_000f))
        val midBands = repeatMap(midMapper, midMags)
        assertTrue("1 kHz should light mid zone A3 (index 2)", midBands[2] > 0.3f && midBands[2] > lowBands[2])

        val highMapper = BandMapper(1024, 48_000)
        val highMags = fft.computeMagnitudes(sineWave(10_000f))
        val highBands = repeatMap(highMapper, highMags)
        assertTrue("10 kHz should dominate top zone A1 (index 0)", highBands[0] > highBands[5])
    }

    private fun repeatMap(mapper: BandMapper, mags: FloatArray): FloatArray {
        var out = FloatArray(6)
        repeat(10) { out = mapper.map(mags, sensitivity = 0.8f, smoothness = 0.2f) }
        return out
    }

    @Test
    fun beatDetectorFiresOnPeriodicKicks() {
        val fft = FftAnalyzer(1024)
        val detector = BeatDetector(minCooldownMs = 150L)
        val silence = FloatArray(1024)
        val kick = sineWave(65f)
        var beats = 0
        for (frame in 0 until 120) {
            val timeMs = (frame * 1000.0 / 60.0).toLong()
            val samples = if (frame % 30 < 2) kick else silence // 120 BPM @ 60fps
            val mags = fft.computeMagnitudes(samples)
            if (detector.detect(mags, timeMs, sensitivity = 0.8f) > 0f) beats++
        }
        assertTrue("Expected at least 3 beats in 2s @ 120 BPM, got $beats", beats >= 3)
    }

    @Test
    fun allVisualizerPresetsStayWithinUnitBounds() {
        val engine = VisualizerEngine(1024, 48_000)
        val audio = sineWave(180f, size = 2048)
        for (preset in VisualizerPreset.entries) {
            engine.reset()
            for (step in 0 until 8) {
                val frame = engine.processFrame(
                    samples = audio,
                    offset = 0,
                    timeMs = step * 17L,
                    preset = preset,
                    sensitivity = 0.9f,
                    smoothness = 0.4f
                )
                assertEquals(6, frame.zones.size)
                assertTrue(frame.zones.all { it in 0f..1f })
                assertTrue(frame.redLed in 0f..1f)
            }
        }
    }

    @Test
    fun hapticTimelineEnforcesMinSpacing() {
        val events = HapticPatternGenerator.buildTimeline(
            listOf(100L to 0.8f, 150L to 0.9f, 300L to 0.6f, 310L to 0.5f, 600L to 1.0f),
            minSpacingMs = 160L
        )
        assertEquals(listOf(100L, 300L, 600L), events.map { it.timeMs })
    }

    @Test
    fun glyphCompositionCodecRoundTripsAuthorAndCustom1() {
        val frames = List(60) { i ->
            IntArray(7) { c -> ((i * 55 + c * 400) % 4096) }
        }
        val b64 = GlyphCompositionCodec.encodeAuthorTag(frames, columns = 6)
        assertTrue("Base64 should be single line", !b64.contains('\n'))

        val decoded = GlyphCompositionCodec.decodeAuthorTag(b64)
        assertEquals(60, decoded.size)
        for (i in 0 until 60) {
            assertEquals(6, decoded[i].size)
            for (c in 0 until 6) {
                assertEquals(frames[i][c], decoded[i][c])
            }
        }

        val custom1 = GlyphCompositionCodec.encodeCustom1RedStream(frames)
        val decodedRed = GlyphCompositionCodec.decodeAuthorTag(custom1)
        assertEquals(60, decodedRed.size)
        assertEquals(frames[5][6], decodedRed[5][0])
    }

    @Test
    fun waveTelemetryBusProducesQrsSpikesAndBpm() {
        WaveTelemetryBus.reset()
        val pcm = sineWave(60f, size = 256)
        // Simulate 4 beats spaced 500ms apart (120 BPM)
        var t = 1_000L
        repeat(4) {
            WaveTelemetryBus.pushFrame(
                pcm = pcm,
                frame = VisualFrame(FloatArray(6) { 0.8f }, 1f, beatStrength = 0.9f, rmsEnergy = 0.7f),
                timeMs = t
            )
            repeat(5) {
                t += 100L
                WaveTelemetryBus.pushFrame(
                    pcm = pcm,
                    frame = VisualFrame(FloatArray(6) { 0.1f }, 0f, beatStrength = 0f, rmsEnergy = 0.1f),
                    timeMs = t
                )
            }
        }
        val snap = WaveTelemetryBus.snapshot.value
        assertTrue("Expected ECG beat spike markers", snap.beatMask.any { it })
        assertTrue("Expected positive R-wave peak", snap.ecg.maxOrNull()!! > 0.5f)
        assertTrue("Expected BPM near 120, got ${snap.bpm}", snap.bpm in 105..135)
    }
}
