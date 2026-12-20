package com.example.data

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaCodecList
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object MediaShareHelper {

    fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    suspend fun saveToGallery(context: Context, file: File, displayName: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            if (!file.exists()) {
                return@withContext Result.failure(IllegalStateException("Exported file not found."))
            }
            val safeFileName = displayName
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .take(48)
                .ifBlank { "ClipFast_${System.currentTimeMillis()}" }
                .let { if (it.endsWith(".mp4", ignoreCase = true)) it else "$it.mp4" }

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, safeFileName)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/ClipFast")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext Result.failure(IllegalStateException("Could not create MediaStore entry."))

                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(file).use { input ->
                            input.copyTo(out, bufferSize = 64 * 1024)
                        }
                    } ?: return@withContext Result.failure(IllegalStateException("Could not write video to Gallery."))

                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    Result.success(uri)
                } else {
                    @Suppress("DEPRECATION")
                    val moviesDir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                        "ClipFast"
                    ).apply { mkdirs() }
                    val target = File(moviesDir, safeFileName)
                    FileInputStream(file).use { input ->
                        FileOutputStream(target).use { out ->
                            input.copyTo(out, bufferSize = 64 * 1024)
                        }
                    }
                    Result.success(Uri.fromFile(target))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    enum class ShareTarget(val label: String, val packages: List<String>) {
        SYSTEM("Share", emptyList()),
        YOUTUBE("YT Shorts", listOf("com.google.android.youtube")),
        INSTAGRAM("Reels", listOf("com.instagram.android")),
        TIKTOK("TikTok", listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"))
    }

    fun shareClip(
        context: Context,
        file: File,
        captionText: String,
        target: ShareTarget = ShareTarget.SYSTEM
    ): Boolean {
        if (!file.exists()) return false
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            if (captionText.isNotBlank()) {
                putExtra(Intent.EXTRA_TEXT, captionText)
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val pm = context.packageManager
        val matchedPackage = target.packages.firstOrNull { pkg ->
            try {
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: Exception) {
                false
            }
        }

        return try {
            if (matchedPackage != null) {
                baseIntent.setPackage(matchedPackage)
                context.startActivity(baseIntent)
            } else {
                val chooser = Intent.createChooser(baseIntent, "Share vertical clip")
                context.startActivity(chooser)
            }
            true
        } catch (_: Exception) {
            try {
                val fallback = Intent(Intent.ACTION_SEND).apply {
                    type = "video/mp4"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, captionText)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(fallback, "Share vertical clip"))
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun detectHardwareH264Encoder(): String {
        return try {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val hw = list.codecInfos.firstOrNull { info ->
                info.isEncoder &&
                    info.supportedTypes.any { it.equals("video/avc", ignoreCase = true) } &&
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) info.isHardwareAccelerated else !info.name.contains("OMX.google", true))
            }
            hw?.name ?: "Standard H.264 Codec"
        } catch (_: Exception) {
            "Standard H.264 Codec"
        }
    }

    fun clearCache(context: Context): Long {
        var freed = 0L
        listOf(File(context.cacheDir, "imports"), File(context.cacheDir, "exports")).forEach { dir ->
            if (dir.exists()) {
                dir.walkBottomUp().forEach { f ->
                    if (f.isFile) freed += f.length()
                    f.delete()
                }
            }
        }
        return freed
    }

    fun computeCacheSize(context: Context): Long {
        var total = 0L
        listOf(File(context.cacheDir, "imports"), File(context.cacheDir, "exports")).forEach { dir ->
            if (dir.exists()) {
                dir.walkTopDown().forEach { if (it.isFile) total += it.length() }
            }
        }
        return total
    }
}
