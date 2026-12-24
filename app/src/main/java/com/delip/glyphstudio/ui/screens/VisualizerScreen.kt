package com.delip.glyphstudio.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.delip.glyphstudio.audio.dsp.WaveSnapshot
import com.delip.glyphstudio.audio.dsp.WaveTelemetryBus
import com.delip.glyphstudio.data.AppSettings
import com.delip.glyphstudio.data.AudioSourceMode
import com.delip.glyphstudio.data.WaveDisplayMode
import com.delip.glyphstudio.service.LiveServiceStatus
import com.delip.glyphstudio.ui.components.NothingCard
import com.delip.glyphstudio.ui.components.NothingPillButton
import com.delip.glyphstudio.ui.components.SectionLabel
import com.delip.glyphstudio.ui.components.SpacerH
import com.delip.glyphstudio.ui.theme.LocalGlyphPalette
import com.delip.glyphstudio.ui.theme.NothingRed
import kotlinx.coroutines.delay
import kotlin.math.log10
import kotlin.math.roundToInt

@Composable
fun VisualizerScreen(
    settings: AppSettings,
    serviceStatus: LiveServiceStatus,
    requestedMode: WaveDisplayMode? = null,
    onRequestedModeConsumed: () -> Unit = {},
    onFullscreenChange: (Boolean) -> Unit = {},
    onSelectSource: (AudioSourceMode) -> Unit,
    onToggleLive: () -> Unit
) {
    val palette = LocalGlyphPalette.current
    val context = LocalContext.current
    val wave by WaveTelemetryBus.snapshot.collectAsState()
    var viewMode by remember { mutableStateOf(requestedMode ?: settings.waveWidgetMode) }
    var demoEnabled by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var isLandscape by remember { mutableStateOf(false) }
    var showFsControls by remember { mutableStateOf(true) }

    LaunchedEffect(requestedMode) {
        if (requestedMode != null) {
            viewMode = requestedMode
            onRequestedModeConsumed()
        }
    }

    LaunchedEffect(isFullscreen) {
        onFullscreenChange(isFullscreen)
        if (isFullscreen) {
            showFsControls = true
            delay(2200L)
            showFsControls = false
        } else {
            isLandscape = false
        }
    }

    // Apply orientation change seamlessly while fullscreen; restore on exit/dispose
    LaunchedEffect(isFullscreen, isLandscape) {
        val activity = context as? Activity ?: return@LaunchedEffect
        activity.requestedOrientation = if (isFullscreen && isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else if (isFullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onFullscreenChange(false)
            (context as? Activity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    BackHandler(enabled = isFullscreen) {
        isFullscreen = false
    }

    // Smooth demo pulse loop when idle so user can always preview the heartbeat monitor live
    LaunchedEffect(demoEnabled, serviceStatus.running) {
        if (demoEnabled && !serviceStatus.running) {
            var tick = 0
            while (true) {
                WaveTelemetryBus.pushDemoTick(System.currentTimeMillis(), phaseBeat = (tick % 16 == 0))
                tick++
                delay(32L)
            }
        }
    }

    if (isFullscreen) {
        // Pure OLED edge-to-edge Beat / Wave Monitor — tap anywhere to reveal/hide minimal controls
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { showFsControls = !showFsControls }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 18.dp)
            ) {
                when (viewMode) {
                    WaveDisplayMode.ECG -> EcgMonitorCanvas(
                        wave = wave,
                        modifier = Modifier.fillMaxSize()
                    )
                    WaveDisplayMode.SCOPE -> ScopeMonitorCanvas(
                        wave = wave,
                        modifier = Modifier.fillMaxSize()
                    )
                    WaveDisplayMode.DUAL -> {
                        EcgMonitorCanvas(
                            wave = wave,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1.15f)
                        )
                        SpacerH(10.dp)
                        ScopeMonitorCanvas(
                            wave = wave,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.85f)
                        )
                    }
                }
            }

            // Tiny corner red beat pulse dot even when controls are hidden
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(20.dp)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (wave.beatActive) NothingRed else Color(0xFF2A0C0E))
            )

            // Auto-hiding minimal floating controls on tap
            AnimatedVisibility(
                visible = showFsControls,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(220)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp, start = 18.dp, end = 18.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xD80D0D0D))
                        .border(1.dp, Color(0xFF2E2E2E), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WaveDisplayMode.entries.forEach { m ->
                        val sel = viewMode == m
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (sel) Color.White else Color.Transparent)
                                .clickable { viewMode = m }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = m.shortLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                                color = if (sel) Color.Black else Color(0xFFB0B0B0)
                            )
                        }
                    }
                    if (!serviceStatus.running) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (demoEnabled) NothingRed else Color(0xFF1A1A1A))
                                .clickable { demoEnabled = !demoEnabled }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = if (demoEnabled) "STOP" else "DEMO",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                    // Rotate portrait <-> landscape toggle
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (isLandscape) Color.White else Color(0xFF1A1A1A))
                            .clickable { isLandscape = !isLandscape },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ScreenRotation,
                            contentDescription = "Rotate fullscreen",
                            tint = if (isLandscape) Color.Black else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1A1A1A))
                            .clickable { isFullscreen = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FullscreenExit,
                            contentDescription = "Exit fullscreen",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        return
    }

    val pulseScale by animateFloatAsState(
        targetValue = if (wave.beatActive) 1.28f else 1.0f,
        animationSpec = tween(durationMillis = if (wave.beatActive) 70 else 220),
        label = "bpmPulse"
    )

    val dbValue = if (wave.rms > 0.001f) (20f * log10(wave.rms.coerceAtLeast(0.001f))).coerceIn(-60f, 0f) else -60f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .padding(top = 14.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header with pulsing BPM badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "VISUALIZER",
                    style = MaterialTheme.typography.displaySmall,
                    color = palette.textPrimary
                )
                Text(
                    text = if (serviceStatus.running) "LIVE ${serviceStatus.source.label.uppercase()} · 48 KHZ"
                    else if (demoEnabled) "DEMO HEARTBEAT · 112 BPM"
                    else "ECG HEARTBEAT MONITOR",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }

            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.surface2)
                    .border(
                        1.dp,
                        if (wave.beatActive) NothingRed else palette.borderStrong,
                        CircleShape
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(if (wave.bpm > 0 || wave.beatActive) NothingRed else palette.textMuted)
                )
                Text(
                    text = if (wave.bpm > 0) "${wave.bpm} BPM" else "-- BPM",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary
                )
            }
        }

        // View mode switcher pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(palette.surface1)
                .border(1.dp, palette.borderStrong, CircleShape)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            WaveDisplayMode.entries.forEach { m ->
                val sel = viewMode == m
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (sel) palette.textPrimary else palette.surface1)
                        .clickable { viewMode = m }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = m.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                        color = if (sel) palette.onAccentLight else palette.textSecondary
                    )
                }
            }
        }

        // Hero ECG / Heartbeat Monitor Screen (tap screen or top-right icon for fullscreen!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(276.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.Black)
                .border(
                    1.dp,
                    if (wave.beatActive) NothingRed.copy(alpha = 0.75f) else palette.borderStrong,
                    RoundedCornerShape(24.dp)
                )
                .clickable { isFullscreen = true }
                .padding(14.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top telemetry strip + Fullscreen toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CH-1 · ${if (viewMode == WaveDisplayMode.SCOPE) "PCM SCOPE" else "QRS BEAT"}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = Color(0xFF8A8A8A)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${dbValue.roundToInt()} dBFS  ·  ${(wave.peak * 100).roundToInt()}% PK",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = if (wave.beatActive) NothingRed else Color(0xFF8A8A8A)
                        )
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1A1A1A))
                                .border(1.dp, Color(0xFF2E2E2E), CircleShape)
                                .clickable { isFullscreen = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Fullscreen,
                                contentDescription = "Fullscreen monitor",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                SpacerH(8.dp)

                when (viewMode) {
                    WaveDisplayMode.ECG -> EcgMonitorCanvas(
                        wave = wave,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                    WaveDisplayMode.SCOPE -> ScopeMonitorCanvas(
                        wave = wave,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                    WaveDisplayMode.DUAL -> {
                        EcgMonitorCanvas(
                            wave = wave,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1.15f)
                        )
                        SpacerH(8.dp)
                        ScopeMonitorCanvas(
                            wave = wave,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.85f)
                        )
                    }
                }

                SpacerH(6.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "← 2.0s WINDOW",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = Color(0xFF555555)
                    )
                    Text(
                        text = "LIVE EDGE →",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = if (wave.beatActive) NothingRed else Color(0xFF555555)
                    )
                }
            }
        }

        // Source & Transport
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
                val sel = settings.audioSource == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (sel) palette.textPrimary else palette.surface1)
                        .clickable { onSelectSource(mode) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (mode == AudioSourceMode.SYSTEM) "SYSTEM AUDIO" else "PARTY · MIC",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                        color = if (sel) palette.onAccentLight else palette.textSecondary
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            NothingPillButton(
                text = if (serviceStatus.running) "■ STOP" else "● START LIVE",
                onClick = onToggleLive,
                activeRed = serviceStatus.running,
                modifier = Modifier.weight(1.35f)
            )
            NothingPillButton(
                text = if (demoEnabled && !serviceStatus.running) "STOP DEMO" else "DEMO PULSE",
                onClick = { demoEnabled = !demoEnabled },
                primary = false,
                enabled = !serviceStatus.running,
                modifier = Modifier.weight(1f)
            )
        }

        // Real-time 6-band + Red LED energy bars synced to the ECG trace
        NothingCard {
            SectionLabel("Live Frequency Energy", trailing = "A1–A6")
            SpacerH(10.dp)
            val labels = listOf("A1 TREBLE", "A2 HI-MID", "A3 VOCALS", "A4 LO-MID", "A5 BASS", "A6 SUB")
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                for (i in 0 until 6) {
                    val v = (wave.bands.getOrNull(i) ?: 0f).coerceIn(0f, 1f)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = labels[i],
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = if (v > 0.25f) palette.textPrimary else palette.textMuted,
                            modifier = Modifier.weight(0.32f)
                        )
                        Box(
                            modifier = Modifier
                                .weight(0.56f)
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(palette.surface2)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(v.coerceAtLeast(0.02f))
                                    .height(8.dp)
                                    .clip(CircleShape)
                                    .background(if (v > 0.72f) NothingRed else palette.textPrimary)
                            )
                        }
                        Text(
                            text = "${(v * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = palette.textSecondary,
                            modifier = Modifier.weight(0.12f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EcgMonitorCanvas(wave: WaveSnapshot, modifier: Modifier = Modifier) {
    val samples = wave.ecg
    val beats = wave.beatMask

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h * 0.60f

        // Crisp medical ECG calibration grid
        val minorStep = 28f
        val gridMinor = Color(0xFF141414)
        val gridMajor = Color(0xFF232323)
        var gx = 0f
        var xi = 0
        while (gx <= w) {
            drawLine(if (xi % 4 == 0) gridMajor else gridMinor, Offset(gx, 0f), Offset(gx, h), 1f)
            gx += minorStep; xi++
        }
        var gy = 0f
        var yi = 0
        while (gy <= h) {
            drawLine(if (yi % 4 == 0) gridMajor else gridMinor, Offset(0f, gy), Offset(w, gy), 1f)
            gy += minorStep; yi++
        }
        // Zero baseline
        drawLine(Color(0xFF333333), Offset(0f, midY), Offset(w, midY), 1.4f)

        if (samples.size < 2) return@Canvas
        val dx = w / (samples.size - 1)
        val ampScale = h * 0.50f

        // Subtle red vertical fade area underneath beat spikes
        val glowPath = Path().apply {
            moveTo(0f, midY)
            for (i in samples.indices) {
                val x = i * dx
                val y = (midY - samples[i] * ampScale).coerceIn(4f, h - 4f)
                lineTo(x, y)
            }
            lineTo(w, midY)
            close()
        }
        drawPath(
            path = glowPath,
            brush = Brush.verticalGradient(
                colors = listOf(NothingRed.copy(alpha = if (wave.beatActive) 0.28f else 0.12f), Color.Transparent),
                startY = 0f,
                endY = h
            )
        )

        // Draw trace segment-by-segment so R-wave cardiac spikes glow in Nothing Red
        for (i in 1 until samples.size) {
            val x0 = (i - 1) * dx
            val y0 = (midY - samples[i - 1] * ampScale).coerceIn(4f, h - 4f)
            val x1 = i * dx
            val y1 = (midY - samples[i] * ampScale).coerceIn(4f, h - 4f)
            val isBeatSeg = beats.getOrNull(i) == true || beats.getOrNull(i - 1) == true
            val ageAlpha = (0.22f + 0.78f * (i.toFloat() / samples.size)).coerceIn(0.22f, 1f)

            if (isBeatSeg) {
                drawLine(
                    color = NothingRed.copy(alpha = 0.35f * ageAlpha),
                    start = Offset(x0, y0),
                    end = Offset(x1, y1),
                    strokeWidth = 9f,
                    cap = StrokeCap.Round
                )
            }
            drawLine(
                color = (if (isBeatSeg) NothingRed else Color.White).copy(alpha = ageAlpha),
                start = Offset(x0, y0),
                end = Offset(x1, y1),
                strokeWidth = if (isBeatSeg) 4.2f else 2.8f,
                cap = StrokeCap.Round
            )
        }

        // Leading glowing phosphor dot
        val lastY = (midY - samples.last() * ampScale).coerceIn(4f, h - 4f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(NothingRed.copy(alpha = 0.7f), Color.Transparent),
                center = Offset(w, lastY),
                radius = if (wave.beatActive) 22f else 13f
            ),
            radius = if (wave.beatActive) 22f else 13f,
            center = Offset(w, lastY)
        )
        drawCircle(color = Color.White, radius = 4.5f, center = Offset(w, lastY))
    }
}

@Composable
private fun ScopeMonitorCanvas(wave: WaveSnapshot, modifier: Modifier = Modifier) {
    val scope = wave.scope
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h / 2f

        drawLine(Color(0xFF262626), Offset(0f, midY), Offset(w, midY), 1.2f)
        if (scope.size < 2) return@Canvas

        val path = Path()
        val dx = w / (scope.size - 1)
        path.moveTo(0f, (midY - scope[0] * h * 0.44f).coerceIn(3f, h - 3f))
        for (i in 1 until scope.size - 1) {
            val cx = i * dx
            val cy = (midY - scope[i] * h * 0.44f).coerceIn(3f, h - 3f)
            val nx = (i + 1) * dx
            val ny = (midY - scope[i + 1] * h * 0.44f).coerceIn(3f, h - 3f)
            path.quadraticTo(cx, cy, (cx + nx) * 0.5f, (cy + ny) * 0.5f)
        }
        path.lineTo(w, (midY - scope.last() * h * 0.44f).coerceIn(3f, h - 3f))
        drawPath(
            path = path,
            color = if (wave.beatActive) NothingRed else Color.White,
            style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
