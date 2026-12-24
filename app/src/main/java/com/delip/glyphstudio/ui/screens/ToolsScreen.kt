package com.delip.glyphstudio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.delip.glyphstudio.tools.ToolkitController
import com.delip.glyphstudio.ui.components.NothingCard
import com.delip.glyphstudio.ui.components.NothingChip
import com.delip.glyphstudio.ui.components.NothingPillButton
import com.delip.glyphstudio.ui.components.NothingSlider
import com.delip.glyphstudio.ui.components.SectionLabel
import com.delip.glyphstudio.ui.components.SpacerH
import com.delip.glyphstudio.ui.components.formatMs
import com.delip.glyphstudio.ui.theme.LocalGlyphPalette
import kotlin.math.roundToInt

@Composable
fun ToolsScreen(toolkit: ToolkitController) {
    LaunchedEffect(Unit) { toolkit.syncQuickState() }
    val st by toolkit.state.collectAsState()
    val palette = LocalGlyphPalette.current
    val pianoLabels = listOf("C5", "A4", "G4", "F4", "E4", "C4")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(text = "TOOLS", style = MaterialTheme.typography.displaySmall, color = palette.textPrimary)
        Text(
            text = "PHONE (4a) GLYPH BAR UTILITIES",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )

        // Glyph Torch
        NothingCard(borderColor = if (st.torchOn) palette.textPrimary else palette.borderStrong) {
            ToggleRow("Glyph Torch", "Soft 6-square fill light on back bar", st.torchOn) { toolkit.toggleTorch() }
            SpacerH(8.dp)
            NothingSlider("Torch Brightness", st.torchLevel, { toolkit.setTorchLevel(it) }, valueRange = 0.1f..1f)
        }

        // Battery Peek
        NothingCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Battery Bar", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                    Text(
                        "${st.batteryLevel}% — lights A6→A1 (+ red ≤15%)",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
                NothingChip(
                    label = if (st.batteryPeekActive) "SHOWING" else "PEEK",
                    selected = st.batteryPeekActive,
                    onClick = { toolkit.triggerBatteryPeek() }
                )
            }
        }

        // Glyph Timer + Flip-to-Timer
        NothingCard {
            SectionLabel(
                "Glyph Timer",
                trailing = if (st.timerRunning) formatMs(st.timerRemainingMs) else "${st.timerSeconds}s"
            )
            SpacerH(8.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(15, 30, 60, 180, 300).forEach { sec ->
                    NothingChip(
                        label = if (sec >= 60) "${sec / 60}m" else "${sec}s",
                        selected = st.timerSeconds == sec,
                        onClick = { toolkit.setTimerSeconds(sec) }
                    )
                }
            }
            SpacerH(10.dp)
            ToggleRow("Flip Face-Down to Start", "Uses accel + proximity sensor", st.flipToStartTimer) {
                toolkit.toggleFlipToTimer(it)
            }
            SpacerH(10.dp)
            NothingPillButton(
                text = if (st.timerRunning) "■  CANCEL TIMER" else "START TIMER",
                onClick = { toolkit.toggleTimer() },
                activeRed = st.timerRunning,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Compass & Dice
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NothingCard(modifier = Modifier.weight(1f)) {
                Text("Compass", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                SpacerH(4.dp)
                Text(
                    text = if (st.compassActive) "${st.headingDegrees.roundToInt()}°" else "OFF",
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.textPrimary
                )
                SpacerH(8.dp)
                NothingChip(
                    label = if (st.compassActive) "STOP" else "START",
                    selected = st.compassActive,
                    onClick = { toolkit.toggleCompass() }
                )
            }

            NothingCard(modifier = Modifier.weight(1f)) {
                Text("Glyph Dice", style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                SpacerH(4.dp)
                Text(
                    text = if (st.lastDiceValue > 0) "${st.lastDiceValue}" else "-",
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.textPrimary
                )
                SpacerH(8.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NothingChip(
                        label = if (st.diceRolling) "..." else "ROLL",
                        selected = st.diceRolling,
                        onClick = { toolkit.rollDice() }
                    )
                    NothingChip(
                        label = "SHAKE",
                        selected = st.shakeDiceEnabled,
                        onClick = { toolkit.toggleShakeDice(!st.shakeDiceEnabled) }
                    )
                }
            }
        }

        // 6-Key Glyph Piano
        NothingCard {
            SectionLabel("Glyph Piano Bar", trailing = "A1–A6")
            SpacerH(10.dp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pianoLabels.forEachIndexed { idx, note ->
                    val active = st.activePianoKey == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(74.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) palette.textPrimary else palette.surface2)
                            .border(1.dp, if (active) palette.textPrimary else palette.borderStrong, RoundedCornerShape(12.dp))
                            .clickable { toolkit.playPianoKey(idx) },
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Text(
                            text = note,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) palette.onAccentLight else palette.textSecondary,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
