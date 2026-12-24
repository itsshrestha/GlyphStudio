package com.delip.glyphstudio.ui.screens

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.delip.glyphstudio.GlyphStudioApp
import com.delip.glyphstudio.data.AppSettings
import com.delip.glyphstudio.data.ThemeMode
import com.delip.glyphstudio.data.WaveDisplayMode
import com.delip.glyphstudio.data.WaveWidgetFps
import com.delip.glyphstudio.data.WidgetStyle
import com.delip.glyphstudio.glyph.GlyphFrameState
import com.delip.glyphstudio.integration.GlyphDeckWidgetProvider
import com.delip.glyphstudio.integration.GlyphLiveWidgetProvider
import com.delip.glyphstudio.integration.GlyphMicWidgetProvider
import com.delip.glyphstudio.integration.GlyphPresetWidgetProvider
import com.delip.glyphstudio.integration.GlyphScopeWidgetProvider
import com.delip.glyphstudio.integration.GlyphStripWidgetProvider
import com.delip.glyphstudio.integration.GlyphTorchWidgetProvider
import com.delip.glyphstudio.integration.GlyphWaveWidgetProvider
import com.delip.glyphstudio.integration.GlyphWidgetUpdater
import com.delip.glyphstudio.ui.components.DotGridBackground
import com.delip.glyphstudio.ui.components.NothingCard
import com.delip.glyphstudio.ui.components.NothingChip
import com.delip.glyphstudio.ui.components.NothingPillButton
import com.delip.glyphstudio.ui.components.NothingSlider
import com.delip.glyphstudio.ui.components.SectionLabel
import com.delip.glyphstudio.ui.components.SpacerH
import com.delip.glyphstudio.ui.theme.LocalGlyphPalette
import com.delip.glyphstudio.ui.theme.NothingRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: AppSettings,
    glyphState: GlyphFrameState,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalGlyphPalette.current
    val app = remember { GlyphStudioApp.instance }

    val testLevels = remember { mutableStateListOf(0f, 0f, 0f, 0f, 0f, 0f) }
    var testRed by remember { mutableFloatStateOf(0f) }

    val pm = remember { context.getSystemService(PowerManager::class.java) }
    val ignoringBatteryOpt = pm.isIgnoringBatteryOptimizations(context.packageName)

    fun pushTest() {
        app.glyph.applyLevels(
            zones = testLevels.toFloatArray(),
            redLed = testRed,
            brightnessCap = 1f,
            useRedHardwareChannel = settings.useRedHardwareChannel,
            force = true
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(text = "SETTINGS", style = MaterialTheme.typography.displaySmall, color = palette.textPrimary)
        Text(
            text = "THEME · HARDWARE TEST · DIAGNOSTICS",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )

        // Theme Switcher (all 3 styles free!)
        NothingCard {
            SectionLabel("Interface Style", trailing = settings.themeMode.label.uppercase())
            SpacerH(10.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    NothingChip(
                        label = mode.label,
                        selected = settings.themeMode == mode,
                        onClick = { onUpdateSettings { it.copy(themeMode = mode) } }
                    )
                }
            }
            SpacerH(6.dp)
            Text(
                text = "Nothing = pure OLED monochrome + red accent. Studio = dark slate editor. Material = Android dynamic color.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
        }

        // Home Screen Widget Studio (with live translucent preview + 1-tap Pin!)
        NothingCard {
            SectionLabel("Home Screen Widgets", trailing = settings.widgetStyle.label.uppercase())
            SpacerH(10.dp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WidgetStyle.entries.forEach { ws ->
                    NothingChip(
                        label = ws.label,
                        selected = settings.widgetStyle == ws,
                        onClick = {
                            onUpdateSettings { it.copy(widgetStyle = ws) }
                            GlyphWidgetUpdater.updateAll(context)
                        }
                    )
                }
            }
            if (settings.widgetStyle != WidgetStyle.SOLID) {
                SpacerH(10.dp)
                NothingSlider(
                    label = "Glass Opacity",
                    value = settings.widgetOpacity,
                    valueLabel = "${(settings.widgetOpacity * 100f).roundToInt()}%",
                    valueRange = 0.18f..0.95f,
                    onValueChange = { v ->
                        onUpdateSettings { it.copy(widgetOpacity = v) }
                        GlyphWidgetUpdater.updateAll(context)
                    }
                )
            }
            SpacerH(8.dp)
            ToggleRow(
                "Dot-Grid Texture",
                "Subtle Nothing matrix dots inside widgets",
                settings.widgetShowDotGrid
            ) { v ->
                onUpdateSettings { it.copy(widgetShowDotGrid = v) }
                GlyphWidgetUpdater.updateAll(context)
            }
            SpacerH(12.dp)

            // Live wallpaper backdrop so translucent glass is immediately visible!
            val glassFill = when (settings.widgetStyle) {
                WidgetStyle.SOLID -> Color.Black
                WidgetStyle.TRANSLUCENT -> Color(0xFF0A0A0C).copy(alpha = settings.widgetOpacity)
                WidgetStyle.LIGHT_GLASS -> Color(0xFFF4F4F8).copy(alpha = settings.widgetOpacity)
            }
            val glassBorder = when (settings.widgetStyle) {
                WidgetStyle.SOLID -> Color(0xFF2E2E2E)
                WidgetStyle.TRANSLUCENT -> Color.White.copy(alpha = 0.36f)
                WidgetStyle.LIGHT_GLASS -> Color.White.copy(alpha = 0.58f)
            }
            val fg = if (settings.widgetStyle == WidgetStyle.LIGHT_GLASS) Color.Black else Color.White
            val subFg = fg.copy(alpha = 0.65f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF20253A), Color(0xFF4B283A), Color(0xFF1A3A3A), Color(0xFF1B1C24))
                        )
                    )
                    .border(1.dp, palette.borderStrong, RoundedCornerShape(18.dp))
                    .padding(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Mock 4x2 Deck preview
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(glassFill)
                            .border(1.dp, glassBorder, RoundedCornerShape(18.dp))
                            .padding(12.dp)
                    ) {
                        if (settings.widgetShowDotGrid) {
                            DotGridBackground(modifier = Modifier.matchParentSize(), spacing = 12.dp, dotRadius = 0.8.dp)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("GLYPH STUDIO", style = MaterialTheme.typography.labelMedium, color = fg, fontWeight = FontWeight.Bold)
                                    Text("4a · ${settings.preset.shortLabel.uppercase()}", style = MaterialTheme.typography.labelSmall, color = subFg)
                                }
                                Text("READY", style = MaterialTheme.typography.labelSmall, color = subFg)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("LIVE", "MIC", "TORCH", "NEXT").forEach { lbl ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(fg.copy(alpha = 0.14f))
                                            .border(1.dp, fg.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(lbl, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = fg)
                                    }
                                }
                            }
                        }
                    }

                    // Mock 4x2 Wave Beat (pure wave + pulse dot, no captions)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(glassFill)
                            .border(1.dp, glassBorder, RoundedCornerShape(18.dp))
                            .padding(12.dp)
                    ) {
                        if (settings.widgetShowDotGrid) {
                            DotGridBackground(modifier = Modifier.matchParentSize(), spacing = 12.dp, dotRadius = 0.8.dp)
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(NothingRed)
                        )
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            val w = size.width
                            val mid = size.height * 0.62f
                            val pts = floatArrayOf(0f, 0f, 0f, -0.15f, 0.92f, -0.36f, 0.08f, 0.22f, 0f, 0f, 0f, -0.16f, 1f, -0.4f, 0.08f, 0.24f, 0f, 0f)
                            val dx = w / (pts.size - 1)
                            for (i in 1 until pts.size) {
                                val isBeat = i in 3..5 || i in 11..13
                                drawLine(
                                    color = if (isBeat) NothingRed else fg.copy(alpha = 0.85f),
                                    start = androidx.compose.ui.geometry.Offset((i - 1) * dx, mid - pts[i - 1] * size.height * 0.55f),
                                    end = androidx.compose.ui.geometry.Offset(i * dx, mid - pts[i] * size.height * 0.55f),
                                    strokeWidth = if (isBeat) 4f else 2.2f,
                                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                                )
                            }
                        }
                    }

                    // Mock 1x1 row (Live / Party / Torch)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("LIVE", "PARTY", "TORCH").forEach { lbl ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(glassFill)
                                    .border(1.dp, glassBorder, RoundedCornerShape(16.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(lbl, style = MaterialTheme.typography.labelSmall, color = fg, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            SpacerH(10.dp)
            SectionLabel("Wave Widget Mode", trailing = settings.waveWidgetMode.shortLabel)
            SpacerH(8.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WaveDisplayMode.entries.forEach { m ->
                    NothingChip(
                        label = m.shortLabel,
                        selected = settings.waveWidgetMode == m,
                        onClick = {
                            onUpdateSettings { it.copy(waveWidgetMode = m) }
                            GlyphWidgetUpdater.updateAll(context)
                        }
                    )
                }
            }
            SpacerH(10.dp)
            SectionLabel("Wave Widget Rate", trailing = settings.waveWidgetFps.label)
            SpacerH(8.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WaveWidgetFps.entries.forEach { fps ->
                    NothingChip(
                        label = fps.label,
                        selected = settings.waveWidgetFps == fps,
                        onClick = { onUpdateSettings { it.copy(waveWidgetFps = fps) } }
                    )
                }
            }
            SpacerH(4.dp)
            Text(
                text = "Uses partial IPC updates & pauses when screen is off. Android launchers cap widgets below 60 FPS.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
            SpacerH(10.dp)
            Text(
                text = "Tap to pin any widget directly to your Phone (4a) home screen:",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )
            SpacerH(8.dp)
            val pinWidgets = listOf(
                "4×2 Deck" to GlyphDeckWidgetProvider::class.java,
                "4×2 Wave" to GlyphWaveWidgetProvider::class.java,
                "4×2 Scope" to GlyphScopeWidgetProvider::class.java,
                "4×1 Strip" to GlyphStripWidgetProvider::class.java,
                "2×2 Preset" to GlyphPresetWidgetProvider::class.java,
                "1×1 Live" to GlyphLiveWidgetProvider::class.java,
                "1×1 Party" to GlyphMicWidgetProvider::class.java,
                "1×1 Torch" to GlyphTorchWidgetProvider::class.java
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                pinWidgets.chunked(2).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (label, cls) ->
                            NothingChip(
                                label = "+ $label",
                                selected = false,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    val mgr = AppWidgetManager.getInstance(context)
                                    if (mgr.isRequestPinAppWidgetSupported) {
                                        mgr.requestPinAppWidget(ComponentName(context, cls), null, null)
                                    }
                                }
                            )
                        }
                        if (row.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        // Hardware Diagnostics
        NothingCard {
            SectionLabel("Phone (4a) Diagnostics")
            SpacerH(8.dp)
            DiagRow("Device", glyphState.deviceLabel)
            DiagRow("SDK Connected", if (glyphState.isConnected) "YES" else "NO")
            DiagRow("SDK Authorized", if (glyphState.isRegistered) "YES" else "NO")
            DiagRow("Session Open", if (glyphState.isSessionOpen) "YES" else "STANDBY")
            DiagRow("ADB Debug Flag", if (glyphState.debugFlagEnabled) "ON" else "OFF")
            DiagRow("Battery Exempt", if (ignoringBatteryOpt) "YES" else "NO")
            glyphState.lastError?.let {
                SpacerH(6.dp)
                Text(text = it, style = MaterialTheme.typography.bodySmall, color = NothingRed)
            }
            SpacerH(10.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NothingChip("Reconnect SDK", false, onClick = {
                    app.glyph.connect()
                    app.glyph.refreshDiagnostics()
                    app.glyph.ensureSession()
                })
                if (!ignoringBatteryOpt) {
                    NothingChip("Battery Opt", false, onClick = {
                        runCatching {
                            val i = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(i)
                        }
                    })
                }
            }
        }

        // Hardware Options & Safety
        NothingCard {
            ToggleRow(
                "7th Red Channel Mode",
                "Drives bottom red LED via setFrameColors[6] (auto-fallbacks to 6-ch)",
                settings.useRedHardwareChannel,
                accent = true
            ) { onUpdateSettings { s -> s.copy(useRedHardwareChannel = it) } }
            SpacerH(10.dp)
            NothingSlider(
                label = "Battery Guard Stop",
                value = settings.batteryGuardPercent / 50f,
                valueLabel = if (settings.batteryGuardPercent == 0) "OFF" else "≤ ${settings.batteryGuardPercent}%",
                onValueChange = { v -> onUpdateSettings { it.copy(batteryGuardPercent = (v * 50f).roundToInt()) } }
            )
            NothingSlider(
                label = "LED Gamma Curve",
                value = settings.gamma,
                valueLabel = "%.2f".format(settings.gamma),
                onValueChange = { v -> onUpdateSettings { it.copy(gamma = v) } },
                valueRange = 1.0f..3.0f
            )
        }

        // Manual Hardware Test Panel
        NothingCard {
            SectionLabel("Hardware Test Panel", trailing = "0–4095")
            SpacerH(8.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NothingChip("Chase", false, onClick = {
                    scope.launch {
                        for (i in 0 until 6) {
                            for (j in 0 until 6) testLevels[j] = if (j == i) 1f else 0f
                            testRed = 0f
                            pushTest()
                            delay(95L)
                        }
                        testLevels.indices.forEach { testLevels[it] = 0f }
                        testRed = 1f
                        pushTest()
                        delay(200L)
                        testRed = 0f
                        app.glyph.turnOff()
                    }
                })
                NothingChip("All On", false, onClick = {
                    for (i in 0 until 6) testLevels[i] = 0.85f
                    testRed = 0.85f
                    pushTest()
                })
                NothingChip("All Off", false, dotColor = NothingRed, onClick = {
                    for (i in 0 until 6) testLevels[i] = 0f
                    testRed = 0f
                    app.glyph.turnOff()
                })
            }
            SpacerH(8.dp)
            for (i in 0 until 6) {
                NothingSlider(
                    label = "A${i + 1} (${if (i == 0) "Top" else if (i == 5) "Bottom" else "Zone"})",
                    value = testLevels[i],
                    valueLabel = "${(testLevels[i] * 4095f).roundToInt()}",
                    onValueChange = {
                        testLevels[i] = it
                        pushTest()
                    }
                )
            }
            NothingSlider(
                label = "Red Square (REC)",
                value = testRed,
                valueLabel = "${(testRed * 4095f).roundToInt()}",
                onValueChange = {
                    testRed = it
                    pushTest()
                }
            )
        }

        NothingPillButton(
            text = "TURN OFF ALL LEDS",
            onClick = { app.glyph.turnOff() },
            primary = false,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun DiagRow(label: String, value: String) {
    val palette = LocalGlyphPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        Text(text = value, style = MaterialTheme.typography.labelMedium, color = palette.textPrimary)
    }
}
