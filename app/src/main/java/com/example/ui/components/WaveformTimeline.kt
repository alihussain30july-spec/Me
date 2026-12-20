package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.AnalysisWindow
import com.example.model.SilenceRange
import com.example.model.formatTimeMs
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPeak
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricLime
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlin.math.abs

private enum class DragTarget { NONE, START, END }

@Composable
fun WaveformTimeline(
    windows: List<AnalysisWindow>,
    silenceRanges: List<SilenceRange>,
    durationMs: Long,
    trimStartMs: Long,
    trimEndMs: Long,
    playheadMs: Long,
    interactive: Boolean,
    onTrimChange: (startMs: Long, endMs: Long) -> Unit = { _, _ -> },
    onSeek: (timeMs: Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val safeDuration = durationMs.coerceAtLeast(1000L)
    val latestStart by rememberUpdatedState(trimStartMs)
    val latestEnd by rememberUpdatedState(trimEndMs)
    var dragTarget by remember { mutableStateOf(DragTarget.NONE) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianDeep)
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (interactive) 88.dp else 56.dp)
                .testTag(if (interactive) "trim_waveform_timeline" else "overview_waveform")
                .pointerInput(interactive, safeDuration) {
                    if (!interactive) return@pointerInput
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onSeek((frac * safeDuration).toLong())
                    }
                }
                .pointerInput(interactive, safeDuration) {
                    if (!interactive) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val startX = (latestStart.toFloat() / safeDuration) * size.width
                            val endX = (latestEnd.toFloat() / safeDuration) * size.width
                            val dStart = abs(offset.x - startX)
                            val dEnd = abs(offset.x - endX)
                            val handleHitPx = 44.dp.toPx()
                            dragTarget = when {
                                dStart <= handleHitPx && dStart <= dEnd -> DragTarget.START
                                dEnd <= handleHitPx -> DragTarget.END
                                else -> if (dStart < dEnd) DragTarget.START else DragTarget.END
                            }
                        },
                        onDragEnd = { dragTarget = DragTarget.NONE },
                        onDragCancel = { dragTarget = DragTarget.NONE },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            val t = (frac * safeDuration).toLong()
                            val minSpan = 2000L.coerceAtMost(safeDuration)
                            when (dragTarget) {
                                DragTarget.START -> {
                                    val ns = t.coerceIn(0L, (latestEnd - minSpan).coerceAtLeast(0L))
                                    onTrimChange(ns, latestEnd)
                                }
                                DragTarget.END -> {
                                    val ne = t.coerceIn((latestStart + minSpan).coerceAtMost(safeDuration), safeDuration)
                                    onTrimChange(latestStart, ne)
                                }
                                DragTarget.NONE -> Unit
                            }
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val midY = h * 0.5f

                // Draw silence bands
                for (sil in silenceRanges) {
                    val sx = (sil.startMs.toFloat() / safeDuration) * w
                    val ex = (sil.endMs.toFloat() / safeDuration) * w
                    drawRect(
                        color = Color(0xFF1F2230).copy(alpha = 0.7f),
                        topLeft = Offset(sx, 4f),
                        size = Size((ex - sx).coerceAtLeast(2f), h - 8f)
                    )
                }

                // Draw waveform bars
                val barCount = windows.size.coerceAtLeast(1)
                val step = w / barCount.toFloat()
                val barW = (step * 0.62f).coerceIn(2f, 8f)

                val trimStartX = (trimStartMs.toFloat() / safeDuration) * w
                val trimEndX = (trimEndMs.toFloat() / safeDuration) * w

                windows.forEachIndexed { idx, win ->
                    val x = idx * step + (step - barW) * 0.5f
                    val inSelection = x + barW >= trimStartX && x <= trimEndX
                    val amp = (win.rmsEnergy * 0.72f + win.peakEnergy * 0.28f).coerceIn(0.08f, 1f)
                    val barH = (amp * h * 0.78f).coerceAtLeast(6f)
                    val color = when {
                        !inSelection -> Color(0xFF33394D)
                        win.peakEnergy >= 0.74f -> CoralPeak
                        win.cheerScore >= 0.72f -> ElectricCyan
                        else -> ElectricLime
                    }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(x, midY - barH * 0.5f),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f)
                    )
                }

                // Selected region highlight overlay + handles
                if (interactive) {
                    // Dim outside trim
                    drawRect(
                        color = CarbonSurface.copy(alpha = 0.6f),
                        topLeft = Offset(0f, 0f),
                        size = Size(trimStartX.coerceAtLeast(0f), h)
                    )
                    drawRect(
                        color = CarbonSurface.copy(alpha = 0.6f),
                        topLeft = Offset(trimEndX.coerceAtMost(w), 0f),
                        size = Size((w - trimEndX).coerceAtLeast(0f), h)
                    )

                    // Top/bottom lime rails
                    val selW = (trimEndX - trimStartX).coerceAtLeast(4f)
                    drawRect(
                        color = ElectricLime,
                        topLeft = Offset(trimStartX, 0f),
                        size = Size(selW, 4f)
                    )
                    drawRect(
                        color = ElectricLime,
                        topLeft = Offset(trimStartX, h - 4f),
                        size = Size(selW, 4f)
                    )

                    // Left drag handle
                    val handleW = 14.dp.toPx()
                    drawRoundRect(
                        color = ElectricLime,
                        topLeft = Offset((trimStartX - handleW * 0.3f).coerceIn(0f, w - handleW), 0f),
                        size = Size(handleW, h),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                    drawRoundRect(
                        color = Color(0xFF0A0C06),
                        topLeft = Offset((trimStartX + handleW * 0.1f).coerceIn(2f, w - 6f), h * 0.3f),
                        size = Size(3.dp.toPx(), h * 0.4f),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )

                    // Right drag handle
                    drawRoundRect(
                        color = ElectricLime,
                        topLeft = Offset((trimEndX - handleW * 0.7f).coerceIn(0f, w - handleW), 0f),
                        size = Size(handleW, h),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    )
                    drawRoundRect(
                        color = Color(0xFF0A0C06),
                        topLeft = Offset((trimEndX - handleW * 0.3f).coerceIn(2f, w - 6f), h * 0.3f),
                        size = Size(3.dp.toPx(), h * 0.4f),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )

                    // Playhead
                    val playX = ((playheadMs.toFloat() / safeDuration) * w).coerceIn(0f, w)
                    drawLine(
                        color = Color.White,
                        start = Offset(playX, 0f),
                        end = Offset(playX, h),
                        strokeWidth = 3f
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 5.dp.toPx(),
                        center = Offset(playX, 5.dp.toPx())
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (interactive) "IN ${formatTimeMs(trimStartMs)}" else "00:00",
                style = MaterialTheme.typography.labelSmall.copy(color = if (interactive) ElectricLime else TextMuted)
            )
            if (interactive) {
                Text(
                    text = "CLIP ${formatTimeMs(trimEndMs - trimStartMs)}",
                    style = MaterialTheme.typography.labelSmall.copy(color = TextPrimary)
                )
            } else {
                Text(
                    text = "PEAKS • SPEECH • SILENCE",
                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                )
            }
            Text(
                text = if (interactive) "OUT ${formatTimeMs(trimEndMs)}" else formatTimeMs(safeDuration),
                style = MaterialTheme.typography.labelSmall.copy(color = if (interactive) ElectricLime else TextMuted)
            )
        }
    }
}
