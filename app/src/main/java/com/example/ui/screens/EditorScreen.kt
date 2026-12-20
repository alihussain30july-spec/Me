package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.MediaShareHelper
import com.example.model.CaptionStyle
import com.example.model.ClipEditSettings
import com.example.model.ExportFps
import com.example.model.ReframeMode
import com.example.model.formatTimeMs
import com.example.ui.components.ClipPreviewPlayer
import com.example.ui.components.ElectricPrimaryButton
import com.example.ui.components.StatusPill
import com.example.ui.components.WaveformTimeline
import com.example.ui.theme.BorderBright
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.CoralPeak
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricLime
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.OnElectric
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.ClipFastUiState

private enum class EditorToolTab(val label: String, val icon: ImageVector) {
    REFRAME("Reframe", Icons.Rounded.Crop),
    CAPTIONS("Captions", Icons.Rounded.Subtitles),
    EFFECTS("Effects", Icons.Rounded.Speed),
    AUDIO("Audio", Icons.Rounded.MusicNote),
    META("Meta", Icons.Rounded.Tag)
}

@Composable
fun EditorScreen(
    state: ClipFastUiState,
    onBack: () -> Unit,
    onTrimChange: (Long, Long) -> Unit,
    onApplyPreset: (Int) -> Unit,
    onUpdateSettings: ((ClipEditSettings) -> ClipEditSettings) -> Unit,
    onSetBgm: (android.net.Uri?) -> Unit,
    onUpdateCaptionText: (String) -> Unit,
    onUpdateMeta: (title: String, desc: String, hashtags: String) -> Unit,
    onEnhanceAi: (String) -> Unit,
    onSetFps: (ExportFps) -> Unit,
    onExportClip: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clip = state.selectedClip
    val metadata = state.metadata
    val context = LocalContext.current

    if (clip == null || metadata == null) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = modifier
                .fillMaxSize()
                .background(ObsidianBg)
                .padding(24.dp)
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, tint = TextMuted, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(12.dp))
            Text("Select a Clip to Edit", style = MaterialTheme.typography.headlineSmall.copy(color = TextPrimary))
            Spacer(Modifier.height(6.dp))
            Text(
                "Import a video and pick one of the detected viral highlights to trim, reframe, and style captions.",
                style = MaterialTheme.typography.bodyMedium.copy(color = TextSecondary)
            )
            Spacer(Modifier.height(18.dp))
            ElectricPrimaryButton(text = "Go Back", onClick = onBack, testTag = "editor_empty_back_button")
        }
        return
    }

    var activeTool by remember { mutableStateOf(EditorToolTab.REFRAME) }
    var playheadMs by remember(clip.id) { mutableLongStateOf(clip.startMs) }
    var captionDraft by remember(clip.id, clip.captionRawText) { mutableStateOf(clip.captionRawText) }
    var titleDraft by remember(clip.id, clip.title) { mutableStateOf(clip.title) }
    var descDraft by remember(clip.id, clip.description) { mutableStateOf(clip.description) }
    var tagsDraft by remember(clip.id, clip.hashtagsText) { mutableStateOf(clip.hashtagsText) }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onSetBgm(uri)
    }

    val settings = clip.editSettings
    val aiBusy = state.aiBusyClipId == clip.id

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        // Top Header Bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("editor_back_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to clips", tint = TextPrimary)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text(
                    text = "Clip #${clip.index} • ${clip.viralityScore} Score",
                    style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${formatTimeMs(clip.startMs)}–${formatTimeMs(clip.endMs)} (${formatTimeMs(clip.durationMs)})",
                    style = MaterialTheme.typography.labelSmall.copy(color = ElectricLime)
                )
            }

            IconButton(
                onClick = { onEnhanceAi(clip.id) },
                enabled = !aiBusy,
                modifier = Modifier.testTag("editor_ai_button")
            ) {
                if (aiBusy) {
                    CircularProgressIndicator(color = ElectricCyan, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = "Enhance with Gemini AI", tint = ElectricCyan)
                }
            }
        }

        // Scrollable Studio Content
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            // Centered 9:16 Live Preview Stage
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                ClipPreviewPlayer(
                    metadata = metadata,
                    clip = clip,
                    windows = state.windows,
                    onPositionChanged = { playheadMs = it },
                    modifier = Modifier.height(310.dp)
                )
            }

            Spacer(Modifier.height(14.dp))

            // 15 / 30 / 45 / 60s Presets
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(15, 30, 45, 60).forEach { sec ->
                    val active = kotlin.math.abs((clip.durationMs / 1000L) - sec) <= 1
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) ElectricLime else CarbonSurface,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                1.dp,
                                if (active) ElectricLime else BorderSubtle,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onApplyPreset(sec) }
                            .testTag("preset_${sec}s_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "${sec}s",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = if (active) OnElectric else TextPrimary
                                )
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Interactive Dual-Handle Waveform Trimmer
            WaveformTimeline(
                windows = state.windows,
                silenceRanges = state.silenceRanges,
                durationMs = metadata.durationMs,
                trimStartMs = clip.startMs,
                trimEndMs = clip.endMs,
                playheadMs = playheadMs,
                interactive = true,
                onTrimChange = onTrimChange,
                onSeek = { playheadMs = it }
            )

            Spacer(Modifier.height(14.dp))

            // Tool Tab Bar
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                EditorToolTab.entries.forEach { tab ->
                    val selected = activeTool == tab
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) ElectricCyan.copy(alpha = 0.16f) else CarbonSurface,
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                1.dp,
                                if (selected) ElectricCyan else BorderSubtle,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { activeTool = tab }
                            .testTag("editor_tab_${tab.name.lowercase()}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = null,
                                tint = if (selected) ElectricCyan else TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = if (selected) ElectricCyan else TextSecondary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Tool Controls Card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = CarbonSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    when (activeTool) {
                        EditorToolTab.REFRAME -> {
                            Text("9:16 Reframe Mode", style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary))
                            Spacer(Modifier.height(10.dp))
                            ReframeMode.entries.forEach { mode ->
                                val selected = settings.reframeMode == mode
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) ElectricLime.copy(alpha = 0.14f) else SlateElevated)
                                        .border(
                                            1.dp,
                                            if (selected) ElectricLime else BorderSubtle,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clickable { onUpdateSettings { it.copy(reframeMode = mode) } }
                                        .padding(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            mode.label,
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                color = if (selected) ElectricLime else TextPrimary
                                            )
                                        )
                                        Text(mode.subtitle, style = MaterialTheme.typography.bodySmall.copy(color = TextMuted))
                                    }
                                    if (selected) StatusPill("ACTIVE", ElectricLime)
                                }
                            }
                            if (settings.reframeMode == ReframeMode.CENTER_CROP) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Horizontal Focus: ${(settings.manualFocusX * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelMedium.copy(color = TextSecondary)
                                )
                                Slider(
                                    value = settings.manualFocusX,
                                    onValueChange = { v -> onUpdateSettings { it.copy(manualFocusX = v) } },
                                    colors = SliderDefaults.colors(
                                        thumbColor = ElectricLime,
                                        activeTrackColor = ElectricLime,
                                        inactiveTrackColor = BorderSubtle
                                    )
                                )
                            }
                        }

                        EditorToolTab.CAPTIONS -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Word-by-Word Captions", style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary))
                                Switch(
                                    checked = settings.captionsEnabled,
                                    onCheckedChange = { on -> onUpdateSettings { it.copy(captionsEnabled = on) } },
                                    colors = SwitchDefaults.colors(checkedTrackColor = ElectricLime, checkedThumbColor = OnElectric)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                CaptionStyle.entries.forEach { st ->
                                    val sel = settings.captionStyle == st
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (sel) ElectricLime else SlateElevated,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(1.dp, if (sel) ElectricLime else BorderSubtle, RoundedCornerShape(10.dp))
                                            .clickable { onUpdateSettings { it.copy(captionStyle = st) } }
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                            Text(
                                                st.label,
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    color = if (sel) OnElectric else TextPrimary
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(
                                value = captionDraft,
                                onValueChange = {
                                    captionDraft = it
                                    onUpdateCaptionText(it)
                                },
                                label = { Text("Editable Caption Script") },
                                minLines = 3,
                                maxLines = 5,
                                colors = editorTextFieldColors(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("caption_editor_input")
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { onEnhanceAi(clip.id) },
                                enabled = !aiBusy,
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricCyan),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (aiBusy) "Generating..." else "Generate Hooks & Captions w/ Gemini AI")
                            }
                        }

                        EditorToolTab.EFFECTS -> {
                            ToggleRow(
                                title = "Silence Removal",
                                subtitle = if (state.totalSilenceSavedMsForSelected > 0L) {
                                    "Cuts ~${formatTimeMs(state.totalSilenceSavedMsForSelected)} of dead air"
                                } else "No long pauses detected in this clip",
                                checked = settings.silenceRemoval,
                                onCheckedChange = { on -> onUpdateSettings { it.copy(silenceRemoval = on) } }
                            )
                            Spacer(Modifier.height(10.dp))
                            ToggleRow(
                                title = "Zoom-Punch on Peaks",
                                subtitle = "Dynamic 1.12× pop zoom on audio spikes",
                                checked = settings.zoomPunchEnabled,
                                onCheckedChange = { on -> onUpdateSettings { it.copy(zoomPunchEnabled = on) } }
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "Playback Speed: ${settings.speed}×",
                                style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary)
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                                    val sel = kotlin.math.abs(settings.speed - spd) < 0.05f
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (sel) ElectricCyan else SlateElevated,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onUpdateSettings { it.copy(speed = spd) } }
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                "${spd}x",
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    color = if (sel) OnElectric else TextPrimary,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        EditorToolTab.AUDIO -> {
                            Text(
                                text = "Original Video Audio: ${(settings.originalVolume * 100).toInt()}%",
                                style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary)
                            )
                            Slider(
                                value = settings.originalVolume,
                                onValueChange = { v -> onUpdateSettings { it.copy(originalVolume = v) } },
                                colors = SliderDefaults.colors(
                                    thumbColor = ElectricLime,
                                    activeTrackColor = ElectricLime,
                                    inactiveTrackColor = BorderSubtle
                                )
                            )
                            Spacer(Modifier.height(8.dp))
                            Text("Background Music Track", style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary))
                            Spacer(Modifier.height(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderBright),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("pick_bgm_button")
                                ) {
                                    Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        settings.bgmName ?: "Pick Music File",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (settings.bgmUri != null) {
                                    IconButton(onClick = { onSetBgm(null) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove music", tint = CoralPeak)
                                    }
                                }
                            }
                            if (settings.bgmUri != null) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Music Volume: ${(settings.bgmVolume * 100).toInt()}%",
                                    style = MaterialTheme.typography.titleSmall.copy(color = ElectricCyan)
                                )
                                Slider(
                                    value = settings.bgmVolume,
                                    onValueChange = { v -> onUpdateSettings { it.copy(bgmVolume = v) } },
                                    colors = SliderDefaults.colors(
                                        thumbColor = ElectricCyan,
                                        activeTrackColor = ElectricCyan,
                                        inactiveTrackColor = BorderSubtle
                                    )
                                )
                            }
                        }

                        EditorToolTab.META -> {
                            OutlinedTextField(
                                value = titleDraft,
                                onValueChange = {
                                    titleDraft = it
                                    onUpdateMeta(it, descDraft, tagsDraft)
                                },
                                label = { Text("Clip Title") },
                                singleLine = true,
                                colors = editorTextFieldColors(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = descDraft,
                                onValueChange = {
                                    descDraft = it
                                    onUpdateMeta(titleDraft, it, tagsDraft)
                                },
                                label = { Text("Description") },
                                minLines = 2,
                                maxLines = 4,
                                colors = editorTextFieldColors(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = tagsDraft,
                                onValueChange = {
                                    tagsDraft = it
                                    onUpdateMeta(titleDraft, descDraft, it)
                                },
                                label = { Text("Hashtags") },
                                singleLine = true,
                                colors = editorTextFieldColors(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = {
                                    val copy = "$titleDraft\n\n$descDraft\n\n$tagsDraft"
                                    MediaShareHelper.copyToClipboard(context, "Clip Metadata", copy)
                                    onMessage("Copied title, description & hashtags!")
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricCyan),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy All For Upload")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }

        // Sticky Bottom Export Bar
        Surface(
            color = ObsidianDeep,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExportFps.entries.forEach { fps ->
                        val sel = state.exportFps == fps
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) SlateElevated else CarbonSurface,
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    1.dp,
                                    if (sel) ElectricLime else BorderSubtle,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { onSetFps(fps) }
                                .testTag("editor_fps_${fps.value}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                Text(
                                    "${fps.value}p",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        color = if (sel) ElectricLime else TextMuted
                                    )
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = onExportClip,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricLime,
                        contentColor = OnElectric
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("editor_export_button")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Export 1080×1920", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SlateElevated)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(color = TextPrimary))
            Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(color = TextMuted))
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = ElectricLime,
                checkedThumbColor = OnElectric
            )
        )
    }
}

@Composable
private fun editorTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = ElectricCyan,
    unfocusedBorderColor = BorderSubtle,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedContainerColor = ObsidianDeep,
    unfocusedContainerColor = ObsidianDeep,
    focusedLabelColor = ElectricCyan,
    unfocusedLabelColor = TextMuted
)
