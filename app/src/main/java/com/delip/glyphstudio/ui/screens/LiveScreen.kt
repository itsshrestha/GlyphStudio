package com.delip.glyphstudio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.delip.glyphstudio.integration.GlyphWidgetUpdater
import com.delip.glyphstudio.data.AppSettings
import com.delip.glyphstudio.data.AudioSourceMode
import com.delip.glyphstudio.data.VisualizerPreset
import com.delip.glyphstudio.glyph.GlyphFrameState
import com.delip.glyphstudio.service.LiveServiceStatus
import com.delip.glyphstudio.ui.components.DotGridBackground
import com.delip.glyphstudio.ui.components.NothingCard
import com.delip.glyphstudio.ui.components.NothingChip
import com.delip.glyphstudio.ui.components.NothingPillButton
import com.delip.glyphstudio.ui.components.NothingSlider
import com.delip.glyphstudio.ui.components.NothingSwitch
import com.delip.glyphstudio.ui.components.Phone4aPreviewCanvas
import com.delip.glyphstudio.ui.components.SectionLabel
import com.delip.glyphstudio.ui.components.SpacerH
import com.delip.glyphstudio.ui.components.StatusDot
import com.delip.glyphstudio.ui.theme.LocalGlyphPalette
import com.delip.glyphstudio.ui.theme.NothingRed
import kotlin.math.roundToInt

@Composable
fun LiveScreen(
    settings: AppSettings,
    glyphState: GlyphFrameState,
    serviceStatus: LiveServiceStatus,
    onSelectSource: (AudioSourceMode) -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onToggleLive: () -> Unit
) {
    val palette = LocalGlyphPalette.current
    val context = LocalContext.current
    val isLive = serviceStatus.running && !serviceStatus.paused

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "GLYPH STUDIO",
                    style = MaterialTheme.typography.displaySmall,
                    color = palette.textPrimary
                )
                Text(
                    text = glyphState.deviceLabel.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }
            StatusDot(
                active = isLive,
                label = when {
                    serviceStatus.running && serviceStatus.paused -> "PAUSED"
                    isLive -> if (serviceStatus.fps > 0) "LIVE ${serviceStatus.fps} FPS" else "LIVE"
                    glyphState.isRegistered -> "READY"
                    else -> "PREVIEW"
                }
            )
        }

        // Hero Phone (4a) Preview Stage with subtle dot-matrix grid
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(palette.surface1)
                .border(1.dp, if (isLive) palette.textPrimary.copy(alpha = 0.25f) else palette.borderStrong, RoundedCornerShape(24.dp))
                .padding(vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            DotGridBackground(modifier = Modifier.matchParentSize())
            Phone4aPreviewCanvas(
                zones = glyphState.zones,
                redLed = glyphState.redLed,
                showZoneLabels = true
            )
        }

        // Warnings / errors
        if (serviceStatus.drmSilenceWarning && serviceStatus.source == AudioSourceMode.SYSTEM) {
            NothingCard(borderColor = NothingRed.copy(alpha = 0.7f)) {
                Text(
                    text = "NO SYSTEM AUDIO DETECTED",
                    style = MaterialTheme.typography.labelMedium,
                    color = NothingRed
                )
                SpacerH(4.dp)
                Text(
                    text = "Some streaming apps block internal capture (DRM). Switch to MIC (Party Mode) to react through speakers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }
        }
        serviceStatus.error?.let { err ->
            NothingCard(borderColor = NothingRed.copy(alpha = 0.6f)) {
                Text(text = err, style = MaterialTheme.typography.bodySmall, color = NothingRed)
            }
        }

        // Source selector pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(palette.surface1)
                .border(1.dp, palette.borderStrong, CircleShape)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AudioSourceMode.entries.forEach { mode ->
                val selected = settings.audioSource == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (selected) palette.textPrimary else palette.surface1)
                        .clickable { onSelectSource(mode) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (mode == AudioSourceMode.SYSTEM) "SYSTEM AUDIO" else "PARTY · MIC",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) palette.onAccentLight else palette.textSecondary
                    )
                }
            }
        }

        // Big Start/Stop CTA
        NothingPillButton(
            text = if (serviceStatus.running) "■  STOP LIVE MODE" else "●  START ${if (settings.audioSource == AudioSourceMode.MIC) "PARTY" else "LIVE"} MODE",
            onClick = onToggleLive,
            activeRed = serviceStatus.running,
            primary = !serviceStatus.running,
            modifier = Modifier.fillMaxWidth()
        )

        // Presets
        NothingCard {
            SectionLabel(text = "Animation Preset", trailing = settings.preset.shortLabel.uppercase())
            SpacerH(8.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VisualizerPreset.entries.forEach { preset ->
                    NothingChip(
                        label = preset.shortLabel,
                        selected = settings.preset == preset,
                        onClick = {
                            onUpdateSettings { it.copy(preset = preset) }
                            GlyphWidgetUpdater.updateAll(context)
                        }
                    )
                }
            }
            SpacerH(6.dp)
            Text(
                text = settings.preset.description,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        }

        // Tuning Sliders
        NothingCard {
            NothingSlider(
                label = "Sensitivity",
                value = settings.sensitivity,
                onValueChange = { v -> onUpdateSettings { it.copy(sensitivity = v) } },
                valueRange = 0.1f..1f
            )
            SpacerH(6.dp)
            NothingSlider(
                label = "Brightness Cap",
                value = settings.brightnessCap,
                onValueChange = { v -> onUpdateSettings { it.copy(brightnessCap = v) } },
                valueRange = 0.15f..1f
            )
            SpacerH(6.dp)
            NothingSlider(
                label = "Smoothness",
                value = settings.smoothness,
                onValueChange = { v -> onUpdateSettings { it.copy(smoothness = v) } },
                valueRange = 0f..0.92f
            )
        }

        // Toggles
        NothingCard {
            ToggleRow("Red Indicator Beat", "Pulse bottom red square on kicks", settings.redLedReactive) { v ->
                onUpdateSettings { it.copy(redLedReactive = v) }
            }
            SpacerH(10.dp)
            ToggleRow("Invert Vertical Bar", "Flip bass to top (A1) & treble to bottom", settings.invertBars) { v ->
                onUpdateSettings { it.copy(invertBars = v) }
            }
            SpacerH(10.dp)
            ToggleRow("Synced Haptics", "Tick/thud vibration on beat hits", settings.hapticsEnabled, accent = true) { v ->
                onUpdateSettings { it.copy(hapticsEnabled = v) }
            }
            if (settings.hapticsEnabled) {
                SpacerH(6.dp)
                NothingSlider(
                    label = "Haptic Strength",
                    value = settings.hapticsStrength,
                    valueLabel = "${(settings.hapticsStrength * 100f).roundToInt()}%",
                    onValueChange = { v -> onUpdateSettings { it.copy(hapticsStrength = v) } },
                    valueRange = 0.1f..1f
                )
            }
        }
    }
}

@Composable
internal fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Boolean = false,
    onChange: (Boolean) -> Unit
) {
    val palette = LocalGlyphPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        }
        NothingSwitch(checked = checked, onCheckedChange = onChange, accentWhenOn = accent)
    }
}
