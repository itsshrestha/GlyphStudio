package com.delip.glyphstudio.glyph

import android.content.Context
import android.os.BatteryManager
import com.delip.glyphstudio.GlyphStudioApp
import com.delip.glyphstudio.audio.dsp.HapticPatternGenerator
import com.delip.glyphstudio.service.LiveVisualizerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

data class QuickState(
    val torchOn: Boolean = false,
    val torchLevel: Float = 0.85f,
    val batteryPeekActive: Boolean = false,
    val diceRolling: Boolean = false,
    val lastDiceValue: Int = 0
)

/**
 * Shared singleton controller for instant Glyph hardware actions triggered
 * from Home Screen Widgets, Quick Settings, or the in-app Tools screen.
 */
class GlyphQuickController(private val context: Context) {
    private val appContext = context.applicationContext
    private val haptics = HapticPatternGenerator(appContext)
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var batteryJob: Job? = null
    private var diceJob: Job? = null

    private val _state = MutableStateFlow(QuickState())
    val state: StateFlow<QuickState> = _state.asStateFlow()

    private fun app() = GlyphStudioApp.instance
    private fun glyph() = app().glyph
    private fun cfg() = app().settings.current

    fun toggleTorch(onStateChanged: (() -> Unit)? = null): Boolean {
        val next = !_state.value.torchOn
        if (next && LiveVisualizerService.status.value.running) {
            LiveVisualizerService.stop(appContext)
        }
        batteryJob?.cancel()
        diceJob?.cancel()
        _state.value = _state.value.copy(torchOn = next, batteryPeekActive = false, diceRolling = false)
        glyph().connect()
        glyph().ensureSession()
        if (next) {
            applyTorch()
        } else {
            glyph().turnOff()
        }
        haptics.triggerTick()
        onStateChanged?.invoke()
        return next
    }

    fun setTorchLevel(level: Float) {
        val v = level.coerceIn(0.1f, 1f)
        _state.value = _state.value.copy(torchLevel = v)
        if (_state.value.torchOn) applyTorch()
    }

    fun setTorchOffSilent() {
        if (_state.value.torchOn) {
            _state.value = _state.value.copy(torchOn = false)
        }
    }

    private fun applyTorch() {
        val lvl = _state.value.torchLevel
        glyph().applyLevels(
            zones = FloatArray(6) { lvl },
            redLed = 0f,
            brightnessCap = 1f,
            useRedHardwareChannel = cfg().useRedHardwareChannel,
            force = true
        )
    }

    fun readBatteryPercent(): Int {
        val bm = appContext.getSystemService(BatteryManager::class.java)
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
    }

    fun triggerBatteryPeek(durationMs: Long = 3500L, onFinished: (() -> Unit)? = null) {
        val pct = readBatteryPercent()
        batteryJob?.cancel()
        _state.value = _state.value.copy(batteryPeekActive = true, torchOn = false)
        glyph().connect()
        glyph().ensureSession()
        batteryJob = scope.launch {
            val fill = (pct / 100f) * 6f
            val zones = FloatArray(6) { i ->
                val fromBottom = 5 - i
                (fill - fromBottom).coerceIn(0f, 1f)
            }
            val red = if (pct <= 15) 1f else 0f
            glyph().applyLevels(zones, red, cfg().brightnessCap, cfg().useRedHardwareChannel, force = true)
            delay(durationMs)
            glyph().turnOff()
            _state.value = _state.value.copy(batteryPeekActive = false)
            onFinished?.invoke()
        }
    }

    fun rollDice(onStep: ((Int) -> Unit)? = null, onFinished: ((Int) -> Unit)? = null) {
        if (_state.value.diceRolling) return
        diceJob?.cancel()
        batteryJob?.cancel()
        _state.value = _state.value.copy(diceRolling = true, torchOn = false, batteryPeekActive = false)
        glyph().connect()
        glyph().ensureSession()
        diceJob = scope.launch {
            repeat(7) { step ->
                val v = Random.nextInt(1, 7)
                showDiceValue(v)
                haptics.triggerTick()
                onStep?.invoke(v)
                delay(65L + step * 18L)
            }
            val finalVal = Random.nextInt(1, 7)
            showDiceValue(finalVal)
            haptics.triggerBeat(0.85f, 1f)
            _state.value = _state.value.copy(lastDiceValue = finalVal, diceRolling = false)
            onFinished?.invoke(finalVal)
        }
    }

    private fun showDiceValue(value: Int) {
        val zones = FloatArray(6) { i ->
            val fromBottom = 5 - i
            if (fromBottom < value) 1f else 0f
        }
        glyph().applyLevels(zones, 0f, cfg().brightnessCap, cfg().useRedHardwareChannel, force = true)
    }

    fun turnAllOff(onDone: (() -> Unit)? = null) {
        batteryJob?.cancel()
        diceJob?.cancel()
        if (LiveVisualizerService.status.value.running) {
            LiveVisualizerService.stop(appContext)
        }
        _state.value = _state.value.copy(torchOn = false, batteryPeekActive = false, diceRolling = false)
        glyph().turnOff()
        haptics.triggerTick()
        onDone?.invoke()
    }
}
