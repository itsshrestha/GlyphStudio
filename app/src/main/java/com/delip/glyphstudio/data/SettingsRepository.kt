package com.delip.glyphstudio.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("glyph_studio_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    val current: AppSettings get() = _settings.value

    private fun load(): AppSettings = AppSettings(
        themeMode = runCatching {
            ThemeMode.valueOf(prefs.getString("theme_mode", ThemeMode.NOTHING.name)!!)
        }.getOrDefault(ThemeMode.NOTHING),
        audioSource = runCatching {
            AudioSourceMode.valueOf(prefs.getString("audio_source", AudioSourceMode.SYSTEM.name)!!)
        }.getOrDefault(AudioSourceMode.SYSTEM),
        preset = runCatching {
            VisualizerPreset.valueOf(prefs.getString("preset", VisualizerPreset.EQ_BARS.name)!!)
        }.getOrDefault(VisualizerPreset.EQ_BARS),
        sensitivity = prefs.getFloat("sensitivity", 0.72f).coerceIn(0.1f, 1.0f),
        brightnessCap = prefs.getFloat("brightness_cap", 0.90f).coerceIn(0.15f, 1.0f),
        smoothness = prefs.getFloat("smoothness", 0.55f).coerceIn(0.0f, 0.95f),
        invertBars = prefs.getBoolean("invert_bars", false),
        redLedReactive = prefs.getBoolean("red_reactive", true),
        useRedHardwareChannel = prefs.getBoolean("use_red_hw", true),
        hapticsEnabled = prefs.getBoolean("haptics_enabled", false),
        hapticsStrength = prefs.getFloat("haptics_strength", 0.65f).coerceIn(0.1f, 1.0f),
        batteryGuardPercent = prefs.getInt("battery_guard_pct", 15).coerceIn(0, 50),
        gamma = prefs.getFloat("gamma", 1.85f).coerceIn(1.0f, 3.0f),
        widgetStyle = runCatching {
            WidgetStyle.valueOf(prefs.getString("widget_style", WidgetStyle.TRANSLUCENT.name)!!)
        }.getOrDefault(WidgetStyle.TRANSLUCENT),
        widgetOpacity = prefs.getFloat("widget_opacity", 0.56f).coerceIn(0.18f, 0.95f),
        widgetShowDotGrid = prefs.getBoolean("widget_dot_grid", true),
        waveWidgetMode = runCatching {
            WaveDisplayMode.valueOf(prefs.getString("wave_widget_mode", WaveDisplayMode.ECG.name)!!)
        }.getOrDefault(WaveDisplayMode.ECG),
        waveWidgetFps = runCatching {
            WaveWidgetFps.valueOf(prefs.getString("wave_widget_fps", WaveWidgetFps.SMOOTH.name)!!)
        }.getOrDefault(WaveWidgetFps.SMOOTH)
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString("theme_mode", next.themeMode.name)
            .putString("audio_source", next.audioSource.name)
            .putString("preset", next.preset.name)
            .putFloat("sensitivity", next.sensitivity)
            .putFloat("brightness_cap", next.brightnessCap)
            .putFloat("smoothness", next.smoothness)
            .putBoolean("invert_bars", next.invertBars)
            .putBoolean("red_reactive", next.redLedReactive)
            .putBoolean("use_red_hw", next.useRedHardwareChannel)
            .putBoolean("haptics_enabled", next.hapticsEnabled)
            .putFloat("haptics_strength", next.hapticsStrength)
            .putInt("battery_guard_pct", next.batteryGuardPercent)
            .putFloat("gamma", next.gamma)
            .putString("widget_style", next.widgetStyle.name)
            .putFloat("widget_opacity", next.widgetOpacity)
            .putBoolean("widget_dot_grid", next.widgetShowDotGrid)
            .putString("wave_widget_mode", next.waveWidgetMode.name)
            .putString("wave_widget_fps", next.waveWidgetFps.name)
            .apply()
    }

    fun cycleWaveWidgetMode(): WaveDisplayMode {
        val all = WaveDisplayMode.entries
        val next = all[(all.indexOf(current.waveWidgetMode) + 1) % all.size]
        update { it.copy(waveWidgetMode = next) }
        return next
    }

    fun cyclePreset(): VisualizerPreset {
        val all = VisualizerPreset.entries
        val next = all[(all.indexOf(current.preset) + 1) % all.size]
        update { it.copy(preset = next) }
        return next
    }
}
