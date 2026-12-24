package com.delip.glyphstudio.tools

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.BatteryManager
import com.delip.glyphstudio.GlyphStudioApp
import com.delip.glyphstudio.audio.dsp.HapticPatternGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class ToolkitState(
    val torchOn: Boolean = false,
    val torchLevel: Float = 0.85f,
    val batteryLevel: Int = 0,
    val batteryPeekActive: Boolean = false,
    val timerSeconds: Int = 60,
    val timerRemainingMs: Long = 0L,
    val timerRunning: Boolean = false,
    val flipToStartTimer: Boolean = false,
    val compassActive: Boolean = false,
    val headingDegrees: Float = 0f,
    val lastDiceValue: Int = 0,
    val diceRolling: Boolean = false,
    val shakeDiceEnabled: Boolean = false,
    val activePianoKey: Int = -1
)

class ToolkitController(context: Context) : SensorEventListener {
    private val appContext = context.applicationContext
    private val sensorManager = appContext.getSystemService(SensorManager::class.java)
    private val haptics = HapticPatternGenerator(appContext)
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private var timerJob: Job? = null
    private var batteryJob: Job? = null
    private var diceJob: Job? = null
    private var compassRegistered = false
    private var flipRegistered = false
    private var isNear = false
    private var isFaceDown = false
    private var lastShakeMs = 0L

    private val _state = MutableStateFlow(ToolkitState(batteryLevel = readBattery()))
    val state: StateFlow<ToolkitState> = _state.asStateFlow()

    private val pianoFreqs = floatArrayOf(523.25f, 440.00f, 392.00f, 349.23f, 329.63f, 261.63f) // C5..C4 top->bottom

    private fun glyph() = GlyphStudioApp.instance.glyph
    private fun quick() = GlyphStudioApp.instance.quick
    private fun cfg() = GlyphStudioApp.instance.settings.current

    fun syncQuickState() {
        val q = quick().state.value
        _state.value = _state.value.copy(
            torchOn = q.torchOn,
            torchLevel = q.torchLevel,
            batteryPeekActive = q.batteryPeekActive,
            diceRolling = q.diceRolling,
            lastDiceValue = if (q.lastDiceValue > 0) q.lastDiceValue else _state.value.lastDiceValue
        )
    }

    fun toggleTorch() {
        val next = quick().toggleTorch {
            syncQuickState()
            com.delip.glyphstudio.integration.GlyphWidgetUpdater.updateAll(appContext)
        }
        _state.value = _state.value.copy(torchOn = next)
    }

    fun setTorchLevel(level: Float) {
        val v = level.coerceIn(0.1f, 1f)
        quick().setTorchLevel(v)
        _state.value = _state.value.copy(torchLevel = v)
    }

    fun triggerBatteryPeek() {
        val pct = quick().readBatteryPercent()
        _state.value = _state.value.copy(batteryLevel = pct, batteryPeekActive = true, torchOn = false)
        quick().triggerBatteryPeek(3500L) {
            syncQuickState()
            com.delip.glyphstudio.integration.GlyphWidgetUpdater.updateAll(appContext)
        }
        com.delip.glyphstudio.integration.GlyphWidgetUpdater.updateAll(appContext)
    }

    fun setTimerSeconds(seconds: Int) {
        _state.value = _state.value.copy(timerSeconds = seconds.coerceIn(5, 3600))
    }

    fun toggleTimer() {
        if (_state.value.timerRunning) stopTimer() else startTimer()
    }

    fun toggleFlipToTimer(enabled: Boolean) {
        _state.value = _state.value.copy(flipToStartTimer = enabled)
        updateMotionSensors()
    }

    fun startTimer() {
        stopTimer()
        val totalMs = _state.value.timerSeconds * 1000L
        _state.value = _state.value.copy(timerRunning = true, timerRemainingMs = totalMs, torchOn = false)
        timerJob = scope.launch {
            var remaining = totalMs
            while (remaining > 0L) {
                val frac = remaining.toFloat() / totalMs.toFloat()
                val fill = frac * 6f
                val zones = FloatArray(6) { i ->
                    val fromBottom = 5 - i
                    (fill - fromBottom).coerceIn(0f, 1f)
                }
                glyph().applyLevels(zones, 0f, cfg().brightnessCap, cfg().useRedHardwareChannel)
                _state.value = _state.value.copy(timerRemainingMs = remaining)
                delay(120L)
                remaining -= 120L
            }
            // Done pulse + haptic alert
            _state.value = _state.value.copy(timerRunning = false, timerRemainingMs = 0L)
            haptics.triggerTimerDone()
            repeat(3) {
                glyph().applyLevels(FloatArray(6) { 1f }, 1f, cfg().brightnessCap, cfg().useRedHardwareChannel, force = true)
                delay(180L)
                glyph().turnOff()
                delay(140L)
            }
        }
    }

    fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
        if (_state.value.timerRunning) {
            _state.value = _state.value.copy(timerRunning = false, timerRemainingMs = 0L)
            glyph().turnOff()
        }
    }

    fun toggleCompass() {
        val next = !_state.value.compassActive
        _state.value = _state.value.copy(compassActive = next, torchOn = false)
        if (next && !compassRegistered) {
            sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
                compassRegistered = true
            }
        } else if (!next && compassRegistered) {
            sensorManager.unregisterListener(this, sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR))
            compassRegistered = false
            glyph().turnOff()
        }
    }

    fun toggleShakeDice(enabled: Boolean) {
        _state.value = _state.value.copy(shakeDiceEnabled = enabled)
        updateMotionSensors()
    }

    fun rollDice() {
        if (quick().state.value.diceRolling) return
        _state.value = _state.value.copy(diceRolling = true, torchOn = false)
        quick().rollDice(
            onFinished = { finalVal ->
                _state.value = _state.value.copy(lastDiceValue = finalVal, diceRolling = false)
                com.delip.glyphstudio.integration.GlyphWidgetUpdater.updateAll(appContext)
            }
        )
        com.delip.glyphstudio.integration.GlyphWidgetUpdater.updateAll(appContext)
    }

    fun playPianoKey(keyIndex: Int) {
        val idx = keyIndex.coerceIn(0, 5)
        _state.value = _state.value.copy(activePianoKey = idx, torchOn = false)
        val zones = FloatArray(6) { if (it == idx) 1f else 0f }
        glyph().applyLevels(zones, 0f, cfg().brightnessCap, cfg().useRedHardwareChannel, force = true)
        haptics.triggerTick()

        scope.launch(Dispatchers.IO) {
            playTone(pianoFreqs[idx], 260)
        }
        scope.launch {
            delay(260L)
            if (_state.value.activePianoKey == idx) {
                _state.value = _state.value.copy(activePianoKey = -1)
                glyph().turnOff()
            }
        }
    }

    private fun playTone(freqHz: Float, durationMs: Int) {
        val sampleRate = 48_000
        val count = (sampleRate * (durationMs / 1000.0)).toInt()
        val samples = ShortArray(count)
        for (i in 0 until count) {
            val env = when {
                i < 240 -> i / 240f
                i > count - 1200 -> (count - i) / 1200f
                else -> 1f
            }
            val s = sin(2.0 * PI * freqHz * i / sampleRate).toFloat() * env * 0.45f
            samples[i] = (s * 32767f).toInt().toShort()
        }
        runCatching {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(samples.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(samples, 0, samples.size)
            track.play()
            Thread.sleep(durationMs.toLong() + 40L)
            track.release()
        }
    }

    private fun updateMotionSensors() {
        val needMotion = _state.value.flipToStartTimer || _state.value.shakeDiceEnabled
        if (needMotion && !flipRegistered) {
            sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
            }
            sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
            }
            flipRegistered = true
        } else if (!needMotion && flipRegistered) {
            sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                sensorManager.unregisterListener(this, it)
            }
            sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let {
                sensorManager.unregisterListener(this, it)
            }
            flipRegistered = false
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                if (!_state.value.compassActive) return
                val rot = FloatArray(9)
                val orient = FloatArray(3)
                SensorManager.getRotationMatrixFromVector(rot, event.values)
                SensorManager.getOrientation(rot, orient)
                val deg = ((Math.toDegrees(orient[0].toDouble()) + 360.0) % 360.0).toFloat()
                _state.value = _state.value.copy(headingDegrees = deg)

                // Map alignment with North (0 deg) cleanly onto the 6 Glyph Bar zones
                val signed = if (deg > 180f) deg - 360f else deg // -180..180
                val norm = (1f - (abs(signed) / 180f)).coerceIn(0f, 1f)
                val idx = ((signed + 180f) / 360f * 5f).coerceIn(0f, 5f)
                val zones = FloatArray(6) { i ->
                    val proximity = (1f - abs(i - idx) * 0.65f).coerceIn(0f, 1f)
                    (proximity * (0.25f + 0.75f * norm)).coerceIn(0f, 1f)
                }
                val red = if (abs(signed) < 12f) 1f else 0f
                glyph().applyLevels(zones, red, cfg().brightnessCap, cfg().useRedHardwareChannel)
            }

            Sensor.TYPE_PROXIMITY -> {
                isNear = event.values[0] < (event.sensor.maximumRange * 0.5f)
                maybeStartFlipTimer()
            }

            Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                isFaceDown = z < -7.5f
                maybeStartFlipTimer()

                if (_state.value.shakeDiceEnabled) {
                    val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
                    val now = System.currentTimeMillis()
                    if (g > 2.35f && now - lastShakeMs > 900L) {
                        lastShakeMs = now
                        rollDice()
                    }
                }
            }
        }
    }

    private fun maybeStartFlipTimer() {
        if (_state.value.flipToStartTimer && isFaceDown && isNear && !_state.value.timerRunning) {
            startTimer()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun readBattery(): Int {
        val bm = appContext.getSystemService(BatteryManager::class.java)
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
    }

    fun release() {
        sensorManager.unregisterListener(this)
        compassRegistered = false
        flipRegistered = false
        timerJob?.cancel()
        batteryJob?.cancel()
        diceJob?.cancel()
    }
}
