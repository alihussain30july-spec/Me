package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.MediaShareHelper
import com.example.model.ViralClip
import com.example.model.formatTimeMs
import com.example.ui.components.CopyableMetaRow
import com.example.ui.components.ElectricPrimaryButton
import com.example.ui.components.ScoreMetricChip
import com.example.ui.components.StatusPill
import com.example.ui.components.ViralityScoreRing
import com.example.ui.components.WaveformTimeline
import com.example.ui.theme.BorderBright
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CarbonSurface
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

@Composable
fun ClipsScreen(
    state: ClipFastUiState,
    onEditClip: (String) -> Unit,
    onExportClip: (String) -> Unit,
    onBatchExport: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onEnhanceClipAi: (String) -> Unit,
    onGoImport: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    if (state.clips.isEmpty() || state.metadata == null) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = modifier
                .fillMaxSize()
                .background(ObsidianBg)
                .padding(24.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_clips),
                contentDescription = "No clips yet",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .height(210.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp))
            )
            Spacer(Modifier.height(22.dp))
            Text(
                text = "No Clips Detected Yet",
                style = MaterialTheme.typography.headlineSmall.copy(color = TextPrimary)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Import any video or stream recording. ClipFast scans audio spikes, cheering, speech & scene cuts on-device to find the top viral moments.",
                style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            ElectricPrimaryButton(
                text = "Import a Video",
                icon = Icons.Rounded.FileUpload,
                onClick = onGoImport,
                testTag = "empty_go_import_button",
                modifier = Modifier.fillMaxWidth(0.75f)
            )
        }
        return
    }

    val metadata = state.metadata
    val allSelected = state.selectedBatchCount == state.clips.size

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        // Header + Batch Export Controls
        item {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${state.clips.size} Viral Moments",
                            style = MaterialTheme.typography.headlineMedium.copy(color = TextPrimary)
                        )
                        Text(
                            text = "${metadata.displayName} • ${formatTimeMs(metadata.durationMs)} • ${metadata.effectiveWidth}×${metadata.effectiveHeight}",
                            style = MaterialTheme.typography.bodySmall.copy(color = TextMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    StatusPill(text = "SORTED", accent = ElectricLime, icon = Icons.Rounded.Bolt)
                }

                Spacer(Modifier.height(12.dp))

                // Full-video energy overview bar
                WaveformTimeline(
                    windows = state.windows,
                    silenceRanges = state.silenceRanges,
                    durationMs = metadata.durationMs,
                    trimStartMs = state.selectedClip?.startMs ?: 0L,
                    trimEndMs = state.selectedClip?.endMs ?: metadata.durationMs,
                    playheadMs = 0L,
                    interactive = false
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(
                        onClick = { onSelectAll(!allSelected) },
                        modifier = Modifier.testTag("toggle_select_all_button")
                    ) {
                        Icon(
                            imageVector = if (allSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (allSelected) ElectricLime else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (allSelected) "Deselect All" else "Select All (${state.clips.size})",
                            style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary)
                        )
                    }

                    Button(
                        onClick = onBatchExport,
                        enabled = state.selectedBatchCount > 0,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricLime,
                            contentColor = OnElectric
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("batch_export_button")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Export All (${state.selectedBatchCount})",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        // Viral Clip Cards
        items(state.clips, key = { it.id }) { clip ->
            ViralClipCard(
                clip = clip,
                aiBusy = state.aiBusyClipId == clip.id,
                onEdit = { onEditClip(clip.id) },
                onExport = { onExportClip(clip.id) },
                onToggleSelect = { onToggleSelect(clip.id) },
                onEnhanceAi = { onEnhanceClipAi(clip.id) },
                onCopyTitle = {
                    MediaShareHelper.copyToClipboard(context, "Clip Title", clip.title)
                    onMessage("Copied title!")
                },
                onCopyMeta = {
                    val full = "${clip.title}\n\n${clip.description}\n\n${clip.hashtagsText}"
                    MediaShareHelper.copyToClipboard(context, "Clip Caption", full)
                    onMessage("Copied title, description & hashtags!")
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ViralClipCard(
    clip: ViralClip,
    aiBusy: Boolean,
    onEdit: () -> Unit,
    onExport: () -> Unit,
    onToggleSelect: () -> Unit,
    onEnhanceAi: () -> Unit,
    onCopyTitle: () -> Unit,
    onCopyMeta: () -> Unit
) {
    val borderColor = if (clip.isSelectedForBatch) ElectricLime.copy(alpha = 0.45f) else BorderSubtle

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = CarbonSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .testTag("clip_card_${clip.index}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                // Vertical Thumbnail Preview
                Box(
                    modifier = Modifier
                        .width(86.dp)
                        .height(132.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianDeep)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                        .clickable(onClick = onEdit)
                ) {
                    if (clip.thumbnail != null) {
                        Image(
                            bitmap = clip.thumbnail.asImageBitmap(),
                            contentDescription = "Clip ${clip.index} thumbnail",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(Icons.Rounded.Movie, contentDescription = null, tint = TextMuted)
                        }
                    }

                    // Duration Pill
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = formatTimeMs(clip.durationMs),
                            style = MaterialTheme.typography.labelSmall.copy(color = Color.White)
                        )
                    }

                    // Batch checkbox top-left
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .size(48.dp)
                            .clickable(onClick = onToggleSelect)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.65f))
                        ) {
                            Icon(
                                imageVector = if (clip.isSelectedForBatch) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = "Toggle batch export selection",
                                tint = if (clip.isSelectedForBatch) ElectricLime else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "#${clip.index} • ${formatTimeMs(clip.startMs)}–${formatTimeMs(clip.endMs)}",
                                    style = MaterialTheme.typography.labelSmall.copy(color = ElectricCyan)
                                )
                                if (clip.aiEnhanced) {
                                    Spacer(Modifier.width(6.dp))
                                    StatusPill(text = "AI", accent = EmeraldGood)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = clip.title,
                                style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        ViralityScoreRing(score = clip.viralityScore, size = 50.dp)
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = clip.hookReason,
                        style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary),
                        maxLines = 2
                    )

                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ScoreMetricChip("ENERGY", clip.breakdown.energy)
                        ScoreMetricChip("PEAK", clip.breakdown.peaks)
                        ScoreMetricChip("HOOK", clip.breakdown.hook)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Copyable hashtags & caption pack
            CopyableMetaRow(
                label = "Title, Desc & Hashtags",
                content = "${clip.title} — ${clip.hashtagsText}",
                onCopy = onCopyMeta,
                testTag = "copy_clip_meta_${clip.index}",
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(12.dp))

            // Action Buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onEnhanceAi,
                    enabled = !aiBusy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = SlateElevated,
                        contentColor = ElectricCyan
                    ),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.4f)),
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("ai_enhance_clip_${clip.index}")
                ) {
                    if (aiBusy) {
                        CircularProgressIndicator(
                            color = ElectricCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = "AI enhance", modifier = Modifier.size(16.dp))
                    }
                }

                OutlinedButton(
                    onClick = onEdit,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderBright),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("edit_clip_${clip.index}")
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Edit", style = MaterialTheme.typography.labelLarge)
                }

                Button(
                    onClick = onExport,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricLime,
                        contentColor = OnElectric
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("quick_export_clip_${clip.index}")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
