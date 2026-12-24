package com.delip.glyphstudio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.delip.glyphstudio.ui.theme.LocalGlyphPalette
import com.delip.glyphstudio.ui.theme.NothingRed
import kotlin.math.abs

@Composable
fun WaveformTrimmer(
    peaks: FloatArray,
    durationMs: Long,
    trimStartMs: Long,
    trimEndMs: Long,
    playheadMs: Long,
    zoomLevel: Int,
    onTrimChange: (startMs: Long, endMs: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalGlyphPalette.current
    val currentStart by rememberUpdatedState(trimStartMs)
    val currentEnd by rememberUpdatedState(trimEndMs)
    val currentDuration by rememberUpdatedState(durationMs.coerceAtLeast(1L))
    var draggingMode by remember { mutableFloatStateOf(0f) } // -1 start, 1 end, 0 pan

    val windowMs = (currentDuration / zoomLevel.coerceAtLeast(1)).coerceAtLeast(1000L)
    val centerMs = (currentStart + currentEnd) / 2L
    val viewStartMs = (centerMs - windowMs / 2L).coerceIn(0L, (currentDuration - windowMs).coerceAtLeast(0L))
    val viewEndMs = (viewStartMs + windowMs).coerceAtMost(currentDuration)
    val curViewStart by rememberUpdatedState(viewStartMs)
    val curViewEnd by rememberUpdatedState(viewEndMs)

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(palette.background)
                .border(1.dp, palette.borderStrong, RoundedCornerShape(14.dp))
                .pointerInput(zoomLevel, durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val span = (curViewEnd - curViewStart).coerceAtLeast(1L).toFloat()
                            val startX = ((currentStart - curViewStart) / span) * w
                            val endX = ((currentEnd - curViewStart) / span) * w
                            val dStart = abs(offset.x - startX)
                            val dEnd = abs(offset.x - endX)
                            draggingMode = when {
                                dStart < 56f && dStart <= dEnd -> -1f
                                dEnd < 56f -> 1f
                                else -> 0f
                            }
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val span = (curViewEnd - curViewStart).coerceAtLeast(1L).toFloat()
                            val deltaMs = ((dragAmount / w) * span).toLong()
                            val minLen = 1000L.coerceAtMost(currentDuration)
                            when (draggingMode) {
                                -1f -> {
                                    val nextStart = (currentStart + deltaMs).coerceIn(0L, (currentEnd - minLen).coerceAtLeast(0L))
                                    onTrimChange(nextStart, currentEnd)
                                }
                                1f -> {
                                    val nextEnd = (currentEnd + deltaMs).coerceIn((currentStart + minLen).coerceAtMost(currentDuration), currentDuration)
                                    onTrimChange(currentStart, nextEnd)
                                }
                                else -> {
                                    val len = currentEnd - currentStart
                                    val nextStart = (currentStart + deltaMs).coerceIn(0L, (currentDuration - len).coerceAtLeast(0L))
                                    onTrimChange(nextStart, nextStart + len)
                                }
                            }
                        }
                    )
                }
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            ) {
                if (peaks.isEmpty()) return@Canvas
                val w = size.width
                val h = size.height
                val midY = h / 2f
                val span = (viewEndMs - viewStartMs).coerceAtLeast(1L).toFloat()

                val startFrac = (trimStartMs - viewStartMs) / span
                val endFrac = (trimEndMs - viewStartMs) / span
                val startX = (startFrac * w).coerceIn(0f, w)
                val endX = (endFrac * w).coerceIn(0f, w)

                // Selected region tint
                if (endX > startX) {
                    drawRoundRect(
                        color = palette.textPrimary.copy(alpha = 0.08f),
                        topLeft = Offset(startX, 0f),
                        size = Size(endX - startX, h),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                }

                // Waveform bars
                val barCount = 72
                val stepW = w / barCount
                val barW = (stepW * 0.56f).coerceAtLeast(2f)
                for (i in 0 until barCount) {
                    val tMs = viewStartMs + ((i.toFloat() / barCount) * span).toLong()
                    val peakIdx = ((tMs.toFloat() / durationMs.coerceAtLeast(1L)) * (peaks.size - 1))
                        .toInt().coerceIn(0, peaks.lastIndex)
                    val amp = peaks[peakIdx].coerceIn(0.06f, 1f)
                    val barH = amp * h * 0.88f
                    val inSelection = tMs in trimStartMs..trimEndMs
                    drawRoundRect(
                        color = if (inSelection) palette.textPrimary else palette.textMuted.copy(alpha = 0.45f),
                        topLeft = Offset(i * stepW, midY - barH / 2f),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }

                // Start/End handles
                listOf(startX, endX).forEach { hx ->
                    drawLine(
                        color = palette.textPrimary,
                        start = Offset(hx, 0f),
                        end = Offset(hx, h),
                        strokeWidth = 4f
                    )
                    drawCircle(
                        color = palette.textPrimary,
                        radius = 7f,
                        center = Offset(hx, 0f)
                    )
                    drawCircle(
                        color = palette.textPrimary,
                        radius = 7f,
                        center = Offset(hx, h)
                    )
                }

                // Playhead needle in Nothing Red
                if (playheadMs in viewStartMs..viewEndMs) {
                    val px = ((playheadMs - viewStartMs) / span) * w
                    drawLine(
                        color = NothingRed,
                        start = Offset(px, -4f),
                        end = Offset(px, h + 4f),
                        strokeWidth = 3f
                    )
                }
            }
        }

        SpacerH(6.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "IN ${formatMs(trimStartMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary
            )
            Text(
                text = "LEN ${formatMs(trimEndMs - trimStartMs)}",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textPrimary
            )
            Text(
                text = "OUT ${formatMs(trimEndMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary
            )
        }
    }
}

fun formatMs(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val totalSec = safe / 1000L
    val min = totalSec / 60L
    val sec = totalSec % 60L
    val tenths = (safe % 1000L) / 100L
    return "%02d:%02d.%d".format(min, sec, tenths)
}
