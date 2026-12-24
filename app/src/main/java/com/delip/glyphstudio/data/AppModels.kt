package com.delip.glyphstudio.data

enum class ThemeMode(val label: String) {
    NOTHING("Nothing"),
    GLYPH_STUDIO("Studio"),
    MATERIAL("Material")
}

enum class WidgetStyle(val label: String) {
    SOLID("Solid"),
    TRANSLUCENT("Dark Glass"),
    LIGHT_GLASS("Light Glass")
}

enum class WaveDisplayMode(val label: String, val shortLabel: String) {
    ECG("ECG BEAT", "BEAT"),
    SCOPE("SCOPE", "SCOPE"),
    DUAL("DUAL", "DUAL")
}

enum class WaveWidgetFps(val label: String, val intervalMs: Long) {
    ECO("4 FPS", 250L),
    SMOOTH("10 FPS", 100L),
    ULTRA("15 FPS", 67L)
}

enum class AudioSourceMode(val label: String) {
    SYSTEM("System"),
    MIC("Mic")
}

enum class VisualizerPreset(val label: String, val shortLabel: String, val description: String) {
    EQ_BARS("EQ Bars", "Bars", "6-band frequency spectrum across A1–A6"),
    VU_METER("VU Meter", "Meter", "Bottom-up energy bar with peak hold"),
    CENTER_OUT("Center Pulse", "Pulse", "Bass blooms outward from center"),
    BEAT_WAVE("Beat Wave", "Wave", "Traveling ripple triggered on each beat"),
    STROBE_DROP("Beat Drop", "Drop", "Full-bar transient flash with decay"),
    DUAL_SPLIT("Dual Split", "Split", "Top treble / bottom bass mirrored"),
    AMBIENT_BREATHE("Breathe", "Breathe", "Smooth ambient energy glow")
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.NOTHING,
    val audioSource: AudioSourceMode = AudioSourceMode.SYSTEM,
    val preset: VisualizerPreset = VisualizerPreset.EQ_BARS,
    val sensitivity: Float = 0.72f,
    val brightnessCap: Float = 0.90f,
    val smoothness: Float = 0.55f,
    val invertBars: Boolean = false,
    val redLedReactive: Boolean = true,
    val useRedHardwareChannel: Boolean = true,
    val hapticsEnabled: Boolean = false,
    val hapticsStrength: Float = 0.65f,
    val batteryGuardPercent: Int = 15,
    val gamma: Float = 1.85f,
    val widgetStyle: WidgetStyle = WidgetStyle.TRANSLUCENT,
    val widgetOpacity: Float = 0.56f,
    val widgetShowDotGrid: Boolean = true,
    val waveWidgetMode: WaveDisplayMode = WaveDisplayMode.ECG,
    val waveWidgetFps: WaveWidgetFps = WaveWidgetFps.SMOOTH
)

data class GlyphTrack(
    val id: String,
    val title: String,
    val sourceName: String,
    val durationMs: Long,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val presetName: String,
    val frameCount: Int,
    val previewBars: List<Float>,
    val wavFileName: String,
    val oggFileName: String?,
    val framesFileName: String,
    val hapticsFileName: String?,
    val hapticsEnabled: Boolean,
    val createdAt: Long,
    val isDefaultRingtone: Boolean = false,
    val isDefaultNotification: Boolean = false,
    val assignedContactName: String? = null
)

data class HapticEvent(
    val timeMs: Long,
    val strength: Float
)
