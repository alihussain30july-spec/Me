package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.AnalysisProgress
import com.example.model.VideoMetadata
import com.example.model.formatTimeMs
import com.example.ui.theme.BorderBright
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPeak
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricLime
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun AnalyzingScreen(
    progress: AnalysisProgress,
    metadata: VideoMetadata?,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "scan")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(24.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(86.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(ElectricLime.copy(alpha = 0.25f), Color.Transparent)
                    )
                )
                .border(1.5.dp, ElectricLime.copy(alpha = 0.7f), CircleShape)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = "Analyzing video",
                tint = ElectricLime,
                modifier = Modifier.size(38.dp)
            )
        }

        Spacer(Modifier.height(22.dp))

        Text(
            text = progress.phase.ifBlank { "Analyzing Video" },
            style = MaterialTheme.typography.headlineMedium.copy(color = TextPrimary),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = progress.detail.ifBlank { "Finding viral moments on-device..." },
            style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
            textAlign = TextAlign.Center
        )

        if (metadata != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "${metadata.displayName} • ${formatTimeMs(metadata.durationMs)} • ${metadata.effectiveWidth}×${metadata.effectiveHeight}",
                style = MaterialTheme.typography.labelSmall.copy(color = TextMuted),
                textAlign = TextAlign.Center
            )
        }

        Spacer(Modifier.height(26.dp))

        // Live scanning waveform visualizer
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(124.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(CarbonSurface)
                .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                .padding(14.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val mid = h * 0.5f
                val bars = 42
                val step = w / bars.toFloat()
                val barW = (step * 0.56f).coerceAtLeast(3f)

                val partials = progress.partialWindows
                for (i in 0 until bars) {
                    val x = i * step + (step - barW) * 0.5f
                    val frac = i.toFloat() / bars.toFloat()
                    val realAmp = if (partials.isNotEmpty()) {
                        val pIdx = (frac * partials.size).toInt().coerceIn(0, partials.lastIndex)
                        partials[pIdx].rmsEnergy.coerceAtLeast(0.1f)
                    } else 0f
                    val pulse = ((sin(phase + i * 0.42f) + 1f) * 0.5f) * 0.45f + 0.15f
                    val amp = if (realAmp > 0.11f) realAmp else pulse
                    val barH = amp * h * 0.85f
                    val col = when {
                        frac > progress.progress -> Color(0xFF2B3042)
                        amp > 0.78f -> CoralPeak
                        i % 3 == 0 -> ElectricCyan
                        else -> ElectricLime
                    }
                    drawRoundRect(
                        color = col,
                        topLeft = Offset(x, mid - barH * 0.5f),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f)
                    )
                }
            }
        }

        Spacer(Modifier.height(22.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "ON-DEVICE ANALYSIS",
                style = MaterialTheme.typography.labelSmall.copy(color = ElectricCyan)
            )
            Text(
                text = "${(progress.progress * 100).roundToInt()}%",
                style = MaterialTheme.typography.titleMedium.copy(
                    color = ElectricLime,
                    fontWeight = FontWeight.Bold
                )
            )
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progress.progress.coerceIn(0.02f, 1f) },
            color = ElectricLime,
            trackColor = CarbonSurface,
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
        )

        Spacer(Modifier.height(28.dp))

        OutlinedButton(
            onClick = onCancel,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary),
            border = androidx.compose.foundation.BorderStroke(1.dp, BorderBright),
            modifier = Modifier
                .height(48.dp)
                .testTag("cancel_analysis_button")
        ) {
            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(6.dp))
            Text("Cancel", style = MaterialTheme.typography.labelLarge)
        }
    }
}
