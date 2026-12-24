package com.delip.glyphstudio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.delip.glyphstudio.data.ThemeMode

val LocalGlyphPalette = staticCompositionLocalOf { NothingPalette }

@Composable
fun GlyphStudioTheme(
    mode: ThemeMode,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val (palette, scheme) = when (mode) {
        ThemeMode.NOTHING -> {
            NothingPalette to darkColorScheme(
                primary = Color.White,
                onPrimary = Color.Black,
                secondary = NothingRed,
                onSecondary = Color.White,
                background = NothingPalette.background,
                onBackground = NothingPalette.textPrimary,
                surface = NothingPalette.surface1,
                onSurface = NothingPalette.textPrimary,
                surfaceVariant = NothingPalette.surface2,
                onSurfaceVariant = NothingPalette.textSecondary,
                outline = NothingPalette.borderStrong,
                error = NothingRed
            )
        }

        ThemeMode.GLYPH_STUDIO -> {
            StudioPalette to darkColorScheme(
                primary = StudioPalette.textPrimary,
                onPrimary = StudioPalette.onAccentLight,
                secondary = StudioPalette.accentRed,
                onSecondary = Color.White,
                background = StudioPalette.background,
                onBackground = StudioPalette.textPrimary,
                surface = StudioPalette.surface1,
                onSurface = StudioPalette.textPrimary,
                surfaceVariant = StudioPalette.surface2,
                onSurfaceVariant = StudioPalette.textSecondary,
                outline = StudioPalette.borderStrong,
                error = StudioPalette.accentRed
            )
        }

        ThemeMode.MATERIAL -> {
            val dyn = dynamicDarkColorScheme(context)
            GlyphPalette(
                background = dyn.background,
                surface1 = dyn.surfaceContainerLow,
                surface2 = dyn.surfaceContainerHigh,
                borderSubtle = dyn.outlineVariant.copy(alpha = 0.4f),
                borderStrong = dyn.outlineVariant,
                textPrimary = dyn.onBackground,
                textSecondary = dyn.onSurfaceVariant,
                textMuted = dyn.onSurfaceVariant.copy(alpha = 0.55f),
                accentRed = dyn.primary,
                ledOff = dyn.surfaceContainerHighest,
                ledOn = dyn.primary,
                dotGrid = dyn.onBackground.copy(alpha = 0.08f),
                onAccentLight = dyn.onPrimary
            ) to dyn
        }
    }

    CompositionLocalProvider(LocalGlyphPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            typography = GlyphTypography,
            content = content
        )
    }
}
