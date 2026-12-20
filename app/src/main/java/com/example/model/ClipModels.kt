package com.example.model

import android.graphics.Bitmap
import android.net.Uri
import java.io.File
import java.util.UUID

enum class AppTab(val label: String) {
    IMPORT("Import"),
    CLIPS("Clips"),
    EDIT("Editor"),
    EXPORT("Export"),
    SETTINGS("AI & Tools")
}

enum class ReframeMode(val label: String, val subtitle: String) {
    SMART_CROP("Smart Auto", "Follows active motion & speaker"),
    BLUR_FIT("Blur Fit", "Full frame over blurred vertical BG"),
    CENTER_CROP("Center Crop", "Locked 9:16 crop with focus slider")
}

enum class CaptionStyle(val label: String, val description: String) {
    BOLD_POP("Bold Pop", "Big white text, lime active word"),
    NEON_GLOW("Neon Glow", "Cyan kinetic glow highlight"),
    MINIMAL_BOX("Pill Box", "Dark pill backing, crisp high contrast"),
    CLASSIC_OUTLINE("Cinema", "Bold yellow accent with heavy stroke")
}

enum class ExportFps(val value: Int, val label: String) {
    FPS_30(30, "30 FPS"),
    FPS_60(60, "60 FPS")
}

enum class ExportBitrate(val bps: Int, val label: String, val tag: String) {
    HIGH(10_000_000, "10 Mbps", "Standard"),
    ULTRA(14_000_000, "14 Mbps", "Recommended"),
    MAX(18_000_000, "18 Mbps", "Pro Quality")
}

data class VideoMetadata(
    val uri: Uri,
    val localFile: File? = null,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val rotation: Int,
    val frameRate: Float,
    val bitrateBps: Long,
    val fileSizeBytes: Long,
    val hasAudio: Boolean
) {
    val effectiveWidth: Int get() = if (rotation == 90 || rotation == 270) height else width
    val effectiveHeight: Int get() = if (rotation == 90 || rotation == 270) width else height
    val isLandscape: Boolean get() = effectiveWidth > effectiveHeight
}

data class AnalysisWindow(
    val startMs: Long,
    val endMs: Long,
    val rmsEnergy: Float,        // 0f..1f normalized
    val peakEnergy: Float,       // 0f..1f normalized
    val speechDensity: Float,    // 0f..1f estimate (ZCR + modulation)
    val cheerScore: Float,       // 0f..1f estimate (laughter/cheering bursts)
    val sceneDelta: Float,       // 0f..1f visual cut magnitude
    val motionFocusX: Float,     // 0f..1f horizontal centroid for smart reframe
    val isSilent: Boolean
)

data class SilenceRange(
    val startMs: Long,
    val endMs: Long
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

data class ClipScoreBreakdown(
    val energy: Int,
    val peaks: Int,
    val pacing: Int,
    val scenes: Int,
    val hook: Int
)

data class CaptionWord(
    val text: String,
    val startMs: Long,  // relative to clip start
    val endMs: Long
)

data class ClipEditSettings(
    val reframeMode: ReframeMode = ReframeMode.SMART_CROP,
    val manualFocusX: Float = 0.5f,
    val captionsEnabled: Boolean = true,
    val captionStyle: CaptionStyle = CaptionStyle.BOLD_POP,
    val silenceRemoval: Boolean = false,
    val speed: Float = 1.0f,
    val zoomPunchEnabled: Boolean = true,
    val originalVolume: Float = 1.0f,
    val bgmUri: Uri? = null,
    val bgmName: String? = null,
    val bgmVolume: Float = 0.25f
)

data class ViralClip(
    val id: String = UUID.randomUUID().toString(),
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val viralityScore: Int,
    val breakdown: ClipScoreBreakdown,
    val hookReason: String,
    val title: String,
    val description: String,
    val hashtags: List<String>,
    val peakTimesMs: List<Long>,     // absolute timestamps of spikes inside clip
    val thumbnail: Bitmap? = null,
    val captions: List<CaptionWord> = emptyList(),
    val captionRawText: String = "",
    val editSettings: ClipEditSettings = ClipEditSettings(),
    val isSelectedForBatch: Boolean = true,
    val aiEnhanced: Boolean = false
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(1000L)
    val hashtagsText: String get() = hashtags.joinToString(" ") { if (it.startsWith("#")) it else "#$it" }
}

data class ExportResult(
    val id: String = UUID.randomUUID().toString(),
    val clipId: String,
    val title: String,
    val description: String,
    val hashtagsText: String,
    val outputFile: File,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val fps: Int,
    val fileSizeBytes: Long,
    val savedToGalleryUri: Uri? = null,
    val exportedAtMs: Long = System.currentTimeMillis()
)

data class AnalysisProgress(
    val active: Boolean = false,
    val phase: String = "",
    val detail: String = "",
    val progress: Float = 0f,
    val partialWindows: List<AnalysisWindow> = emptyList()
)

data class DownloadProgress(
    val active: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val progress: Float = 0f,
    val error: String? = null
)

data class ExportProgress(
    val active: Boolean = false,
    val currentClipIndex: Int = 0,
    val totalClips: Int = 1,
    val currentClipTitle: String = "",
    val currentClipProgress: Float = 0f,
    val phase: String = "",
    val error: String? = null
)

data class UserPreferences(
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val defaultFps: ExportFps = ExportFps.FPS_30,
    val defaultBitrate: ExportBitrate = ExportBitrate.ULTRA,
    val defaultCaptionStyle: CaptionStyle = CaptionStyle.BOLD_POP,
    val defaultReframeMode: ReframeMode = ReframeMode.SMART_CROP
) {
    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-3.8-flash"
        const val FALLBACK_GEMINI_MODEL = "gemini-3.5-flash-lite"
    }
}

data class AiEnhancementResult(
    val transcript: String,
    val title: String,
    val description: String,
    val hashtags: List<String>,
    val hookReason: String,
    val suggestedScoreBoost: Int = 0
)

fun formatTimeMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0) {
        String.format("%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format("%02d:%02d", mins, secs)
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format("%.2f GB", gb)
        mb >= 1.0 -> String.format("%.1f MB", mb)
        else -> String.format("%.0f KB", kb)
    }
}
