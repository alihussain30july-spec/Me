package com.example.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

class VideoDownloader(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun downloadVideo(
        rawUrl: String,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): Result<Pair<File, String>> = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val parsed = try {
            Uri.parse(trimmed)
        } catch (e: Exception) {
            return@withContext Result.failure(IllegalArgumentException("Invalid URL format."))
        }
        val scheme = parsed.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return@withContext Result.failure(
                IllegalArgumentException("Only http:// or https:// direct video links are supported.")
            )
        }

        val importsDir = File(context.cacheDir, "imports").apply { mkdirs() }
        val fileNameGuess = parsed.lastPathSegment
            ?.substringBefore('?')
            ?.takeIf { it.isNotBlank() }
            ?: "clipfast_import_${System.currentTimeMillis()}.mp4"
        val safeName = fileNameGuess.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val ext = if (safeName.contains('.')) "" else ".mp4"
        val outputFile = File(importsDir, "${System.currentTimeMillis()}_$safeName$ext")

        try {
            val request = Request.Builder()
                .url(trimmed)
                .header("User-Agent", "ClipFast-Android/1.0")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Server returned HTTP ${response.code}. Check that the URL is a direct downloadable video.")
                    )
                }

                val body = response.body
                    ?: return@withContext Result.failure(IllegalStateException("Empty response body."))
                val contentType = body.contentType()?.toString()?.lowercase().orEmpty()
                if (contentType.contains("text/html")) {
                    return@withContext Result.failure(
                        IllegalArgumentException("That link points to a webpage, not a direct video file (.mp4 / .mov / .webm).")
                    )
                }

                val totalBytes = body.contentLength()
                var downloaded = 0L
                val buffer = ByteArray(64 * 1024)
                var lastReportMs = 0L

                body.byteStream().use { input ->
                    FileOutputStream(outputFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportMs > 120L || downloaded == totalBytes) {
                                onProgress(downloaded, totalBytes)
                                lastReportMs = now
                            }
                        }
                        output.flush()
                    }
                }
                if (outputFile.length() < 1024L) {
                    outputFile.delete()
                    return@withContext Result.failure(
                        IllegalStateException("Downloaded file is too small to be a valid video.")
                    )
                }
                onProgress(downloaded, totalBytes)
                Result.success(outputFile to safeName)
            }
        } catch (e: Exception) {
            if (outputFile.exists()) outputFile.delete()
            Result.failure(e)
        }
    }
}
