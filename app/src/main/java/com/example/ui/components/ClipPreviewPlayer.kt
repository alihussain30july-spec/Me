package com.example.ui.components

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.AnalysisWindow
import com.example.model.CaptionStyle
import com.example.model.ReframeMode
import com.example.model.VideoMetadata
import com.example.model.ViralClip
import com.example.model.formatTimeMs
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElectricLime
import com.example.ui.theme.ObsidianDeep
import com.example.ui.theme.OnElectric
import com.example.ui.theme.SpaceGroteskFontFamily
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClipPreviewPlayer(
    metadata: VideoMetadata,
    clip: ViralClip,
    windows: List<AnalysisWindow>,
    onPositionChanged: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isPlaying by remember(clip.id) { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var currentAbsMs by remember(clip.id) { mutableLongStateOf(clip.startMs) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var videoReady by remember { mutableStateOf(false) }
    var videoW by remember { mutableStateOf(metadata.effectiveWidth.coerceAtLeast(1)) }
    var videoH by remember { mutableStateOf(metadata.effectiveHeight.coerceAtLeast(1)) }

    val settings = clip.editSettings

    fun applyVideoTransform(tv: TextureView, vw: Int, vh: Int, mode: ReframeMode, focusX: Float) {
        val viewW = tv.width.toFloat()
        val viewH = tv.height.toFloat()
        if (viewW <= 0f || viewH <= 0f || vw <= 0 || vh <= 0) return

        val matrix = Matrix()
        if (mode == ReframeMode.BLUR_FIT) {
            val scale = min(viewW / vw.toFloat(), viewH / vh.toFloat())
            val sx = (vw * scale) / viewW
            val sy = (vh * scale) / viewH
            matrix.setScale(sx, sy, viewW * 0.5f, viewH * 0.5f)
        } else {
            val scale = max(viewW / vw.toFloat(), viewH / vh.toFloat())
            val drawW = vw * scale
            val drawH = vh * scale
            val sx = drawW / viewW
            val sy = drawH / viewH
            matrix.setScale(sx, sy, 0f, 0f)
            val overflowX = (drawW - viewW).coerceAtLeast(0f)
            val tx = -(overflowX * focusX.coerceIn(0f, 1f))
            val ty = -((drawH - viewH) * 0.5f)
            matrix.postTranslate(tx, ty)
        }
        tv.setTransform(matrix)
    }

    // Update speed & volume dynamically
    LaunchedEffect(isMuted, settings.originalVolume, settings.speed, videoReady) {
        val mp = mediaPlayerRef ?: return@LaunchedEffect
        if (!videoReady) return@LaunchedEffect
        try {
            val vol = if (isMuted) 0f else settings.originalVolume.coerceIn(0f, 1f)
            mp.setVolume(vol, vol)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val params = PlaybackParams().setSpeed(settings.speed.coerceIn(0.5f, 2.0f))
                mp.playbackParams = params
                if (!isPlaying) mp.pause()
            }
        } catch (_: Exception) {}
    }

    // Update play/pause
    LaunchedEffect(isPlaying, videoReady) {
        val mp = mediaPlayerRef ?: return@LaunchedEffect
        if (!videoReady) return@LaunchedEffect
        try {
            if (isPlaying && !mp.isPlaying) mp.start()
            if (!isPlaying && mp.isPlaying) mp.pause()
        } catch (_: Exception) {}
    }

    // Poll playback position, loop inside trim window, update smart reframe matrix
    LaunchedEffect(clip.id, clip.startMs, clip.endMs, settings.reframeMode, settings.manualFocusX, videoReady) {
        while (true) {
            val mp = mediaPlayerRef
            if (mp != null && videoReady) {
                try {
                    val pos = mp.currentPosition.toLong()
                    if (pos < clip.startMs || pos >= clip.endMs) {
                        mp.seekTo(clip.startMs.toInt())
                        currentAbsMs = clip.startMs
                    } else {
                        currentAbsMs = pos
                    }
                    onPositionChanged(currentAbsMs)
                    val tv = textureViewRef
                    if (tv != null) {
                        val focusX = when (settings.reframeMode) {
                            ReframeMode.SMART_CROP -> windows.firstOrNull { currentAbsMs in it.startMs..it.endMs }?.motionFocusX ?: 0.5f
                            ReframeMode.CENTER_CROP -> settings.manualFocusX
                            ReframeMode.BLUR_FIT -> 0.5f
                        }
                        applyVideoTransform(tv, videoW, videoH, settings.reframeMode, focusX)
                    }
                } catch (_: Exception) {}
            }
            delay(60L)
        }
    }

    DisposableEffect(metadata.uri, metadata.localFile) {
        onDispose {
            try {
                mediaPlayerRef?.stop()
                mediaPlayerRef?.release()
            } catch (_: Exception) {}
            mediaPlayerRef = null
        }
    }

    // Compute live zoom-punch scale
    val zoomScale = remember(currentAbsMs, settings.zoomPunchEnabled, clip.peakTimesMs) {
        if (!settings.zoomPunchEnabled) 1f
        else {
            var boost = 0f
            for (p in clip.peakTimesMs) {
                val dt = abs(currentAbsMs - p).toFloat()
                if (dt < 700f) {
                    val g = exp(-((dt / 260f) * (dt / 260f)).toDouble()).toFloat()
                    if (g > boost) boost = g
                }
            }
            1f + boost * 0.11f
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(9f / 16f)
            .clip(RoundedCornerShape(22.dp))
            .background(ObsidianDeep)
            .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp))
            .clickable { isPlaying = !isPlaying }
            .testTag("preview_player_surface")
    ) {
        // Blurred vertical backdrop for BLUR_FIT preview
        if (settings.reframeMode == ReframeMode.BLUR_FIT && clip.thumbnail != null) {
            Image(
                bitmap = clip.thumbnail.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(26.dp)
                    .graphicsLayer { alpha = 0.55f }
            )
        }

        // Real hardware-decoded video preview via TextureView
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    val textureView = this
                    isOpaque = false
                    textureViewRef = textureView
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            try {
                                val mp = MediaPlayer().apply {
                                    if (metadata.localFile != null && metadata.localFile.exists()) {
                                        setDataSource(metadata.localFile.absolutePath)
                                    } else {
                                        setDataSource(context, metadata.uri)
                                    }
                                    setSurface(Surface(st))
                                    setOnVideoSizeChangedListener { _, vw, vh ->
                                        if (vw > 0 && vh > 0) {
                                            videoW = vw
                                            videoH = vh
                                            applyVideoTransform(textureView, vw, vh, settings.reframeMode, settings.manualFocusX)
                                        }
                                    }
                                    setOnPreparedListener { player ->
                                        videoReady = true
                                        player.seekTo(clip.startMs.toInt())
                                        if (isPlaying) player.start()
                                        applyVideoTransform(textureView, player.videoWidth, player.videoHeight, settings.reframeMode, settings.manualFocusX)
                                    }
                                    prepareAsync()
                                }
                                mediaPlayerRef = mp
                            } catch (_: Exception) {}
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            applyVideoTransform(this@apply, videoW, videoH, settings.reframeMode, settings.manualFocusX)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            try {
                                mediaPlayerRef?.release()
                            } catch (_: Exception) {}
                            mediaPlayerRef = null
                            videoReady = false
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = zoomScale
                    scaleY = zoomScale
                }
        )

        // Top subtle vignette + status row
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.45f),
                        0.22f to Color.Transparent,
                        0.68f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.65f)
                    )
                )
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .fillMaxSize()
        ) {
            // Left: 9:16 + timecode pill
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.align(Alignment.Top)) {
                StatusPill(
                    text = "9:16 • ${formatTimeMs((currentAbsMs - clip.startMs).coerceAtLeast(0L))}",
                    accent = ElectricLime
                )
                if (zoomScale > 1.03f) {
                    Spacer(Modifier.width(6.dp))
                    StatusPill(text = "PUNCH", accent = ElectricCyan)
                }
            }

            IconButton(
                onClick = { isMuted = !isMuted },
                modifier = Modifier
                    .align(Alignment.Top)
                    .testTag("preview_mute_button")
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = if (isMuted) "Unmute preview" else "Mute preview",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Center pause indicator
        if (!isPlaying) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .border(1.5.dp, ElectricLime, CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Play preview",
                    tint = ElectricLime,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        // Live animated word-by-word captions overlay
        if (settings.captionsEnabled && clip.captions.isNotEmpty()) {
            val relMs = (currentAbsMs - clip.startMs).coerceAtLeast(0L)
            val activeIdx = clip.captions.indexOfFirst { relMs in it.startMs..it.endMs }
                .takeIf { it >= 0 }
                ?: clip.captions.indexOfLast { relMs >= it.startMs }.coerceAtLeast(0)
            val groupStart = (activeIdx / 4) * 4
            val groupEnd = min(clip.captions.size, groupStart + 4)
            val group = clip.captions.subList(groupStart, groupEnd)

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 14.dp, vertical = 48.dp)
                    .let { base ->
                        if (settings.captionStyle == CaptionStyle.MINIMAL_BOX) {
                            base
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xCC0D0F16))
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        } else base
                    }
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.Center,
                    verticalArrangement = Arrangement.Center
                ) {
                    group.forEachIndexed { localIdx, word ->
                        val isActive = (groupStart + localIdx) == activeIdx
                        val wordText = word.text.uppercase()
                        val bg = when {
                            isActive && settings.captionStyle == CaptionStyle.BOLD_POP -> ElectricLime
                            else -> Color.Transparent
                        }
                        val fg = when {
                            isActive && settings.captionStyle == CaptionStyle.BOLD_POP -> OnElectric
                            isActive && settings.captionStyle == CaptionStyle.NEON_GLOW -> ElectricCyan
                            isActive && settings.captionStyle == CaptionStyle.MINIMAL_BOX -> ElectricLime
                            isActive && settings.captionStyle == CaptionStyle.CLASSIC_OUTLINE -> Color(0xFFFFD000)
                            else -> Color.White
                        }
                        Text(
                            text = wordText,
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isActive) 19.sp else 16.sp,
                            textAlign = TextAlign.Center,
                            color = fg,
                            style = MaterialTheme.typography.titleLarge.copy(
                                shadow = Shadow(
                                    color = if (isActive && settings.captionStyle == CaptionStyle.NEON_GLOW) {
                                        ElectricCyan
                                    } else Color.Black,
                                    blurRadius = if (isActive && settings.captionStyle == CaptionStyle.NEON_GLOW) 16f else 6f
                                )
                            ),
                            modifier = Modifier
                                .padding(horizontal = 3.dp, vertical = 1.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(bg)
                                .padding(horizontal = if (bg != Color.Transparent) 6.dp else 2.dp, vertical = 1.dp)
                        )
                    }
                }
            }
        }

        // Bottom quick play/pause pill (tiny, unobtrusive — NO watermark!)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color.Black.copy(alpha = 0.52f))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "${settings.speed}x • ${settings.reframeMode.label}",
                style = MaterialTheme.typography.labelSmall.copy(color = Color.White)
            )
        }
    }
}
