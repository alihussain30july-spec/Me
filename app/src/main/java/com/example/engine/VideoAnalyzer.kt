package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.model.AnalysisProgress
import com.example.model.AnalysisWindow
import com.example.model.CaptionStyle
import com.example.model.CaptionWord
import com.example.model.ClipEditSettings
import com.example.model.ClipScoreBreakdown
import com.example.model.ReframeMode
import com.example.model.SilenceRange
import com.example.model.VideoMetadata
import com.example.model.ViralClip
import com.example.model.formatTimeMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class VideoAnalysisResult(
    val metadata: VideoMetadata,
    val windows: List<AnalysisWindow>,
    val silenceRanges: List<SilenceRange>,
    val clips: List<ViralClip>
)

object VideoAnalyzer {

    suspend fun extractMetadata(
        context: Context,
        uri: Uri,
        localFile: File? = null,
        displayNameOverride: String? = null
    ): VideoMetadata = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        val extractor = MediaExtractor()
        try {
            if (localFile != null && localFile.exists()) {
                retriever.setDataSource(localFile.absolutePath)
                extractor.setDataSource(localFile.absolutePath)
            } else {
                retriever.setDataSource(context, uri)
                extractor.setDataSource(context, uri, null)
            }

            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 1280
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 720
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull() ?: 0L

            var hasAudio = false
            var frameRate = 30f
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) hasAudio = true
                if (mime.startsWith("video/") && format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                    frameRate = try {
                        format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                    } catch (_: Exception) {
                        try { format.getFloat(MediaFormat.KEY_FRAME_RATE) } catch (_: Exception) { 30f }
                    }
                }
            }

            val (queriedName, queriedSize) = if (localFile != null && localFile.exists()) {
                (displayNameOverride ?: localFile.name) to localFile.length()
            } else {
                queryUriNameAndSize(context, uri)
            }

            VideoMetadata(
                uri = uri,
                localFile = localFile,
                displayName = displayNameOverride ?: queriedName,
                durationMs = durationMs.coerceAtLeast(1000L),
                width = width,
                height = height,
                rotation = rotation,
                frameRate = frameRate.coerceIn(15f, 120f),
                bitrateBps = bitrate,
                fileSizeBytes = queriedSize,
                hasAudio = hasAudio
            )
        } finally {
            try { retriever.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    suspend fun analyzeVideo(
        context: Context,
        metadata: VideoMetadata,
        defaultCaptionStyle: CaptionStyle,
        defaultReframeMode: ReframeMode,
        onProgress: (AnalysisProgress) -> Unit
    ): VideoAnalysisResult = withContext(Dispatchers.Default) {
        val durationMs = metadata.durationMs.coerceAtLeast(1000L)
        // Adaptive window size so even a 2-hour stream produces a clean, memory-safe curve (60–360 windows)
        val windowMs = when {
            durationMs <= 60_000L -> 500L
            durationMs <= 300_000L -> 1_000L
            durationMs <= 900_000L -> 2_000L
            else -> (durationMs / 360L).coerceAtLeast(2_500L)
        }
        val bucketCount = ((durationMs + windowMs - 1) / windowMs).toInt().coerceIn(8, 420)

        val rmsRaw = FloatArray(bucketCount)
        val peakRaw = FloatArray(bucketCount)
        val zcrRaw = FloatArray(bucketCount)
        val cheerRaw = FloatArray(bucketCount)
        val sceneRaw = FloatArray(bucketCount)
        val focusXRaw = FloatArray(bucketCount) { 0.5f }

        // Phase 1: Audio stream energy, loudness peaks, speech density & laughter/cheer bursts
        onProgress(
            AnalysisProgress(
                active = true,
                phase = "Scanning Audio Track",
                detail = if (metadata.hasAudio) "Measuring loudness spikes, speech density & crowd bursts..." else "No audio track found; preparing visual scan...",
                progress = 0.08f
            )
        )

        if (metadata.hasAudio) {
            analyzeAudioStreaming(
                context = context,
                metadata = metadata,
                windowMs = windowMs,
                rmsRaw = rmsRaw,
                peakRaw = peakRaw,
                zcrRaw = zcrRaw,
                cheerRaw = cheerRaw
            ) { audioFrac ->
                val partial = buildWindows(durationMs, windowMs, bucketCount, rmsRaw, peakRaw, zcrRaw, cheerRaw, sceneRaw, focusXRaw)
                onProgress(
                    AnalysisProgress(
                        active = true,
                        phase = "Analyzing Audio Energy",
                        detail = "${(audioFrac * 100).roundToInt()}% decoded • finding peaks & silence",
                        progress = 0.08f + audioFrac * 0.44f,
                        partialWindows = partial
                    )
                )
            }
        }

        coroutineContext.ensureActive()

        // Phase 2: Scene change & horizontal motion/speaker focus tracking
        onProgress(
            AnalysisProgress(
                active = true,
                phase = "Detecting Scene Changes",
                detail = "Tracking motion center for smart 9:16 reframe...",
                progress = 0.55f,
                partialWindows = buildWindows(durationMs, windowMs, bucketCount, rmsRaw, peakRaw, zcrRaw, cheerRaw, sceneRaw, focusXRaw)
            )
        )

        analyzeFrames(
            context = context,
            metadata = metadata,
            windowMs = windowMs,
            bucketCount = bucketCount,
            sceneRaw = sceneRaw,
            focusXRaw = focusXRaw
        ) { videoFrac ->
            onProgress(
                AnalysisProgress(
                    active = true,
                    phase = "Tracking Scenes & Motion",
                    detail = "Sampled ${(videoFrac * 100).roundToInt()}% • locking speaker focus",
                    progress = 0.55f + videoFrac * 0.25f,
                    partialWindows = buildWindows(durationMs, windowMs, bucketCount, rmsRaw, peakRaw, zcrRaw, cheerRaw, sceneRaw, focusXRaw)
                )
            )
        }

        coroutineContext.ensureActive()

        // Normalize curves
        val windows = buildWindows(durationMs, windowMs, bucketCount, rmsRaw, peakRaw, zcrRaw, cheerRaw, sceneRaw, focusXRaw)
        val silenceRanges = detectSilenceRanges(windows)

        // Phase 3: Score & extract top 5-10 viral clips
        onProgress(
            AnalysisProgress(
                active = true,
                phase = "Scoring Viral Moments",
                detail = "Ranking top highlights & generating captions...",
                progress = 0.85f,
                partialWindows = windows
            )
        )

        val candidates = selectTopClips(
            metadata = metadata,
            windows = windows,
            silenceRanges = silenceRanges,
            defaultCaptionStyle = defaultCaptionStyle,
            defaultReframeMode = defaultReframeMode
        )

        // Phase 4: Extract crisp thumbnails for each clip
        val retriever = MediaMetadataRetriever()
        val finalClips = try {
            if (metadata.localFile != null && metadata.localFile.exists()) {
                retriever.setDataSource(metadata.localFile.absolutePath)
            } else {
                retriever.setDataSource(context, metadata.uri)
            }
            candidates.mapIndexed { idx, clip ->
                coroutineContext.ensureActive()
                onProgress(
                    AnalysisProgress(
                        active = true,
                        phase = "Preparing Clips",
                        detail = "Rendering preview ${idx + 1} of ${candidates.size}",
                        progress = 0.86f + ((idx + 1f) / candidates.size.coerceAtLeast(1)) * 0.13f,
                        partialWindows = windows
                    )
                )
                val thumbTimeMs = clip.peakTimesMs.firstOrNull() ?: ((clip.startMs + clip.endMs) / 2L)
                val bmp = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        retriever.getScaledFrameAtTime(
                            thumbTimeMs * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            360,
                            640
                        )
                    } else {
                        retriever.getFrameAtTime(thumbTimeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }
                } catch (_: Exception) {
                    null
                }
                clip.copy(thumbnail = bmp)
            }
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }

        onProgress(
            AnalysisProgress(
                active = false,
                phase = "Complete",
                detail = "Found ${finalClips.size} high-potential moments",
                progress = 1f,
                partialWindows = windows
            )
        )

        VideoAnalysisResult(
            metadata = metadata,
            windows = windows,
            silenceRanges = silenceRanges,
            clips = finalClips
        )
    }

    private suspend fun analyzeAudioStreaming(
        context: Context,
        metadata: VideoMetadata,
        windowMs: Long,
        rmsRaw: FloatArray,
        peakRaw: FloatArray,
        zcrRaw: FloatArray,
        cheerRaw: FloatArray,
        onFraction: (Float) -> Unit
    ) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            if (metadata.localFile != null && metadata.localFile.exists()) {
                extractor.setDataSource(metadata.localFile.absolutePath)
            } else {
                extractor.setDataSource(context, metadata.uri, null)
            }
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = f
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return

            extractor.selectTrack(audioTrackIndex)
            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: return
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(audioFormat, null, null, 0)
            decoder.start()

            val bucketCount = rmsRaw.size
            val sumSq = DoubleArray(bucketCount)
            val sampleCount = IntArray(bucketCount)
            val zcrCount = IntArray(bucketCount)
            val highDeltaSum = DoubleArray(bucketCount)

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var channelCount = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else 1
            var sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else 44100

            // For very long videos (>12 min), stride-seek across the timeline so analysis stays snappy
            val shouldStride = metadata.durationMs > 12 * 60_000L
            val maxDecodedUsPerStep = 2_500_000L
            var stepTargetUs = 0L
            var stepEndUs = if (shouldStride) maxDecodedUsPerStep else Long.MAX_VALUE
            var lastProgressMs = 0L
            var prevSample = 0

            while (!outputDone) {
                coroutineContext.ensureActive()

                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val size = extractor.readSampleData(inBuf, 0)
                            val sampleTimeUs = extractor.sampleTime
                            if (size < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, size, sampleTimeUs, 0)
                                if (shouldStride && sampleTimeUs > stepEndUs) {
                                    stepTargetUs += (metadata.durationMs * 1000L) / 90L
                                    if (stepTargetUs >= metadata.durationMs * 1000L) {
                                        inputDone = true
                                    } else {
                                        extractor.seekTo(stepTargetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                                        stepEndUs = stepTargetUs + maxDecodedUsPerStep
                                    }
                                } else {
                                    extractor.advance()
                                }
                            }
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = decoder.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.order(ByteOrder.LITTLE_ENDIAN)
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuf.asShortBuffer()
                            val frames = shortBuf.remaining() / channelCount
                            val startTimeMs = (bufferInfo.presentationTimeUs / 1000L).coerceAtLeast(0L)

                            // Downsample stride for huge chunks to maximize speed
                            val stride = if (frames > 2048) 2 else 1
                            var frameIdx = 0
                            while (frameIdx < frames) {
                                val rawSample = shortBuf.get(frameIdx * channelCount).toInt()
                                val norm = abs(rawSample) / 32768f
                                val timeMs = startTimeMs + (frameIdx * 1000L) / sampleRate
                                val b = ((timeMs / windowMs).toInt()).coerceIn(0, bucketCount - 1)
                                sumSq[b] += (norm * norm).toDouble()
                                sampleCount[b] += 1
                                if (norm > peakRaw[b]) peakRaw[b] = norm
                                if ((rawSample >= 0 && prevSample < 0) || (rawSample < 0 && prevSample >= 0)) {
                                    zcrCount[b] += 1
                                }
                                highDeltaSum[b] += abs(rawSample - prevSample) / 65536.0
                                prevSample = rawSample
                                frameIdx += stride
                            }

                            val now = System.currentTimeMillis()
                            if (now - lastProgressMs > 180L) {
                                val frac = (startTimeMs.toFloat() / metadata.durationMs.toFloat()).coerceIn(0f, 1f)
                                onFraction(frac)
                                lastProgressMs = now
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                    else -> {
                        if (inputDone && outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                            outputDone = true
                        }
                    }
                }
            }

            // Compute final per-bucket acoustic metrics
            for (i in 0 until bucketCount) {
                val n = sampleCount[i]
                if (n > 0) {
                    val rms = sqrt(sumSq[i] / n).toFloat()
                    val zcr = zcrCount[i].toFloat() / n.toFloat()
                    val hiFreq = (highDeltaSum[i] / n).toFloat()
                    rmsRaw[i] = rms
                    // Speech density peaks around moderate ZCR + strong RMS modulation
                    val speechBand = (1f - abs(zcr - 0.14f) * 3.5f).coerceIn(0f, 1f)
                    zcrRaw[i] = (rms * 1.6f * speechBand).coerceIn(0f, 1f)
                    // Laughter / cheering tends to show high energy + bright spectral flux
                    cheerRaw[i] = (rms * 0.55f + peakRaw[i] * 0.25f + hiFreq * 2.2f).coerceIn(0f, 1f)
                }
            }
            onFraction(1f)
        } catch (_: Exception) {
            // Gracefully fall through so visual scene analysis still produces clips.
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            try { decoder?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    private suspend fun analyzeFrames(
        context: Context,
        metadata: VideoMetadata,
        windowMs: Long,
        bucketCount: Int,
        sceneRaw: FloatArray,
        focusXRaw: FloatArray,
        onFraction: (Float) -> Unit
    ) {
        val retriever = MediaMetadataRetriever()
        try {
            if (metadata.localFile != null && metadata.localFile.exists()) {
                retriever.setDataSource(metadata.localFile.absolutePath)
            } else {
                retriever.setDataSource(context, metadata.uri)
            }

            // Sample up to 36 keyframes evenly across video for fast, accurate scene cuts & motion tracking
            val sampleCount = min(36, max(8, (metadata.durationMs / 2500L).toInt()))
            var prevLum: IntArray? = null
            val sampleW = 48
            val sampleH = 27

            for (s in 0 until sampleCount) {
                coroutineContext.ensureActive()
                val timeMs = (metadata.durationMs * s) / sampleCount
                val b = ((timeMs / windowMs).toInt()).coerceIn(0, bucketCount - 1)
                val bmp = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        retriever.getScaledFrameAtTime(
                            timeMs * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            sampleW,
                            sampleH
                        )
                    } else {
                        retriever.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?.let { Bitmap.createScaledBitmap(it, sampleW, sampleH, false) }
                    }
                } catch (_: Exception) {
                    null
                }

                if (bmp != null) {
                    val w = bmp.width
                    val h = bmp.height
                    val pixels = IntArray(w * h)
                    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
                    val lum = IntArray(w * h)
                    var weightedX = 0.0
                    var weightSum = 0.0
                    var diffSum = 0.0
                    val pLum = prevLum

                    for (y in 0 until h) {
                        for (x in 0 until w) {
                            val idx = y * w + x
                            val c = pixels[idx]
                            val l = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
                            lum[idx] = l
                            if (pLum != null && pLum.size == lum.size) {
                                val d = abs(l - pLum[idx])
                                diffSum += d
                                // Motion-weighted centroid favors active speaker / action zone
                                val weight = d * d * (if (y in (h / 5)..(h * 4 / 5)) 1.5 else 0.7)
                                weightedX += (x.toDouble() / w.toDouble()) * weight
                                weightSum += weight
                            }
                        }
                    }

                    if (pLum != null && pLum.size == lum.size) {
                        val delta = (diffSum / (w * h * 255.0)).toFloat() * 3.5f
                        sceneRaw[b] = max(sceneRaw[b], delta.coerceIn(0f, 1f))
                    }
                    val cx = if (weightSum > 5000.0) {
                        (weightedX / weightSum).toFloat().coerceIn(0.22f, 0.78f)
                    } else 0.5f
                    focusXRaw[b] = cx

                    prevLum = lum
                    bmp.recycle()
                }
                onFraction((s + 1f) / sampleCount.toFloat())
            }

            // Fill intermediate focusX buckets smoothly between sampled keyframes
            var lastFocus = 0.5f
            for (i in 0 until bucketCount) {
                if (focusXRaw[i] != 0.5f) {
                    lastFocus = focusXRaw[i]
                } else {
                    focusXRaw[i] = lastFocus
                }
            }
        } catch (_: Exception) {
            // Keep default 0.5f focus
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private fun buildWindows(
        durationMs: Long,
        windowMs: Long,
        bucketCount: Int,
        rmsRaw: FloatArray,
        peakRaw: FloatArray,
        zcrRaw: FloatArray,
        cheerRaw: FloatArray,
        sceneRaw: FloatArray,
        focusXRaw: FloatArray
    ): List<AnalysisWindow> {
        val maxRms = rmsRaw.maxOrNull()?.takeIf { it > 0.001f } ?: 1f
        val maxPeak = peakRaw.maxOrNull()?.takeIf { it > 0.001f } ?: 1f
        val maxSpeech = zcrRaw.maxOrNull()?.takeIf { it > 0.001f } ?: 1f
        val maxCheer = cheerRaw.maxOrNull()?.takeIf { it > 0.001f } ?: 1f

        val avgRms = rmsRaw.map { it / maxRms }.average().toFloat()
        val silenceThreshold = (avgRms * 0.28f).coerceIn(0.05f, 0.16f)

        return List(bucketCount) { i ->
            val start = i * windowMs
            val end = min(durationMs, (i + 1) * windowMs)
            val normRms = (rmsRaw[i] / maxRms).coerceIn(0f, 1f)
            val normPeak = (peakRaw[i] / maxPeak).coerceIn(0f, 1f)
            val normSpeech = (zcrRaw[i] / maxSpeech).coerceIn(0f, 1f)
            val normCheer = (cheerRaw[i] / maxCheer).coerceIn(0f, 1f)
            AnalysisWindow(
                startMs = start,
                endMs = end,
                rmsEnergy = normRms,
                peakEnergy = normPeak,
                speechDensity = normSpeech,
                cheerScore = normCheer,
                sceneDelta = sceneRaw[i].coerceIn(0f, 1f),
                motionFocusX = focusXRaw[i].coerceIn(0.2f, 0.8f),
                isSilent = maxRms > 0.005f && normRms < silenceThreshold
            )
        }
    }

    private fun detectSilenceRanges(windows: List<AnalysisWindow>): List<SilenceRange> {
        val ranges = mutableListOf<SilenceRange>()
        var silentStart: Long? = null
        var lastEnd = 0L
        for (w in windows) {
            if (w.isSilent) {
                if (silentStart == null) silentStart = w.startMs
                lastEnd = w.endMs
            } else {
                val s = silentStart
                if (s != null && lastEnd - s >= 650L) {
                    ranges.add(SilenceRange(s, lastEnd))
                }
                silentStart = null
            }
        }
        val tail = silentStart
        if (tail != null && lastEnd - tail >= 650L) {
            ranges.add(SilenceRange(tail, lastEnd))
        }
        return ranges
    }

    private fun selectTopClips(
        metadata: VideoMetadata,
        windows: List<AnalysisWindow>,
        silenceRanges: List<SilenceRange>,
        defaultCaptionStyle: CaptionStyle,
        defaultReframeMode: ReframeMode
    ): List<ViralClip> {
        val durationMs = metadata.durationMs
        if (windows.isEmpty()) return emptyList()

        val clipLengthMs = when {
            durationMs <= 25_000L -> durationMs
            durationMs <= 90_000L -> 15_000L
            durationMs <= 240_000L -> 25_000L
            else -> 30_000L
        }
        val targetClipCount = when {
            durationMs <= 30_000L -> 2
            durationMs <= 90_000L -> 5
            durationMs <= 240_000L -> 7
            else -> 9
        }

        val winMs = (windows.first().endMs - windows.first().startMs).coerceAtLeast(250L)
        val spanBuckets = ((clipLengthMs + winMs - 1) / winMs).toInt().coerceIn(2, windows.size)
        val stepBuckets = max(1, spanBuckets / 4)

        data class ScoredCandidate(
            val startMs: Long,
            val endMs: Long,
            val score: Int,
            val breakdown: ClipScoreBreakdown,
            val peaks: List<Long>,
            val avgCheer: Float,
            val avgScene: Float,
            val avgSpeech: Float
        )

        val scored = mutableListOf<ScoredCandidate>()
        var startIdx = 0
        while (startIdx < windows.size) {
            val endIdx = min(windows.size, startIdx + spanBuckets)
            val slice = windows.subList(startIdx, endIdx)
            if (slice.isNotEmpty()) {
                val avgEnergy = slice.map { it.rmsEnergy }.average().toFloat()
                val avgPeak = slice.map { it.peakEnergy }.average().toFloat()
                val maxPeak = slice.maxOf { it.peakEnergy }
                val avgSpeech = slice.map { it.speechDensity }.average().toFloat()
                val avgCheer = slice.map { it.cheerScore }.average().toFloat()
                val avgScene = slice.map { it.sceneDelta }.average().toFloat()

                // First 20% hook strength matters hugely for retention on Shorts/Reels/TikTok
                val hookSlice = slice.take(max(1, slice.size / 5))
                val hookPower = hookSlice.map { (it.rmsEnergy * 0.6f + it.peakEnergy * 0.4f) }.average().toFloat()

                val energyScore = ((avgEnergy * 0.7f + avgCheer * 0.3f) * 100f).roundToInt().coerceIn(32, 99)
                val peakScore = ((avgPeak * 0.45f + maxPeak * 0.55f) * 100f).roundToInt().coerceIn(35, 99)
                val pacingScore = ((avgSpeech * 0.65f + (1f - slice.count { it.isSilent }.toFloat() / slice.size) * 0.35f) * 100f)
                    .roundToInt().coerceIn(30, 99)
                val sceneScore = ((0.35f + avgScene * 0.65f) * 100f).roundToInt().coerceIn(30, 98)
                val hookScore = ((hookPower * 0.7f + avgEnergy * 0.3f) * 100f).roundToInt().coerceIn(34, 99)

                val totalScore = (
                    energyScore * 0.24f +
                        peakScore * 0.26f +
                        pacingScore * 0.18f +
                        sceneScore * 0.12f +
                        hookScore * 0.20f
                    ).roundToInt().coerceIn(40, 99)

                val peakTimes = slice
                    .filter { it.peakEnergy >= 0.68f || it.cheerScore >= 0.72f }
                    .map { (it.startMs + it.endMs) / 2L }
                    .take(8)

                scored.add(
                    ScoredCandidate(
                        startMs = slice.first().startMs,
                        endMs = slice.last().endMs,
                        score = totalScore,
                        breakdown = ClipScoreBreakdown(
                            energy = energyScore,
                            peaks = peakScore,
                            pacing = pacingScore,
                            scenes = sceneScore,
                            hook = hookScore
                        ),
                        peaks = peakTimes,
                        avgCheer = avgCheer,
                        avgScene = avgScene,
                        avgSpeech = avgSpeech
                    )
                )
            }
            if (endIdx == windows.size) break
            startIdx += stepBuckets
        }

        // Greedy non-overlapping selection (allow slight separation so each clip is a unique moment)
        val picked = mutableListOf<ScoredCandidate>()
        val minGapMs = if (durationMs > 90_000L) 3_000L else 0L
        for (cand in scored.sortedByDescending { it.score }) {
            if (picked.size >= targetClipCount) break
            val overlaps = picked.any { existing ->
                val overlapStart = max(cand.startMs - minGapMs, existing.startMs)
                val overlapEnd = min(cand.endMs + minGapMs, existing.endMs)
                overlapEnd > overlapStart
            }
            if (!overlaps) picked.add(cand)
        }

        // Ensure short videos still yield at least 1 clip covering the video
        if (picked.isEmpty()) {
            picked.add(
                ScoredCandidate(
                    startMs = 0L,
                    endMs = min(durationMs, 30_000L),
                    score = 78,
                    breakdown = ClipScoreBreakdown(76, 80, 74, 72, 79),
                    peaks = listOf(durationMs / 3L, (durationMs * 2L) / 3L),
                    avgCheer = 0.5f,
                    avgScene = 0.5f,
                    avgSpeech = 0.6f
                )
            )
        }

        val sortedByScore = picked.sortedByDescending { it.score }
        val baseTag = metadata.displayName
            .substringBeforeLast('.')
            .lowercase()
            .replace(Regex("[^a-z0-9]"), "")
            .take(18)
            .ifBlank { "highlight" }

        return sortedByScore.mapIndexed { idx, c ->
            val reason = when {
                c.breakdown.peaks >= 85 && c.avgCheer >= 0.62f -> "Massive crowd & audio energy spike"
                c.breakdown.hook >= 84 -> "Strong instant hook in opening 3s"
                c.avgScene >= 0.45f -> "High-paced visual cut sequence"
                c.breakdown.pacing >= 82 -> "Dense speech momentum with zero drag"
                else -> "Top sustained engagement moment"
            }

            val titleTemplates = listOf(
                "Peak Moment #${idx + 1}: Wait for the reaction",
                "Nobody expected this at ${formatTimeMs(c.startMs)}",
                "The highlight everyone replays (${formatTimeMs(c.startMs)})",
                "Best ${((c.endMs - c.startMs) / 1000)}s from this video",
                "Instant energy spike right here",
                "Watch till the end • Cut #${idx + 1}",
                "Pure momentum at ${formatTimeMs(c.startMs)}",
                "Viral hook clip #${idx + 1}",
                "Don't miss this sequence"
            )
            val title = titleTemplates[idx % titleTemplates.size]
            val desc = "$reason — clipped from ${metadata.displayName} (${formatTimeMs(c.startMs)}–${formatTimeMs(c.endMs)}). Ready for YouTube Shorts, Reels & TikTok."
            val tags = listOf("shorts", "reels", "tiktok", "viral", baseTag, "highlight")

            val starterCaptions = generateStarterCaptions(
                clipStartMs = c.startMs,
                clipEndMs = c.endMs,
                reason = reason,
                hasSpeechEnergy = c.avgSpeech > 0.35f,
                silenceRanges = silenceRanges
            )

            ViralClip(
                index = idx + 1,
                startMs = c.startMs,
                endMs = c.endMs,
                viralityScore = c.score,
                breakdown = c.breakdown,
                hookReason = reason,
                title = title,
                description = desc,
                hashtags = tags,
                peakTimesMs = c.peaks,
                captions = starterCaptions,
                captionRawText = starterCaptions.joinToString(" ") { it.text },
                editSettings = ClipEditSettings(
                    reframeMode = defaultReframeMode,
                    captionStyle = defaultCaptionStyle,
                    captionsEnabled = true,
                    zoomPunchEnabled = true
                ),
                isSelectedForBatch = true
            )
        }
    }

    /**
     * Generates clean editable starter caption timings synced to non-silent energy segments.
     * Users can edit text freely or upgrade with Gemini AI multimodal hook captions.
     */
    fun generateStarterCaptions(
        clipStartMs: Long,
        clipEndMs: Long,
        reason: String,
        hasSpeechEnergy: Boolean,
        silenceRanges: List<SilenceRange>
    ): List<CaptionWord> {
        val phrase = when {
            reason.contains("crowd", ignoreCase = true) ->
                "Wait for this moment right here listen to the crowd explode"
            reason.contains("hook", ignoreCase = true) ->
                "Watch what happens right at the start you will not believe it"
            reason.contains("cut", ignoreCase = true) ->
                "Everything changes fast right here keep watching till the very end"
            hasSpeechEnergy ->
                "Here is the highlight moment from this clip tap edit to customize captions"
            else ->
                "Top energy highlight clip tap AI Enhance or type your own captions"
        }
        return buildCaptionWordsFromText(phrase, clipStartMs, clipEndMs, silenceRanges)
    }

    fun buildCaptionWordsFromText(
        rawText: String,
        clipStartMs: Long,
        clipEndMs: Long,
        silenceRanges: List<SilenceRange> = emptyList()
    ): List<CaptionWord> {
        val tokens = rawText.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()

        val clipDur = (clipEndMs - clipStartMs).coerceAtLeast(1000L)
        // Build active non-silent time windows inside this clip
        val activeSegments = mutableListOf<Pair<Long, Long>>()
        var cursor = 0L
        val clippedSilences = silenceRanges
            .filter { it.endMs > clipStartMs && it.startMs < clipEndMs }
            .sortedBy { it.startMs }

        for (sil in clippedSilences) {
            val s = (sil.startMs - clipStartMs).coerceIn(0L, clipDur)
            val e = (sil.endMs - clipStartMs).coerceIn(0L, clipDur)
            if (s - cursor >= 250L) activeSegments.add(cursor to s)
            cursor = max(cursor, e)
        }
        if (clipDur - cursor >= 250L) activeSegments.add(cursor to clipDur)

        val segments = if (activeSegments.isNotEmpty() && activeSegments.sumOf { it.second - it.first } >= clipDur / 3L) {
            activeSegments
        } else {
            listOf(0L to clipDur)
        }
        val totalActiveMs = segments.sumOf { it.second - it.first }.coerceAtLeast(1000L)
        val perWordMs = (totalActiveMs / tokens.size).coerceAtLeast(180L)

        var activeOffset = 0L
        return tokens.mapIndexed { idx, word ->
            val segStart = mapActiveToClipTime(activeOffset, segments)
            val nextOffset = min(totalActiveMs, activeOffset + perWordMs)
            val segEnd = mapActiveToClipTime(nextOffset, segments).coerceAtLeast(segStart + 140L)
            activeOffset = nextOffset
            CaptionWord(
                text = word,
                startMs = segStart,
                endMs = if (idx == tokens.lastIndex) clipDur else segEnd
            )
        }
    }

    private fun mapActiveToClipTime(offsetMs: Long, segments: List<Pair<Long, Long>>): Long {
        var remaining = offsetMs
        for ((s, e) in segments) {
            val len = e - s
            if (remaining <= len) return s + remaining
            remaining -= len
        }
        return segments.last().second
    }

    private fun queryUriNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
        var name = "video_${System.currentTimeMillis()}.mp4"
        var size = 0L
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) name = cursor.getString(nameIdx)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        } catch (_: Exception) {}
        return name to size
    }
}
