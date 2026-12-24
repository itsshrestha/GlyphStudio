package com.delip.glyphstudio.audio.dsp

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

data class WaveSnapshot(
    val ecg: FloatArray = FloatArray(120),
    val beatMask: BooleanArray = BooleanArray(120),
    val scope: FloatArray = FloatArray(128),
    val bands: List<Float> = List(6) { 0f },
    val redLed: Float = 0f,
    val rms: Float = 0f,
    val peak: Float = 0f,
    val bpm: Int = 0,
    val beatActive: Boolean = false,
    val isLive: Boolean = false
)

/**
 * Shared real-time telemetry buffer powering the ECG Heartbeat Wave Visualizer screen
 * and the 4×2 Heartbeat Wave Home Screen Widget.
 *
 * Every detected beat injects a stylized P-Q-R-S-T cardiac spike scaled by beat strength
 * while non-beat frames ride subtle live audio RMS fluctuations.
 */
object WaveTelemetryBus {
    const val ECG_LEN = 120
    const val SCOPE_LEN = 128

    private val ecgRing = FloatArray(ECG_LEN)
    private val beatRing = BooleanArray(ECG_LEN)
    private val scopeBuf = FloatArray(SCOPE_LEN)
    private val beatTimes = ArrayDeque<Long>(16)

    // Pending cardiac spike queue (Q, R+, R++, S-, settle, T+)
    private val pendingSpikes = ArrayDeque<Pair<Float, Boolean>>(12)
    private var smoothedBpm = 0f
    private var peakHold = 0f
    private var lastBeatTime = 0L

    private val _snapshot = MutableStateFlow(WaveSnapshot())
    val snapshot: StateFlow<WaveSnapshot> = _snapshot.asStateFlow()

    @Synchronized
    fun reset() {
        ecgRing.fill(0f)
        beatRing.fill(false)
        scopeBuf.fill(0f)
        beatTimes.clear()
        pendingSpikes.clear()
        smoothedBpm = 0f
        peakHold = 0f
        lastBeatTime = 0L
        _snapshot.value = WaveSnapshot()
    }

    @Synchronized
    fun pushFrame(
        pcm: FloatArray,
        frame: VisualFrame,
        timeMs: Long,
        isLive: Boolean = true
    ) {
        // Shift ring left by 1 sample
        System.arraycopy(ecgRing, 1, ecgRing, 0, ECG_LEN - 1)
        System.arraycopy(beatRing, 1, beatRing, 0, ECG_LEN - 1)

        val isBeat = frame.beatStrength > 0f
        if (isBeat) {
            val s = frame.beatStrength.coerceIn(0.45f, 1.0f)
            // Enqueue stylized ECG QRS complex + subtle T wave
            pendingSpikes.clear()
            pendingSpikes.addLast((-0.18f * s) to true)   // Q dip
            pendingSpikes.addLast((0.98f * s) to true)    // R tall peak
            pendingSpikes.addLast((0.46f * s) to true)    // R fall
            pendingSpikes.addLast((-0.38f * s) to true)   // S trough
            pendingSpikes.addLast((0.08f * s) to false)   // baseline recovery
            pendingSpikes.addLast((0.24f * s) to false)   // T wave bump
            pendingSpikes.addLast((0.12f * s) to false)   // T wave tail

            if (lastBeatTime > 0L) {
                val interval = timeMs - lastBeatTime
                if (interval in 280L..1500L) {
                    beatTimes.addLast(interval)
                    if (beatTimes.size > 10) beatTimes.removeFirst()
                    val avgMs = beatTimes.average().toFloat()
                    val instBpm = (60_000f / avgMs).coerceIn(45f, 200f)
                    smoothedBpm = if (smoothedBpm == 0f) instBpm else smoothedBpm * 0.72f + instBpm * 0.28f
                }
            }
            lastBeatTime = timeMs
        }

        val nextSample: Float
        val markBeat: Boolean
        if (pendingSpikes.isNotEmpty()) {
            val (v, b) = pendingSpikes.removeFirst()
            nextSample = v.coerceIn(-0.6f, 1.0f)
            markBeat = b
        } else {
            val ripple = ((frame.zones.getOrNull(5) ?: 0f) - (frame.zones.getOrNull(0) ?: 0f)) * 0.16f
            nextSample = (ripple + frame.rmsEnergy * 0.09f).coerceIn(-0.35f, 0.35f)
            markBeat = false
        }

        ecgRing[ECG_LEN - 1] = nextSample
        beatRing[ECG_LEN - 1] = markBeat

        // Downsample live PCM into oscilloscope snapshot
        val step = (pcm.size.toFloat() / SCOPE_LEN).coerceAtLeast(1f)
        var framePeak = 0f
        for (i in 0 until SCOPE_LEN) {
            val idx = (i * step).toInt().coerceIn(0, (pcm.size - 1).coerceAtLeast(0))
            val v = if (pcm.isEmpty()) 0f else pcm[idx].coerceIn(-1f, 1f)
            scopeBuf[i] = v
            val a = abs(v)
            if (a > framePeak) framePeak = a
        }
        peakHold = maxOf(framePeak, peakHold * 0.94f)

        val bpmValue = if (timeMs - lastBeatTime > 4500L) 0 else smoothedBpm.toInt()
        _snapshot.value = WaveSnapshot(
            ecg = ecgRing.copyOf(),
            beatMask = beatRing.copyOf(),
            scope = scopeBuf.copyOf(),
            bands = frame.zones.toList(),
            redLed = frame.redLed,
            rms = frame.rmsEnergy,
            peak = peakHold,
            bpm = bpmValue,
            beatActive = (timeMs - lastBeatTime) < 160L,
            isLive = isLive
        )
    }

    /**
     * Generates a synthetic demo heartbeat frame when idle/testing inside the Visualizer tab.
     */
    @Synchronized
    fun pushDemoTick(timeMs: Long, phaseBeat: Boolean) {
        val fakeZones = if (phaseBeat) {
            floatArrayOf(0.55f, 0.70f, 0.85f, 0.90f, 0.95f, 1.0f)
        } else {
            val cur = _snapshot.value.bands
            FloatArray(6) { i -> ((cur.getOrNull(i) ?: 0f) * 0.82f).coerceIn(0f, 1f) }
        }
        val fakePcm = FloatArray(256) { i ->
            val amp = if (phaseBeat) 0.75f else 0.12f
            (kotlin.math.sin(i * 0.25 + timeMs * 0.02) * amp).toFloat()
        }
        pushFrame(
            pcm = fakePcm,
            frame = VisualFrame(
                zones = fakeZones,
                redLed = if (phaseBeat) 1f else 0.1f,
                beatStrength = if (phaseBeat) 0.92f else 0f,
                rmsEnergy = if (phaseBeat) 0.8f else 0.18f
            ),
            timeMs = timeMs,
            isLive = false
        )
    }
}
