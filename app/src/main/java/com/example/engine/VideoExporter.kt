package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.view.Surface
import com.example.model.AnalysisWindow
import com.example.model.CaptionStyle
import com.example.model.ExportBitrate
import com.example.model.ExportFps
import com.example.model.ExportResult
import com.example.model.ReframeMode
import com.example.model.SilenceRange
import com.example.model.VideoMetadata
import com.example.model.ViralClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Fully on-device 1080x1920 (9:16) H.264 MP4 exporter with zero watermark.
 * Uses MediaCodec hardware encoder (COLOR_FormatSurface) + MediaMuxer + AAC audio mixer.
 */
object VideoExporter {

    const val OUT_WIDTH = 1080
    const val OUT_HEIGHT = 1920
    private const val AUDIO_SAMPLE_RATE = 44100
    private const val AUDIO_CHANNELS = 2
    private const val AUDIO_BITRATE = 192_000

    data class KeepSegment(val startMs: Long, val endMs: Long) {
        val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
    }

    suspend fun exportClip(
        context: Context,
        metadata: VideoMetadata,
        clip: ViralClip,
        windows: List<AnalysisWindow>,
        silenceRanges: List<SilenceRange>,
        fps: ExportFps,
        bitrate: ExportBitrate,
        onProgress: (progress: Float, phase: String) -> Unit
    ): Result<ExportResult> = withContext(Dispatchers.Default) {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeTitle = clip.title
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .take(28)
            .ifBlank { "clip_${clip.index}" }
        val outFile = File(exportsDir, "ClipFast_${safeTitle}_${System.currentTimeMillis()}.mp4")

        val settings = clip.editSettings
        val speed = settings.speed.coerceIn(0.5f, 2.5f)
        val keepSegments = buildKeepSegments(clip.startMs, clip.endMs, silenceRanges, settings.silenceRemoval)
        val totalSrcActiveMs = keepSegments.sumOf { it.durationMs }.coerceAtLeast(1000L)
        val totalOutDurationMs = (totalSrcActiveMs / speed).toLong().coerceAtLeast(1000L)

        var videoEncoder: MediaCodec? = null
        var audioEncoder: MediaCodec? = null
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        val retriever = MediaMetadataRetriever()

        try {
            if (metadata.localFile != null && metadata.localFile.exists()) {
                retriever.setDataSource(metadata.localFile.absolutePath)
            } else {
                retriever.setDataSource(context, metadata.uri)
            }

            onProgress(0.03f, "Configuring H.264 encoder...")

            val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, OUT_WIDTH, OUT_HEIGHT).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate.bps)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps.value)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            videoEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            videoEncoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = videoEncoder.createInputSurface()
            videoEncoder.start()

            // Optional mixed audio track (source clip + optional BGM)
            val includeAudio = metadata.hasAudio || settings.bgmUri != null
            val pcmAudio: ShortArray? = if (includeAudio) {
                onProgress(0.08f, "Mixing audio track...")
                decodeAndMixAudio(
                    context = context,
                    metadata = metadata,
                    keepSegments = keepSegments,
                    speed = speed,
                    originalVolume = settings.originalVolume,
                    bgmUri = settings.bgmUri,
                    bgmVolume = settings.bgmVolume,
                    targetDurationMs = totalOutDurationMs
                )
            } else null

            val hasFinalAudio = pcmAudio != null && pcmAudio.isNotEmpty()
            if (hasFinalAudio) {
                val audioFormat = MediaFormat.createAudioFormat(
                    MediaFormat.MIMETYPE_AUDIO_AAC,
                    AUDIO_SAMPLE_RATE,
                    AUDIO_CHANNELS
                ).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384 * 2)
                }
                audioEncoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                audioEncoder.configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                audioEncoder.start()
            }

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var videoTrackIndex = -1
            var audioTrackIndex = -1
            val vInfo = MediaCodec.BufferInfo()
            val aInfo = MediaCodec.BufferInfo()

            fun startMuxerIfReady() {
                if (!muxerStarted && videoTrackIndex >= 0 && (!hasFinalAudio || audioTrackIndex >= 0)) {
                    muxer.start()
                    muxerStarted = true
                }
            }

            val totalFrames = ((totalOutDurationMs * fps.value) / 1000L).toInt().coerceAtLeast(fps.value)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val dimPaint = Paint().apply { color = Color.argb(120, 6, 8, 12) }

            val frameStepMs = 1000.0 / fps.value.toDouble()
            // Sample source frame bitmap at up to ~15-20 fps effective refresh while animating captions & zoom at full 30/60 fps
            val minDecodeStepMs = max(55.0, frameStepMs)
            var cachedFrame: Bitmap? = null
            var cachedBlurBg: Bitmap? = null
            var lastDecodedSrcMs = -10_000L
            var smoothFocusX = 0.5f

            val captionRenderer = CaptionCanvasRenderer(clip.editSettings.captionStyle)

            onProgress(0.14f, "Rendering 1080×1920 frames...")

            // Audio feed state
            var audioByteCursor = 0
            val totalAudioShorts = pcmAudio?.size ?: 0
            var audioInputDone = !hasFinalAudio
            var audioOutputDone = !hasFinalAudio

            for (frameIdx in 0 until totalFrames) {
                coroutineContext.ensureActive()

                val outTimeMs = (frameIdx * 1000.0 / fps.value.toDouble()).toLong()
                val srcActiveMs = (outTimeMs * speed).toLong().coerceAtMost(totalSrcActiveMs)
                val srcAbsMs = mapActiveToSourceMs(srcActiveMs, keepSegments)

                if (cachedFrame == null || abs(srcAbsMs - lastDecodedSrcMs) >= minDecodeStepMs) {
                    val fetched = fetchFrameBitmap(retriever, srcAbsMs)
                    if (fetched != null) {
                        cachedFrame?.recycle()
                        cachedFrame = fetched
                        lastDecodedSrcMs = srcAbsMs

                        if (settings.reframeMode == ReframeMode.BLUR_FIT) {
                            cachedBlurBg?.recycle()
                            cachedBlurBg = createSoftBlurBitmap(fetched)
                        }
                    }
                }

                // Smoothly track speaker/motion horizontal focus
                val targetFocusX = when (settings.reframeMode) {
                    ReframeMode.SMART_CROP -> lookupFocusX(srcAbsMs, windows)
                    ReframeMode.CENTER_CROP -> settings.manualFocusX
                    ReframeMode.BLUR_FIT -> 0.5f
                }
                smoothFocusX += (targetFocusX - smoothFocusX) * 0.14f

                // Compute zoom-punch factor on nearby peak spikes
                val zoomFactor = if (settings.zoomPunchEnabled) {
                    computeZoomPunch(srcAbsMs, clip.peakTimesMs)
                } else 1f

                // Render frame to MediaCodec InputSurface
                val canvas = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    inputSurface.lockHardwareCanvas()
                } else {
                    inputSurface.lockCanvas(null)
                }

                try {
                    canvas.drawColor(Color.rgb(10, 11, 15))
                    val frameBmp = cachedFrame
                    if (frameBmp != null) {
                        when (settings.reframeMode) {
                            ReframeMode.BLUR_FIT -> {
                                val bgBmp = cachedBlurBg ?: frameBmp
                                drawCenterCrop(canvas, bgBmp, 0.5f, 1.06f, bgPaint)
                                canvas.drawRect(0f, 0f, OUT_WIDTH.toFloat(), OUT_HEIGHT.toFloat(), dimPaint)
                                drawFitCenter(canvas, frameBmp, zoomFactor, fgPaint)
                            }
                            ReframeMode.SMART_CROP, ReframeMode.CENTER_CROP -> {
                                drawCenterCrop(canvas, frameBmp, smoothFocusX, zoomFactor, fgPaint)
                            }
                        }
                    }

                    // Draw animated word-by-word captions (no watermark!)
                    if (settings.captionsEnabled && clip.captions.isNotEmpty()) {
                        val relClipMs = (srcAbsMs - clip.startMs).coerceAtLeast(0L)
                        captionRenderer.drawCaptions(canvas, clip.captions, relClipMs)
                    }
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }

                // Drain video encoder
                drainVideoEncoder(
                    encoder = videoEncoder,
                    bufferInfo = vInfo,
                    muxer = muxer,
                    getMuxerStarted = { muxerStarted },
                    onFormatChanged = { fmt ->
                        if (videoTrackIndex < 0) {
                            videoTrackIndex = muxer.addTrack(fmt)
                            startMuxerIfReady()
                        }
                    },
                    trackIndexProvider = { videoTrackIndex },
                    endOfStream = false
                )

                // Interleave audio encoding once muxer starts (or to discover audio format)
                if (audioEncoder != null && (!audioOutputDone)) {
                    for (iter in 0 until 3) {
                        if (!audioInputDone) {
                            val inIdx = audioEncoder.dequeueInputBuffer(0)
                            if (inIdx >= 0) {
                                val inBuf = audioEncoder.getInputBuffer(inIdx)
                                if (inBuf != null) {
                                    inBuf.clear()
                                    val chunkShorts = min(2048, totalAudioShorts - audioByteCursor)
                                    val ptsUs = ((audioByteCursor / AUDIO_CHANNELS) * 1_000_000L) / AUDIO_SAMPLE_RATE
                                    if (chunkShorts <= 0) {
                                        audioEncoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                        audioInputDone = true
                                    } else {
                                        inBuf.order(ByteOrder.LITTLE_ENDIAN)
                                        val sBuf = inBuf.asShortBuffer()
                                        sBuf.put(pcmAudio!!, audioByteCursor, chunkShorts)
                                        audioEncoder.queueInputBuffer(inIdx, 0, chunkShorts * 2, ptsUs, 0)
                                        audioByteCursor += chunkShorts
                                    }
                                }
                            }
                        }
                        val done = drainAudioEncoder(
                            encoder = audioEncoder,
                            bufferInfo = aInfo,
                            muxer = muxer,
                            getMuxerStarted = { muxerStarted },
                            onFormatChanged = { fmt ->
                                if (audioTrackIndex < 0) {
                                    audioTrackIndex = muxer.addTrack(fmt)
                                    startMuxerIfReady()
                                }
                            },
                            trackIndexProvider = { audioTrackIndex }
                        )
                        if (done) {
                            audioOutputDone = true
                            break
                        }
                    }
                }

                if (frameIdx % 4 == 0 || frameIdx == totalFrames - 1) {
                    val frac = 0.14f + ((frameIdx + 1f) / totalFrames.toFloat()) * 0.78f
                    onProgress(frac, "Encoding frame ${frameIdx + 1}/$totalFrames (${fps.value} fps)...")
                }
            }

            cachedFrame?.recycle()
            cachedBlurBg?.recycle()

            onProgress(0.94f, "Finalizing MP4 container...")
            videoEncoder.signalEndOfInputStream()
            drainVideoEncoder(
                encoder = videoEncoder,
                bufferInfo = vInfo,
                muxer = muxer,
                getMuxerStarted = { muxerStarted },
                onFormatChanged = { fmt ->
                    if (videoTrackIndex < 0) {
                        videoTrackIndex = muxer.addTrack(fmt)
                        startMuxerIfReady()
                    }
                },
                trackIndexProvider = { videoTrackIndex },
                endOfStream = true
            )

            // Flush any remaining audio
            if (audioEncoder != null && !audioOutputDone) {
                var guard = 0
                while (!audioOutputDone && guard < 2000) {
                    guard++
                    if (!audioInputDone) {
                        val inIdx = audioEncoder.dequeueInputBuffer(5_000L)
                        if (inIdx >= 0) {
                            val inBuf = audioEncoder.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                inBuf.clear()
                                val chunkShorts = min(2048, totalAudioShorts - audioByteCursor)
                                val ptsUs = ((audioByteCursor / AUDIO_CHANNELS) * 1_000_000L) / AUDIO_SAMPLE_RATE
                                if (chunkShorts <= 0) {
                                    audioEncoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    audioInputDone = true
                                } else {
                                    inBuf.order(ByteOrder.LITTLE_ENDIAN)
                                    inBuf.asShortBuffer().put(pcmAudio!!, audioByteCursor, chunkShorts)
                                    audioEncoder.queueInputBuffer(inIdx, 0, chunkShorts * 2, ptsUs, 0)
                                    audioByteCursor += chunkShorts
                                }
                            }
                        }
                    }
                    audioOutputDone = drainAudioEncoder(
                        encoder = audioEncoder,
                        bufferInfo = aInfo,
                        muxer = muxer,
                        getMuxerStarted = { muxerStarted },
                        onFormatChanged = { fmt ->
                            if (audioTrackIndex < 0) {
                                audioTrackIndex = muxer.addTrack(fmt)
                                startMuxerIfReady()
                            }
                        },
                        trackIndexProvider = { audioTrackIndex }
                    )
                }
            }

            if (!muxerStarted) {
                throw IllegalStateException("Encoder did not emit track metadata on this device.")
            }

            onProgress(1f, "Export complete!")
            Result.success(
                ExportResult(
                    clipId = clip.id,
                    title = clip.title,
                    description = clip.description,
                    hashtagsText = clip.hashtagsText,
                    outputFile = outFile,
                    durationMs = totalOutDurationMs,
                    width = OUT_WIDTH,
                    height = OUT_HEIGHT,
                    fps = fps.value,
                    fileSizeBytes = outFile.length()
                )
            )
        } catch (e: Exception) {
            if (outFile.exists()) outFile.delete()
            Result.failure(e)
        } finally {
            try { inputSurface?.release() } catch (_: Exception) {}
            try { videoEncoder?.stop() } catch (_: Exception) {}
            try { videoEncoder?.release() } catch (_: Exception) {}
            try { audioEncoder?.stop() } catch (_: Exception) {}
            try { audioEncoder?.release() } catch (_: Exception) {}
            try {
                if (muxerStarted) muxer?.stop()
                muxer?.release()
            } catch (_: Exception) {}
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private fun drainVideoEncoder(
        encoder: MediaCodec,
        bufferInfo: MediaCodec.BufferInfo,
        muxer: MediaMuxer,
        getMuxerStarted: () -> Boolean,
        onFormatChanged: (MediaFormat) -> Unit,
        trackIndexProvider: () -> Int,
        endOfStream: Boolean
    ) {
        val timeoutUs = if (endOfStream) 10_000L else 0L
        var attempts = 0
        while (true) {
            val outIdx = encoder.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream || attempts++ > 12) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    onFormatChanged(encoder.outputFormat)
                }
                outIdx >= 0 -> {
                    val outBuf = encoder.getOutputBuffer(outIdx)
                    if (outBuf != null && bufferInfo.size > 0 && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        if (getMuxerStarted() && trackIndexProvider() >= 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndexProvider(), outBuf, bufferInfo)
                        }
                    }
                    encoder.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
                else -> break
            }
        }
    }

    private fun drainAudioEncoder(
        encoder: MediaCodec,
        bufferInfo: MediaCodec.BufferInfo,
        muxer: MediaMuxer,
        getMuxerStarted: () -> Boolean,
        onFormatChanged: (MediaFormat) -> Unit,
        trackIndexProvider: () -> Int
    ): Boolean {
        val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 0)
        return when {
            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                onFormatChanged(encoder.outputFormat)
                false
            }
            outIdx >= 0 -> {
                val outBuf = encoder.getOutputBuffer(outIdx)
                if (outBuf != null && bufferInfo.size > 0 && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    if (getMuxerStarted() && trackIndexProvider() >= 0) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(trackIndexProvider(), outBuf, bufferInfo)
                    }
                }
                encoder.releaseOutputBuffer(outIdx, false)
                (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
            }
            else -> false
        }
    }

    private fun buildKeepSegments(
        startMs: Long,
        endMs: Long,
        silenceRanges: List<SilenceRange>,
        removeSilence: Boolean
    ): List<KeepSegment> {
        if (!removeSilence || silenceRanges.isEmpty()) {
            return listOf(KeepSegment(startMs, endMs))
        }
        val clipped = silenceRanges
            .filter { it.endMs > startMs && it.startMs < endMs && it.durationMs >= 650L }
            .sortedBy { it.startMs }
        if (clipped.isEmpty()) return listOf(KeepSegment(startMs, endMs))

        val keep = mutableListOf<KeepSegment>()
        var cursor = startMs
        for (sil in clipped) {
            // Keep tiny 120ms breath padding around cuts for natural pacing
            val cutStart = max(startMs, sil.startMs + 120L)
            val cutEnd = min(endMs, sil.endMs - 120L)
            if (cutStart - cursor >= 250L) {
                keep.add(KeepSegment(cursor, cutStart))
            }
            cursor = max(cursor, cutEnd)
        }
        if (endMs - cursor >= 250L) {
            keep.add(KeepSegment(cursor, endMs))
        }
        return if (keep.isEmpty()) listOf(KeepSegment(startMs, endMs)) else keep
    }

    private fun mapActiveToSourceMs(activeMs: Long, segments: List<KeepSegment>): Long {
        var rem = activeMs
        for (seg in segments) {
            val len = seg.durationMs
            if (rem <= len) return seg.startMs + rem
            rem -= len
        }
        return segments.last().endMs
    }

    private fun fetchFrameBitmap(retriever: MediaMetadataRetriever, timeMs: Long): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    timeMs * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST,
                    720,
                    720
                ) ?: retriever.getScaledFrameAtTime(
                    timeMs * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    720,
                    720
                )
            } else {
                retriever.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun createSoftBlurBitmap(src: Bitmap): Bitmap {
        // Fast high-quality soft blur via aggressive downscale + smooth upscale (0 GC churn, works on API 24+)
        val tiny = Bitmap.createScaledBitmap(src, 22, 38, true)
        val soft = Bitmap.createScaledBitmap(tiny, 180, 320, true)
        tiny.recycle()
        return soft
    }

    private fun drawCenterCrop(
        canvas: Canvas,
        bmp: Bitmap,
        focusX: Float,
        zoom: Float,
        paint: Paint
    ) {
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        val scale = max(OUT_WIDTH / bw, OUT_HEIGHT / bh) * zoom
        val drawW = bw * scale
        val drawH = bh * scale
        val overflowX = (drawW - OUT_WIDTH).coerceAtLeast(0f)
        val left = -(overflowX * focusX.coerceIn(0f, 1f))
        val top = -((drawH - OUT_HEIGHT) * 0.5f)
        canvas.drawBitmap(bmp, null, RectF(left, top, left + drawW, top + drawH), paint)
    }

    private fun drawFitCenter(
        canvas: Canvas,
        bmp: Bitmap,
        zoom: Float,
        paint: Paint
    ) {
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        val scale = min(OUT_WIDTH / bw, OUT_HEIGHT / bh) * zoom
        val drawW = bw * scale
        val drawH = bh * scale
        val left = (OUT_WIDTH - drawW) * 0.5f
        val top = (OUT_HEIGHT - drawH) * 0.5f
        canvas.drawBitmap(bmp, null, RectF(left, top, left + drawW, top + drawH), paint)
    }

    private fun lookupFocusX(timeMs: Long, windows: List<AnalysisWindow>): Float {
        if (windows.isEmpty()) return 0.5f
        val w = windows.firstOrNull { timeMs in it.startMs..it.endMs } ?: windows.last()
        return w.motionFocusX.coerceIn(0.2f, 0.8f)
    }

    private fun computeZoomPunch(timeMs: Long, peakTimesMs: List<Long>): Float {
        var boost = 0f
        for (p in peakTimesMs) {
            val dt = abs(timeMs - p).toFloat()
            if (dt < 700f) {
                val g = exp(-((dt / 260f) * (dt / 260f)).toDouble()).toFloat()
                if (g > boost) boost = g
            }
        }
        return 1f + boost * 0.12f
    }

    private suspend fun decodeAndMixAudio(
        context: Context,
        metadata: VideoMetadata,
        keepSegments: List<KeepSegment>,
        speed: Float,
        originalVolume: Float,
        bgmUri: Uri?,
        bgmVolume: Float,
        targetDurationMs: Long
    ): ShortArray? {
        val targetFrames = ((targetDurationMs * AUDIO_SAMPLE_RATE) / 1000L).toInt().coerceIn(1, AUDIO_SAMPLE_RATE * 120)
        val out = ShortArray(targetFrames * AUDIO_CHANNELS)
        var anyData = false

        if (metadata.hasAudio && originalVolume > 0.01f) {
            val srcPcm = decodeRangeToStereoPcm(context, metadata.uri, metadata.localFile, keepSegments.first().startMs, keepSegments.last().endMs)
            if (srcPcm != null && srcPcm.isNotEmpty()) {
                val segStartBase = keepSegments.first().startMs
                var activeCursor = 0L
                val outFrameCount = targetFrames
                for (f in 0 until outFrameCount) {
                    val outMs = (f * 1000L) / AUDIO_SAMPLE_RATE
                    val activeMs = (outMs * speed).toLong()
                    val srcAbsMs = mapActiveToSourceMs(activeMs, keepSegments)
                    val srcFrameIdx = (((srcAbsMs - segStartBase) * AUDIO_SAMPLE_RATE) / 1000L).toInt()
                    val sIdx = srcFrameIdx * 2
                    if (sIdx >= 0 && sIdx + 1 < srcPcm.size) {
                        val l = (srcPcm[sIdx] * originalVolume).roundToInt()
                        val r = (srcPcm[sIdx + 1] * originalVolume).roundToInt()
                        out[f * 2] = (out[f * 2] + l).coerceIn(-32767, 32767).toShort()
                        out[f * 2 + 1] = (out[f * 2 + 1] + r).coerceIn(-32767, 32767).toShort()
                        anyData = true
                    }
                    activeCursor = activeMs
                }
            }
        }

        if (bgmUri != null && bgmVolume > 0.01f) {
            val bgmPcm = decodeRangeToStereoPcm(context, bgmUri, null, 0L, targetDurationMs)
            if (bgmPcm != null && bgmPcm.size >= 2) {
                val bgmFrames = bgmPcm.size / 2
                for (f in 0 until targetFrames) {
                    val bi = (f % bgmFrames) * 2
                    val l = (bgmPcm[bi] * bgmVolume).roundToInt()
                    val r = (bgmPcm[bi + 1] * bgmVolume).roundToInt()
                    out[f * 2] = (out[f * 2] + l).coerceIn(-32767, 32767).toShort()
                    out[f * 2 + 1] = (out[f * 2 + 1] + r).coerceIn(-32767, 32767).toShort()
                }
                anyData = true
            }
        }
        return if (anyData) out else null
    }

    private suspend fun decodeRangeToStereoPcm(
        context: Context,
        uri: Uri,
        localFile: File?,
        startMs: Long,
        endMs: Long
    ): ShortArray? {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            if (localFile != null && localFile.exists()) {
                extractor.setDataSource(localFile.absolutePath)
            } else {
                extractor.setDataSource(context, uri, null)
            }
            var audioTrack = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) {
                    audioTrack = i
                    format = f
                    break
                }
            }
            if (audioTrack < 0 || format == null) return null

            extractor.selectTrack(audioTrack)
            if (startMs > 0L) extractor.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(format, null, null, 0)
            decoder.start()

            var ch = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1) else 1
            var sr = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000) else AUDIO_SAMPLE_RATE

            val durMs = (endMs - startMs).coerceIn(1000L, 120_000L)
            val maxFrames = ((durMs * AUDIO_SAMPLE_RATE) / 1000L).toInt()
            val pcmOut = ShortArray(maxFrames * 2)
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            var writeFrame = 0

            while (!outDone && writeFrame < maxFrames) {
                coroutineContext.ensureActive()
                if (!inDone) {
                    val idx = decoder.dequeueInputBuffer(8_000L)
                    if (idx >= 0) {
                        val buf = decoder.getInputBuffer(idx)
                        if (buf != null) {
                            val sz = extractor.readSampleData(buf, 0)
                            val pts = extractor.sampleTime
                            if (sz < 0 || pts > (endMs + 500L) * 1000L) {
                                decoder.queueInputBuffer(idx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inDone = true
                            } else {
                                decoder.queueInputBuffer(idx, 0, sz, pts, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = decoder.dequeueOutputBuffer(info, 8_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = decoder.outputFormat
                        if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ch = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sr = f.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                    }
                    outIdx >= 0 -> {
                        val buf = decoder.getOutputBuffer(outIdx)
                        val ptsMs = info.presentationTimeUs / 1000L
                        if (buf != null && info.size > 0 && ptsMs >= startMs - 200L) {
                            buf.order(ByteOrder.LITTLE_ENDIAN)
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            val sb = buf.asShortBuffer()
                            val srcFrames = sb.remaining() / ch
                            val ratio = sr.toDouble() / AUDIO_SAMPLE_RATE.toDouble()
                            val outChunk = (srcFrames / ratio).toInt()
                            for (k in 0 until outChunk) {
                                if (writeFrame >= maxFrames) break
                                val sf = (k * ratio).toInt().coerceIn(0, srcFrames - 1)
                                val l = sb.get(sf * ch)
                                val r = if (ch > 1) sb.get(sf * ch + 1) else l
                                pcmOut[writeFrame * 2] = l
                                pcmOut[writeFrame * 2 + 1] = r
                                writeFrame++
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                    }
                    else -> if (inDone) outDone = true
                }
            }
            return pcmOut.copyOf(writeFrame * 2)
        } catch (_: Exception) {
            return null
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            try { decoder?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }
}

private class CaptionCanvasRenderer(private val captionStyle: CaptionStyle) {
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 72f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.LEFT
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 72f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        style = Paint.Style.STROKE
        strokeWidth = 14f
        strokeJoin = Paint.Join.ROUND
        color = Color.BLACK
    }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 12, 14, 20)
    }
    private val activePillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = when (captionStyle) {
            CaptionStyle.BOLD_POP -> Color.rgb(212, 255, 43)
            CaptionStyle.NEON_GLOW -> Color.rgb(0, 229, 255)
            CaptionStyle.MINIMAL_BOX -> Color.rgb(212, 255, 43)
            CaptionStyle.CLASSIC_OUTLINE -> Color.rgb(255, 196, 0)
        }
    }

    fun drawCaptions(canvas: Canvas, words: List<com.example.model.CaptionWord>, relMs: Long) {
        val activeIdx = words.indexOfFirst { relMs in it.startMs..it.endMs }
            .takeIf { it >= 0 }
            ?: words.indexOfLast { relMs >= it.startMs }.coerceAtLeast(0)

        // Show 4-word rolling window for punchy Shorts/Reels readability
        val groupSize = 4
        val groupStart = (activeIdx / groupSize) * groupSize
        val groupEnd = min(words.size, groupStart + groupSize)
        val group = words.subList(groupStart, groupEnd)

        val spaceW = textPaint.measureText(" ")
        val wordWidths = group.map { textPaint.measureText(it.text.uppercase()) }
        val totalW = wordWidths.sum() + spaceW * (group.size - 1)
        val centerY = VideoExporter.OUT_HEIGHT * 0.72f

        // Subtle pill backing for MINIMAL_BOX
        if (captionStyle == CaptionStyle.MINIMAL_BOX) {
            val padH = 38f
            val padV = 26f
            val rect = RectF(
                (VideoExporter.OUT_WIDTH - totalW) * 0.5f - padH,
                centerY - 72f - padV,
                (VideoExporter.OUT_WIDTH + totalW) * 0.5f + padH,
                centerY + 24f + padV
            )
            canvas.drawRoundRect(rect, 34f, 34f, boxPaint)
        }

        var cursorX = (VideoExporter.OUT_WIDTH - totalW) * 0.5f
        group.forEachIndexed { localIdx, w ->
            val globalIdx = groupStart + localIdx
            val isActive = globalIdx == activeIdx
            val upper = w.text.uppercase()
            val ww = wordWidths[localIdx]

            if (isActive && captionStyle == CaptionStyle.BOLD_POP) {
                val pill = RectF(cursorX - 16f, centerY - 72f, cursorX + ww + 16f, centerY + 18f)
                canvas.drawRoundRect(pill, 22f, 22f, activePillPaint)
            }

            if (captionStyle == CaptionStyle.NEON_GLOW && isActive) {
                textPaint.setShadowLayer(26f, 0f, 0f, Color.rgb(0, 229, 255))
            } else {
                textPaint.clearShadowLayer()
            }

            // Stroke for legibility over any footage
            if (captionStyle != CaptionStyle.BOLD_POP || !isActive) {
                canvas.drawText(upper, cursorX, centerY, strokePaint)
            }

            textPaint.color = when {
                isActive && captionStyle == CaptionStyle.BOLD_POP -> Color.rgb(10, 12, 6)
                isActive && captionStyle == CaptionStyle.NEON_GLOW -> Color.rgb(0, 229, 255)
                isActive && captionStyle == CaptionStyle.MINIMAL_BOX -> Color.rgb(212, 255, 43)
                isActive && captionStyle == CaptionStyle.CLASSIC_OUTLINE -> Color.rgb(255, 208, 0)
                else -> Color.WHITE
            }
            canvas.drawText(upper, cursorX, centerY, textPaint)
            cursorX += ww + spaceW
        }
        textPaint.clearShadowLayer()
    }
}
