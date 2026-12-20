package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.MediaShareHelper
import com.example.model.ExportBitrate
import com.example.model.ExportFps
import com.example.model.ExportResult
import com.example.model.formatFileSize
import com.example.model.formatTimeMs
import com.example.ui.components.ElectricPrimaryButton
import com.example.ui.components.StatusPill
import com.example.ui.theme.BorderBright
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPeak
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricLime
import com.example.ui.theme.EmeraldGood
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.OnElectric
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.ClipFastUiState
import kotlin.math.roundToInt

@Composable
fun ExportScreen(
    state: ClipFastUiState,
    onSetFps: (ExportFps) -> Unit,
    onSetBitrate: (ExportBitrate) -> Unit,
    onBatchExport: () -> Unit,
    onCancelExport: () -> Unit,
    onSaveToGallery: (String) -> Unit,
    onGoClips: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = "Export Studio",
                        style = MaterialTheme.typography.headlineMedium.copy(color = TextPrimary)
                    )
                    Text(
                        text = "1080×1920 H.264 MP4 • On-device",
                        style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                    )
                }
                StatusPill(text = "ZERO WATERMARK", accent = EmeraldGood, icon = Icons.Rounded.Shield)
            }
        }

        // Export Settings Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = CarbonSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Output Spec", style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary))
                    Spacer(Modifier.height(10.dp))

                    // FPS selector
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ExportFps.entries.forEach { fps ->
                            val sel = state.exportFps == fps
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) ElectricLime else SlateElevated,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, if (sel) ElectricLime else BorderSubtle, RoundedCornerShape(12.dp))
                                    .clickable { onSetFps(fps) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = fps.label,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            color = if (sel) OnElectric else TextPrimary
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Bitrate selector
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ExportBitrate.entries.forEach { br ->
                            val sel = state.exportBitrate == br
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (sel) ElectricCyan.copy(alpha = 0.16f) else SlateElevated,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, if (sel) ElectricCyan else BorderSubtle, RoundedCornerShape(12.dp))
                                    .clickable { onSetBitrate(br) }
                                    .padding(vertical = 10.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        br.label,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            color = if (sel) ElectricCyan else TextPrimary
                                        )
                                    )
                                    Text(
                                        br.tag,
                                        style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                                    )
                                }
                            }
                        }
                    }

                    if (state.clips.isNotEmpty() && !state.exportProgress.active) {
                        Spacer(Modifier.height(14.dp))
                        ElectricPrimaryButton(
                            text = "Batch Export ${state.selectedBatchCount} Selected Clips",
                            icon = Icons.Rounded.Download,
                            enabled = state.selectedBatchCount > 0,
                            onClick = onBatchExport,
                            testTag = "export_tab_batch_button",
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Active Export Progress
        if (state.exportProgress.active) {
            item {
                val p = state.exportProgress
                val overall = ((p.currentClipIndex + p.currentClipProgress) / p.totalClips.coerceAtLeast(1)).coerceIn(0f, 1f)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = ElectricLime.copy(alpha = 0.08f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ElectricLime.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Exporting ${p.currentClipIndex + 1} of ${p.totalClips}",
                                    style = MaterialTheme.typography.titleMedium.copy(color = ElectricLime)
                                )
                                Text(
                                    text = p.currentClipTitle,
                                    style = MaterialTheme.typography.bodySmall.copy(color = TextPrimary),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = onCancelExport,
                                modifier = Modifier.testTag("cancel_export_button")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cancel export", tint = CoralPeak)
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { p.currentClipProgress.coerceIn(0.02f, 1f) },
                            color = ElectricLime,
                            trackColor = ObsidianDeep,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(p.phase, style = MaterialTheme.typography.labelSmall.copy(color = TextSecondary))
                            Text(
                                "${(overall * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    color = ElectricLime,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }
            }
        }

        // Exported Results Header
        item {
            Text(
                text = "Ready To Post (${state.exportResults.size})",
                style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary)
            )
        }

        if (state.exportResults.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CarbonSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(Icons.Rounded.PlayCircle, contentDescription = null, tint = TextMuted, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "No exported clips yet",
                            style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Export any detected highlight to get a clean 1080×1920 MP4 ready for Shorts, Reels & TikTok.",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextMuted),
                            textAlign = TextAlign.Center
                        )
                        if (state.clips.isNotEmpty()) {
                            Spacer(Modifier.height(14.dp))
                            OutlinedButton(
                                onClick = onGoClips,
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, BorderBright),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Browse Detected Clips")
                            }
                        }
                    }
                }
            }
        } else {
            items(state.exportResults, key = { it.id }) { res ->
                ExportedClipCard(
                    result = res,
                    onSaveGallery = { onSaveToGallery(res.id) },
                    onShareTarget = { target ->
                        val ok = MediaShareHelper.shareClip(
                            context = context,
                            file = res.outputFile,
                            captionText = "${res.title}\n${res.hashtagsText}",
                            target = target
                        )
                        if (!ok) onMessage("Could not open share sheet.")
                    },
                    onCopyMeta = {
                        MediaShareHelper.copyToClipboard(
                            context,
                            "Post Caption",
                            "${res.title}\n\n${res.description}\n\n${res.hashtagsText}"
                        )
                        onMessage("Copied title, description & hashtags!")
                    }
                )
            }
        }
    }
}

@Composable
private fun ExportedClipCard(
    result: ExportResult,
    onSaveGallery: () -> Unit,
    onShareTarget: (MediaShareHelper.ShareTarget) -> Unit,
    onCopyMeta: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CarbonSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(EmeraldGood.copy(alpha = 0.14f))
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldGood, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        result.title,
                        style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${result.width}×${result.height} • ${result.fps} fps • ${formatTimeMs(result.durationMs)} • ${formatFileSize(result.fileSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                    )
                }
                IconButton(onClick = onCopyMeta) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy caption", tint = ElectricCyan)
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = result.hashtagsText,
                style = MaterialTheme.typography.bodySmall.copy(color = ElectricCyan),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(12.dp))

            // Save to Gallery
            Button(
                onClick = onSaveGallery,
                enabled = result.savedToGalleryUri == null,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (result.savedToGalleryUri != null) EmeraldGood.copy(alpha = 0.2f) else ElectricLime,
                    contentColor = if (result.savedToGalleryUri != null) EmeraldGood else OnElectric,
                    disabledContainerColor = EmeraldGood.copy(alpha = 0.18f),
                    disabledContentColor = EmeraldGood
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("save_gallery_button")
            ) {
                Icon(
                    imageVector = if (result.savedToGalleryUri != null) Icons.Rounded.CheckCircle else Icons.Rounded.SaveAlt,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (result.savedToGalleryUri != null) "Saved to Gallery (Movies/ClipFast)" else "Save to Gallery",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Spacer(Modifier.height(10.dp))

            // Quick Share Targets
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                MediaShareHelper.ShareTarget.entries.forEach { target ->
                    OutlinedButton(
                        onClick = { onShareTarget(target) },
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, BorderBright),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        if (target == MediaShareHelper.ShareTarget.SYSTEM) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                        }
                        Text(
                            target.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
