package com.delip.glyphstudio.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.delip.glyphstudio.ui.theme.LocalGlyphPalette
import com.delip.glyphstudio.ui.theme.NothingRed
import kotlin.math.roundToInt

@Composable
fun DotGridBackground(
    modifier: Modifier = Modifier,
    spacing: Dp = 18.dp,
    dotRadius: Dp = 1.dp
) {
    val palette = LocalGlyphPalette.current
    Canvas(modifier = modifier) {
        val step = spacing.toPx()
        val r = dotRadius.toPx()
        var y = step / 2f
        while (y < size.height) {
            var x = step / 2f
            while (x < size.width) {
                drawCircle(color = palette.dotGrid, radius = r, center = Offset(x, y))
                x += step
            }
            y += step
        }
    }
}

@Composable
fun NothingCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    elevated: Boolean = false,
    borderColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalGlyphPalette.current
    val bg = if (elevated) palette.surface2 else palette.surface1
    val stroke = borderColor ?: palette.borderStrong
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = bg,
        shape = RoundedCornerShape(cornerRadius),
        border = BorderStroke(1.dp, stroke),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun SectionLabel(text: String, trailing: String? = null, modifier: Modifier = Modifier) {
    val palette = LocalGlyphPalette.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = palette.textSecondary
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                color = palette.textPrimary
            )
        }
    }
}

@Composable
fun NothingSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    accentWhenOn: Boolean = false
) {
    val palette = LocalGlyphPalette.current
    val trackColor by animateColorAsState(
        targetValue = when {
            checked && accentWhenOn -> palette.accentRed
            checked -> palette.textPrimary
            else -> palette.surface2
        },
        animationSpec = tween(160),
        label = "switchTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = when {
            checked && accentWhenOn -> Color.White
            checked -> palette.onAccentLight
            else -> palette.textSecondary
        },
        animationSpec = tween(160),
        label = "switchThumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 3.dp,
        animationSpec = tween(160),
        label = "switchOffset"
    )
    Box(
        modifier = modifier
            .width(48.dp)
            .height(28.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(1.dp, if (checked) trackColor else palette.borderStrong, CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(22.dp)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

@Composable
fun NothingChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dotColor: Color? = null
) {
    val palette = LocalGlyphPalette.current
    val bg = if (selected) palette.textPrimary else palette.surface2
    val fg = if (selected) palette.onAccentLight else palette.textPrimary
    val border = if (selected) palette.textPrimary else palette.borderStrong
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
fun NothingPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    activeRed: Boolean = false,
    enabled: Boolean = true
) {
    val palette = LocalGlyphPalette.current
    val bg = when {
        !enabled -> palette.surface2.copy(alpha = 0.5f)
        activeRed -> palette.accentRed
        primary -> palette.textPrimary
        else -> palette.surface2
    }
    val fg = when {
        !enabled -> palette.textMuted
        activeRed -> Color.White
        primary -> palette.onAccentLight
        else -> palette.textPrimary
    }
    val border = when {
        !enabled -> palette.borderSubtle
        activeRed -> palette.accentRed
        primary -> palette.textPrimary
        else -> palette.borderStrong
    }
    Box(
        modifier = modifier
            .height(50.dp)
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, letterSpacing = 1.2.sp),
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun NothingSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueLabel: String = "${(value * 100f).roundToInt()}%",
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlyphPalette.current
    Column(modifier = modifier.fillMaxWidth()) {
        SectionLabel(text = label, trailing = valueLabel)
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = palette.textPrimary,
                activeTrackColor = palette.textPrimary,
                inactiveTrackColor = palette.surface2,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent
            ),
            modifier = Modifier.height(34.dp)
        )
    }
}

@Composable
fun StatusDot(active: Boolean, label: String, modifier: Modifier = Modifier) {
    val palette = LocalGlyphPalette.current
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(palette.surface2)
            .border(1.dp, if (active) palette.accentRed.copy(alpha = 0.7f) else palette.borderStrong, CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (active) NothingRed else palette.textMuted)
        )
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = if (active) palette.textPrimary else palette.textSecondary
        )
    }
}

/**
 * Hardware-accurate Nothing Phone (4a) rear preview:
 * - Camera pill island on the left
 * - Vertical Glyph Bar on the right: 6 white squares (3×3 mini-LEDs each = A1..A6)
 *   + 1 bottom red recording indicator square (3×3 mini-LEDs)
 */
@Composable
fun Phone4aPreviewCanvas(
    zones: List<Float>,
    redLed: Float,
    modifier: Modifier = Modifier,
    showZoneLabels: Boolean = true,
    compact: Boolean = false
) {
    val palette = LocalGlyphPalette.current
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier
                .width(if (compact) 110.dp else 196.dp)
                .height(if (compact) 190.dp else 296.dp)
        ) {
            val w = size.width
            val h = size.height

            // Rear chassis silhouette
            val bodyRadius = w * 0.16f
            drawRoundRect(
                color = palette.surface1,
                topLeft = Offset(2f, 2f),
                size = Size(w - 4f, h - 4f),
                cornerRadius = CornerRadius(bodyRadius, bodyRadius)
            )
            drawRoundRect(
                color = palette.borderStrong,
                topLeft = Offset(2f, 2f),
                size = Size(w - 4f, h - 4f),
                cornerRadius = CornerRadius(bodyRadius, bodyRadius),
                style = Stroke(width = if (compact) 1.5f else 2.5f)
            )

            // Camera pill silhouette (left side of upper back)
            val camW = w * 0.44f
            val camH = h * 0.145f
            val camX = w * 0.13f
            val camY = h * 0.10f
            drawRoundRect(
                color = palette.background,
                topLeft = Offset(camX, camY),
                size = Size(camW, camH),
                cornerRadius = CornerRadius(camH / 2f, camH / 2f)
            )
            drawRoundRect(
                color = palette.borderSubtle,
                topLeft = Offset(camX, camY),
                size = Size(camW, camH),
                cornerRadius = CornerRadius(camH / 2f, camH / 2f),
                style = Stroke(width = 1.5f)
            )
            val lensR = camH * 0.25f
            listOf(0.28f, 0.72f).forEach { frac ->
                val cx = camX + camW * frac
                val cy = camY + camH * 0.5f
                drawCircle(color = palette.surface2, radius = lensR, center = Offset(cx, cy))
                drawCircle(color = palette.borderStrong, radius = lensR, center = Offset(cx, cy), style = Stroke(1.2f))
                drawCircle(color = palette.background, radius = lensR * 0.48f, center = Offset(cx, cy))
            }

            // Internal ribbon line aesthetic (pure Nothing industrial detail)
            drawRoundRect(
                color = palette.borderSubtle,
                topLeft = Offset(w * 0.14f, h * 0.31f),
                size = Size(w * 0.48f, h * 0.54f),
                cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                style = Stroke(width = 1f)
            )
            drawCircle(
                color = palette.borderSubtle,
                radius = w * 0.16f,
                center = Offset(w * 0.38f, h * 0.56f),
                style = Stroke(width = 1f)
            )

            // Vertical Glyph Bar (right side): 6 white squares (A1..A6) + 1 red base square
            val sqSize = w * 0.115f
            val gap = h * 0.017f
            val barX = w * 0.745f
            val startY = h * 0.14f

            // Housing rail
            val totalBarH = sqSize * 7f + gap * 6f
            drawRoundRect(
                color = palette.background,
                topLeft = Offset(barX - 6f, startY - 6f),
                size = Size(sqSize + 12f, totalBarH + 12f),
                cornerRadius = CornerRadius(sqSize * 0.38f, sqSize * 0.38f)
            )
            drawRoundRect(
                color = palette.borderSubtle,
                topLeft = Offset(barX - 6f, startY - 6f),
                size = Size(sqSize + 12f, totalBarH + 12f),
                cornerRadius = CornerRadius(sqSize * 0.38f, sqSize * 0.38f),
                style = Stroke(width = 1.2f)
            )

            for (i in 0 until 7) {
                val isRed = i == 6
                val intensity = if (isRed) redLed.coerceIn(0f, 1f) else (if (i < zones.size) zones[i] else 0f).coerceIn(0f, 1f)
                val y = startY + i * (sqSize + gap)
                val center = Offset(barX + sqSize / 2f, y + sqSize / 2f)

                val baseColor = if (isRed) NothingRed else palette.ledOn
                // Soft LED bloom glow
                if (intensity > 0.04f) {
                    val glowR = sqSize * (0.95f + 0.9f * intensity)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(baseColor.copy(alpha = 0.55f * intensity), Color.Transparent),
                            center = center,
                            radius = glowR
                        ),
                        radius = glowR,
                        center = center
                    )
                }

                // Square outer diffuser
                val sqColor = if (intensity > 0.01f) {
                    androidx.compose.ui.graphics.lerp(palette.ledOff, baseColor, intensity)
                } else {
                    if (isRed) Color(0xFF2B1214) else palette.ledOff
                }
                drawRoundRect(
                    color = sqColor,
                    topLeft = Offset(barX, y),
                    size = Size(sqSize, sqSize),
                    cornerRadius = CornerRadius(sqSize * 0.16f, sqSize * 0.16f)
                )

                // Subtle 3×3 mini-LED dot matrix detail inside each square (9 LEDs × 7 = 63!)
                val cell = sqSize / 3f
                val dotR = cell * 0.24f
                for (r in 0 until 3) {
                    for (c in 0 until 3) {
                        val dx = barX + (c + 0.5f) * cell
                        val dy = y + (r + 0.5f) * cell
                        val dotColor = if (intensity > 0.08f) {
                            Color.White.copy(alpha = (0.35f + 0.65f * intensity).coerceIn(0f, 1f))
                        } else {
                            if (isRed) Color(0xFF4D1A1D) else Color(0xFF2A2A2A)
                        }
                        drawCircle(color = dotColor, radius = dotR, center = Offset(dx, dy))
                    }
                }

                // Exact center-aligned hardware zone label (A1..A6 / REC)
                if (showZoneLabels && !compact) {
                    val label = if (isRed) "REC" else "A${i + 1}"
                    val labelColor = when {
                        isRed && intensity > 0.15f -> NothingRed
                        intensity > 0.15f -> palette.textPrimary
                        else -> palette.textMuted
                    }
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = labelColor.toArgb()
                        textSize = 10.sp.toPx()
                        typeface = android.graphics.Typeface.MONOSPACE
                        letterSpacing = 0.06f
                    }
                    val fm = paint.fontMetrics
                    val baseline = center.y - (fm.ascent + fm.descent) / 2f
                    drawContext.canvas.nativeCanvas.drawText(
                        label,
                        w + 12.dp.toPx(),
                        baseline,
                        paint
                    )
                }
            }
        }
    }
}

@Composable
fun MiniGlyphBars(
    bars: List<Float>,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp
) {
    val palette = LocalGlyphPalette.current
    Row(
        modifier = modifier.height(height),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        val count = 6
        for (i in 0 until count) {
            val v = (if (i < bars.size) bars[i] else 0.15f).coerceIn(0.12f, 1f)
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(height * v)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (v > 0.65f) palette.textPrimary else palette.textSecondary)
            )
        }
    }
}

@Composable
fun SpacerH(height: Dp) = Spacer(modifier = Modifier.height(height))
