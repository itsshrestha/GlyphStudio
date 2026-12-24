package com.delip.glyphstudio.ui.theme

import androidx.compose.ui.graphics.Color

data class GlyphPalette(
    val background: Color,
    val surface1: Color,
    val surface2: Color,
    val borderSubtle: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accentRed: Color,
    val ledOff: Color,
    val ledOn: Color,
    val dotGrid: Color,
    val onAccentLight: Color,
    val isLight: Boolean = false
)

val NothingRed = Color(0xFFD71921)

val NothingPalette = GlyphPalette(
    background = Color(0xFF000000),
    surface1 = Color(0xFF0D0D0D),
    surface2 = Color(0xFF1A1A1A),
    borderSubtle = Color(0xFF1C1C1C),
    borderStrong = Color(0xFF2E2E2E),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFF999999),
    textMuted = Color(0xFF555555),
    accentRed = NothingRed,
    ledOff = Color(0xFF1B1B1B),
    ledOn = Color(0xFFFFFFFF),
    dotGrid = Color(0x18FFFFFF),
    onAccentLight = Color(0xFF000000)
)

val StudioPalette = GlyphPalette(
    background = Color(0xFF0B0C10),
    surface1 = Color(0xFF14151F),
    surface2 = Color(0xFF1F2230),
    borderSubtle = Color(0xFF202331),
    borderStrong = Color(0xFF32364A),
    textPrimary = Color(0xFFF5F6FA),
    textSecondary = Color(0xFF9AA0B4),
    textMuted = Color(0xFF5D6277),
    accentRed = Color(0xFFFF3B45),
    ledOff = Color(0xFF222536),
    ledOn = Color(0xFFEFF3FF),
    dotGrid = Color(0x14AEB8E0),
    onAccentLight = Color(0xFF0B0C10)
)
