package com.example.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.model.CaptionStyle
import com.example.model.ExportFps
import com.example.model.ReframeMode
import com.example.model.UserPreferences
import com.example.model.formatFileSize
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

@Composable
fun SettingsScreen(
    state: ClipFastUiState,
    onSaveApiKey: (String) -> Unit,
    onTestApiKey: (String) -> Unit,
    onSelectModel: (String) -> Unit,
    onSetDefaultFps: (ExportFps) -> Unit,
    onSetDefaultReframe: (ReframeMode) -> Unit,
    onSetDefaultCaptionStyle: (CaptionStyle) -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    var apiKeyDraft by remember(state.preferences.geminiApiKey) {
        mutableStateOf(state.preferences.geminiApiKey)
    }
    var showKey by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            text = "AI & Engine Settings",
            style = MaterialTheme.typography.headlineMedium.copy(color = TextPrimary)
        )
        Text(
            text = "Optional AI hook mode, defaults & device engine.",
            style = MaterialTheme.typography.bodySmall.copy(color = TextMuted)
        )

        Spacer(Modifier.height(16.dp))

        // Optional Gemini API Mode Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = CarbonSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, ElectricCyan.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Optional Gemini AI Mode", style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary))
                    }
                    StatusPill(
                        text = if (state.preferences.geminiApiKey.isNotBlank()) "ACTIVE" else "OPTIONAL",
                        accent = if (state.preferences.geminiApiKey.isNotBlank()) EmeraldGood else ElectricCyan
                    )
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Paste your own free Gemini API key (stored locally on this device only) to upgrade clip hooks, captions, titles & hashtags. ClipFast works 100% without it.",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = apiKeyDraft,
                    onValueChange = { apiKeyDraft = it },
                    label = { Text("Gemini API Key (Local Only)") },
                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = ElectricCyan) },
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showKey) "Hide key" else "Show key",
                                tint = TextMuted
                            )
                        }
                    },
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedContainerColor = ObsidianDeep,
                        unfocusedContainerColor = ObsidianDeep
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_api_key_input")
                )

                Spacer(Modifier.height(10.dp))

                // Model selector
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listOf(
                        UserPreferences.DEFAULT_GEMINI_MODEL to "Flash 3.8",
                        UserPreferences.FALLBACK_GEMINI_MODEL to "Flash-Lite 3.5"
                    ).forEach { (id, label) ->
                        val sel = state.preferences.geminiModel == id
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) ElectricCyan.copy(alpha = 0.16f) else SlateElevated,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, if (sel) ElectricCyan else BorderSubtle, RoundedCornerShape(10.dp))
                                .clickable { onSelectModel(id) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        color = if (sel) ElectricCyan else TextSecondary
                                    )
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onSaveApiKey(apiKeyDraft) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricLime, contentColor = OnElectric),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("save_api_key_button")
                    ) {
                        Text("Save Locally", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = { onTestApiKey(apiKeyDraft) },
                        enabled = !state.aiTestBusy && apiKeyDraft.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricCyan),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("test_api_key_button")
                    ) {
                        if (state.aiTestBusy) {
                            CircularProgressIndicator(color = ElectricCyan, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Text("Test Key", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                if (state.aiTestStatus != null) {
                    Spacer(Modifier.height(10.dp))
                    val isOk = state.aiTestStatus.startsWith("OK:")
                    Text(
                        text = state.aiTestStatus.removePrefix("OK: ").removePrefix("ERROR: "),
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = if (isOk) EmeraldGood else CoralPeak
                        )
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Defaults Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = CarbonSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Default Preferences", style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary))
                Spacer(Modifier.height(10.dp))

                Text("Frame Rate", style = MaterialTheme.typography.labelMedium.copy(color = TextMuted))
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ExportFps.entries.forEach { fps ->
                        val sel = state.preferences.defaultFps == fps
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) ElectricLime else SlateElevated,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSetDefaultFps(fps) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(fps.label, style = MaterialTheme.typography.labelLarge.copy(color = if (sel) OnElectric else TextPrimary))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Smart Reframe", style = MaterialTheme.typography.labelMedium.copy(color = TextMuted))
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ReframeMode.entries.forEach { mode ->
                        val sel = state.preferences.defaultReframeMode == mode
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) ElectricCyan.copy(alpha = 0.16f) else SlateElevated,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, if (sel) ElectricCyan else BorderSubtle, RoundedCornerShape(10.dp))
                                .clickable { onSetDefaultReframe(mode) }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                Text(
                                    mode.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = if (sel) ElectricCyan else TextSecondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text("Caption Style", style = MaterialTheme.typography.labelMedium.copy(color = TextMuted))
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    CaptionStyle.entries.forEach { st ->
                        val sel = state.preferences.defaultCaptionStyle == st
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) ElectricLime.copy(alpha = 0.16f) else SlateElevated,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, if (sel) ElectricLime else BorderSubtle, RoundedCornerShape(10.dp))
                                .clickable { onSetDefaultCaptionStyle(st) }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 2.dp)) {
                                Text(
                                    st.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = if (sel) ElectricLime else TextSecondary,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Hardware Engine & Cache Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = CarbonSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Memory, contentDescription = null, tint = ElectricLime, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("On-Device Video Engine", style = MaterialTheme.typography.titleMedium.copy(color = TextPrimary))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Active H.264 encoder: ${state.hwEncoderName}",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Temporary cache: ${formatFileSize(state.cacheSizeBytes)}",
                    style = MaterialTheme.typography.labelMedium.copy(color = TextMuted)
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onClearCache,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderBright),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("clear_cache_button")
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Clear Imported & Exported Cache")
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Privacy & Free Pledge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(EmeraldGood.copy(alpha = 0.08f))
                .border(1.dp, EmeraldGood.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            Icon(Icons.Rounded.Shield, contentDescription = null, tint = EmeraldGood, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Free Forever • No Login • No Ads", style = MaterialTheme.typography.titleSmall.copy(color = EmeraldGood))
                Text(
                    "All video analysis, reframing, caption rendering & MP4 encoding happen privately on your device.",
                    style = MaterialTheme.typography.bodySmall.copy(color = TextSecondary)
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
