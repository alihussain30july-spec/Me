package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.formatFileSize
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
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.ClipFastUiState

@Composable
fun ImportScreen(
    state: ClipFastUiState,
    onVideoPicked: (android.net.Uri) -> Unit,
    onUrlChanged: (String) -> Unit,
    onUrlImport: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenClips: () -> Unit,
    onOpenExports: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Zero-permission Android Photo Picker for videos
    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onVideoPicked(uri)
    }

    // Fallback SAF picker for large downloads / stream files stored outside MediaStore
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onVideoPicked(uri)
    }

    val scroll = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp)
    ) {
        Spacer(Modifier.height(12.dp))

        // Top Brand Bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            Brush.linearGradient(listOf(ElectricLime, ElectricCyan))
                        )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = "ClipFast logo",
                        tint = ObsidianDeep,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "ClipFast",
                        style = MaterialTheme.typography.titleLarge.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = "100% ON-DEVICE • FREE",
                        style = MaterialTheme.typography.labelSmall.copy(color = ElectricLime)
                    )
                }
            }

            StatusPill(
                text = "NO WATERMARK",
                accent = EmeraldGood,
                icon = Icons.Rounded.Shield
            )
        }

        Spacer(Modifier.height(18.dp))

        // Hero Card with generated artwork
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, BorderSubtle, RoundedCornerShape(24.dp))
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_clipfast_hero),
                contentDescription = "Vertical video clips and glowing waveform banner",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x550A0B0F),
                            0.55f to Color(0xAA0A0B0F),
                            1f to Color(0xF00A0B0F)
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(18.dp)
            ) {
                StatusPill(
                    text = "1080×1920 • 30/60 FPS H.264",
                    accent = ElectricCyan
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Turn Long Videos Into\nViral Vertical Clips",
                    style = MaterialTheme.typography.headlineMedium.copy(color = TextPrimary)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Auto-highlights, smart reframe & animated captions right on your phone. Zero uploads.",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // Primary Import CTA
        ElectricPrimaryButton(
            text = "Pick Video From Gallery",
            icon = Icons.Rounded.VideoLibrary,
            onClick = {
                videoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
            },
            testTag = "pick_video_button",
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(10.dp))

        OutlinedButton(
            onClick = { filePickerLauncher.launch(arrayOf("video/*")) },
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
            border = androidx.compose.foundation.BorderStroke(1.dp, BorderBright),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("browse_files_button")
        ) {
            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Browse Large Video File (MP4 / MOV / MKV)", style = MaterialTheme.typography.titleSmall)
        }

        Spacer(Modifier.height(18.dp))

        // Direct Video URL Import Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = CarbonSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Import Direct Video URL",
                        style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Paste a direct link (.mp4, .mov, .webm) you own or have rights to use. Downloaded privately on-device.",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
                )
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = state.urlInput,
                    onValueChange = onUrlChanged,
                    placeholder = {
                        Text(
                            "https://example.com/stream.mp4",
                            style = MaterialTheme.typography.bodyMedium.copy(color = TextMuted)
                        )
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedContainerColor = ObsidianDeep,
                        unfocusedContainerColor = ObsidianDeep
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("url_input_field")
                )

                if (state.downloadProgress.error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = state.downloadProgress.error,
                        style = MaterialTheme.typography.bodySmall.copy(color = CoralPeak)
                    )
                }

                Spacer(Modifier.height(12.dp))

                if (state.downloadProgress.active) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val total = state.downloadProgress.totalBytes
                            val dlText = if (total > 0) {
                                "${formatFileSize(state.downloadProgress.downloadedBytes)} / ${formatFileSize(total)}"
                            } else {
                                formatFileSize(state.downloadProgress.downloadedBytes)
                            }
                            Text(
                                text = "Downloading • $dlText",
                                style = MaterialTheme.typography.labelMedium.copy(color = ElectricCyan)
                            )
                            IconButton(
                                onClick = onCancelDownload,
                                modifier = Modifier.testTag("cancel_download_button")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cancel download", tint = CoralPeak)
                            }
                        }
                        LinearProgressIndicator(
                            progress = { if (state.downloadProgress.totalBytes > 0) state.downloadProgress.progress else 0.5f },
                            color = ElectricCyan,
                            trackColor = SlateElevated,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(99.dp))
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onUrlImport,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = ElectricCyan.copy(alpha = 0.12f),
                            contentColor = ElectricCyan
                        ),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("url_download_button")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Download & Auto-Analyze", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        // Quick resume shortcuts if user already has clips or exports
        if (state.clips.isNotEmpty() || state.exportResults.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.clips.isNotEmpty()) {
                    QuickStatCard(
                        title = "${state.clips.size} Detected Clips",
                        subtitle = "Resume editing",
                        accent = ElectricLime,
                        onClick = onOpenClips,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (state.exportResults.isNotEmpty()) {
                    QuickStatCard(
                        title = "${state.exportResults.size} Exported",
                        subtitle = "Share or save",
                        accent = ElectricCyan,
                        onClick = onOpenExports,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        // Feature Grid
        Text(
            text = "Built For Creators",
            style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary)
        )
        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FeatureTile(
                icon = Icons.Rounded.GraphicEq,
                title = "Peak Detection",
                body = "Audio spikes, cheers, speech & scene cuts",
                accent = ElectricLime,
                modifier = Modifier.weight(1f)
            )
            FeatureTile(
                icon = Icons.Rounded.MovieCreation,
                title = "Smart 9:16",
                body = "Motion-tracked crop or blurred fit BG",
                accent = ElectricCyan,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FeatureTile(
                icon = Icons.Rounded.Subtitles,
                title = "Live Captions",
                body = "Word-by-word styles & editable text",
                accent = CoralPeak,
                modifier = Modifier.weight(1f)
            )
            FeatureTile(
                icon = Icons.Rounded.AutoAwesome,
                title = "Optional AI",
                body = if (state.preferences.geminiApiKey.isNotBlank()) "Gemini key active locally" else "Paste free Gemini key",
                accent = EmeraldGood,
                onClick = onOpenSettings,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(16.dp))

        // On-Device Encoder Status Footer
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CarbonSurface)
                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Memory,
                contentDescription = null,
                tint = ElectricLime,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Hardware Engine Ready",
                    style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary)
                )
                Text(
                    text = state.hwEncoderName,
                    style = MaterialTheme.typography.labelSmall.copy(color = TextMuted)
                )
            }
            StatusPill(text = "OFFLINE", accent = EmeraldGood)
        }
    }
}

@Composable
private fun FeatureTile(
    icon: ImageVector,
    title: String,
    body: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CarbonSurface,
        modifier = modifier
            .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f))
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary))
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.bodySmall.copy(color = TextMuted))
        }
    }
}

@Composable
private fun QuickStatCard(
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.12f),
        modifier = modifier
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(color = accent))
            Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary))
        }
    }
}
