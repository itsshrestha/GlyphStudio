package com.delip.glyphstudio.glyph

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.util.Log
import com.nothing.ketchum.Common
import com.nothing.ketchum.Glyph
import com.nothing.ketchum.GlyphManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GlyphFrameState(
    val zones: List<Float> = List(6) { 0f },
    val redLed: Float = 0f,
    val isConnected: Boolean = false,
    val isRegistered: Boolean = false,
    val isSessionOpen: Boolean = false,
    val isPhone4a: Boolean = false,
    val debugFlagEnabled: Boolean = false,
    val deviceLabel: String = "Preview",
    val lastError: String? = null
)

class GlyphHardwareController(private val context: Context) {
    private val appContext = context.applicationContext
    private var manager: GlyphManager? = null
    private var lastSent = IntArray(7) { -1 }
    private var useSixChannelFallback = false
    private val lock = Any()

    private val _state = MutableStateFlow(
        GlyphFrameState(
            isPhone4a = safeIsPhone4a(),
            debugFlagEnabled = isDebugFlagEnabled(),
            deviceLabel = detectDeviceLabel()
        )
    )
    val state: StateFlow<GlyphFrameState> = _state.asStateFlow()

    private val callback = object : GlyphManager.Callback {
        override fun onServiceConnected(componentName: ComponentName?) {
            synchronized(lock) {
                val gm = manager ?: return
                val registered = runCatching {
                    when {
                        Common.is25111() -> gm.register(Glyph.DEVICE_25111)
                        Common.is25131() -> gm.register(Glyph.DEVICE_25131)
                        Common.is24111() -> gm.register(Glyph.DEVICE_24111)
                        Common.is23113() -> gm.register(Glyph.DEVICE_23113)
                        Common.is23111() -> gm.register(Glyph.DEVICE_23111)
                        Common.is22111() -> gm.register(Glyph.DEVICE_22111)
                        Common.is20111() -> gm.register(Glyph.DEVICE_20111)
                        else -> gm.register()
                    }
                }.onFailure {
                    Log.w(TAG, "register failed: ${it.message}")
                }.getOrDefault(false)

                val sessionOpen = if (registered) {
                    runCatching {
                        gm.openSession()
                        true
                    }.onFailure {
                        Log.w(TAG, "openSession failed: ${it.message}")
                    }.getOrDefault(false)
                } else {
                    false
                }

                _state.value = _state.value.copy(
                    isConnected = true,
                    isRegistered = registered,
                    isSessionOpen = sessionOpen,
                    isPhone4a = safeIsPhone4a(),
                    debugFlagEnabled = isDebugFlagEnabled(),
                    deviceLabel = detectDeviceLabel(),
                    lastError = if (!registered) "SDK not authorized (check debug flag or OS version)" else null
                )
            }
        }

        override fun onServiceDisconnected(componentName: ComponentName?) {
            synchronized(lock) {
                runCatching { manager?.closeSession() }
                lastSent = IntArray(7) { -1 }
                _state.value = _state.value.copy(
                    isConnected = false,
                    isSessionOpen = false,
                    zones = List(6) { 0f },
                    redLed = 0f
                )
            }
        }
    }

    fun connect() {
        synchronized(lock) {
            if (manager != null) {
                refreshDiagnostics()
                return
            }
            if (!appContext.packageManager.hasSystemFeature("com.nothing.feature.glyph")) {
                _state.value = _state.value.copy(
                    isConnected = false,
                    deviceLabel = "Virtual Preview (No Glyph HW)",
                    lastError = null
                )
                return
            }
            runCatching {
                val gm = GlyphManager.getInstance(appContext)
                manager = gm
                gm.init(callback)
            }.onFailure { e ->
                Log.w(TAG, "Glyph init failed: ${e.message}")
                _state.value = _state.value.copy(lastError = e.message)
            }
        }
    }

    fun refreshDiagnostics() {
        _state.value = _state.value.copy(
            isPhone4a = safeIsPhone4a(),
            debugFlagEnabled = isDebugFlagEnabled(),
            deviceLabel = detectDeviceLabel()
        )
    }

    fun ensureSession() {
        synchronized(lock) {
            val gm = manager ?: return
            if (!_state.value.isConnected || !_state.value.isRegistered) return
            if (!_state.value.isSessionOpen) {
                val ok = runCatching {
                    gm.openSession()
                    true
                }.getOrDefault(false)
                _state.value = _state.value.copy(isSessionOpen = ok)
            }
        }
    }

    /**
     * Applies normalized [0f..1f] levels across the 6 white Glyph Bar squares (A1..A6)
     * plus optional 7th red recording indicator square.
     */
    fun applyLevels(
        zones: FloatArray,
        redLed: Float = 0f,
        brightnessCap: Float = 1f,
        useRedHardwareChannel: Boolean = true,
        force: Boolean = false
    ) {
        val cap = brightnessCap.coerceIn(0f, 1f)
        val previewZones = List(6) { i -> (if (i < zones.size) zones[i] else 0f).coerceIn(0f, 1f) * cap }
        val previewRed = if (useRedHardwareChannel) redLed.coerceIn(0f, 1f) * cap else 0f

        val hw7 = IntArray(7) { i ->
            when {
                i < 6 -> (previewZones[i] * MAX_BRIGHTNESS).toInt().coerceIn(0, MAX_BRIGHTNESS)
                useRedHardwareChannel -> (previewRed * MAX_BRIGHTNESS).toInt().coerceIn(0, MAX_BRIGHTNESS)
                else -> 0
            }
        }

        _state.value = _state.value.copy(
            zones = previewZones,
            redLed = previewRed
        )

        if (!force && hw7.contentEquals(lastSent)) return
        sendHardwareFrame(hw7)
    }

    /**
     * Applies raw 0..4095 SDK values (used for saved frame playback).
     */
    fun applyRawFrame(raw: IntArray, brightnessCap: Float = 1f, useRedHardwareChannel: Boolean = true) {
        val cap = brightnessCap.coerceIn(0f, 1f)
        val hw7 = IntArray(7) { i ->
            val v = if (i < raw.size) raw[i] else 0
            val scaled = (v * cap).toInt().coerceIn(0, MAX_BRIGHTNESS)
            if (i == 6 && !useRedHardwareChannel) 0 else scaled
        }
        _state.value = _state.value.copy(
            zones = List(6) { i -> hw7[i] / MAX_BRIGHTNESS.toFloat() },
            redLed = hw7[6] / MAX_BRIGHTNESS.toFloat()
        )
        if (hw7.contentEquals(lastSent)) return
        sendHardwareFrame(hw7)
    }

    private fun sendHardwareFrame(hw7: IntArray) {
        synchronized(lock) {
            val gm = manager ?: return
            if (!_state.value.isConnected || !_state.value.isRegistered) return
            try {
                if (!_state.value.isSessionOpen) {
                    gm.openSession()
                    _state.value = _state.value.copy(isSessionOpen = true)
                }
                if (hw7.all { it == 0 }) {
                    gm.setFrameColors(if (useSixChannelFallback) IntArray(6) else IntArray(7))
                    gm.turnOff()
                } else {
                    if (useSixChannelFallback) {
                        gm.setFrameColors(hw7.copyOfRange(0, 6))
                    } else {
                        try {
                            gm.setFrameColors(hw7)
                        } catch (e: Exception) {
                            Log.w(TAG, "7-ch rejected, falling back to 6-ch: ${e.message}")
                            useSixChannelFallback = true
                            gm.setFrameColors(hw7.copyOfRange(0, 6))
                        }
                    }
                }
                lastSent = hw7.copyOf()
                if (_state.value.lastError != null) {
                    _state.value = _state.value.copy(lastError = null)
                }
            } catch (e: Exception) {
                Log.w(TAG, "sendHardwareFrame error: ${e.message}")
                _state.value = _state.value.copy(isSessionOpen = false, lastError = e.message)
            }
        }
    }

    fun turnOff() {
        val zeros = IntArray(7)
        _state.value = _state.value.copy(
            zones = List(6) { 0f },
            redLed = 0f
        )
        synchronized(lock) {
            val gm = manager
            if (gm != null && _state.value.isConnected && _state.value.isRegistered) {
                runCatching {
                    gm.setFrameColors(if (useSixChannelFallback) IntArray(6) else zeros)
                    gm.turnOff()
                }
            }
            lastSent = zeros
        }
    }

    fun release() {
        turnOff()
        synchronized(lock) {
            val gm = manager
            manager = null
            if (gm != null) {
                runCatching { gm.closeSession() }
                runCatching { gm.unInit() }
            }
            _state.value = _state.value.copy(
                isConnected = false,
                isRegistered = false,
                isSessionOpen = false
            )
        }
    }

    fun isDebugFlagEnabled(): Boolean = runCatching {
        Settings.Global.getInt(appContext.contentResolver, "nt_glyph_interface_debug_enable", 0) == 1
    }.getOrDefault(false)

    private fun safeIsPhone4a(): Boolean = runCatching { Common.is25111() }.getOrDefault(false)

    private fun detectDeviceLabel(): String = runCatching {
        when {
            Common.is25111() -> "Phone (4a) · A069 · 25111"
            Common.is25131() -> "Phone (4b) · 25131"
            Common.is24111() -> "Phone (3a) · 24111"
            Common.is23113() -> "Phone (2a)+ · 23113"
            Common.is23111() -> "Phone (2a) · 23111"
            Common.is22111() -> "Phone (2) · 22111"
            Common.is20111() -> "Phone (1) · 20111"
            else -> "Virtual Preview"
        }
    }.getOrDefault("Virtual Preview")

    companion object {
        private const val TAG = "GlyphHardware"
        const val MAX_BRIGHTNESS = 4095
        const val WHITE_ZONES = 6
        val PHONE_4A_CHANNELS = intArrayOf(
            Glyph.Code_25111.A_1,
            Glyph.Code_25111.A_2,
            Glyph.Code_25111.A_3,
            Glyph.Code_25111.A_4,
            Glyph.Code_25111.A_5,
            Glyph.Code_25111.A_6
        )
    }
}
