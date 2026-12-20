package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AppTab
import com.example.ui.screens.AnalyzingScreen
import com.example.ui.screens.ClipsScreen
import com.example.ui.screens.EditorScreen
import com.example.ui.screens.ExportScreen
import com.example.ui.screens.ImportScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ClipFastTheme
import com.example.ui.theme.ElectricLime
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.OnElectric
import com.example.ui.theme.SlateElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.viewmodel.ClipFastViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: ClipFastViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            ClipFastTheme {
                ClipFastRoot(viewModel = viewModel)
            }
        }
    }
}

private data class NavDestination(
    val tab: AppTab,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val navDestinations = listOf(
    NavDestination(AppTab.IMPORT, Icons.Rounded.FileUpload, Icons.Outlined.FileUpload),
    NavDestination(AppTab.CLIPS, Icons.Rounded.GridView, Icons.Outlined.GridView),
    NavDestination(AppTab.EDIT, Icons.Rounded.Tune, Icons.Outlined.Tune),
    NavDestination(AppTab.EXPORT, Icons.Rounded.Download, Icons.Outlined.Download),
    NavDestination(AppTab.SETTINGS, Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome)
)

@Composable
private fun ClipFastRoot(viewModel: ClipFastViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Back handling for secondary flows
    BackHandler(enabled = state.analysisProgress.active) {
        viewModel.cancelAnalysis()
    }
    BackHandler(enabled = !state.analysisProgress.active && state.currentTab != AppTab.IMPORT) {
        val prev = when (state.currentTab) {
            AppTab.EDIT -> AppTab.CLIPS
            AppTab.EXPORT -> if (state.clips.isNotEmpty()) AppTab.CLIPS else AppTab.IMPORT
            else -> AppTab.IMPORT
        }
        viewModel.navigateTo(prev)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        val useRail = maxWidth >= 720.dp

        Scaffold(
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = SlateElevated,
                        contentColor = TextPrimary,
                        actionColor = ElectricLime
                    )
                }
            },
            bottomBar = {
                if (!useRail && !state.analysisProgress.active) {
                    NavigationBar(
                        containerColor = ObsidianDeep,
                        tonalElevation = 0.dp
                    ) {
                        navDestinations.forEach { dest ->
                            val selected = state.currentTab == dest.tab
                            val badgeCount = when (dest.tab) {
                                AppTab.CLIPS -> state.clips.size
                                AppTab.EXPORT -> state.exportResults.size
                                else -> 0
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(dest.tab) },
                                icon = {
                                    if (badgeCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge(containerColor = ElectricLime, contentColor = OnElectric) {
                                                    Text(badgeCount.toString())
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = dest.tab.label
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.tab.label
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = dest.tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = OnElectric,
                                    selectedTextColor = ElectricLime,
                                    indicatorColor = ElectricLime,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                ),
                                modifier = Modifier.testTag("nav_${dest.tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !state.analysisProgress.active) {
                    NavigationRail(
                        containerColor = ObsidianDeep,
                        modifier = Modifier.windowInsetsPadding(WindowInsets(0))
                    ) {
                        navDestinations.forEach { dest ->
                            val selected = state.currentTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(dest.tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.tab.label
                                    )
                                },
                                label = { Text(dest.tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = OnElectric,
                                    selectedTextColor = ElectricLime,
                                    indicatorColor = ElectricLime,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted
                                )
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    if (state.analysisProgress.active) {
                        AnalyzingScreen(
                            progress = state.analysisProgress,
                            metadata = state.metadata,
                            onCancel = viewModel::cancelAnalysis
                        )
                    } else {
                        AnimatedContent(
                            targetState = state.currentTab,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "screenTransition"
                        ) { tab ->
                            when (tab) {
                                AppTab.IMPORT -> ImportScreen(
                                    state = state,
                                    onVideoPicked = viewModel::onVideoPicked,
                                    onUrlChanged = viewModel::updateUrlInput,
                                    onUrlImport = viewModel::onUrlImportRequested,
                                    onCancelDownload = viewModel::cancelDownload,
                                    onOpenClips = { viewModel.navigateTo(AppTab.CLIPS) },
                                    onOpenExports = { viewModel.navigateTo(AppTab.EXPORT) },
                                    onOpenSettings = { viewModel.navigateTo(AppTab.SETTINGS) }
                                )

                                AppTab.CLIPS -> ClipsScreen(
                                    state = state,
                                    onEditClip = viewModel::openClipInEditor,
                                    onExportClip = viewModel::exportSingleClip,
                                    onBatchExport = viewModel::batchExportSelectedClips,
                                    onToggleSelect = viewModel::toggleClipBatchSelection,
                                    onSelectAll = viewModel::setAllClipsSelected,
                                    onEnhanceClipAi = viewModel::enhanceClipWithGemini,
                                    onGoImport = { viewModel.navigateTo(AppTab.IMPORT) },
                                    onMessage = viewModel::postMessage
                                )

                                AppTab.EDIT -> EditorScreen(
                                    state = state,
                                    onBack = { viewModel.navigateTo(AppTab.CLIPS) },
                                    onTrimChange = viewModel::updateSelectedClipTrim,
                                    onApplyPreset = viewModel::applyDurationPreset,
                                    onUpdateSettings = viewModel::updateEditSettings,
                                    onSetBgm = viewModel::setBgmTrack,
                                    onUpdateCaptionText = viewModel::updateClipCaptionText,
                                    onUpdateMeta = viewModel::updateClipMeta,
                                    onEnhanceAi = viewModel::enhanceClipWithGemini,
                                    onSetFps = viewModel::setExportFps,
                                    onExportClip = { viewModel.exportSingleClip() },
                                    onMessage = viewModel::postMessage
                                )

                                AppTab.EXPORT -> ExportScreen(
                                    state = state,
                                    onSetFps = viewModel::setExportFps,
                                    onSetBitrate = viewModel::setExportBitrate,
                                    onBatchExport = viewModel::batchExportSelectedClips,
                                    onCancelExport = viewModel::cancelExport,
                                    onSaveToGallery = viewModel::saveExportToGallery,
                                    onGoClips = { viewModel.navigateTo(AppTab.CLIPS) },
                                    onMessage = viewModel::postMessage
                                )

                                AppTab.SETTINGS -> SettingsScreen(
                                    state = state,
                                    onSaveApiKey = viewModel::saveGeminiApiKey,
                                    onTestApiKey = viewModel::testGeminiConnection,
                                    onSelectModel = viewModel::setGeminiModel,
                                    onSetDefaultFps = viewModel::setDefaultFps,
                                    onSetDefaultReframe = viewModel::setDefaultReframeMode,
                                    onSetDefaultCaptionStyle = viewModel::setDefaultCaptionStyle,
                                    onClearCache = viewModel::clearAppCache
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
