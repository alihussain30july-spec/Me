package com.example.viewmodel

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.GeminiApiClient
import com.example.data.MediaShareHelper
import com.example.data.PreferencesRepository
import com.example.data.VideoDownloader
import com.example.engine.VideoAnalyzer
import com.example.engine.VideoExporter
import com.example.model.AnalysisProgress
import com.example.model.AnalysisWindow
import com.example.model.AppTab
import com.example.model.CaptionStyle
import com.example.model.ClipEditSettings
import com.example.model.DownloadProgress
import com.example.model.ExportBitrate
import com.example.model.ExportFps
import com.example.model.ExportProgress
import com.example.model.ExportResult
import com.example.model.ReframeMode
import com.example.model.SilenceRange
import com.example.model.UserPreferences
import com.example.model.VideoMetadata
import com.example.model.ViralClip
import com.example.model.formatFileSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class ClipFastUiState(
    val currentTab: AppTab = AppTab.IMPORT,
    val urlInput: String = "",
    val downloadProgress: DownloadProgress = DownloadProgress(),
    val analysisProgress: AnalysisProgress = AnalysisProgress(),
    val metadata: VideoMetadata? = null,
    val windows: List<AnalysisWindow> = emptyList(),
    val silenceRanges: List<SilenceRange> = emptyList(),
    val clips: List<ViralClip> = emptyList(),
    val selectedClipId: String? = null,
    val exportFps: ExportFps = ExportFps.FPS_30,
    val exportBitrate: ExportBitrate = ExportBitrate.ULTRA,
    val exportProgress: ExportProgress = ExportProgress(),
    val exportResults: List<ExportResult> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val aiBusyClipId: String? = null,
    val aiTestStatus: String? = null,
    val aiTestBusy: Boolean = false,
    val hwEncoderName: String = "Hardware H.264",
    val cacheSizeBytes: Long = 0L
) {
    val selectedClip: ViralClip?
        get() = clips.firstOrNull { it.id == selectedClipId } ?: clips.firstOrNull()

    val selectedBatchCount: Int
        get() = clips.count { it.isSelectedForBatch }

    val totalSilenceSavedMsForSelected: Long
        get() {
            val clip = selectedClip ?: return 0L
            return silenceRanges
                .filter { it.endMs > clip.startMs && it.startMs < clip.endMs }
                .sumOf {
                    val s = maxOf(it.startMs, clip.startMs)
                    val e = minOf(it.endMs, clip.endMs)
                    (e - s).coerceAtLeast(0L)
                }
        }
}

class ClipFastViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = PreferencesRepository(application)
    private val downloader = VideoDownloader(application)
    private val geminiClient = GeminiApiClient()

    private val _uiState = MutableStateFlow(
        ClipFastUiState(
            hwEncoderName = MediaShareHelper.detectHardwareH264Encoder(),
            cacheSizeBytes = MediaShareHelper.computeCacheSize(application)
        )
    )
    val uiState: StateFlow<ClipFastUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var activeDownloadJob: Job? = null
    private var activeAnalysisJob: Job? = null
    private var activeExportJob: Job? = null

    init {
        viewModelScope.launch {
            prefsRepo.preferencesFlow.collect { prefs ->
                _uiState.update { state ->
                    state.copy(
                        preferences = prefs,
                        exportFps = if (state.clips.isEmpty()) prefs.defaultFps else state.exportFps,
                        exportBitrate = if (state.clips.isEmpty()) prefs.defaultBitrate else state.exportBitrate
                    )
                }
            }
        }
    }

    fun navigateTo(tab: AppTab) {
        _uiState.update { it.copy(currentTab = tab) }
    }

    fun postMessage(message: String) {
        _events.tryEmit(message)
    }

    fun updateUrlInput(url: String) {
        _uiState.update {
            it.copy(
                urlInput = url,
                downloadProgress = it.downloadProgress.copy(error = null)
            )
        }
    }

    fun onVideoPicked(uri: Uri) {
        startAnalysisPipeline(uri = uri, localFile = null, displayNameOverride = null)
    }

    fun onUrlImportRequested() {
        val url = _uiState.value.urlInput.trim()
        if (url.isBlank()) {
            _events.tryEmit("Paste a direct video URL (.mp4 / .mov / .webm).")
            return
        }
        activeDownloadJob?.cancel()
        activeDownloadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    downloadProgress = DownloadProgress(active = true, progress = 0f, error = null)
                )
            }
            val result = downloader.downloadVideo(url) { downloaded, total ->
                val frac = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                _uiState.update {
                    it.copy(
                        downloadProgress = DownloadProgress(
                            active = true,
                            downloadedBytes = downloaded,
                            totalBytes = total,
                            progress = frac
                        )
                    )
                }
            }
            result.fold(
                onSuccess = { (file, safeName) ->
                    _uiState.update {
                        it.copy(
                            downloadProgress = DownloadProgress(active = false, progress = 1f),
                            cacheSizeBytes = MediaShareHelper.computeCacheSize(getApplication())
                        )
                    }
                    startAnalysisPipeline(
                        uri = Uri.fromFile(file),
                        localFile = file,
                        displayNameOverride = safeName
                    )
                },
                onFailure = { err ->
                    if (err is CancellationException) return@fold
                    _uiState.update {
                        it.copy(
                            downloadProgress = DownloadProgress(
                                active = false,
                                error = err.localizedMessage ?: "Download failed."
                            )
                        )
                    }
                    _events.tryEmit(err.localizedMessage ?: "Failed to download video URL.")
                }
            )
        }
    }

    fun cancelDownload() {
        activeDownloadJob?.cancel()
        _uiState.update { it.copy(downloadProgress = DownloadProgress()) }
        _events.tryEmit("Download canceled.")
    }

    private fun startAnalysisPipeline(
        uri: Uri,
        localFile: File?,
        displayNameOverride: String?
    ) {
        activeAnalysisJob?.cancel()
        activeAnalysisJob = viewModelScope.launch {
            val prefs = _uiState.value.preferences
            _uiState.update {
                it.copy(
                    analysisProgress = AnalysisProgress(
                        active = true,
                        phase = "Reading Video Metadata",
                        detail = "Inspecting resolution, frame rate & audio stream...",
                        progress = 0.04f
                    ),
                    clips = emptyList(),
                    windows = emptyList(),
                    silenceRanges = emptyList()
                )
            }
            try {
                val metadata = VideoAnalyzer.extractMetadata(
                    context = getApplication(),
                    uri = uri,
                    localFile = localFile,
                    displayNameOverride = displayNameOverride
                )
                _uiState.update { it.copy(metadata = metadata) }

                val result = VideoAnalyzer.analyzeVideo(
                    context = getApplication(),
                    metadata = metadata,
                    defaultCaptionStyle = prefs.defaultCaptionStyle,
                    defaultReframeMode = prefs.defaultReframeMode
                ) { prog ->
                    _uiState.update { it.copy(analysisProgress = prog) }
                }

                _uiState.update {
                    it.copy(
                        metadata = result.metadata,
                        windows = result.windows,
                        silenceRanges = result.silenceRanges,
                        clips = result.clips,
                        selectedClipId = result.clips.firstOrNull()?.id,
                        analysisProgress = AnalysisProgress(active = false, progress = 1f),
                        currentTab = AppTab.CLIPS
                    )
                }
                _events.tryEmit("Found ${result.clips.size} viral clip suggestions!")
            } catch (e: CancellationException) {
                _uiState.update { it.copy(analysisProgress = AnalysisProgress()) }
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(analysisProgress = AnalysisProgress()) }
                _events.tryEmit("Could not analyze video: ${e.localizedMessage ?: "Unsupported format"}")
            }
        }
    }

    fun cancelAnalysis() {
        activeAnalysisJob?.cancel()
        _uiState.update { it.copy(analysisProgress = AnalysisProgress()) }
        _events.tryEmit("Analysis canceled.")
    }

    fun openClipInEditor(clipId: String) {
        _uiState.update { it.copy(selectedClipId = clipId, currentTab = AppTab.EDIT) }
    }

    fun toggleClipBatchSelection(clipId: String) {
        _uiState.update { state ->
            state.copy(
                clips = state.clips.map {
                    if (it.id == clipId) it.copy(isSelectedForBatch = !it.isSelectedForBatch) else it
                }
            )
        }
    }

    fun setAllClipsSelected(selected: Boolean) {
        _uiState.update { state ->
            state.copy(clips = state.clips.map { it.copy(isSelectedForBatch = selected) })
        }
    }

    fun updateSelectedClipTrim(startMs: Long, endMs: Long) {
        val totalDur = _uiState.value.metadata?.durationMs ?: return
        val safeStart = startMs.coerceIn(0L, (totalDur - 2_000L).coerceAtLeast(0L))
        val safeEnd = endMs.coerceIn((safeStart + 2_000L).coerceAtMost(totalDur), totalDur)
        updateSelectedClip { clip ->
            val rebuiltCaptions = if (clip.captionRawText.isNotBlank()) {
                VideoAnalyzer.buildCaptionWordsFromText(
                    rawText = clip.captionRawText,
                    clipStartMs = safeStart,
                    clipEndMs = safeEnd,
                    silenceRanges = _uiState.value.silenceRanges
                )
            } else clip.captions
            clip.copy(startMs = safeStart, endMs = safeEnd, captions = rebuiltCaptions)
        }
    }

    fun applyDurationPreset(seconds: Int) {
        val clip = _uiState.value.selectedClip ?: return
        val totalDur = _uiState.value.metadata?.durationMs ?: return
        val desiredMs = seconds * 1000L
        var newStart = clip.startMs
        var newEnd = newStart + desiredMs
        if (newEnd > totalDur) {
            newEnd = totalDur
            newStart = (newEnd - desiredMs).coerceAtLeast(0L)
        }
        updateSelectedClipTrim(newStart, newEnd)
        _events.tryEmit("Trim set to ${seconds}s preset")
    }

    fun updateEditSettings(transform: (ClipEditSettings) -> ClipEditSettings) {
        updateSelectedClip { it.copy(editSettings = transform(it.editSettings)) }
    }

    fun setBgmTrack(uri: Uri?) {
        val name = uri?.let { querySimpleName(it) }
        updateEditSettings { it.copy(bgmUri = uri, bgmName = name) }
        if (name != null) _events.tryEmit("Added music: $name")
    }

    fun updateClipCaptionText(newText: String) {
        updateSelectedClip { clip ->
            clip.copy(
                captionRawText = newText,
                captions = VideoAnalyzer.buildCaptionWordsFromText(
                    rawText = newText,
                    clipStartMs = clip.startMs,
                    clipEndMs = clip.endMs,
                    silenceRanges = _uiState.value.silenceRanges
                )
            )
        }
    }

    fun updateClipMeta(title: String, description: String, hashtagsRaw: String) {
        val tags = hashtagsRaw
            .split(Regex("[\\s,]+"))
            .map { it.trim().removePrefix("#") }
            .filter { it.isNotBlank() }
        updateSelectedClip { clip ->
            clip.copy(
                title = title,
                description = description,
                hashtags = if (tags.isEmpty()) clip.hashtags else tags
            )
        }
    }

    private fun updateSelectedClip(transform: (ViralClip) -> ViralClip) {
        val id = _uiState.value.selectedClip?.id ?: return
        _uiState.update { state ->
            state.copy(clips = state.clips.map { if (it.id == id) transform(it) else it })
        }
    }

    fun setExportFps(fps: ExportFps) {
        _uiState.update { it.copy(exportFps = fps) }
    }

    fun setExportBitrate(bitrate: ExportBitrate) {
        _uiState.update { it.copy(exportBitrate = bitrate) }
    }

    fun exportSingleClip(clipId: String? = null) {
        val state = _uiState.value
        val clip = clipId?.let { id -> state.clips.firstOrNull { it.id == id } } ?: state.selectedClip
        if (clip == null || state.metadata == null) {
            _events.tryEmit("Import and analyze a video first.")
            return
        }
        runExportQueue(listOf(clip))
    }

    fun batchExportSelectedClips() {
        val state = _uiState.value
        val selected = state.clips.filter { it.isSelectedForBatch }
        if (selected.isEmpty() || state.metadata == null) {
            _events.tryEmit("Select at least one clip to batch export.")
            return
        }
        runExportQueue(selected)
    }

    private fun runExportQueue(queue: List<ViralClip>) {
        val state = _uiState.value
        val metadata = state.metadata ?: return
        activeExportJob?.cancel()
        activeExportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    currentTab = AppTab.EXPORT,
                    exportProgress = ExportProgress(
                        active = true,
                        currentClipIndex = 0,
                        totalClips = queue.size,
                        currentClipTitle = queue.first().title,
                        currentClipProgress = 0f,
                        phase = "Starting on-device H.264 encoder..."
                    )
                )
            }

            val exportedNow = mutableListOf<ExportResult>()
            var hadError: String? = null

            for ((idx, clip) in queue.withIndex()) {
                _uiState.update {
                    it.copy(
                        exportProgress = ExportProgress(
                            active = true,
                            currentClipIndex = idx,
                            totalClips = queue.size,
                            currentClipTitle = clip.title,
                            currentClipProgress = 0.02f,
                            phase = "Preparing clip ${idx + 1} of ${queue.size}"
                        )
                    )
                }

                val result = VideoExporter.exportClip(
                    context = getApplication(),
                    metadata = metadata,
                    clip = clip,
                    windows = _uiState.value.windows,
                    silenceRanges = _uiState.value.silenceRanges,
                    fps = _uiState.value.exportFps,
                    bitrate = _uiState.value.exportBitrate
                ) { prog, phase ->
                    _uiState.update {
                        it.copy(
                            exportProgress = ExportProgress(
                                active = true,
                                currentClipIndex = idx,
                                totalClips = queue.size,
                                currentClipTitle = clip.title,
                                currentClipProgress = prog,
                                phase = phase
                            )
                        )
                    }
                }

                result.fold(
                    onSuccess = { res ->
                        exportedNow.add(res)
                        _uiState.update { cur ->
                            cur.copy(
                                exportResults = listOf(res) + cur.exportResults,
                                cacheSizeBytes = MediaShareHelper.computeCacheSize(getApplication())
                            )
                        }
                    },
                    onFailure = { err ->
                        if (err is CancellationException) {
                            _uiState.update { it.copy(exportProgress = ExportProgress()) }
                            throw err
                        }
                        hadError = err.localizedMessage ?: "Export failed on clip ${idx + 1}."
                        _events.tryEmit(hadError!!)
                    }
                )
            }

            _uiState.update {
                it.copy(
                    exportProgress = ExportProgress(
                        active = false,
                        totalClips = queue.size,
                        currentClipIndex = queue.size,
                        currentClipProgress = 1f,
                        phase = if (exportedNow.isNotEmpty()) "Finished!" else "",
                        error = hadError
                    )
                )
            }
            if (exportedNow.isNotEmpty()) {
                _events.tryEmit("Exported ${exportedNow.size} watermark-free clip${if (exportedNow.size > 1) "s" else ""}!")
            }
        }
    }

    fun cancelExport() {
        activeExportJob?.cancel()
        _uiState.update { it.copy(exportProgress = ExportProgress()) }
        _events.tryEmit("Export canceled.")
    }

    fun saveExportToGallery(resultId: String) {
        val target = _uiState.value.exportResults.firstOrNull { it.id == resultId } ?: return
        viewModelScope.launch {
            val saved = MediaShareHelper.saveToGallery(getApplication(), target.outputFile, target.title)
            saved.fold(
                onSuccess = { uri ->
                    _uiState.update { state ->
                        state.copy(
                            exportResults = state.exportResults.map {
                                if (it.id == resultId) it.copy(savedToGalleryUri = uri) else it
                            }
                        )
                    }
                    _events.tryEmit("Saved to Gallery → Movies/ClipFast")
                },
                onFailure = { err ->
                    _events.tryEmit("Gallery save failed: ${err.localizedMessage}")
                }
            )
        }
    }

    fun enhanceClipWithGemini(clipId: String) {
        val state = _uiState.value
        val metadata = state.metadata ?: return
        val clip = state.clips.firstOrNull { it.id == clipId } ?: return
        val apiKey = state.preferences.geminiApiKey.trim()
        if (apiKey.isBlank()) {
            _events.tryEmit("Paste your free Gemini API key in AI & Tools first.")
            _uiState.update { it.copy(currentTab = AppTab.SETTINGS) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(aiBusyClipId = clipId) }
            val res = geminiClient.enhanceClip(
                context = getApplication(),
                apiKey = apiKey,
                model = state.preferences.geminiModel,
                metadata = metadata,
                clip = clip
            )
            res.fold(
                onSuccess = { ai ->
                    _uiState.update { cur ->
                        cur.copy(
                            aiBusyClipId = null,
                            clips = cur.clips.map { existing ->
                                if (existing.id == clipId) {
                                    val newCaptions = if (ai.transcript.isNotBlank()) {
                                        VideoAnalyzer.buildCaptionWordsFromText(
                                            rawText = ai.transcript,
                                            clipStartMs = existing.startMs,
                                            clipEndMs = existing.endMs,
                                            silenceRanges = cur.silenceRanges
                                        )
                                    } else existing.captions
                                    existing.copy(
                                        title = ai.title,
                                        description = ai.description,
                                        hashtags = ai.hashtags,
                                        hookReason = ai.hookReason,
                                        viralityScore = (existing.viralityScore + ai.suggestedScoreBoost).coerceIn(45, 99),
                                        captionRawText = ai.transcript.ifBlank { existing.captionRawText },
                                        captions = newCaptions,
                                        aiEnhanced = true
                                    )
                                } else existing
                            }
                        )
                    }
                    _events.tryEmit("Gemini AI upgraded hook, title, hashtags & captions!")
                },
                onFailure = { err ->
                    _uiState.update { it.copy(aiBusyClipId = null) }
                    _events.tryEmit(err.localizedMessage ?: "Gemini AI request failed.")
                }
            )
        }
    }

    fun saveGeminiApiKey(key: String) {
        viewModelScope.launch {
            prefsRepo.setGeminiApiKey(key)
            _uiState.update { it.copy(aiTestStatus = null) }
            _events.tryEmit(if (key.isBlank()) "Gemini API key cleared." else "API key saved locally on device.")
        }
    }

    fun testGeminiConnection(key: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(aiTestBusy = true, aiTestStatus = null) }
            val res = geminiClient.testApiKey(key, _uiState.value.preferences.geminiModel)
            res.fold(
                onSuccess = { msg ->
                    prefsRepo.setGeminiApiKey(key)
                    _uiState.update { it.copy(aiTestBusy = false, aiTestStatus = "OK: $msg") }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(aiTestBusy = false, aiTestStatus = "ERROR: ${err.localizedMessage}")
                    }
                }
            )
        }
    }

    fun setGeminiModel(model: String) {
        viewModelScope.launch { prefsRepo.setGeminiModel(model) }
    }

    fun setDefaultFps(fps: ExportFps) {
        viewModelScope.launch { prefsRepo.setDefaultFps(fps) }
        _uiState.update { it.copy(exportFps = fps) }
    }

    fun setDefaultBitrate(bitrate: ExportBitrate) {
        viewModelScope.launch { prefsRepo.setDefaultBitrate(bitrate) }
        _uiState.update { it.copy(exportBitrate = bitrate) }
    }

    fun setDefaultCaptionStyle(style: CaptionStyle) {
        viewModelScope.launch { prefsRepo.setDefaultCaptionStyle(style) }
    }

    fun setDefaultReframeMode(mode: ReframeMode) {
        viewModelScope.launch { prefsRepo.setDefaultReframeMode(mode) }
    }

    fun clearAppCache() {
        val freed = MediaShareHelper.clearCache(getApplication())
        _uiState.update {
            it.copy(
                exportResults = emptyList(),
                cacheSizeBytes = MediaShareHelper.computeCacheSize(getApplication())
            )
        }
        _events.tryEmit("Cleared ${formatFileSize(freed)} of temp cache.")
    }

    private fun querySimpleName(uri: Uri): String {
        var name = "music_track.mp3"
        try {
            getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && !c.isNull(idx)) name = c.getString(idx)
                }
            }
        } catch (_: Exception) {}
        return name
    }
}
